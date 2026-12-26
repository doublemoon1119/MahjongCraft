package com.doublemoon1119.mahjongcraft.platform.minecraft.tile.layout

import com.doublemoon1119.mahjongcraft.flow.common.error.platform.ExtensionFailurePolicy
import com.doublemoon1119.mahjongcraft.logic.base.MeldType
import com.doublemoon1119.mahjongcraft.logic.base.RelativeDirection
import com.doublemoon1119.mahjongcraft.logic.base.Tile
import com.doublemoon1119.mahjongcraft.logic.base.Wind
import com.doublemoon1119.mahjongcraft.logic.module.MahjongRuleModule
import com.doublemoon1119.mahjongcraft.logic.table.TableState
import com.doublemoon1119.mahjongcraft.logic.table.TilePose
import com.doublemoon1119.mahjongcraft.logic.table.TilePoseState
import com.doublemoon1119.mahjongcraft.logic.table.layout.TileWallPlacement
import com.doublemoon1119.mahjongcraft.logic.table.layout.WallOpening
import com.doublemoon1119.mahjongcraft.logic.tile.component.TileRegion
import com.doublemoon1119.mahjongcraft.platform.minecraft.api.table.v0.MahjongTableFacing
import com.doublemoon1119.mahjongcraft.platform.minecraft.api.table.v0.MahjongTableSeatLayout
import com.doublemoon1119.mahjongcraft.platform.minecraft.api.table.v0.TablePropPlacement
import com.doublemoon1119.mahjongcraft.platform.minecraft.api.table.v0.TablePropTarget
import com.doublemoon1119.mahjongcraft.platform.minecraft.api.tile.v0.MahjongTileSize
import com.doublemoon1119.mahjongcraft.platform.minecraft.api.tile.v0.TableDiscardArea
import com.doublemoon1119.mahjongcraft.platform.minecraft.api.tile.v0.TableTileLayoutProfile
import com.doublemoon1119.mahjongcraft.platform.minecraft.extension.BundledMinecraftTestExtensions
import com.doublemoon1119.mahjongcraft.platform.minecraft.extension.failure.ExtensionCallFailureReporter
import com.doublemoon1119.mahjongcraft.platform.minecraft.table.prop.BuiltInTablePropDefinitions
import com.doublemoon1119.mahjongcraft.platform.minecraft.table.prop.TablePropBounds
import com.doublemoon1119.mahjongcraft.platform.minecraft.table.prop.TablePropDescriberRegistryImpl
import com.doublemoon1119.mahjongcraft.platform.minecraft.table.prop.TablePropLayoutResult
import com.doublemoon1119.mahjongcraft.platform.minecraft.table.prop.TablePropPresentation
import com.doublemoon1119.mahjongcraft.platform.minecraft.table.space.TableLocation
import com.doublemoon1119.mahjongcraft.platform.minecraft.tile.placement.ArrangedTile
import com.doublemoon1119.mahjongcraft.rules.guobiao.logic.GuobiaoRuleModule
import com.doublemoon1119.mahjongcraft.rules.guobiao.logic.config.GuobiaoRuleConfig
import com.doublemoon1119.mahjongcraft.rules.guobiao.logic.config.GuobiaoRuleModuleIds
import com.doublemoon1119.mahjongcraft.rules.hongkong.logic.HongKongRuleModule
import com.doublemoon1119.mahjongcraft.rules.hongkong.logic.config.HongKongRuleConfig
import com.doublemoon1119.mahjongcraft.rules.hongkong.logic.config.HongKongRuleModuleIds
import com.doublemoon1119.mahjongcraft.rules.riichi.logic.RiichiRuleModule
import com.doublemoon1119.mahjongcraft.rules.riichi.logic.config.RiichiRuleConfig
import com.doublemoon1119.mahjongcraft.rules.riichi.logic.config.RiichiRuleModuleIds
import com.doublemoon1119.mahjongcraft.rules.riichi.logic.threeplayer.ThreePlayerRiichiRuleConfig
import com.doublemoon1119.mahjongcraft.rules.riichi.logic.threeplayer.ThreePlayerRiichiRuleModule
import com.doublemoon1119.mahjongcraft.rules.riichi.testing.FakeRiichiTableStateFactory
import com.doublemoon1119.mahjongcraft.rules.sichuan.logic.SichuanRuleModule
import com.doublemoon1119.mahjongcraft.rules.sichuan.logic.config.SichuanRuleConfig
import com.doublemoon1119.mahjongcraft.rules.sichuan.logic.config.SichuanRuleModuleIds
import com.doublemoon1119.mahjongcraft.rules.taiwan.logic.TaiwanRuleModule
import com.doublemoon1119.mahjongcraft.rules.taiwan.logic.config.TaiwanRuleConfig
import com.doublemoon1119.mahjongcraft.rules.taiwan.logic.config.TaiwanRuleModuleIds
import com.doublemoon1119.mahjongcraft.testing.logic.base.FakeIdentifiedTileFactory
import com.doublemoon1119.mahjongcraft.testing.logic.table.FakeMahjongPlayerFactory
import com.doublemoon1119.mahjongcraft.testing.logic.table.FakeTableStateFactory
import com.doublemoon1119.mahjongcraft.testing.logic.table.TestTableStateFactory
import kotlin.math.PI
import kotlin.math.abs
import kotlin.math.cos
import kotlin.math.round
import kotlin.math.sin
import kotlin.test.fail
import kotlin.uuid.Uuid

