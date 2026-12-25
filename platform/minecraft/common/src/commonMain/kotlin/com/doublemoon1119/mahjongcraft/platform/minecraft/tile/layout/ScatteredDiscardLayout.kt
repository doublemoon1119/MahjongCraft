package com.doublemoon1119.mahjongcraft.platform.minecraft.tile.layout

import com.doublemoon1119.mahjongcraft.platform.minecraft.api.tile.v0.MahjongTileSize
import com.doublemoon1119.mahjongcraft.platform.minecraft.api.tile.v0.TableDiscardArea
import com.doublemoon1119.mahjongcraft.platform.minecraft.compatibility.RemoveIn
import kotlin.concurrent.Volatile
import kotlin.math.PI
import kotlin.math.abs
import kotlin.math.cos
import kotlin.math.hypot
import kotlin.math.sin
import kotlin.random.Random
import kotlin.uuid.Uuid
/**
 * 散放牌河的位置，見 [TableDiscardArea.SCATTERED]。座標以桌子為準：X 往南側座位的右手邊為正，Z 往南側座位為正。
 *
 * - 每一局從 [PATTERN_SEEDS] 挑一張位置表。位置表事先在牌牆內側、擲骰區之外排滿互不重疊的位置，每個位置有自己的角度。
 *   先排滿桌面局況以外的地方，再排它的外圈，中央方塊沒有位置。這樣一個位置都排不出來時，才也排進中央方塊。
 * - 打出的牌依全桌打牌順序逐張挑一個空位：先用桌面局況以外的空位，用完才用外圈。兩者都優先在打牌者那一側的空位中隨機挑，
 *   那一側滿了才挑最靠近打牌者的空位。
 * - 所有位置都有牌時，照同樣順序往上疊下一層。
 * - 隨機只取決於位置表種子與這是第幾張捨牌，牌譜回放時能挑到同一個空位。
 * - 只有剛打出的牌能被鳴走，下一張打出前就已確定，所以被鳴走的牌讓出的位置可以給之後打出的牌使用。
 * - 牌河上同時存在的牌不超過活牌張數加一。
 * - 一張牌的位置只取決於它自己與比它先打出的牌，之後打出的牌與鳴牌都不會讓它移動。
 */
internal object ScatteredDiscardLayout {
    /**
     * 依全桌打牌順序為每張牌挑位置。
     *
     * @param pattern 這一局的位置表。
     * @param patternSeed 這一局的位置表種子，與捨牌順序一起決定隨機挑的空位。
     * @param discards 依打出先後排列的牌、打牌者所在方向的單位向量 (x, z) 與是否已被鳴走。包含被鳴走的牌。
     * @param size 牌的尺寸，決定疊到上一層時的高度。
     * @return 每張牌的位置與角度。位置表沒有空位時疊到上一層，內建規則的牌數不會用完位置表。
     */
    fun assign(pattern: ScatterPattern, patternSeed: Int, discards: List<ScatterRequest>, size: MahjongTileSize): Map<Uuid, ScatteredDiscard> {
        val slots = pattern.slots
        val stacked = IntArray(slots.size)
        return discards.withIndex().associate { (order, discard) ->
            val (tileId, towardX, towardZ, isTaken) = discard
            fun facing(index: Int) = slots[index].x * towardX + slots[index].z * towardZ
            val layer = stacked.min()
            val free = slots.indices.filter { stacked[it] == layer }
            val candidates = free.filter { it < pattern.offPanelCount }.ifEmpty { free }
            val ownSide = candidates.filter { facing(it) > 0.0 }
            val index = if (ownSide.isNotEmpty()) {
                ownSide[Random((patternSeed.toLong() shl Int.SIZE_BITS) or order.toLong()).nextInt(ownSide.size)]
            } else {
                candidates.maxBy(::facing)
            }
            if (!isTaken) stacked[index]++
            tileId to slots[index].copy(y = layer * (size.depth + size.padding))
        }
    }

