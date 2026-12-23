package com.doublemoon1119.mahjongcraft.platform.minecraft.tile.motion

import com.doublemoon1119.mahjongcraft.logic.table.TilePose
import com.doublemoon1119.mahjongcraft.logic.tile.component.TileRegion
import com.doublemoon1119.mahjongcraft.platform.minecraft.tile.placement.ArrangedTile
import com.doublemoon1119.mahjongcraft.platform.minecraft.tile.placement.MahjongTileWallPlacement
import com.doublemoon1119.mahjongcraft.platform.minecraft.tile.placement.PassingLane
import com.doublemoon1119.mahjongcraft.platform.minecraft.tile.placement.TileRowKey
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertTrue
import kotlin.uuid.Uuid

/** 驗證比較前後兩份擺放後選出的動作與步驟時長。 */
class TableStepMotionPlannerTest {
    /** 這組測試的玩家。 */
    private val player = Uuid.random()

    /** 立牌那一排。 */
    private val hand = TileRowKey(TileRegion.HAND, player, null)

    /** 從牌牆摸起、打到牌河、立牌與摸牌位之間各自選出對應的動作。 */
    @Test
    fun `region changes choose draw, flight and arc`() {
        val wallTile = Uuid.random()
        val discarded = Uuid.random()
        val drawn = Uuid.random()
        val previous = arrangement(
            arranged(wallTile, TileRowKey(TileRegion.WALL, null, null), 0, x = 0.0),
            arranged(discarded, hand, 0, x = 1.0),
            arranged(drawn, TileRowKey(TileRegion.DRAWN, player, null), 0, x = 2.0),
        )
        val next = arrangement(
            arranged(wallTile, TileRowKey(TileRegion.DRAWN, player, null), 0, x = 3.0),
            arranged(discarded, TileRowKey(TileRegion.DISCARD, player, null), 0, x = 4.0),
            arranged(drawn, hand, 0, x = 1.0),
        )

        val kinds = TableStepMotionPlanner.plan(previous, next).associate { it.tileId to it.kind }

        assertEquals(TileMotionKind.DRAW, kinds[wallTile])
        assertEquals(TileMotionKind.FLIGHT, kinds[discarded])
        assertEquals(TileMotionKind.ARC, kinds[drawn])
    }

    /** 牌從手牌放到自己的走道上、在兩位玩家的走道之間交給對方、從走道放回手牌；交給對方的動作帶著走道。 */
    @Test
    fun `passing lanes choose into-lane, pass and out-of-lane motions`() {
        val other = Uuid.random()
        val laid = Uuid.random()
        val passed = Uuid.random()
        val returned = Uuid.random()
        val lane = TileRowKey(TileRegion.SET_ASIDE, player, AREA)
        val otherLane = TileRowKey(TileRegion.SET_ASIDE, other, AREA)
        val previous = arrangement(
            arranged(laid, hand, 0, x = 0.0),
            arranged(passed, lane, 0, x = 1.0, passingLane = LANE),
            arranged(returned, lane, 1, x = 2.0, passingLane = LANE),
        )
        val next = arrangement(
            arranged(laid, lane, 0, x = 3.0, passingLane = LANE),
            arranged(passed, otherLane, 0, x = 4.0, passingLane = LANE),
            arranged(returned, hand, 0, x = 0.0),
        )

        val motions = TableStepMotionPlanner.plan(previous, next).associateBy { it.tileId }

        assertEquals(TileMotionKind.INTO_LANE, motions.getValue(laid).kind)
        assertEquals(TileMotionKind.PASS, motions.getValue(passed).kind)
        assertEquals(LANE, motions.getValue(passed).passingLane)
        assertEquals(TileMotionKind.OUT_OF_LANE, motions.getValue(returned).kind)
        assertEquals(TileMotionPhase.DEPART, TableStepMotionPlanner.phaseOf(TileMotionKind.INTO_LANE))
        assertEquals(TileMotionPhase.ARRIVE, TableStepMotionPlanner.phaseOf(TileMotionKind.OUT_OF_LANE))
    }

