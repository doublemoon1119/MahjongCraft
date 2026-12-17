package com.doublemoon1119.mahjongcraft.platform.minecraft.tile.layout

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
import com.doublemoon1119.mahjongcraft.platform.minecraft.table.prop.BuiltInTablePropDefinitions
import com.doublemoon1119.mahjongcraft.platform.minecraft.table.prop.TablePropBounds
import com.doublemoon1119.mahjongcraft.platform.minecraft.table.prop.TablePropDescriberRegistryImpl
import com.doublemoon1119.mahjongcraft.platform.minecraft.table.prop.TablePropLayoutResult
import com.doublemoon1119.mahjongcraft.platform.minecraft.table.prop.TablePropPresentation
import com.doublemoon1119.mahjongcraft.platform.minecraft.table.space.TableLocation
import com.doublemoon1119.mahjongcraft.platform.minecraft.tile.placement.ArrangedTile
import com.doublemoon1119.mahjongcraft.rules.riichi.logic.RiichiRuleModule
import com.doublemoon1119.mahjongcraft.rules.riichi.logic.config.RiichiRuleConfig
import com.doublemoon1119.mahjongcraft.rules.riichi.logic.config.RiichiRuleModuleIds
import com.doublemoon1119.mahjongcraft.rules.riichi.logic.threeplayer.ThreePlayerRiichiRuleConfig
import com.doublemoon1119.mahjongcraft.rules.riichi.logic.threeplayer.ThreePlayerRiichiRuleModule
import com.doublemoon1119.mahjongcraft.rules.riichi.testing.FakeRiichiTableStateFactory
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
import kotlin.test.Test
import kotlin.test.fail
import kotlin.uuid.Uuid

/**
 * 每個內建規則在最擠的桌況下，整桌的牌都放得下。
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
 * - 不同座位的牌之間至少隔 [MahjongTileTableLayout.handCornerGap]。隔不到的情況必須列在 [ACCEPTED_GAP_SHORTFALLS]。
 */
class RuleTableLayoutCheckTest {
    /** 內建規則最擠的桌況沒有重疊、出界或牌河放不下，間距不足的情況與允許清單一致。 */
    @Test
    fun `every bundled rule fits its most crowded table`() {
        // 依規則與問題種類分組，每組列出數量、條件最少的桌況與一個例子。
        val hardFailures = linkedMapOf<String, MutableList<Pair<Case, String>>>()
        val gapShortfalls = sortedSetOf<String>()
        val droppedProps = linkedMapOf<String, MutableList<Pair<Case, List<String>>>>()
        RULES.forEach { rule ->
            forEachCase(rule) { case, table ->
                val result = inspect(table)
                result.hardFailures.forEach { (kind, detail) -> hardFailures.getOrPut("${case.rule} ${case.playerCount}p: $kind") { mutableListOf() } += case to detail }
                if (result.hasGapShortfall) gapShortfalls += case.gapKey
                if (table.droppedProps.isNotEmpty()) droppedProps.getOrPut("${case.rule} ${case.playerCount}p") { mutableListOf() } += case to table.droppedProps
            }
        }
        droppedProps.forEach { (group, cases) ->
            val keys = cases.map { it.first.gapKey }.distinct()
            println("Dropped table props: $group x${cases.size} in ${keys.size} hands, at most ${cases.maxOf { it.second.size }}, e.g. ${cases.first().first}: ${cases.first().second}")
        }
        val report = buildList {
            hardFailures.forEach { (group, cases) ->
                val keys = cases.map { it.first.gapKey }.distinct()
                add("$group x${cases.size} in ${keys.size} hands, e.g. ${cases.first().first}: ${cases.first().second}\n    hands: ${keys.joinToString()}")
            }
            (gapShortfalls - ACCEPTED_GAP_SHORTFALLS).forEach { add("New seat gap shortfall: $it") }
            (ACCEPTED_GAP_SHORTFALLS - gapShortfalls).forEach { add("Accepted seat gap shortfall no longer happens: $it") }
        }
        if (report.isNotEmpty()) fail(report.joinToString(separator = "\n", prefix = "Layout check failed:\n"))
    }