/**
 * 檢查一組桌面牌位配置下整桌的牌放不放得下，給 [RuleTableLayoutCheckTest] 與 [TableLayoutCombinationCheckTest] 共用。
 *
 * 每位玩家同時有最多的副露（可以全是槓）與摸牌位，牌河放滿一位玩家最多可能打出的牌。莊家輪流坐每個座位，牌牆的開門位置
 * 跟著莊家，規則的桌面物件是最多的時候（例如日麻本場數最多時莊家角落的點棒）。牌先擺好，桌面物件再照一般流程擺，
 * 碰到牌的物件不擺，不擺的物件列在測試輸出中。
 * 移出的牌整桌合計不超過規則登記的上限（例如全副只有 8 張花），分給一位玩家與他的一位鄰座，見 [neighbourSplits]。
 * 規則限制整桌槓數時（例如日麻一桌最多四槓），槓也照同樣方式分給相鄰兩家，其餘副露是碰。
 * 每種情況檢查：
 * - 任兩張牌不重疊，也不碰到牌牆；擺上的規則桌面物件也不碰到任何牌；
 * - 每張牌與擺上的規則桌面物件都在桌面上；規則桌面物件的配置不失敗；
 * - 牌河放得下（散放的位置表不會用完）；
 * - 不同座位的牌之間至少隔 [MahjongTileTableLayout.handCornerGap]，隔不到的情況另外回報，由各測試的允許清單判斷。
 */
internal object TableLayoutCheck {
    /**
     * 一個要檢查的規則設定。
     *
     * @property label 失敗訊息中的規則名稱。
     * @property module 規則模組。
     * @property tableStates 建立帶有規則桌況組件的測試桌況，用來查詢規則的桌面物件。
     * @property setAsideLimit 這個設定下整桌最多移出的牌數。為 null 時用規則登記的上限。
     * @property tableKanLimit 整桌最多的槓數。為 null 時不限制，每位玩家都可以全是槓。
     */
    data class RuleUnderTest(
        val label: String,
        val module: MahjongRuleModule<*>,
        val tableStates: TestTableStateFactory = FakeTableStateFactory,
        val setAsideLimit: Int? = null,
        val tableKanLimit: Int? = null,
    )

    /**
     * 一種桌況。
     *
     * @property rule 規則標籤。
     * @property playerCount 人數。
     * @property dealerSeat 莊家的座位。
     * @property meldCount 每位玩家的副露組數。
     * @property kansBySeat 每個座位的副露中槓的組數，依座位順序。
     * @property kanType 槓的種類。
     * @property setAsideBySeat 每個座位移出的牌數，依座位順序。
     * @property handLaidDown 手牌是否推倒。
     * @property lateRound 是否為牌牆摸完、牌河放滿的局末。否則為牌牆完整、牌河空的局初。
     * @property scatterSeed 散放牌河的位置表種子。
     */
    data class Case(
        val rule: String,
        val playerCount: Int,
        val dealerSeat: Int,
        val meldCount: Int,
        val kansBySeat: List<Int>,
        val kanType: MeldType,
        val setAsideBySeat: List<Int>,
        val handLaidDown: Boolean,
        val lateRound: Boolean,
        val scatterSeed: Int,
    ) {
        /** 間距不足清單用的鍵，只含影響座位之間距離的條件。 */
        val gapKey: String get() = "$rule ${playerCount}p dealer=$dealerSeat melds=$meldCount kans=${kansBySeat.joinToString("/")} set-aside=${setAsideBySeat.joinToString("/")}"

        override fun toString(): String = "$gapKey ${kanName()} laid-down=$handLaidDown late=$lateRound seed=$scatterSeed"

        private fun kanName(): String = if (kanType == MeldType.AddedKan) "added-kan" else "open-kan"
    }

    /**
     * 一份桌況的檢查結果。
     *
     * @property hardFailures 問題種類與細節。
     * @property hasGapShortfall 是否有不同座位的牌隔不到規定的間距。
     */
    data class Inspection(val hardFailures: List<Pair<String, String>>, val hasGapShortfall: Boolean)

