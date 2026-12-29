package com.doublemoon1119.mahjongcraft.platform.minecraft.mod.client.history.replay

import com.doublemoon1119.mahjongcraft.logic.table.TilePose
import com.doublemoon1119.mahjongcraft.logic.tile.component.TileRegion
import com.doublemoon1119.mahjongcraft.platform.minecraft.api.tile.v0.MahjongTileSize
import com.doublemoon1119.mahjongcraft.platform.minecraft.camera.HandCloseUpMotion
import com.doublemoon1119.mahjongcraft.platform.minecraft.dice.DiceAnimationVector
import com.doublemoon1119.mahjongcraft.platform.minecraft.history.HistoryReplayArrangement
import com.doublemoon1119.mahjongcraft.platform.minecraft.mod.client.guide.scene.GuideSceneTile
import com.doublemoon1119.mahjongcraft.platform.minecraft.tile.motion.HandPoseMotion
import com.doublemoon1119.mahjongcraft.platform.minecraft.tile.motion.TileGroupMembership
import com.doublemoon1119.mahjongcraft.platform.minecraft.tile.motion.remainingRowSlide
import com.doublemoon1119.mahjongcraft.platform.minecraft.tile.placement.ArrangedTile
import com.doublemoon1119.mahjongcraft.platform.minecraft.tile.placement.TileDisplayTransform
import com.doublemoon1119.mahjongcraft.platform.minecraft.tile.placement.laidFaceUp
import kotlin.math.PI
import kotlin.math.abs
import kotlin.math.cos
import kotlin.math.sin
import kotlin.time.Duration
import kotlin.uuid.Uuid

/**
 * 牌譜回放選某一家的視角時的手牌，與滑鼠模式旁觀時相同。
 *
 * - 正在看的那一家立著的手牌移到鏡頭前面並往後傾斜。換成另一家時，原本那家的手牌先回到桌上，新的一家再移過來。
 * - 選擇攤開手牌時，其他幾家立著的手牌在原位攤平。
 */
internal class HistoryReplaySeatHand {
    /**
     * 這一幀的條件。
     *
     * @property arranged 目前擺好的牌桌，依局內牌索引。動畫中為目前這一段結束時的擺放。
     * @property tileSize 牌的大小。
     * @property closeUpSeat 手牌要移到鏡頭前面的那一家的初始座位。手牌都留在桌上時為 null。
     * @property handsLaid 是否攤開其他幾家的手牌。
     * @property tilt 移到鏡頭前面時往後傾斜的角度。
     * @property elapsed 離上一幀多久。
     * @property ticks 離上一幀播放了多少 tick，隨播放速度加快。
     */
    data class Frame(
        val arranged: Map<Int, ArrangedTile>,
        val tileSize: MahjongTileSize,
        val closeUpSeat: Int?,
        val handsLaid: Boolean,
        val tilt: Float,
        val elapsed: Duration,
        val ticks: Double,
    )

    /** 整排手牌的移動。 */
    private val motion = HandCloseUpMotion()

    /** 跟著整排手牌傾斜與移動的牌。 */
    private val pose = HandPoseMotion()

    /** 攤平的牌。 */
    private val laid = TileGroupMembership()

    /** 手牌移到鏡頭前面的那一家的初始座位，包含正在回到桌上的。沒有時為 null。 */
    private var owner: Int? = null

    /** 手牌要停在離桌上多遠的地方。留在桌上時為 null。 */
    private var target: DiceAnimationVector? = null

    /** 累計播放的 tick。 */
    private var time = 0.0

    /** 離開桌上多少，0 為在桌上，1 為完全在鏡頭前面。 */
    val progress: Double get() = motion.progress

    /** 手牌是否已經停下。 */
    val settled: Boolean
        get() {
            val goal = target ?: return motion.progress == 0.0
            val offset = motion.offset
            return motion.progress > SETTLED_PROGRESS && listOf(offset.x - goal.x, offset.y - goal.y, offset.z - goal.z).all { abs(it) < SETTLED_DISTANCE }
        }

    /** 直接換到另一步時呼叫，牌不會從原本那一步的位置移過來。 */
    fun jump() {
        pose.clear()
        laid.clear()
    }

    /** 離開某一家的視角。 */
    fun leave() {
        jump()
        motion.cut()
        owner = null
        target = null
    }

    /**
     * 前進到這一幀，決定牌要畫在哪裡。
     *
     * @param tiles 場景中的牌，位置與姿態是桌上的樣子。
     * @param frame 這一幀的條件。
     * @param offsetOf 那一家的立牌要移動多少，傳入排好後的位置，不含剛摸到的牌。
     * @return 套用後的牌。
     */
    fun apply(tiles: List<GuideSceneTile>, frame: Frame, offsetOf: (List<ArrangedTile>) -> DiceAnimationVector?): List<GuideSceneTile> {
        time += frame.ticks
        if (owner != frame.closeUpSeat && motion.progress <= 0.0) {
            owner = frame.closeUpSeat
            pose.clear()
        }
        val shown = tiles.mapNotNull { tile -> tile.key?.let { it to tile.transform() } }.toMap()
        val standing = frame.arranged.filterValues { it.pose == TilePose.UPRIGHT && (it.row.region == TileRegion.HAND || it.row.region == TileRegion.DRAWN) }
        val own = owner?.let { seat -> standing.filterValues { it.row.ownerId == HistoryReplayArrangement.playerId(seat) } }.orEmpty()
        val row = own.filterValues { it.row.region == TileRegion.HAND }
        motion.follow(slideOf(row, shown))
        target = if (own.isEmpty() || owner != frame.closeUpSeat) null else offsetOf(row.values.toList())
        motion.advance(target, frame.elapsed)
        val posed = posed(own, frame, shown)
        val flattened = flattened(standing, frame, shown)
        if (posed.isEmpty() && flattened.isEmpty()) return tiles
        return tiles.map { tile ->
            val key = tile.key ?: return@map tile
            val id = HistoryReplayArrangement.tileId(key)
            val base = posed[id] ?: shown.getValue(key)
            val weight = flattened[id]
            if (weight == null && id !in posed) tile else tile.at(if (weight == null) base else base.laidFaceUp(weight))
        }
    }