    /**
     * 一個要檢查的規則設定。
     *
     * @property label 失敗訊息中的規則名稱。
     * @property module 規則模組。
     * @property tableStates 建立帶有規則桌況組件的測試桌況，用來查詢規則的桌面物件。
     * @property setAsideLimit 這個設定下整桌最多移出的牌數。為 null 時用規則登記的上限。
     * @property tableKanLimit 整桌最多的槓數。為 null 時不限制，每位玩家都可以全是槓。
     */
    private data class RuleUnderTest(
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
    private data class Case(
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
    private data class Inspection(val hardFailures: List<Pair<String, String>>, val hasGapShortfall: Boolean)

    /**
     * 一張牌在桌面上佔用的範圍：水平方向是轉了 [yawRadians] 的長方形，垂直方向是 [minY] 到 [maxY]。
     *
     * @property label 牌的說明。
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
    private class Box(
        val label: String,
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
        /** 失敗訊息中的種類：牌的區域，規則桌面物件為 PROP。 */
        val kind: String get() = region?.name ?: "PROP"

        /** 沿排列方向的單位向量。 */
        val alongX: Double = cos(yawRadians)
        val alongZ: Double = sin(yawRadians)

        /** 四個角的水平座標。 */
        fun corners(): List<Pair<Double, Double>> = listOf(1.0 to 1.0, 1.0 to -1.0, -1.0 to -1.0, -1.0 to 1.0).map { (a, c) ->
            (centerX + a * halfAlong * alongX - c * halfAcross * alongZ) to (centerZ + a * halfAlong * alongZ + c * halfAcross * alongX)
        }

        /**
         * 兩個範圍是否相交。[margin] 為正時把兩者各往外擴 [margin]，用來找距離不到 `2 * margin` 的牌。
         */
        fun intersects(other: Box, margin: Double): Boolean {
            if (minY >= other.maxY - EPSILON || other.minY >= maxY - EPSILON) return false
            val axes = listOf(alongX to alongZ, -alongZ to alongX, other.alongX to other.alongZ, -other.alongZ to other.alongX)
            return axes.all { (axisX, axisZ) ->
                val (minA, maxA) = project(axisX, axisZ)
                val (minB, maxB) = other.project(axisX, axisZ)
                minA - margin < maxB + margin - EPSILON && minB - margin < maxA + margin - EPSILON
            }
        }

        private fun project(axisX: Double, axisZ: Double): Pair<Double, Double> {
            val values = corners().map { (x, z) -> x * axisX + z * axisZ }
            return values.min() to values.max()
        }
    }

    /**
     * 列出規則的所有桌況並算出整桌擺放。
     *
     * @param rule 規則。
     * @param check 對每種桌況執行的檢查。
     */
    private fun forEachCase(rule: RuleUnderTest, check: (Case, ArrangedTable) -> Unit) {
        val config = rule.module.config
        val setAsideLimit = rule.setAsideLimit ?: PROFILES.setAsideTileLimitFor(rule.module.id)
        val maxMelds = config.initialHandSize / MELD_HAND_TILES
        (config.minPlayers..config.maxPlayers).filter { it in SUPPORTED_PLAYER_COUNTS }.forEach { playerCount ->
            (0 until playerCount).forEach { dealerSeat -> forEachDealerCase(rule, playerCount, dealerSeat, setAsideLimit, maxMelds, check) }
        }
    }

    /**
     * 列出莊家坐在 [dealerSeat] 時的所有桌況。
     */
    private fun forEachDealerCase(
        rule: RuleUnderTest,
        playerCount: Int,
        dealerSeat: Int,
        setAsideLimit: Int,
        maxMelds: Int,
        check: (Case, ArrangedTable) -> Unit,
    ) {
        val config = rule.module.config
        val tileLayout = PROFILES.profileFor(rule.module.id)
        val wall = WallTiles.of(rule.module, playerCount)
        val props = dealerProps(rule, playerCount, dealerSeat)
        val seeds = if (tileLayout.discardArea == TableDiscardArea.SCATTERED) SCATTER_SEEDS else listOf(0)
        (0..maxMelds).forEach { meldCount ->
            kanSplits(rule, playerCount, meldCount).forEach { kansBySeat ->
                val kanTypes = if (kansBySeat.all { it == 0 }) listOf(MeldType.OpenKan) else listOf(MeldType.OpenKan, MeldType.AddedKan)
                kanTypes.forEach { kanType ->
                    neighbourSplits(setAsideLimit, playerCount, perSeatLimit = setAsideLimit).forEach { setAsideBySeat ->
                        listOf(false, true).forEach { handLaidDown ->
                            listOf(false, true).forEach { lateRound ->
                                (if (lateRound) seeds else listOf(0)).forEach { seed ->
                                    val case = Case(rule.label, playerCount, dealerSeat, meldCount, kansBySeat, kanType, setAsideBySeat, handLaidDown, lateRound, seed)
                                    check(case, arrange(case, rule, wall, props, config.initialHandSize))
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
     * 算出一種桌況的整桌擺放。
     */
    private fun arrange(
        case: Case,
        rule: RuleUnderTest,
        wall: WallTiles?,
        props: List<TablePropPlacement>,
        handSize: Int,
    ): ArrangedTable {
        val tileLayout = PROFILES.profileFor(rule.module.id)
        val seatLayout = MahjongTableSeatLayout.forPlayerCount(case.playerCount)
        val discardsPerSeat = if (case.lateRound) wall?.maxDiscardsPerSeat(case.playerCount, handSize) ?: 0 else 0
        val players = (0 until case.playerCount).map { seat -> player(case, seat, handSize, discardsPerSeat) }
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
                stacksPerSide = physical.stacksPerSide,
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
                faceUpWallTileIds = wall?.reservedTileIds.orEmpty().take(MAX_FACE_UP_WALL_TILES).toSet(),
            ),
        )
        val propLayout = TablePropPresentation(
            tableId = Uuid.NIL,
            matchId = Uuid.NIL,
            ruleModuleId = rule.module.id,
            tableLocation = TableLocation(dimensionId = "minecraft:overworld", x = 0, y = 0, z = 0),
            tableFacing = MahjongTableFacing.NORTH,
            seatLayout = seatLayout,
            tileLayout = TableTileLayoutProfile.STANDARD,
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
            props = placed.targets.map(::propBox),
            droppedProps = placed.dropped,
        )
    }

    /** 依桌況建立坐在 [seat] 的玩家的牌區。 */
    private fun player(case: Case, seat: Int, handSize: Int, discardCount: Int): TableArrangementState.Player {
        val melds = (0 until case.meldCount).map { index ->
            val type = if (index < case.kansBySeat[seat]) case.kanType else MeldType.Pon
            val tiles = List(if (type == MeldType.Pon) MELD_HAND_TILES else KAN_TILES) { Uuid.random() }
            MahjongMeldTileGroup(
                type = type,
                tileIds = tiles,
                calledTileId = tiles[1],
                sourceDirection = RelativeDirection.Left,
                allTilesFaceDown = false,
                faceDownTileIds = emptySet(),
            )
        }
        val discards = List(discardCount) { TableArrangementState.Discard(Uuid.random(), isTaken = false) }
        return TableArrangementState.Player(
            id = Uuid.random(),
            standingTileIds = List(handSize - case.meldCount * MELD_HAND_TILES) { Uuid.random() },
            drawnTileId = Uuid.random(),
            melds = melds,
            setAsideTiles = List(case.setAsideBySeat[seat]) { TableArrangementState.SetAsideTile(Uuid.random(), SET_ASIDE_AREA) },
            discards = discards,
            // 一排的最後一張橫放，讓那一排最寬。
            sidewaysMarkedTileId = discards.getOrNull(SIDEWAYS_DISCARD_INDEX)?.tileId,
        )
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
                    PhysicalWall(stacksPerSide = stacks.first(), placements = result.structure.mapValues { (_, position) -> TileWallPlacement(position) })
                }
                return WallTiles(result.drawOrder.map { it.id }, result.reservedWallTiles.map { it.id }, physical)
            }
        }
    }

    /**
     * 實體牌牆。
     *
     * @property stacksPerSide 每面墩數。
     * @property placements 每張牌的格位。
     */
    private class PhysicalWall(val stacksPerSide: Int, val placements: Map<Uuid, TileWallPlacement>)

    /**
     * 一種桌況的整桌擺放。
     *
     * @property tiles 每張牌的擺放。
     * @property seatByOwner 每位玩家的座位。
     * @property props 擺上的規則桌面物件佔用的範圍。
     * @property droppedProps 碰到牌或超出桌面而不擺的規則桌面物件。
     */
    private class ArrangedTable(val tiles: Map<Uuid, ArrangedTile>, val seatByOwner: Map<Uuid, Int>, val props: List<Box>, val droppedProps: List<String>)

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

    /** 依登記的尺寸算出一個擺上的規則桌面物件佔用的範圍。 */
    private fun propBox(target: TablePropTarget): Box {
        val bounds = TablePropBounds.of(target, PROP_KINDS.getValue(target.kind).dimensions)
        return Box(
            label = "${target.id} at (${target.x.format()}, ${target.z.format()})",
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
    private fun inspect(table: ArrangedTable): Inspection {
        val boxes = table.tiles.values.map { box(it, table.seatByOwner) }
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
        boxes.forEachIndexed { index, first ->
            for (second in boxes.subList(index + 1, boxes.size)) {
                val bothWall = first.ownerId == null && second.ownerId == null
                if (bothWall) continue
                if (first.intersects(second, margin = 0.0)) {
                    failures += "${first.kind} overlaps ${second.kind}" to "${first.label} overlaps ${second.label}"
                } else if (first.ownerId != null &&
                    second.ownerId != null &&
                    first.ownerId != second.ownerId &&
                    first.region != TileRegion.DISCARD &&
                    second.region != TileRegion.DISCARD &&
                    first.intersects(second, margin = MahjongTileTableLayout.handCornerGap(MahjongTileSize.BASE) / 2.0)
                ) {
                    gapShortfall = true
                }
            }
        }
        return Inspection(failures, gapShortfall)
    }

    /** 依擺放算出一張牌的佔用範圍。 */
    private fun box(tile: ArrangedTile, seatByOwner: Map<Uuid, Int>): Box {
        val upright = tile.pose == TilePose.UPRIGHT
        val placement = tile.placement
        return Box(
            label = "seat ${tile.row.ownerId?.let(seatByOwner::get) ?: "-"} ${tile.row.region} ${tile.row.group ?: ""}#${tile.orderInRow} at " +
                "(${placement.x.format()}, ${placement.z.format()})",
            region = tile.row.region,
            ownerId = tile.row.ownerId,
            centerX = placement.x,
            centerZ = placement.z,
            halfAlong = MahjongTileSize.BASE.width / 2.0,
            halfAcross = (if (upright) MahjongTileSize.BASE.depth else MahjongTileSize.BASE.height) / 2.0,
            yawRadians = placement.yaw * PI / HALF_TURN_DEGREES,
            minY = placement.y,
            maxY = placement.y + if (upright) MahjongTileSize.BASE.height else MahjongTileSize.BASE.depth,
        )
    }

    /** 座標取到小數點後三位。 */
    private fun Double.format(): String = (round(this * 1000.0) / 1000.0).toString()

    private companion object {
        /** 浮點誤差容許值。 */
        const val EPSILON = 1.0e-6

        /** 面子與碰的張數。 */
        const val MELD_HAND_TILES = 3

        /** 槓的張數。 */
        const val KAN_TILES = 4

        /** 牌牆每墩的層數。 */
        const val WALL_LAYERS = 2

        /** 橫放的那張捨牌，在第一排的最後一張。 */
        const val SIDEWAYS_DISCARD_INDEX = 5

        /** 保留區最多正面朝上的公開牌，例如日麻的寶牌指示牌。 */
        const val MAX_FACE_UP_WALL_TILES = 5

        /** 日麻整桌最多的槓數：第五次槓不成立。 */
        const val RIICHI_TABLE_KAN_LIMIT = 4

        /** 移出牌所屬區域。 */
        const val SET_ASIDE_AREA = "test:set_aside"

        /** 桌心座標，控制方塊在原點。 */
        const val TABLE_CENTER = 0.5

        /** 桌面半寬。 */
        const val TABLE_HALF_WIDTH = 46.0 / 16.0 / 2.0

        /** 半圈的角度。 */
        const val HALF_TURN_DEGREES = 180.0

        /** 有座位配置的人數。 */
        val SUPPORTED_PLAYER_COUNTS = 2..4

        /** 散放牌河檢查的位置表種子。 */
        val SCATTER_SEEDS = listOf(0, 1, 2)

        /** 內建規則登記的桌面牌位配置。 */
        val PROFILES = TableTileLayoutProfileRegistryImpl().apply { BundledMinecraftTestExtensions.all.forEach { it.registerTableTileLayoutProfiles(this) } }

        /** 內建的桌面物件種類。 */
        val PROP_KINDS = listOf(BuiltInTablePropDefinitions.SCORING_STICK, BuiltInTablePropDefinitions.FACE_UP_TILE).associateBy { it.id }

        /** 內建規則登記的桌面物件描述。 */
        val DESCRIBERS = TablePropDescriberRegistryImpl().apply { BundledMinecraftTestExtensions.all.forEach { it.registerTablePropDescribers(this) } }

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
        )

        /** 已知座位之間隔不到 [MahjongTileTableLayout.handCornerGap] 的情況，見 [Case.gapKey]。 */
        val ACCEPTED_GAP_SHORTFALLS: Set<String> = sortedSetOf()
    }
}