    /**
     * 一張牌在桌面上佔用的範圍：水平方向是轉了 [yawRadians] 的長方形，垂直方向是 [minY] 到 [maxY]。
     *
     * @param describe 產生牌的說明，只在回報問題時才呼叫。
     * @property region 所在區域。規則桌面物件沒有。
     * @property ownerId 所屬玩家。牌牆、保留區與規則桌面物件沒有。
     * @property centerX 中心的世界 X 座標。
     * @property centerZ 中心的世界 Z 座標。
     * @property halfAlong 沿排列方向的半寬。
     * @property halfAcross 垂直排列方向的半寬。
     * @property yawRadians 排列方向相對世界 X 軸的角度（弧度）。
     * @property minY 底面高度。
     * @property maxY 頂面高度。
     */
    class Box(
        describe: () -> String,
        val region: TileRegion?,
        val ownerId: Uuid?,
        val centerX: Double,
        val centerZ: Double,
        val halfAlong: Double,
        val halfAcross: Double,
        val yawRadians: Double,
        val minY: Double,
        val maxY: Double,
    ) {
        /** 牌的說明。 */
        val label: String by lazy(describe)

        /** 失敗訊息中的種類：牌的區域，規則桌面物件為 PROP。 */
        val kind: String get() = region?.name ?: "PROP"

        /** 沿排列方向的單位向量。 */
        val alongX: Double = cos(yawRadians)
        val alongZ: Double = sin(yawRadians)

        /** 四個角的水平 X 座標，順序與 [cornerZs] 相同。 */
        private val cornerXs: DoubleArray = DoubleArray(CORNER_SIGNS.size) { index ->
            centerX + CORNER_SIGNS[index].first * halfAlong * alongX - CORNER_SIGNS[index].second * halfAcross * alongZ
        }

        /** 四個角的水平 Z 座標。 */
        private val cornerZs: DoubleArray = DoubleArray(CORNER_SIGNS.size) { index ->
            centerZ + CORNER_SIGNS[index].first * halfAlong * alongZ + CORNER_SIGNS[index].second * halfAcross * alongX
        }

        /** 外接的軸對齊長方形，先用它排除離得遠的兩張牌。 */
        val minX: Double = cornerXs.min()
        val maxX: Double = cornerXs.max()
        val minZ: Double = cornerZs.min()
        val maxZ: Double = cornerZs.max()

        /** 四個角的水平座標。 */
        fun corners(): List<Pair<Double, Double>> = cornerXs.indices.map { cornerXs[it] to cornerZs[it] }

        /**
         * 兩個範圍是否相交。[margin] 為正時把兩者各往外擴 [margin]，用來找距離不到 `2 * margin` 的牌。
         */
        fun intersects(other: Box, margin: Double): Boolean {
            if (minY >= other.maxY - EPSILON || other.minY >= maxY - EPSILON) return false
            if (minX - margin >= other.maxX + margin - EPSILON || other.minX - margin >= maxX + margin - EPSILON) return false
            if (minZ - margin >= other.maxZ + margin - EPSILON || other.minZ - margin >= maxZ + margin - EPSILON) return false
            return !separatedAlong(other, alongX, alongZ, margin) &&
                !separatedAlong(other, -alongZ, alongX, margin) &&
                !separatedAlong(other, other.alongX, other.alongZ, margin) &&
                !separatedAlong(other, -other.alongZ, other.alongX, margin)
        }

        /** 兩者投影到這個軸上是否分開。 */
        private fun separatedAlong(other: Box, axisX: Double, axisZ: Double, margin: Double): Boolean {
            var minA = Double.POSITIVE_INFINITY
            var maxA = Double.NEGATIVE_INFINITY
            var minB = Double.POSITIVE_INFINITY
            var maxB = Double.NEGATIVE_INFINITY
            for (index in cornerXs.indices) {
                val a = cornerXs[index] * axisX + cornerZs[index] * axisZ
                val b = other.cornerXs[index] * axisX + other.cornerZs[index] * axisZ
                if (a < minA) minA = a
                if (a > maxA) maxA = a
                if (b < minB) minB = b
                if (b > maxB) maxB = b
            }
            return !(minA - margin < maxB + margin - EPSILON && minB - margin < maxA + margin - EPSILON)
        }
    }

    /**
     * 一種入座方式。
     *
     * @property playerCount 人數。
     * @property dealerSeat 莊家的座位。
     */
    data class Seating(val playerCount: Int, val dealerSeat: Int)

    /** 規則支援、而且有座位配置的所有入座方式。 */
    fun seatings(rule: RuleUnderTest): List<Seating> = with(rule.module.config) { minPlayers..maxPlayers }
        .filter { it in SUPPORTED_PLAYER_COUNTS }
        .flatMap { playerCount -> (0 until playerCount).map { Seating(playerCount, it) } }