    /**
     * 這一局使用的位置表種子，同一張桌子相鄰兩局一定不同。牌譜保存這個種子，回放時用它排出同一張位置表。
     *
     * @param tableId 桌子。
     * @param roundSerial 本場第幾局。
     * @return 位置表種子。
     */
    fun roundPatternSeed(tableId: Uuid, roundSerial: Int): Int {
        val tableOffset = tableId.toLongs { most, least -> (most xor least).mod(PATTERN_SEEDS.size.toLong()).toInt() }
        return PATTERN_SEEDS[(tableOffset + roundSerial).mod(PATTERN_SEEDS.size)]
    }

    /**
     * 用 [seed] 排出位置表。同一個種子與範圍通常只排一次，多處同時使用時可能重排，結果相同。
     *
     * @param seed 種子。
     * @param bounds 牌河範圍。
     * @return 互不重疊、都在範圍內的位置。
     */
    fun pattern(seed: Int, bounds: ScatterBounds): ScatterPattern {
        val key = PatternKey(seed, bounds)
        patterns[key]?.let { return it }
        return generate(seed, bounds).also { patterns = patterns + (key to it) }
    }

    /**
     * 排出位置表：先排滿桌面局況以外的地方，再排它的外圈。
     *
     * 牌牆太靠近桌心而一個位置都排不出來時，不再避開中央方塊，見 [fillCentreBlock]。
     *
     * @param seed 種子。
     * @param bounds 牌河範圍。
     * @return 位置表。
     */
    private fun generate(seed: Int, bounds: ScatterBounds): ScatterPattern {
        val random = Random(seed)
        val slots = mutableListOf<ScatteredDiscard>()
        fill(slots, random, bounds, bounds.panelReach)
        fill(slots, random, bounds, bounds.centerBlockReach)
        val usesCentreBlock = slots.isEmpty()
        if (usesCentreBlock) fillCentreBlock(slots, random, bounds)
        // 排外圈時也可能補進不碰到桌面局況的位置，所以依實際位置分。
        val (onPanel, offPanel) = slots.partition { touchesCentreSquare(it, bounds.panelReach, bounds.tileSize) }
        return ScatterPattern(offPanel + onPanel, offPanel.size, usesCentreBlock)
    }

    /**
     * 不避開中央方塊排位置。先試範圍的四個角，那裡離桌心最遠，只要還放得下一張牌就不會因為隨機沒挑到而排不出位置。
     *
     * @param slots 還沒有位置的清單，新的位置加在後面。
     * @param random 排位置表用的隨機序列。
     * @param bounds 牌河範圍。
     */
    @RemoveIn("0.5.0", "Never fill the centre block; remove cornerSlots too.")
    private fun fillCentreBlock(slots: MutableList<ScatteredDiscard>, random: Random, bounds: ScatterBounds) {
        cornerSlots(bounds).filterTo(slots) { fits(it, bounds) }
        fill(slots, random, bounds, emptySquareReach = 0.0)
    }

    /**
     * 牌河範圍四個角各放一張、與範圍的邊平行的位置。
     *
     * @param bounds 牌河範圍。
     * @return 四個位置。範圍太小時可能壓到桌心，由呼叫端以 [fits] 排除。
     */
    private fun cornerSlots(bounds: ScatterBounds): List<ScatteredDiscard> {
        val across = bounds.reach - bounds.tileSize.width / 2.0 - CORNER_MARGIN
        val depth = bounds.reach - bounds.tileSize.height / 2.0 - CORNER_MARGIN
        return listOf(-1.0 to -1.0, 1.0 to -1.0, 1.0 to 1.0, -1.0 to 1.0).map { (sideX, sideZ) ->
            ScatteredDiscard(
                x = sideX * across * bounds.cos - sideZ * depth * bounds.sin,
                y = 0.0,
                z = sideX * across * bounds.sin + sideZ * depth * bounds.cos,
                angleDegrees = bounds.yawDegrees.mod(FULL_TURN_DEGREES).toFloat(),
            )
        }
    }