    /** 同一排補位時維持前後順序的牌平移。越過其他牌的那一張走弧線，沒有移動的牌不規劃動作。 */
    @Test
    fun `row reordering slides the order-preserving tiles and arcs the rest`() {
        val (a, b, c, d) = List(4) { Uuid.random() }
        val previous = arrangement(
            arranged(a, hand, 0, x = 0.0),
            arranged(b, hand, 1, x = 1.0),
            arranged(c, hand, 2, x = 2.0),
            arranged(d, hand, 3, x = 3.0),
        )
        // d 移到最前面，其餘三張往後讓位。
        val next = arrangement(
            arranged(d, hand, 0, x = 0.0),
            arranged(a, hand, 1, x = 1.0),
            arranged(b, hand, 2, x = 2.0),
            arranged(c, hand, 3, x = 3.0),
        )

        val kinds = TableStepMotionPlanner.plan(previous, next).associate { it.tileId to it.kind }

        assertEquals(TileMotionKind.ARC, kinds[d])
        listOf(a, b, c).forEach { assertEquals(TileMotionKind.SLIDE, kinds[it]) }
    }

    /**
     * 同一排有好幾張牌一起越過其他牌、彼此還要對調順序時分層：移動距離短的在下層，距離長的在上層。
     * 這一排的弧線與平移都記下最上層，弧線播到全部落下，平移播到開始落下為止。
     */
    @Test
    fun `tiles crossing the row together are layered by distance`() {
        val (a, b, c, d, e) = List(5) { Uuid.random() }
        val previous = arrangement(
            arranged(a, hand, 0, x = 0.0),
            arranged(b, hand, 1, x = 1.0),
            arranged(c, hand, 2, x = 2.0),
            arranged(d, hand, 3, x = 3.0),
            arranged(e, hand, 4, x = 4.0),
        )
        // d 與 e 都移到前面，而且彼此對調：e 移四格、d 移兩格。
        val next = arrangement(
            arranged(e, hand, 0, x = 0.0),
            arranged(a, hand, 1, x = 1.0),
            arranged(d, hand, 2, x = 2.0),
            arranged(b, hand, 3, x = 3.0),
            arranged(c, hand, 4, x = 4.0),
        )

        val motions = TableStepMotionPlanner.plan(previous, next).associateBy { it.tileId }

        assertEquals(TileMotionKind.ARC, motions.getValue(d).kind)
        assertEquals(TileMotionKind.ARC, motions.getValue(e).kind)
        assertEquals(0, motions.getValue(d).crossingLayer)
        assertEquals(1, motions.getValue(e).crossingLayer)
        assertEquals(0, motions.getValue(a).crossingLayer)
        listOf(a, b, c, d, e).forEach { assertEquals(1, motions.getValue(it).rowTopCrossingLayer) }
        assertEquals(MahjongTileMotionTimings.rowCrossingEndTick(1), TableStepMotionPlanner.durationTicks(motions.getValue(e)))
        assertEquals(MahjongTileMotionTimings.rowCrossingEndTick(1), TableStepMotionPlanner.durationTicks(motions.getValue(d)))
        assertEquals(MahjongTileMotionTimings.rowCrossingLowerStartTick(1), TableStepMotionPlanner.durationTicks(motions.getValue(a)))
    }

    /** 層數依移動距離排列，距離相同時依識別碼排列，與輸入順序無關。 */
    @Test
    fun `crossing layers do not depend on input order`() {
        val first = Uuid.parse("00000000-0000-0000-0000-000000000001")
        val second = Uuid.parse("00000000-0000-0000-0000-000000000002")
        val far = Uuid.parse("00000000-0000-0000-0000-000000000003")

        val layers = TableStepMotionPlanner.crossingLayers(linkedMapOf(far to 5.0, second to 2.0, first to 2.0))

        assertEquals(mapOf(first to 0, second to 1, far to 2), layers)
    }

    /** 位置沒變只改姿態時翻面。位置與姿態都沒變時沒有動作。 */
    @Test
    fun `pose changes turn in place and unchanged tiles are skipped`() {
        val turned = Uuid.random()
        val still = Uuid.random()
        val previous = arrangement(arranged(turned, hand, 0, x = 0.0), arranged(still, hand, 1, x = 1.0))
        val next = arrangement(arranged(turned, hand, 0, x = 0.0, pose = TilePose.FACE_UP), arranged(still, hand, 1, x = 1.0))

        val motions = TableStepMotionPlanner.plan(previous, next)

        assertEquals(listOf(turned to TileMotionKind.TURN), motions.map { it.tileId to it.kind })
    }