    /**
     * 列出規則的所有桌況並算出整桌擺放。
     *
     * @param rule 規則。
     * @param tileLayout 桌面牌位配置。
     * @param worstOnly 只列出最擠的桌況。
     * @param seatings 要列出的入座方式。
     * @param check 對每種桌況執行的檢查。
     */
    fun forEachCase(
        rule: RuleUnderTest,
        tileLayout: TableTileLayoutProfile,
        worstOnly: Boolean,
        seatings: List<Seating> = seatings(rule),
        check: (Case, Result<ArrangedTable>) -> Unit,
    ) {
        val setAsideLimit = rule.setAsideLimit ?: PROFILES.setAsideTileLimitFor(rule.module.id)
        val maxMelds = rule.module.config.initialHandSize / MELD_HAND_TILES
        seatings.forEach { forEachDealerCase(rule, tileLayout, worstOnly, it.playerCount, it.dealerSeat, setAsideLimit, maxMelds, check) }
    }

    /**
     * 列出莊家坐在 [dealerSeat] 時的所有桌況。
     */
    @Suppress("LongParameterList")
    private fun forEachDealerCase(
        rule: RuleUnderTest,
        tileLayout: TableTileLayoutProfile,
        worstOnly: Boolean,
        playerCount: Int,
        dealerSeat: Int,
        setAsideLimit: Int,
        maxMelds: Int,
        check: (Case, Result<ArrangedTable>) -> Unit,
    ) {
        val config = rule.module.config
        val wall = WallTiles.of(rule.module, playerCount)
        val props = dealerProps(rule, playerCount, dealerSeat)
        val seeds = if (tileLayout.discardArea == TableDiscardArea.SCATTERED) SCATTER_SEEDS else listOf(0)
        (if (worstOnly) maxMelds..maxMelds else 0..maxMelds).forEach { meldCount ->
            kanSplits(rule, playerCount, meldCount).mostIf(worstOnly).forEach { kansBySeat ->
                val kanTypes = if (kansBySeat.all { it == 0 }) listOf(MeldType.OpenKan) else listOf(MeldType.OpenKan, MeldType.AddedKan)
                kanTypes.forEach { kanType ->
                    neighbourSplits(setAsideLimit, playerCount, perSeatLimit = setAsideLimit).mostIf(worstOnly).forEach { setAsideBySeat ->
                        (if (worstOnly) listOf(true) else listOf(false, true)).forEach { handLaidDown ->
                            listOf(false, true).forEach { lateRound ->
                                (if (lateRound) seeds else listOf(0)).forEach { seed ->
                                    val case = Case(rule.label, playerCount, dealerSeat, meldCount, kansBySeat, kanType, setAsideBySeat, handLaidDown, lateRound, seed)
                                    check(case, runCatching { arrange(case, rule, tileLayout, wall, props, config.initialHandSize) })
                                }
                            }
                        }
                    }
                }
            }
        }
    }

    /**
     * 每個座位有 [meldCount] 組副露時，槓在座位之間的分法。
     *
     * - 規則不限制整桌槓數時：每位玩家都沒有槓、一半是槓或全是槓。
     * - 規則限制整桌槓數時：見 [neighbourSplits]，每位玩家最多 [meldCount] 組。
     */
    private fun kanSplits(rule: RuleUnderTest, playerCount: Int, meldCount: Int): List<List<Int>> {
        val limit = rule.tableKanLimit ?: return listOf(0, meldCount / 2, meldCount).distinct().map { kans -> List(playerCount) { kans } }
        return neighbourSplits(limit, playerCount, perSeatLimit = meldCount)
    }

    /**
     * 整桌合計 [total] 個東西在座位之間的分法：一位玩家拿 0 到 [perSeatLimit] 個，剩下的盡量給他的下家或上家（同樣最多
     * [perSeatLimit] 個），其餘座位沒有。相鄰兩家合計放到上限時，兩家各自的東西都在彼此附近，是最擠的分法。
     *
     * @param total 整桌最多的數量。
     * @param playerCount 人數。
     * @param perSeatLimit 一位玩家最多的數量。
     * @return 每種分法的各座位數量，不重複。
     */
    private fun neighbourSplits(total: Int, playerCount: Int, perSeatLimit: Int): List<List<Int>> = buildSet {
        (0 until playerCount).forEach { seat ->
            (0..minOf(total, perSeatLimit)).forEach { count ->
                listOf(1, playerCount - 1).forEach { step ->
                    val split = MutableList(playerCount) { 0 }
                    split[seat] = count
                    split[(seat + step) % playerCount] = minOf(total - count, perSeatLimit)
                    add(split.toList())
                }
            }
        }
    }.toList()