    /**
     * 在 [slots] 之外繼續排位置，直到排不下：隨機挑位置與角度，一半的位置貼著已經排好的位置找，讓位置自然聚在一起，
     * 也比較不會留下放不進牌的零碎空隙。連續 [GENERATION_PATIENCE] 次都放不下時改為補空隙，再連續 [INFILL_PATIENCE] 次放不下時結束。
     *
     * @param slots 已排好的位置，新的位置加在後面。
     * @param random 排位置表用的隨機序列。
     * @param bounds 牌河範圍。
     * @param emptySquareReach 不放牌的桌心正方形從中心到每一邊的距離。
     */
    private fun fill(slots: MutableList<ScatteredDiscard>, random: Random, bounds: ScatterBounds, emptySquareReach: Double) {
        val reach = bounds.reach
        val size = bounds.tileSize
        fun placeUntilFull(patience: Int, candidate: () -> ScatteredDiscard) {
            var failures = 0
            while (failures < patience) {
                val next = candidate()
                // 桌面排得越滿，隨機挑的位置越常壓在別張牌上，所以先用中心距離排除，再做完整檢查。
                val isFree = slots.none { centresTooClose(it, next, size) } &&
                    fits(next, bounds) &&
                    !touchesCentreSquare(next, emptySquareReach, size) &&
                    slots.none { overlaps(it, next, size) }
                if (isFree) {
                    slots += next
                    failures = 0
                } else {
                    failures++
                }
            }
        }
        placeUntilFull(GENERATION_PATIENCE) {
            val neighbour = slots.takeIf { it.isNotEmpty() && random.nextDouble() < NEIGHBOUR_CHANCE }?.let { it[random.nextInt(it.size)] }
            if (neighbour == null) {
                // 在範圍自己的座標系裡隨機挑，再轉到桌子座標，斜擺的範圍也均勻分布。
                val across = random.nextDouble(-reach, reach)
                val depth = random.nextDouble(-reach, reach)
                ScatteredDiscard(
                    x = across * bounds.cos - depth * bounds.sin,
                    y = 0.0,
                    z = across * bounds.sin + depth * bounds.cos,
                    angleDegrees = random.nextDouble(0.0, FULL_TURN_DEGREES).toFloat(),
                )
            } else {
                besideNeighbour(neighbour, random, size, size.width * NEIGHBOUR_SPACING_RATIO, NEIGHBOUR_TURN_DEGREES)
            }
        }
        if (slots.isEmpty()) return
        // 補空隙：只貼著已排好的位置找，間隔與角度差都更小，把剩下放得進牌的縫填滿。
        placeUntilFull(INFILL_PATIENCE) {
            besideNeighbour(slots[random.nextInt(slots.size)], random, size, size.width * INFILL_SPACING_RATIO, INFILL_TURN_DEGREES)
        }
    }

    /**
     * 貼在 [neighbour] 側邊或兩端的位置，角度與它相差一點，讓牌大致順著排、空隙比較少。
     *
     * @param neighbour 已排好的位置。
     * @param random 排位置表用的隨機序列。
     * @param size 牌的尺寸。
     * @param maxSpacing 與鄰居之間多留的最大空隙。
     * @param maxTurnDegrees 與鄰居角度相差的最大值。
     * @return 候選位置。
     */
    private fun besideNeighbour(
        neighbour: ScatteredDiscard,
        random: Random,
        size: MahjongTileSize,
        maxSpacing: Double,
        maxTurnDegrees: Double,
    ): ScatteredDiscard {
        val angle = neighbour.angleDegrees * PI / 180.0
        val sideways = random.nextBoolean()
        val sign = if (random.nextBoolean()) 1.0 else -1.0
        val spacing = random.nextDouble(0.0, maxSpacing)
        // 在鄰居自己的座標系裡往側邊（寬邊方向）或兩端（長邊方向）移開一張牌的距離，再隨機沿另一個方向錯開一點。
        val along = sign * if (sideways) size.width + size.padding + spacing else 0.0
        val across = sign * if (sideways) 0.0 else size.height + size.padding + spacing
        val slide = size.width * random.nextDouble(-NEIGHBOUR_SLIDE_RATIO, NEIGHBOUR_SLIDE_RATIO)
        val localX = along + if (sideways) 0.0 else slide
        val localZ = across + if (sideways) slide else 0.0
        return ScatteredDiscard(
            x = neighbour.x + localX * cos(angle) - localZ * sin(angle),
            y = 0.0,
            z = neighbour.z + localX * sin(angle) + localZ * cos(angle),
            angleDegrees = (neighbour.angleDegrees + random.nextDouble(-maxTurnDegrees, maxTurnDegrees).toFloat()).mod(FULL_TURN_DEGREES.toFloat()),
        )
    }