    /** 沒有先前擺放時直接擺放。排除的牌不規劃動作。 */
    @Test
    fun `missing previous arrangement places tiles and excluded tiles are skipped`() {
        val placed = Uuid.random()
        val excluded = Uuid.random()
        val next = arrangement(arranged(placed, hand, 0, x = 0.0), arranged(excluded, hand, 1, x = 1.0))

        val motions = TableStepMotionPlanner.plan(null, next, excludedTileIds = setOf(excluded))

        assertEquals(listOf(placed to TileMotionKind.PLACE), motions.map { it.tileId to it.kind })
    }

    /** 無牌牆時，只有首次出現的牌在其他牌讓位後落下。 */
    @Test
    fun `new tiles drop after the existing tiles make room`() {
        val existing = Uuid.random()
        val added = Uuid.random()
        val previous = arrangement(arranged(existing, hand, 0, x = 0.0))
        val next = arrangement(arranged(added, hand, 0, x = 0.0), arranged(existing, hand, 1, x = 1.0))

        val motions = TableStepMotionPlanner.plan(previous, next, dropsOnArrival = { true })

        assertEquals(TileMotionKind.DROP, motions.single { it.tileId == added }.kind)
        val existingMotion = motions.single { it.tileId == existing }
        val arrivalStart = TableStepMotionPlanner.phaseStartTicks(motions).getValue(TileMotionPhase.ARRIVE)
        assertEquals(TableStepMotionPlanner.durationTicks(existingMotion), arrivalStart)
        assertEquals(arrivalStart + MahjongTileMotionTimings.DRAW_DROP_DURATION_TICKS, TableStepMotionPlanner.stepDurationTicks(motions))
        assertEquals(emptyList(), TableStepMotionPlanner.plan(next, next, dropsOnArrival = { true }))
    }

    /** 沒有先前擺放時（例如伺服器重開後），桌上已有的牌直接擺放，只有桌上還沒有的牌落下。 */
    @Test
    fun `tiles already on the table are placed instead of dropped`() {
        val onTable = Uuid.random()
        val missing = Uuid.random()
        val next = arrangement(arranged(onTable, hand, 0, x = 0.0), arranged(missing, hand, 1, x = 1.0))

        val motions = TableStepMotionPlanner.plan(null, next, dropsOnArrival = { tileId -> tileId != onTable })

        assertEquals(
            expected = setOf(onTable to TileMotionKind.PLACE, missing to TileMotionKind.DROP),
            actual = motions.mapTo(mutableSetOf()) { it.tileId to it.kind },
        )
    }

    /** 先離開、再讓位、最後摸進來，三段依序：每一段等前一段最長的動作完成。沒有動作的段落不佔時間。 */
    @Test
    fun `phases play in order and the step lasts the sum of their longest motions`() {
        val motions = listOf(TileMotionKind.FLIGHT, TileMotionKind.SLIDE, TileMotionKind.ARC, TileMotionKind.DRAW).map(::motion)
        val (flightMotion, slideMotion, arcMotion, drawMotion) = motions
        val flight = TableStepMotionPlanner.durationTicks(flightMotion)
        val makeRoom = maxOf(TableStepMotionPlanner.durationTicks(slideMotion), TableStepMotionPlanner.durationTicks(arcMotion))

        val starts = TableStepMotionPlanner.phaseStartTicks(motions)

        assertEquals(mapOf(TileMotionPhase.DEPART to 0, TileMotionPhase.MAKE_ROOM to flight, TileMotionPhase.ARRIVE to flight + makeRoom), starts)
        assertEquals(flight + makeRoom + TableStepMotionPlanner.durationTicks(drawMotion), TableStepMotionPlanner.stepDurationTicks(motions))
        assertEquals(0, TableStepMotionPlanner.phaseStartTicks(listOf(motion(TileMotionKind.DRAW))).getValue(TileMotionPhase.ARRIVE))
        assertEquals(0, TableStepMotionPlanner.stepDurationTicks(emptyList()))
    }