    /**
     * [worstOnly] 時只留合計最多、而且全給一位玩家或兩家平分的分法：一家放最多與相鄰兩家都放了一半，是最擠的兩種極端。
     */
    private fun List<List<Int>>.mostIf(worstOnly: Boolean): List<List<Int>> {
        if (!worstOnly) return this
        val most = maxOf { it.sum() }
        return filter { split ->
            val held = split.filter { it > 0 }
            split.sum() == most && (held.isEmpty() || held.max() - held.min() <= 1)
        }
    }

    /**
     * 算出一種桌況的整桌擺放。
     */
    private fun arrange(
        case: Case,
        rule: RuleUnderTest,
        tileLayout: TableTileLayoutProfile,
        wall: WallTiles?,
        props: List<TablePropPlacement>,
        handSize: Int,
    ): ArrangedTable {
        val seatLayout = MahjongTableSeatLayout.forPlayerCount(case.playerCount)
        val discardsPerSeat = if (case.lateRound) wall?.maxDiscardsPerSeat(case.playerCount, handSize) ?: 0 else 0
        val ids = IdSequence()
        val players = (0 until case.playerCount).map { seat -> player(case, seat, handSize, discardsPerSeat, ids) }
        val turnOrder = (0 until case.playerCount).map { offset -> players[(case.dealerSeat + offset) % case.playerCount] }
        val discardOrder = (0 until discardsPerSeat).flatMap { index -> turnOrder.map { it.discards[index].tileId } }
        val projection = wall?.physical?.let { physical ->
            MahjongTileWallProjectionContext(
                controllerX = 0,
                controllerY = 0,
                controllerZ = 0,
                tableFacing = MahjongTableFacing.NORTH,
                sideLayout = checkNotNull(MahjongTileWallSideLayout.forRule(rule.module, case.playerCount, case.dealerSeat)),
                tileLayout = tileLayout,
                sideStacks = physical.sideStacks,
            )
        }
        // 局末牌牆只剩保留區。
        val remainingPlacements = wall?.physical?.placements?.let { placements ->
            if (case.lateRound) placements.filterKeys { it in wall.reservedTileIds } else placements
        }
        val handPoses = if (case.handLaidDown) {
            players.flatMap { it.standingTileIds + listOfNotNull(it.drawnTileId) }.map { TilePoseState(it, TilePose.FACE_UP) }
        } else {
            emptyList()
        }
        val tiles = TableTileArrangement.arrange(
            input = TableTileArrangementInput(
                controllerX = 0,
                controllerY = 0,
                controllerZ = 0,
                tableFacing = MahjongTableFacing.NORTH,
                seatLayout = seatLayout,
                table = TableArrangementState(
                    players = players,
                    wallTileIds = if (case.lateRound) emptyList() else wall?.drawTileIds.orEmpty(),
                    reservedTileIds = wall?.reservedTileIds.orEmpty(),
                    wallPlacements = remainingPlacements,
                    dealerIndex = case.dealerSeat,
                    discardOrder = discardOrder,
                    scatterPatternSeed = case.scatterSeed,
                ),
                tileLayout = tileLayout,
                handPoseStates = handPoses,
                wallProjection = projection,
                wallClearance = projection?.clearance(remainingPlacements.orEmpty().values),
                // 翻開規則宣告的最多張數：沒有實體牌牆時排在桌子中央，有牌牆時留在牌牆裡。
                faceUpWallTileIds = wall?.reservedTileIds.orEmpty().take(rule.module.maxFaceUpWallTileCount()).toSet(),
                faceUpWallTileLimit = rule.module.maxFaceUpWallTileCount(),
            ),
        )
        val propLayout = TablePropPresentation(
            tableId = Uuid.NIL,
            matchId = Uuid.NIL,
            ruleModuleId = rule.module.id,
            tableLocation = TableLocation(dimensionId = "minecraft:overworld", x = 0, y = 0, z = 0),
            tableFacing = MahjongTableFacing.NORTH,
            seatLayout = seatLayout,
            tileLayout = tileLayout,
            placements = props,
            tilePlacements = tiles.values.map { it.placement },
        ).targets(PROP_KINDS)
        val placed = when (propLayout) {
            is TablePropLayoutResult.Success -> propLayout
            is TablePropLayoutResult.Invalid -> fail("Table props failed for $case: ${propLayout.reason} ${propLayout.diagnostic}")
        }
        return ArrangedTable(
            tiles = tiles,
            seatByOwner = players.withIndex().associate { (seat, player) -> player.id to seat },
            props = placed.targets.map { propBox(it, tileLayout.tileScale) },
            tileSize = tileLayout.tileSize,
            droppedProps = placed.dropped,
        )
    }