    /**
     * 牌整張落在牌河範圍內：四個角都在牌牆內側，整張牌都在 [ScatterBounds.centerClearance] 之外。
     *
     * @param discard 候選位置。
     * @param bounds 牌河範圍。
     * @return 放得下時為 true。
     */
    internal fun fits(discard: ScatteredDiscard, bounds: ScatterBounds): Boolean = corners(discard, bounds.tileSize).all { (x, z) -> bounds.contains(x, z) } &&
        distanceFromCentre(discard, bounds.tileSize) >= bounds.centerClearance

    /**
     * 兩張牌的中心是否近到不論角度都一定重疊：比一張牌的寬度加縫隙還近。只比較距離，用來快速排除。
     *
     * @param first 第一張。
     * @param second 第二張。
     * @param size 牌的尺寸。
     * @return 一定重疊時為 true。為 false 時仍可能重疊，見 [overlaps]。
     */
    private fun centresTooClose(first: ScatteredDiscard, second: ScatteredDiscard, size: MahjongTileSize): Boolean {
        val dx = first.x - second.x
        val dz = first.z - second.z
        val nearest = size.width + size.padding
        return dx * dx + dz * dz < nearest * nearest
    }

    /**
     * 兩張牌是否重疊，以實際旋轉後的長方形判斷，並保留一點縫隙。
     *
     * @param first 第一張。
     * @param second 第二張。
     * @param size 牌的尺寸。
     * @return 重疊或靠得比縫隙還近時為 true。
     */
    internal fun overlaps(first: ScatteredDiscard, second: ScatteredDiscard, size: MahjongTileSize): Boolean {
        val paddedHalfDiagonal = hypot(size.width / 2.0 + size.padding / 2.0, size.height / 2.0 + size.padding / 2.0)
        // 兩張牌中心相距超過兩倍的半對角線長時不可能重疊。
        val dx = first.x - second.x
        val dz = first.z - second.z
        if (dx * dx + dz * dz > 4.0 * paddedHalfDiagonal * paddedHalfDiagonal) return false
        val firstCorners = corners(first, size, size.padding / 2.0)
        val secondCorners = corners(second, size, size.padding / 2.0)
        return (axes(first) + axes(second)).none { (ax, az) ->
            val firstRange = firstCorners.map { (x, z) -> x * ax + z * az }
            val secondRange = secondCorners.map { (x, z) -> x * ax + z * az }
            firstRange.max() < secondRange.min() || secondRange.max() < firstRange.min()
        }
    }

    /**
     * 牌是否碰到以桌心為中心、四邊與桌邊平行的正方形。
     *
     * @param discard 牌的位置與角度。
     * @param squareReach 正方形中心到每一邊的距離。
     * @param size 牌的尺寸。
     * @return 重疊時為 true，剛好貼齊不算。
     */
    internal fun touchesCentreSquare(discard: ScatteredDiscard, squareReach: Double, size: MahjongTileSize): Boolean {
        val tileCorners = corners(discard, size)
        return (axes(discard) + SQUARE_AXES).all { (ax, az) ->
            val squareExtent = squareReach * (abs(ax) + abs(az))
            val tileRange = tileCorners.map { (x, z) -> x * ax + z * az }
            tileRange.max() > -squareExtent && tileRange.min() < squareExtent
        }
    }

    /** 四邊與桌邊平行的正方形的兩條邊方向。 */
    private val SQUARE_AXES = listOf(1.0 to 0.0, 0.0 to 1.0)