    /**
     * 跟著整排手牌傾斜與移動的牌。手牌在桌上時沒有牌。
     *
     * @param own 那一家立著的牌，包含剛摸到的牌。
     * @param frame 這一幀的條件。
     * @param shown 看得到的牌在桌上的樣子。
     * @return 移動後的樣子。
     */
    private fun posed(own: Map<Int, ArrangedTile>, frame: Frame, shown: Map<Int, TileDisplayTransform>): Map<Uuid, TileDisplayTransform> {
        if (motion.progress <= 0.0) {
            pose.clear()
            return emptyMap()
        }
        val ownerId = owner?.let(HistoryReplayArrangement::playerId)
        val shownById = shown.mapKeys { HistoryReplayArrangement.tileId(it.key) }
        val hand = HandPoseMotion.Hand(
            standingIds = own.values.mapTo(mutableSetOf()) { it.tileId },
            unseenIds = own.values.map { it.tileId }.filterTo(mutableSetOf()) { it !in shownById },
            laidIds = frame.arranged.values
                .filter { it.row.ownerId == ownerId && (it.row.region == TileRegion.MELD || it.row.region == TileRegion.SET_ASIDE) }
                .mapTo(mutableSetOf()) { it.tileId },
            restingY = own.values.minOfOrNull { it.placement.y },
        )
        return pose.pose(
            hand = hand,
            time = time,
            tilt = (frame.tilt * motion.progress).toFloat(),
            offset = motion.offset,
        ) { id -> shownById[id]?.let { HandPoseMotion.ShownTile(transform = it, size = frame.tileSize) } }
    }

    /**
     * 攤平的牌，以及攤平了多少。
     *
     * @param standing 每一家立著的牌。
     * @param frame 這一幀的條件。
     * @param shown 看得到的牌在桌上的樣子。
     * @return 依牌識別碼，0 為立著，1 為完全攤平。
     */
    private fun flattened(standing: Map<Int, ArrangedTile>, frame: Frame, shown: Map<Int, TileDisplayTransform>): Map<Uuid, Double> {
        val excluded = listOfNotNull(frame.closeUpSeat, owner.takeIf { motion.progress > 0.0 }).map(HistoryReplayArrangement::playerId)
        val inside = if (frame.handsLaid) standing.filterValues { it.row.ownerId !in excluded } else emptyMap()
        val ids = inside.values.mapTo(mutableSetOf()) { it.tileId }
        laid.update(
            inside = ids,
            time = time,
            unseen = inside.filterKeys { it !in shown }.values.mapTo(mutableSetOf()) { it.tileId },
        )
        return laid.tileIds.associateWith(laid::weightOf)
    }

    /**
     * 整排立牌在桌上還要一起滑多遠才停好，見 [remainingRowSlide]。
     *
     * @param row 排好後的立牌，不含剛摸到的牌。
     * @param shown 看得到的牌在桌上的樣子。
     * @return 離停好的位置多遠。沒有一起移動時為零。
     */
    private fun slideOf(row: Map<Int, ArrangedTile>, shown: Map<Int, TileDisplayTransform>): DiceAnimationVector {
        val yaw = (row.values.firstOrNull() ?: return DiceAnimationVector.ZERO).placement.yaw * PI / 180
        val displayed = row.keys.map { shown[it]?.position ?: return DiceAnimationVector.ZERO }
        val distance = remainingRowSlide(
            displayed = displayed.map { it.x * cos(yaw) + it.z * sin(yaw) },
            settled = row.values.map { it.placement.x * cos(yaw) + it.placement.z * sin(yaw) },
        )
        return DiceAnimationVector(x = cos(yaw) * distance, y = 0.0, z = sin(yaw) * distance)
    }

    /** 場景中的牌在桌上的位置與姿態。 */
    private fun GuideSceneTile.transform(): TileDisplayTransform = TileDisplayTransform(
        position = DiceAnimationVector(x, y, z),
        yawDegrees = yaw,
        poseDegrees = poseDegrees ?: pose.rotationDegrees,
        lean = lean,
    )

    /** 換到指定的位置與姿態。 */
    private fun GuideSceneTile.at(transform: TileDisplayTransform): GuideSceneTile = copy(
        x = transform.position.x,
        y = transform.position.y,
        z = transform.position.z,
        yaw = transform.yawDegrees,
        poseDegrees = transform.poseDegrees,
        lean = transform.lean,
    )

    private companion object {
        /** 離開桌上超過這個程度時，看不出還沒有完全移到鏡頭前面。 */
        const val SETTLED_PROGRESS: Double = 0.999

        /** 與停下的位置相差不到這個距離時看不出差別。 */
        const val SETTLED_DISTANCE: Double = 1e-3
    }
}