    /** 依桌況建立坐在 [seat] 的玩家的牌區。 */
    private fun player(case: Case, seat: Int, handSize: Int, discardCount: Int, ids: IdSequence): TableArrangementState.Player {
        val melds = (0 until case.meldCount).map { index ->
            val type = if (index < case.kansBySeat[seat]) case.kanType else MeldType.Pon
            val tiles = List(if (type == MeldType.Pon) MELD_HAND_TILES else KAN_TILES) { ids.next() }
            MahjongMeldTileGroup(
                type = type,
                tileIds = tiles,
                calledTileId = tiles[1],
                sourceDirection = RelativeDirection.Left,
                allTilesFaceDown = false,
                faceDownTileIds = emptySet(),
            )
        }
        val discards = List(discardCount) { TableArrangementState.Discard(ids.next(), isTaken = false) }
        return TableArrangementState.Player(
            id = ids.next(),
            standingTileIds = List(handSize - case.meldCount * MELD_HAND_TILES) { ids.next() },
            drawnTileId = ids.next(),
            melds = melds,
            setAsideTiles = List(case.setAsideBySeat[seat]) { TableArrangementState.SetAsideTile(ids.next(), SET_ASIDE_AREA) },
            discards = discards,
            // 一排的最後一張橫放，讓那一排最寬。
            sidewaysMarkedTileId = discards.getOrNull(SIDEWAYS_DISCARD_INDEX)?.tileId,
        )
    }

    /** 依序產生一張桌子內不重複的 ID。桌況數量很多，每個 ID 都取隨機值會占去大部分時間。 */
    private class IdSequence {
        private var last = 0L

        fun next(): Uuid = Uuid.fromLongs(0L, ++last)
    }

    /**
     * 規則牌牆的牌與位置。
     *
     * @property drawTileIds 摸牌順序中的牌。
     * @property reservedTileIds 保留區的牌。
     * @property physical 實體牌牆。規則沒有實體牌牆時為 null。
     */
    private class WallTiles(val drawTileIds: List<Uuid>, val reservedTileIds: List<Uuid>, val physical: PhysicalWall?) {
        /** 扣掉配牌後，一位玩家最多打出的牌數。 */
        fun maxDiscardsPerSeat(playerCount: Int, handSize: Int): Int = (drawTileIds.size - playerCount * handSize + playerCount - 1) / playerCount

        companion object {
            /** 依規則排出一副牌牆。規則沒有牌牆布局時為 null。 */
            fun of(module: MahjongRuleModule<*>, playerCount: Int): WallTiles? {
                val layout = module.createWallLayout(playerCount) ?: return null
                val stacks = layout.sideStackCounts()
                val tiles = List(stacks.sum() * WALL_LAYERS) { FakeIdentifiedTileFactory.create(Tile.Honor.East) }
                val result = layout.resolve(tiles, WallOpening(wallSideOffsetFromDealer = 0, stacksFromRight = 1))
                val physical = if (module.createPhysicalWallLayoutPolicy() == null) {
                    null
                } else {
                    PhysicalWall(sideStacks = TileWallSideStacks(stacks), placements = result.structure.mapValues { (_, position) -> TileWallPlacement(position) })
                }
                return WallTiles(result.drawOrder.map { it.id }, result.reservedWallTiles.map { it.id }, physical)
            }
        }
    }

    /**
     * 實體牌牆。
     *
     * @property sideStacks 每面墩數。
     * @property placements 每張牌的格位。
     */
    private class PhysicalWall(val sideStacks: TileWallSideStacks, val placements: Map<Uuid, TileWallPlacement>)

    /**
     * 一種桌況的整桌擺放。
     *
     * @property tiles 每張牌的擺放。
     * @property seatByOwner 每位玩家的座位。
     * @property props 擺上的規則桌面物件佔用的範圍。
     * @property droppedProps 碰到牌或超出桌面而不擺的規則桌面物件。
     * @property tileSize 桌上牌的尺寸。
     */
    class ArrangedTable(
        val tiles: Map<Uuid, ArrangedTile>,
        val seatByOwner: Map<Uuid, Int>,
        val props: List<Box>,
        val droppedProps: List<String>,
        val tileSize: MahjongTileSize,
    )

    /**
     * 莊家坐在 [dealerSeat]、本場數最多時，規則在桌上擺的物件，例如日麻莊家角落的點棒。
     */
    private fun dealerProps(rule: RuleUnderTest, playerCount: Int, dealerSeat: Int): List<TablePropPlacement> {
        val module = rule.module
        val describer = DESCRIBERS.find(module.id) ?: return emptyList()
        val players = Wind.entries.take(playerCount).map { FakeMahjongPlayerFactory.create(it) }
        val state = rule.tableStates.create(
            players = players,
            dealerPlayerId = players[dealerSeat].id,
            config = module.config,
            comboCount = TableState.MAX_COMBO_COUNT,
        )
        return describer.describe(state) { null }
    }