    /**
     * 牌旋轉後的四個角。牌在角度 `0` 時寬邊沿 X。
     *
     * @param discard 牌的位置與角度。
     * @param size 牌的尺寸。
     * @param padding 每邊往外加的距離。
     * @return 四個角的 (x, z)。
     */
    internal fun corners(discard: ScatteredDiscard, size: MahjongTileSize, padding: Double = 0.0): List<Pair<Double, Double>> {
        val angle = discard.angleDegrees * PI / 180.0
        val halfWidth = size.width / 2.0 + padding
        val halfHeight = size.height / 2.0 + padding
        return listOf(-1.0 to -1.0, 1.0 to -1.0, 1.0 to 1.0, -1.0 to 1.0).map { (sx, sz) ->
            val dx = sx * halfWidth
            val dz = sz * halfHeight
            Pair(discard.x + dx * cos(angle) - dz * sin(angle), discard.z + dx * sin(angle) + dz * cos(angle))
        }
    }

    /**
     * 牌的兩條邊方向，供分離軸檢查。
     *
     * @param discard 牌。
     * @return 兩條單位向量。
     */
    private fun axes(discard: ScatteredDiscard): List<Pair<Double, Double>> {
        val angle = discard.angleDegrees * PI / 180.0
        return listOf(cos(angle) to sin(angle), -sin(angle) to cos(angle))
    }

    /**
     * 桌心到牌上最近一點的距離。
     *
     * @param discard 牌。
     * @param size 牌的尺寸。
     * @return 距離。桌心在牌上時為 `0`。
     */
    internal fun distanceFromCentre(discard: ScatteredDiscard, size: MahjongTileSize): Double {
        val angle = discard.angleDegrees * PI / 180.0
        // 把桌心換到牌自己的座標系，再找牌上最近的一點。
        val localX = -discard.x * cos(angle) - discard.z * sin(angle)
        val localZ = discard.x * sin(angle) - discard.z * cos(angle)
        val nearestX = localX.coerceIn(-size.width / 2.0, size.width / 2.0)
        val nearestZ = localZ.coerceIn(-size.height / 2.0, size.height / 2.0)
        return hypot(localX - nearestX, localZ - nearestZ)
    }

    /**
     * 已排出的位置表，依種子與範圍索引。整份換成新的對照表，不修改已發布的內容。同時排出同一張位置表時只是重複計算。
     */
    @Volatile
    private var patterns: Map<PatternKey, ScatterPattern> = emptyMap()

    /**
     * 位置表的索引。
     *
     * @property seed 種子。
     * @property bounds 牌河範圍，包含斜擺的角度與牌的大小，牌譜回放與對局用同一個範圍時才會挑到同一張位置表。
     */
    private data class PatternKey(val seed: Int, val bounds: ScatterBounds)

    /**
     * 每一局從中挑一張位置表的種子，選自桌面局況以外位置最多的位置表，內建規則打到局末也只有幾張牌壓到外圈。
     * 每一張都由測試確認位置數不少於內建規則牌河上同時可能存在的牌數。
     */
    internal val PATTERN_SEEDS: List<Int> = listOf(128, 137, 277, 354, 476, 599, 788, 850)

    /** 角落的位置與範圍邊緣之間留的距離，避免貼齊時因浮點誤差超出範圍。 */
    private const val CORNER_MARGIN: Double = 1.0e-6

    /** 排位置表時連續放不下幾次就結束。 */
    private const val GENERATION_PATIENCE: Int = 4_000

    /** 貼著已排好的位置找的機率。 */
    private const val NEIGHBOUR_CHANCE: Double = 0.7

    /** 貼著排時與鄰居之間多留的最大空隙，相對牌寬的比例。 */
    private const val NEIGHBOUR_SPACING_RATIO: Double = 0.25

    /** 貼著排時沿鄰居的邊錯開的最大距離，相對牌寬的比例。 */
    private const val NEIGHBOUR_SLIDE_RATIO: Double = 0.5