    /** 移入副露的牌抬起後手牌開始讓位，兩者同時完成。捨出的牌仍先飛到牌河，手牌才收攏。 */
    @Test
    fun `a claimed tile lands when the hand has made room`() {
        val claimed = Uuid.random()
        val sliding = Uuid.random()
        val previous = arrangement(
            arranged(claimed, hand, 0, x = 0.0),
            arranged(sliding, hand, 1, x = 1.0),
        )

        fun motionsTo(region: TileRegion) = TableStepMotionPlanner.plan(
            previous = previous,
            next = arrangement(
                arranged(claimed, TileRowKey(region, player, null), 0, x = 5.0, pose = TilePose.FACE_UP),
                arranged(sliding, hand, 0, x = 0.5),
            ),
        )

        listOf(TileRegion.MELD, TileRegion.SET_ASIDE).forEach { region ->
            val motions = motionsTo(region)
            val (flight, slide) = listOf(claimed, sliding).map { id -> motions.single { it.tileId == id } }
            assertEquals(TileMotionKind.FLIGHT, flight.kind)
            assertEquals(TileMotionKind.SLIDE, slide.kind)
            val starts = TableStepMotionPlanner.phaseStartTicks(motions)
            val roomReady = starts.getValue(TileMotionPhase.MAKE_ROOM) + TableStepMotionPlanner.durationTicks(slide)
            assertEquals(MahjongTileMotionTimings.CLAIM_LIFT_TICKS, starts.getValue(TileMotionPhase.MAKE_ROOM))
            assertEquals(roomReady, TableStepMotionPlanner.durationTicks(flight), "The tile lands once the hand has moved out of the way.")
            assertEquals(roomReady, starts.getValue(TileMotionPhase.ARRIVE))
            assertEquals(roomReady, TableStepMotionPlanner.stepDurationTicks(motions))
        }

        val discards = motionsTo(TileRegion.DISCARD)
        assertEquals(MahjongTileMotionTimings.DISCARD_FLIGHT_DURATION_TICKS, TableStepMotionPlanner.durationTicks(discards.single { it.tileId == claimed }))
        assertEquals(MahjongTileMotionTimings.DISCARD_FLIGHT_DURATION_TICKS, TableStepMotionPlanner.phaseStartTicks(discards).getValue(TileMotionPhase.MAKE_ROOM))
    }

    /** 立牌中的一個動作。 */
    private fun motion(kind: TileMotionKind) = PlannedTileMotion(Uuid.random(), kind, hand, hand, placement(0.0), placement(1.0), TilePose.UPRIGHT, TilePose.UPRIGHT)

    /** 最長遞增子序列回傳原位置，相同長度時取任一組都符合遞增。 */
    @Test
    fun `longest increasing subsequence keeps the most tiles in order`() {
        val values = listOf(3, 0, 1, 2)

        val indices = TableStepMotionPlanner.longestIncreasingSubsequence(values)

        assertEquals(listOf(1, 2, 3), indices)
        assertTrue(TableStepMotionPlanner.longestIncreasingSubsequence(emptyList()).isEmpty())
    }

    /** 以牌識別碼索引擺放。 */
    private fun arrangement(vararg tiles: ArrangedTile): Map<Uuid, ArrangedTile> = tiles.associateBy { it.tileId }

    /** 建立一張擺放在 [x] 的牌。 */
    private fun arranged(tileId: Uuid, row: TileRowKey, order: Int, x: Double, pose: TilePose = TilePose.UPRIGHT, passingLane: PassingLane? = null) = ArrangedTile(tileId, row, order, placement(x), pose, passingLane = passingLane)

    /** 只有 X 座標不同的位置。 */
    private fun placement(x: Double) = MahjongTileWallPlacement(x, 0.0, 0.0, 0f)

    private companion object {
        /** 正要交給其他玩家的牌區。 */
        const val AREA = "test:passing"

        /** 走道所圍的桌心。 */
        val LANE = PassingLane(0.0, 0.0)
    }
}