    /** 依登記的尺寸與牌的縮放算出一個擺上的規則桌面物件佔用的範圍。 */
    private fun propBox(target: TablePropTarget, tileScale: Double): Box {
        val bounds = TablePropBounds.of(target, PROP_KINDS.getValue(target.kind).dimensionsAt(tileScale))
        return Box(
            describe = { "${target.id} at (${target.x.format()}, ${target.z.format()})" },
            region = null,
            ownerId = null,
            centerX = (bounds.minX + bounds.maxX) / 2.0,
            centerZ = (bounds.minZ + bounds.maxZ) / 2.0,
            halfAlong = (bounds.maxX - bounds.minX) / 2.0,
            halfAcross = (bounds.maxZ - bounds.minZ) / 2.0,
            yawRadians = 0.0,
            minY = bounds.minY,
            maxY = bounds.maxY,
        )
    }

    /**
     * 檢查一份整桌擺放。
     */
    fun inspect(table: ArrangedTable): Inspection {
        val boxes = table.tiles.values.map { box(it, table.seatByOwner, table.tileSize) }
        val failures = mutableListOf<Pair<String, String>>()
        var gapShortfall = false
        (boxes + table.props).forEach { box ->
            if (box.corners().any { (x, z) -> abs(x - TABLE_CENTER) > TABLE_HALF_WIDTH + EPSILON || abs(z - TABLE_CENTER) > TABLE_HALF_WIDTH + EPSILON }) {
                failures += "${box.kind} leaves the tabletop" to box.label
            }
        }
        table.props.forEach { prop ->
            boxes.filter { prop.intersects(it, margin = 0.0) }.forEach { tile -> failures += "${prop.kind} overlaps ${tile.kind}" to "${prop.label} overlaps ${tile.label}" }
        }
        // 依左緣排序後，每張牌只需要和左緣還在它右緣（加上間距）之內的牌比較。
        val sorted = boxes.sortedBy { it.minX }
        val gapMargin = MahjongTileTableLayout.handCornerGap(table.tileSize) / 2.0
        sorted.forEachIndexed { index, first ->
            for (secondIndex in index + 1 until sorted.size) {
                val second = sorted[secondIndex]
                if (second.minX >= first.maxX + 2.0 * gapMargin) break
                val bothWall = first.ownerId == null && second.ownerId == null
                if (bothWall) continue
                if (first.intersects(second, margin = 0.0)) {
                    failures += "${first.kind} overlaps ${second.kind}" to "${first.label} overlaps ${second.label}"
                } else if (first.ownerId != null &&
                    second.ownerId != null &&
                    first.ownerId != second.ownerId &&
                    first.region != TileRegion.DISCARD &&
                    second.region != TileRegion.DISCARD &&
                    first.intersects(second, margin = gapMargin)
                ) {
                    gapShortfall = true
                }
            }
        }
        return Inspection(failures, gapShortfall)
    }

    /** 依擺放算出一張牌的佔用範圍。 */
    private fun box(tile: ArrangedTile, seatByOwner: Map<Uuid, Int>, size: MahjongTileSize): Box {
        val upright = tile.pose == TilePose.UPRIGHT
        val placement = tile.placement
        return Box(
            describe = {
                "seat ${tile.row.ownerId?.let(seatByOwner::get) ?: "-"} ${tile.row.region} ${tile.row.group ?: ""}#${tile.orderInRow} at " +
                    "(${placement.x.format()}, ${placement.z.format()})"
            },
            region = tile.row.region,
            ownerId = tile.row.ownerId,
            centerX = placement.x,
            centerZ = placement.z,
            halfAlong = size.width / 2.0,
            halfAcross = (if (upright) size.depth else size.height) / 2.0,
            yawRadians = placement.yaw * PI / HALF_TURN_DEGREES,
            minY = placement.y,
            maxY = placement.y + if (upright) size.height else size.depth,
        )
    }

    /** 座標取到小數點後三位。 */
    private fun Double.format(): String = (round(this * 1000.0) / 1000.0).toString()

    /** 浮點誤差容許值。 */
    private const val EPSILON = 1.0e-6

    /** 長方形四個角沿排列方向與垂直方向的正負號。 */
    private val CORNER_SIGNS: List<Pair<Double, Double>> = listOf(1.0 to 1.0, 1.0 to -1.0, -1.0 to -1.0, -1.0 to 1.0)

    /** 面子與碰的張數。 */
    private const val MELD_HAND_TILES = 3

    /** 槓的張數。 */
    private const val KAN_TILES = 4