    /** 貼著排時與鄰居角度相差的最大值。 */
    private const val NEIGHBOUR_TURN_DEGREES: Double = 25.0

    /** 補空隙時連續放不下幾次就結束。 */
    private const val INFILL_PATIENCE: Int = 6_000

    /** 補空隙時與鄰居之間多留的最大空隙，相對牌寬的比例。 */
    private const val INFILL_SPACING_RATIO: Double = 0.05

    /** 補空隙時與鄰居角度相差的最大值。 */
    private const val INFILL_TURN_DEGREES: Double = 8.0

    /** 一整圈的角度。 */
    private const val FULL_TURN_DEGREES: Double = 360.0
}

/**
 * 依全桌打牌順序為一張牌挑位置所需的資料。
 *
 * @property tileId 牌。
 * @property towardX 打牌者所在方向的單位向量 X。
 * @property towardZ 打牌者所在方向的單位向量 Z。
 * @property isTaken 是否已被鳴走。
 */
internal data class ScatterRequest(val tileId: Uuid, val towardX: Double, val towardZ: Double, val isTaken: Boolean)

/**
 * 散放牌河中一張牌的位置與角度，以桌子為準的座標。
 *
 * @property x 往南側座位右手邊為正。
 * @property y 往上疊的高度。
 * @property z 往南側座位為正。
 * @property angleDegrees 相對南側座位方向的角度，`0` 到 `360` 度。
 */
internal data class ScatteredDiscard(val x: Double, val y: Double, val z: Double, val angleDegrees: Float)

/**
 * 散放牌河的位置表。
 *
 * @property slots 互不重疊的位置，先列不碰到桌面局況的，再列壓在它外圈上的。
 * @property offPanelCount 不碰到桌面局況的位置數。
 * @property usesCentreBlock 避開桌面局況的中央方塊就排不出位置，所以也放進中央方塊。
 */
internal data class ScatterPattern(
    val slots: List<ScatteredDiscard>,
    val offPanelCount: Int,
    @property:RemoveIn("0.5.0", "Remove it; no pattern uses the centre block anymore.")
    val usesCentreBlock: Boolean,
)

/**
 * 散放牌河的範圍：四面牌牆內側圍出的正方形，牌牆斜擺時正方形跟著斜擺。座標以桌子為準，見 [ScatteredDiscard]。
 *
 * @property reach 正方形中心到每一邊的距離。
 * @property yawDegrees 正方形相對桌邊斜擺的角度，與南側牌牆相同。
 * @property centerClearance 桌心不放牌的半徑：擲骰區，沒有實體牌牆時也包含排在桌子中央的公開牌。
 * @property centerBlockReach 桌面局況的中央方塊從桌心到每一邊的距離，還有其他位置時不放牌。四邊與桌邊平行，不跟著牌牆斜擺。
 * @property panelReach 整個桌面局況從桌心到每一邊的距離，其他位置都有牌時才放。四邊與桌邊平行，不跟著牌牆斜擺。
 * @property tileSize 牌的尺寸。
 */
internal data class ScatterBounds(
    val reach: Double,
    val yawDegrees: Double,
    val centerClearance: Double,
    val centerBlockReach: Double,
    val panelReach: Double,
    val tileSize: MahjongTileSize,
) {
    /** 正方形自己的橫向在桌子座標中的 X 分量。 */
    val cos: Double = kotlin.math.cos(yawDegrees * PI / HALF_TURN_DEGREES)

    /** 正方形自己的橫向在桌子座標中的 Z 分量。 */
    val sin: Double = kotlin.math.sin(yawDegrees * PI / HALF_TURN_DEGREES)

    /**
     * @param x 桌子座標 X。
     * @param z 桌子座標 Z。
     * @return 點在正方形內（含邊上）時為 true。
     */
    fun contains(x: Double, z: Double): Boolean = abs(x * cos + z * sin) <= reach && abs(-x * sin + z * cos) <= reach

    private companion object {
        /** 半圈的角度。 */
        const val HALF_TURN_DEGREES = 180.0
    }
}