    /** 牌牆每墩的層數。 */
    private const val WALL_LAYERS = 2

    /** 橫放的那張捨牌，在第一排的最後一張。 */
    private const val SIDEWAYS_DISCARD_INDEX = 5

    /** 日麻整桌最多的槓數：第五次槓不成立。 */
    private const val RIICHI_TABLE_KAN_LIMIT = 4

    /** 移出牌所屬區域。 */
    private const val SET_ASIDE_AREA = "test:set_aside"

    /** 桌心座標，控制方塊在原點。 */
    private const val TABLE_CENTER = 0.5

    /** 桌面半寬。 */
    private const val TABLE_HALF_WIDTH = 46.0 / 16.0 / 2.0

    /** 半圈的角度。 */
    private const val HALF_TURN_DEGREES = 180.0

    /** 有座位配置的人數。 */
    private val SUPPORTED_PLAYER_COUNTS = 2..4

    /** 散放牌河檢查的位置表種子。 */
    private val SCATTER_SEEDS = listOf(0, 1, 2)

    /** 內建規則登記的桌面牌位配置。 */
    val PROFILES = TableTileLayoutProfileRegistryImpl().apply { BundledMinecraftTestExtensions.all.forEach { it.registerTableTileLayoutProfiles(this) } }

    /** 內建的桌面物件種類。 */
    private val PROP_KINDS = listOf(BuiltInTablePropDefinitions.SCORING_STICK, BuiltInTablePropDefinitions.FACE_UP_TILE).associateBy { it.id }

    /** 內建規則登記的桌面物件描述。 */
    private val DESCRIBERS = TablePropDescriberRegistryImpl(ExtensionFailurePolicy.Default, ExtensionCallFailureReporter.NONE).apply { BundledMinecraftTestExtensions.all.forEach { it.registerTablePropDescribers(this) } }

    /** 要檢查的內建規則設定，涵蓋會改變牌牆的選項。 */
    val RULES = listOf(
        RuleUnderTest(
            label = "riichi",
            module = RiichiRuleModule(RiichiRuleModuleIds.RIICHI, RiichiRuleConfig()),
            tableStates = FakeRiichiTableStateFactory,
            tableKanLimit = RIICHI_TABLE_KAN_LIMIT,
        ),
        RuleUnderTest(
            label = "riichi-wallless",
            module = RiichiRuleModule(RiichiRuleModuleIds.RIICHI, RiichiRuleConfig(buildsWall = false)),
            tableStates = FakeRiichiTableStateFactory,
            tableKanLimit = RIICHI_TABLE_KAN_LIMIT,
        ),
        RuleUnderTest(
            label = "three-player",
            module = ThreePlayerRiichiRuleModule(RiichiRuleModuleIds.THREE_PLAYER, ThreePlayerRiichiRuleConfig()),
            tableStates = FakeRiichiTableStateFactory,
            tableKanLimit = RIICHI_TABLE_KAN_LIMIT,
        ),
        RuleUnderTest(
            label = "three-player-wallless",
            module = ThreePlayerRiichiRuleModule(RiichiRuleModuleIds.THREE_PLAYER, ThreePlayerRiichiRuleConfig(buildsWall = false)),
            tableStates = FakeRiichiTableStateFactory,
            tableKanLimit = RIICHI_TABLE_KAN_LIMIT,
        ),
        RuleUnderTest("taiwan", TaiwanRuleModule(TaiwanRuleModuleIds.TAIWAN, TaiwanRuleConfig())),
        RuleUnderTest(
            label = "taiwan-no-flowers",
            module = TaiwanRuleModule(TaiwanRuleModuleIds.TAIWAN, TaiwanRuleConfig(useFlowerTiles = false)),
            setAsideLimit = 0,
        ),
        RuleUnderTest("sichuan", SichuanRuleModule(SichuanRuleModuleIds.SICHUAN, SichuanRuleConfig())),
        RuleUnderTest("guobiao", GuobiaoRuleModule(GuobiaoRuleModuleIds.GUOBIAO, GuobiaoRuleConfig())),
        RuleUnderTest(
            label = "guobiao-no-flowers",
            module = GuobiaoRuleModule(GuobiaoRuleModuleIds.GUOBIAO, GuobiaoRuleConfig(useFlowerTiles = false)),
            setAsideLimit = 0,
        ),
        RuleUnderTest("hongkong", HongKongRuleModule(HongKongRuleModuleIds.HONG_KONG, HongKongRuleConfig())),
        RuleUnderTest(
            label = "hongkong-no-flowers",
            module = HongKongRuleModule(HongKongRuleModuleIds.HONG_KONG, HongKongRuleConfig(useFlowerTiles = false)),
            setAsideLimit = 0,
        ),
    )
}
