package com.doublemoon1119.mahjongcraft.platform.minecraft.tile.layout

import com.doublemoon1119.mahjongcraft.logic.base.Hand
import com.doublemoon1119.mahjongcraft.logic.base.Tile
import com.doublemoon1119.mahjongcraft.logic.base.Wind
import com.doublemoon1119.mahjongcraft.logic.table.BuiltInPlayerComponents
import com.doublemoon1119.mahjongcraft.logic.table.TableState
import com.doublemoon1119.mahjongcraft.logic.table.TilePose
import com.doublemoon1119.mahjongcraft.logic.table.TilePoseState
import com.doublemoon1119.mahjongcraft.logic.table.TurnPhase
import com.doublemoon1119.mahjongcraft.logic.table.WinnerHand
import com.doublemoon1119.mahjongcraft.logic.table.WinnerHandAudience
import com.doublemoon1119.mahjongcraft.logic.table.WinnerHandPose
import com.doublemoon1119.mahjongcraft.logic.table.layout.TileWallPlacement
import com.doublemoon1119.mahjongcraft.logic.tile.component.TileRegion
import com.doublemoon1119.mahjongcraft.platform.minecraft.api.table.v0.MahjongTableFacing
import com.doublemoon1119.mahjongcraft.platform.minecraft.api.table.v0.MahjongTableSeatLayout
import com.doublemoon1119.mahjongcraft.platform.minecraft.api.tile.v0.TableDiscardArea
import com.doublemoon1119.mahjongcraft.platform.minecraft.api.tile.v0.TableTileLayoutProfile
import com.doublemoon1119.mahjongcraft.platform.minecraft.tile.handorder.SettledHandOrder
import com.doublemoon1119.mahjongcraft.platform.minecraft.tile.handorder.UnsortedHandTiles
import com.doublemoon1119.mahjongcraft.platform.minecraft.tile.motion.TableStepMotionPlanner
import com.doublemoon1119.mahjongcraft.platform.minecraft.tile.motion.TileMotionKind
import com.doublemoon1119.mahjongcraft.platform.minecraft.tile.placement.ArrangedTile
import com.doublemoon1119.mahjongcraft.platform.minecraft.tile.placement.MahjongTileWallPlacement
import com.doublemoon1119.mahjongcraft.platform.minecraft.tile.placement.TileRowKey
import com.doublemoon1119.mahjongcraft.platform.minecraft.tile.wall.FULL_WALL_SIDE_LAYOUT
import com.doublemoon1119.mahjongcraft.platform.minecraft.tile.wall.fullWallPlacements
import com.doublemoon1119.mahjongcraft.platform.minecraft.tile.wall.fullWallSideStacks
import com.doublemoon1119.mahjongcraft.testing.logic.base.FakeIdentifiedTileFactory
import com.doublemoon1119.mahjongcraft.testing.logic.table.FakeDiscardPile
import com.doublemoon1119.mahjongcraft.testing.logic.table.FakeMahjongPlayerFactory
import com.doublemoon1119.mahjongcraft.testing.logic.table.FakeTableStateFactory
import kotlin.math.hypot
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFailsWith
import kotlin.test.assertTrue
import kotlin.uuid.Uuid
/** 驗證整桌擺放與牌區擺放一致，並把捨牌與摸牌後的變化分到正確的排。 */
class TableTileArrangementTest {
    /** 立牌、摸牌位與牌河各自成排，位置與單一牌區擺放的結果相同。 */
    @Test
    fun `arrangement places hand, drawn slot and discards in their rows`() {
        val standing = List(3) { FakeIdentifiedTileFactory.create(Tile.Numeric(Tile.Suit.Dot, it + 1)) }
        val drawn = FakeIdentifiedTileFactory.create(Tile.Honor.East)
        val discarded = FakeIdentifiedTileFactory.create(Tile.Honor.White)
        val player = FakeMahjongPlayerFactory.create(Wind.EAST, hand = Hand(tiles = standing, lastDrawn = drawn), discardPile = FakeDiscardPile().discardTile(discarded))
        val state = FakeTableStateFactory.create(players = listOf(player, FakeMahjongPlayerFactory.create(Wind.SOUTH)), turnPhase = TurnPhase.AwaitingAction)

        val arrangement = TableTileArrangement.arrange(input(state))

        val area = MahjongPlayerAreaLayout.compute(
            input = MahjongPlayerAreaLayoutInput(
                controllerX = 0,
                controllerY = 64,
                controllerZ = 0,
                tableFacing = MahjongTableFacing.NORTH,
                seatLayout = MahjongTableSeatLayout.forPlayerCount(2),
                seatIndex = 0,
                tileLayout = TableTileLayoutProfile.STANDARD,
                wallClearance = null,
                standingTileIds = standing.map { it.id },
                drawnTileId = drawn.id,
                melds = emptyList(),
                setAsideTileIds = emptyList(),
                otherSeatTiles = MahjongSeatAreaObstacles.EMPTY,
            ),
        )
        area.standing.forEach { placed -> assertEquals(placed.placement, arrangement.getValue(placed.tileId).placement) }
        assertEquals(area.drawnSlot, arrangement.getValue(drawn.id).placement)
        assertEquals(TileRowKey(TileRegion.DRAWN, player.id, null), arrangement.getValue(drawn.id).row)
        assertEquals(TileRowKey(TileRegion.DISCARD, player.id, null), arrangement.getValue(discarded.id).row)
        assertEquals(TilePose.FACE_UP, arrangement.getValue(discarded.id).pose)
        standing.forEach { tile -> assertEquals(TileRowKey(TileRegion.HAND, player.id, null), arrangement.getValue(tile.id).row) }
    }

    /** 正要交給其他玩家的牌背面朝上、與牌牆同樣擺法，在手牌前方的走道置中排成一列，其他移出的牌照舊正面朝上擺在桌角。 */
    @Test
    fun `passing area tiles lie face down in the lane in front of the hand`() {
        val passing = List(3) { FakeIdentifiedTileFactory.create(Tile.Numeric(Tile.Suit.Bamboo, it + 1)) }
        val setAside = FakeIdentifiedTileFactory.create(Tile.Honor.North)
        val standing = List(10) { FakeIdentifiedTileFactory.create(Tile.Numeric(Tile.Suit.Dot, it % 9 + 1)) }
        val player = FakeMahjongPlayerFactory.create(Wind.EAST, hand = Hand(tiles = standing)).let { player ->
            player.copy(tileAreas = player.tileAreas.withArea(PASSING_AREA, passing).withArea(OTHER_AREA, listOf(setAside)))
        }
        val state = FakeTableStateFactory.create(players = listOf(player) + listOf(Wind.SOUTH, Wind.WEST, Wind.NORTH).map { FakeMahjongPlayerFactory.create(it) })
        val input = input(state).copy(passingAreaIds = setOf(PASSING_AREA))

        val arrangement = TableTileArrangement.arrange(input)

        passing.forEachIndexed { index, tile ->
            val arranged = arrangement.getValue(tile.id)
            assertEquals(MahjongTileTableLayout.passingLane(input.controllerX, input.controllerZ), arranged.passingLane)
            assertEquals(TilePose.FACE_DOWN, arranged.pose)
            assertEquals(TileRowKey(TileRegion.SET_ASIDE, player.id, PASSING_AREA), arranged.row)
            val expected = MahjongTileTableLayout.passingLanePlacement(
                controllerX = input.controllerX,
                controllerY = input.controllerY,
                controllerZ = input.controllerZ,
                tableFacing = input.tableFacing,
                seatLayout = input.seatLayout,
                tileLayout = input.tileLayout,
                seatIndex = 0,
                tileCount = passing.size,
                tileIndex = index,
            )
            assertEquals(expected, arranged.placement)
            assertEquals(arrangement.getValue(standing.first().id).placement.yaw, arranged.placement.yaw, "Lane tiles run their short edge along the lane like the wall.")
        }
        val lane = arrangement.getValue(passing[1].id).placement
        val hand = arrangement.getValue(standing.first().id).placement
        assertTrue(
            actual = hypot(lane.x - CENTER_X, lane.z - CENTER_Z) < hypot(hand.x - CENTER_X, hand.z - CENTER_Z),
            message = "The lane lies between the hand and the table centre.",
        )
        val other = arrangement.getValue(setAside.id)
        assertEquals(null, other.passingLane)
        assertEquals(TilePose.FACE_UP, other.pose)
    }

    /** 從自己走道收回的牌還沒理過，依走道順序接在立牌最右邊；收回時左右順序不變，路線不交叉。 */
    @Test
    fun `tiles taken back from the lane wait at the right end in lane order`() {
        val passing = List(3) { FakeIdentifiedTileFactory.create(Tile.Numeric(Tile.Suit.Bamboo, it + 1)) }
        val standing = List(10) { FakeIdentifiedTileFactory.create(Tile.Numeric(Tile.Suit.Dot, it % 9 + 1)) }
        val others = listOf(Wind.SOUTH, Wind.WEST, Wind.NORTH).map { FakeMahjongPlayerFactory.create(it) }
        val empty = FakeMahjongPlayerFactory.create(Wind.EAST, hand = Hand(tiles = standing))
        val holding = empty.copy(tileAreas = empty.tileAreas.withArea(PASSING_AREA, passing))
        val before = FakeTableStateFactory.create(players = listOf(holding) + others)
        // 立牌中的順序與走道相反，收回後仍依走道順序排列。
        val after = before.copy(players = before.players.map { if (it.id != holding.id) it else empty.copy(hand = Hand(tiles = standing + passing.reversed())) })
        val previous = TableTileArrangement.arrange(input(before).copy(passingAreaIds = setOf(PASSING_AREA)))

        val unsorted = UnsortedHandTiles.after(previous, after, sortedPlayerIds = emptySet())
        val arranged = TableTileArrangement.arrange(input(after).copy(passingAreaIds = setOf(PASSING_AREA), unsortedTileIds = unsorted))

        assertEquals(passing.map { it.id }, unsorted)
        val handOrder = arranged.values.filter { it.row.region == TileRegion.HAND }.sortedBy { it.orderInRow }.map { it.tileId }
        assertEquals(passing.map { it.id }, handOrder.takeLast(3))
        val lane = passing.map { previous.getValue(it.id).placement }
        val (alongX, alongZ) = lane.last().x - lane.first().x to lane.last().z - lane.first().z
        fun along(tileId: Uuid) = arranged.getValue(tileId).placement.let { it.x * alongX + it.z * alongZ }
        assertEquals(passing.map { it.id }, passing.map { it.id }.sortedBy(::along), "The tiles keep their left-to-right lane order in the hand.")
        val laneIds = passing.map { it.id }.toSet()
        assertTrue(TableStepMotionPlanner.plan(previous, arranged).filter { it.tileId in laneIds }.all { it.kind == TileMotionKind.OUT_OF_LANE })
    }

    /** 立牌的姿態來自規則提供的逐張姿態，沒有提供時直立。 */
    @Test
    fun `hand poses follow the supplied pose states`() {
        val (laid, upright) = List(2) { FakeIdentifiedTileFactory.create(Tile.Honor.Red) }
        val player = FakeMahjongPlayerFactory.create(Wind.EAST, hand = Hand(tiles = listOf(laid, upright)))
        val state = FakeTableStateFactory.create(players = listOf(player, FakeMahjongPlayerFactory.create(Wind.SOUTH)))

        val arrangement = TableTileArrangement.arrange(input(state).copy(handPoseStates = listOf(TilePoseState(laid.id, TilePose.FACE_UP))))

        assertEquals(TilePose.FACE_UP, arrangement.getValue(laid.id).pose)
        assertEquals(TilePose.UPRIGHT, arrangement.getValue(upright.id).pose)
    }

    /** 打出立牌中的牌：捨出的牌飛向牌河，摸牌位的牌以弧線落入立牌，其餘立牌平移補位，三者在同一步。 */
    @Test
    fun `discarding a hand tile flies the discard, arcs the drawn tile in and slides the rest`() {
        val standing = List(4) { FakeIdentifiedTileFactory.create(Tile.Numeric(Tile.Suit.Bamboo, it + 1)) }
        val drawn = FakeIdentifiedTileFactory.create(Tile.Numeric(Tile.Suit.Bamboo, 9))
        val player = FakeMahjongPlayerFactory.create(Wind.EAST, hand = Hand(tiles = standing, lastDrawn = drawn), discardPile = FakeDiscardPile())
        val before = FakeTableStateFactory.create(players = listOf(player, FakeMahjongPlayerFactory.create(Wind.SOUTH)), turnPhase = TurnPhase.AwaitingAction)
        val discarded = standing[1]
        val after = before.copy(
            players = before.players.map {
                if (it.id != player.id) it else it.copy(hand = Hand(tiles = standing - discarded + drawn), discardPile = it.discardPile.discardTile(discarded))
            },
            discardOrder = before.discardOrder + discarded.id,
            turnPhase = TurnPhase.AwaitingDraw,
        )

        val motions = TableStepMotionPlanner.plan(TableTileArrangement.arrange(input(before)), TableTileArrangement.arrange(input(after)))
        val kinds = motions.associate { it.tileId to it.kind }

        assertEquals(TileMotionKind.FLIGHT, kinds[discarded.id])
        assertEquals(TileMotionKind.ARC, kinds[drawn.id])
        assertTrue(kinds.filterKeys { it != discarded.id && it != drawn.id }.values.all { it == TileMotionKind.SLIDE || it == TileMotionKind.ARC })
    }

    /**
     * 直接補進立牌的牌依補進順序接在立牌最右邊，摸牌位的牌拿起來放到最右邊。玩家理牌時，這些牌越過其他牌插進該在的位置。
     */
    @Test
    fun `replacement tiles wait at the right end of the hand until it is sorted`() {
        // 看不到牌面的立牌依識別碼排列；固定識別碼，讓摸到與補進的牌理牌後排在其他牌前面，必定越過它們。
        val standing = List(4) { FakeIdentifiedTileFactory.create(Tile.Numeric(Tile.Suit.Character, it + 1), id = Uuid.fromLongs(0L, 10L + it)) }
        val drawn = FakeIdentifiedTileFactory.create(Tile.Honor.East, id = Uuid.fromLongs(0L, 1L))
        val replacements = List(2) { FakeIdentifiedTileFactory.create(Tile.Honor.North, id = Uuid.fromLongs(0L, 2L + it)) }
        val player = FakeMahjongPlayerFactory.create(Wind.EAST, hand = Hand(tiles = standing, lastDrawn = drawn))
        val before = FakeTableStateFactory.create(players = listOf(player, FakeMahjongPlayerFactory.create(Wind.SOUTH)), turnPhase = TurnPhase.AwaitingAction)
        // 補牌之後，原本摸牌位的牌與第一張補牌併入立牌，第二張補牌在摸牌位。
        val after = before.copy(players = before.players.map { if (it.id != player.id) it else it.copy(hand = Hand(tiles = standing + drawn + replacements[0], lastDrawn = replacements[1])) })
        val previous = TableTileArrangement.arrange(input(before)) + replacements.associate { tile -> tile.id to inWall(tile.id) }

        val unsorted = UnsortedHandTiles.after(previous, after, sortedPlayerIds = emptySet())
        val waiting = TableTileArrangement.arrange(input(after).copy(unsortedTileIds = unsorted))

        assertEquals(listOf(drawn.id, replacements[0].id), unsorted)
        val handOrder = waiting.values.filter { it.row.region == TileRegion.HAND }.sortedBy { it.orderInRow }.map { it.tileId }
        assertEquals(listOf(drawn.id, replacements[0].id), handOrder.takeLast(2), "Unsorted tiles stand at the right end in arrival order.")
        assertTrue(waiting.getValue(drawn.id).unsorted)
        assertEquals(TileMotionKind.ARC, TableStepMotionPlanner.plan(previous, waiting).single { it.tileId == drawn.id }.kind, "The drawn tile is lifted onto the hand.")

        val sortedAfter = TableTileArrangement.arrange(input(after).copy(unsortedTileIds = UnsortedHandTiles.after(waiting, after, setOf(player.id))))
        val sortMotions = TableStepMotionPlanner.plan(waiting, sortedAfter)

        assertTrue(sortedAfter.values.none { it.unsorted })
        assertTrue(sortMotions.filter { it.tileId in setOf(drawn.id, replacements[0].id) }.all { it.kind == TileMotionKind.ARC || it.kind == TileMotionKind.SLIDE })
        assertTrue(sortMotions.any { it.kind == TileMotionKind.ARC }, "Sorting carries the unsorted tiles over the hand.")
    }

    /** 一位玩家整理手牌時，只有他還沒理過的牌收進手牌；其他玩家補進的牌仍留在各自立牌的最右邊。 */
    @Test
    fun `sorting one hand keeps the other players' replacement tiles waiting`() {
        val east = FakeMahjongPlayerFactory.create(Wind.EAST, hand = Hand(tiles = List(3) { FakeIdentifiedTileFactory.create(Tile.Numeric(Tile.Suit.Dot, it + 1)) }))
        val south = FakeMahjongPlayerFactory.create(Wind.SOUTH, hand = Hand(tiles = List(3) { FakeIdentifiedTileFactory.create(Tile.Numeric(Tile.Suit.Bamboo, it + 1)) }))
        val before = FakeTableStateFactory.create(players = listOf(east, south), turnPhase = TurnPhase.AwaitingAction)
        val eastReplacement = FakeIdentifiedTileFactory.create(Tile.Honor.North)
        val southReplacement = FakeIdentifiedTileFactory.create(Tile.Honor.West)
        val replaced = before.copy(
            players = before.players.map { player ->
                val replacement = if (player.id == east.id) eastReplacement else southReplacement
                player.copy(hand = Hand(tiles = player.hand.tiles + replacement))
            },
        )
        val previous = TableTileArrangement.arrange(input(before)) + listOf(eastReplacement, southReplacement).associate { tile -> tile.id to inWall(tile.id) }
        val waiting = TableTileArrangement.arrange(input(replaced).copy(unsortedTileIds = UnsortedHandTiles.after(previous, replaced, sortedPlayerIds = emptySet())))

        assertEquals(listOf(southReplacement.id), UnsortedHandTiles.after(waiting, replaced, sortedPlayerIds = setOf(east.id)))
    }

    /** 玩家打出牌時正在整理手牌：摸牌位的牌直接理進去，不會留在最右邊。 */
    @Test
    fun `discarding sorts the drawn tile straight into the hand`() {
        val standing = List(3) { FakeIdentifiedTileFactory.create(Tile.Numeric(Tile.Suit.Dot, it + 1)) }
        val drawn = FakeIdentifiedTileFactory.create(Tile.Honor.West)
        val player = FakeMahjongPlayerFactory.create(Wind.EAST, hand = Hand(tiles = standing, lastDrawn = drawn), discardPile = FakeDiscardPile())
        val before = FakeTableStateFactory.create(players = listOf(player, FakeMahjongPlayerFactory.create(Wind.SOUTH)), turnPhase = TurnPhase.AwaitingAction)
        val after = before.copy(
            players = before.players.map {
                if (it.id != player.id) it else it.copy(hand = Hand(tiles = standing - standing[0] + drawn), discardPile = it.discardPile.discardTile(standing[0]))
            },
            discardOrder = before.discardOrder + standing[0].id,
        )

        assertEquals(emptyList(), UnsortedHandTiles.after(TableTileArrangement.arrange(input(before)), after, sortedPlayerIds = emptySet()))
    }

    /** 贏家攤開的手牌在本局繼續後蓋起來或維持攤開時，留在已經擺出的順序；照常立著時回到公開順序。 */
    @Test
    fun `a winner hand put away keeps the order it was shown in`() {
        // 識別碼與攤開的順序相反，公開順序必定與攤開的順序不同。
        val shown = List(4) { FakeIdentifiedTileFactory.create(Tile.Numeric(Tile.Suit.Dot, it + 1), id = Uuid.fromLongs(0L, 10L - it)) }
        val player = FakeMahjongPlayerFactory.create(Wind.EAST, hand = Hand(tiles = shown))
        val before = FakeTableStateFactory.create(players = listOf(player, FakeMahjongPlayerFactory.create(Wind.SOUTH)))
        val faceUp = shown.map { TilePoseState(it.id, TilePose.FACE_UP) }
        val previous = TableTileArrangement.arrange(input(before).copy(handPoseStates = faceUp))
        val shownOrder = shown.map { it.id }
        val poses = mapOf(
            WinnerHandPose.CONCEALED to TilePose.FACE_DOWN,
            WinnerHandPose.REVEALED to TilePose.FACE_UP,
            WinnerHandPose.STANDING to TilePose.UPRIGHT,
        )

        poses.forEach { (winnerPose, tilePose) ->
            // 桌況中的手牌順序與攤開的順序不同。
            val winner = player.copy(
                hand = Hand(tiles = shown.drop(1) + shown.first()),
                components = player.components.with(BuiltInPlayerComponents.WINNER_HAND, WinnerHand(pose = winnerPose, audience = WinnerHandAudience.EVERYONE)),
            )
            val after = before.copy(players = before.players.map { if (it.id == player.id) winner else it })
            val arranged = TableTileArrangement.arrange(
                input = input(after).copy(
                    handPoseStates = shownOrder.map { TilePoseState(it, tilePose) },
                    settledOrderTileIds = SettledHandOrder.after(previous, after),
                ),
            )

            val expected = if (winnerPose == WinnerHandPose.STANDING) shownOrder.reversed() else shownOrder
            assertEquals(expected, arranged.values.filter { it.row.region == TileRegion.HAND }.sortedBy { it.orderInRow }.map { it.tileId }, "$winnerPose")
        }
    }

    /** 沒有實體牌牆的桌況不擺放牌牆的牌。 */
    @Test
    fun `wall tiles are skipped without a wall projection`() {
        val state = FakeTableStateFactory.create()

        val arrangement = TableTileArrangement.arrange(input(state))

        assertTrue(state.tileWall.getAllTiles().none { it.id in arrangement })
    }

    /**
     * 還在牌牆上的牌。
     *
     * @param tileId 牌的識別碼。
     * @return 牌牆那一排中的擺放。
     */
    private fun inWall(tileId: Uuid) = ArrangedTile(
        tileId = tileId,
        row = TileRowKey(TileRegion.WALL, null, null),
        orderInRow = 0,
        placement = MahjongTileWallPlacement(x = 0.0, y = 64.0, z = 0.0, yaw = 0.0f),
        pose = TilePose.FACE_DOWN,
    )

    /** 打出很多牌、放到角落與上一層時，先前打出的牌都留在原位。 */
    @Test
    fun `placed row discards stay where they are as the river grows`() {
        val tiles = List(MANY_DISCARDS) { FakeIdentifiedTileFactory.create(Tile.Numeric(Tile.Suit.Dot, it % 9 + 1)) }
        val other = FakeMahjongPlayerFactory.create(Wind.SOUTH)
        val player = FakeMahjongPlayerFactory.create(Wind.EAST)
        fun arrange(count: Int): Map<Uuid, ArrangedTile> {
            val pile = tiles.take(count).fold(FakeDiscardPile()) { acc, tile -> acc.discardTile(tile) }
            return TableTileArrangement.arrange(input(FakeTableStateFactory.create(players = listOf(player.copy(discardPile = pile), other))))
        }
        val all = arrange(tiles.size)

        (1 until tiles.size).forEach { count ->
            val earlier = arrange(count)
            tiles.take(count).forEach { tile -> assertEquals(all.getValue(tile.id).placement, earlier.getValue(tile.id).placement) }
        }
    }

    /** 牌牆還在與摸完之後，已經打出的牌都在同一個位置。 */
    @Test
    fun `row discards stay where they are when the wall runs out`() {
        val discards = List(MANY_DISCARDS) { FakeIdentifiedTileFactory.create(Tile.Numeric(Tile.Suit.Dot, it % 9 + 1)) }
        val pile = discards.fold(FakeDiscardPile()) { acc, tile -> acc.discardTile(tile) }
        val state = FakeTableStateFactory.create(players = Wind.entries.map { FakeMahjongPlayerFactory.create(it, discardPile = if (it == Wind.EAST) pile else FakeDiscardPile()) })
        val placements = fullWallPlacements(WALL_STACKS).associateBy { Uuid.random() }
        val projection = MahjongTileWallProjectionContext(
            controllerX = 0,
            controllerY = 64,
            controllerZ = 0,
            tableFacing = MahjongTableFacing.NORTH,
            sideLayout = FULL_WALL_SIDE_LAYOUT,
            tileLayout = TableTileLayoutProfile.STANDARD,
            sideStacks = fullWallSideStacks(WALL_STACKS),
        )
        fun arrange(wall: Map<Uuid, TileWallPlacement>): Map<Uuid, ArrangedTile> {
            val base = input(state)
            return TableTileArrangement.arrange(base.copy(table = base.table.copy(wallTileIds = wall.keys.toList(), wallPlacements = wall), wallProjection = projection))
        }
        val standing = arrange(placements)
        val exhausted = arrange(emptyMap())

        assertEquals(placements.size, standing.values.count { it.row.region == TileRegion.WALL })
        discards.forEach { tile -> assertEquals(standing.getValue(tile.id).placement, exhausted.getValue(tile.id).placement) }
    }

    /** 沒有實體牌牆時，正面朝上的公開保留牌依保留區順序在桌子中央排成一排，面向莊家。朝下的牌不擺。 */
    @Test
    fun `wallless face-up reserved tiles line up in the center facing the dealer`() {
        val reserved = List(6) { FakeIdentifiedTileFactory.create(HONORS[it]) }
        val players = Wind.entries.map { FakeMahjongPlayerFactory.create(it) }
        val faceUp = listOf(reserved[0], reserved[2], reserved[4])
        for (dealer in players.indices) {
            val state = FakeTableStateFactory.create(players = players, dealerPlayerId = players[dealer].id, reservedWallTiles = reserved)

            val arrangement = TableTileArrangement.arrange(input(state).copy(faceUpWallTileIds = faceUp.mapTo(linkedSetOf()) { it.id }))

            val row = faceUp.map { arrangement.getValue(it.id) }
            assertTrue(reserved.filterNot { it in faceUp }.none { it.id in arrangement })
            row.forEachIndexed { index, arranged ->
                assertEquals(TileRowKey(TileRegion.RESERVED, null, TableTileArrangement.CENTER_ROW_GROUP), arranged.row)
                assertEquals(index, arranged.orderInRow)
                assertEquals(TilePose.FACE_UP, arranged.pose)
                assertEquals(MahjongTileTableLayout.seatYaw(MahjongTableFacing.NORTH, MahjongTableSeatLayout.FOUR_PLAYER, dealer), arranged.placement.yaw)
            }
            assertEquals(0.5, row.map { it.placement.x }.average(), CENTER_EPSILON)
            assertEquals(0.5, row.map { it.placement.z }.average(), CENTER_EPSILON)
            // 從莊家看由左至右：南側莊家（座位 0）面向北，右手邊是東方（X 增加）。
            if (dealer == 0) assertTrue(row.zipWithNext().all { (left, right) -> right.placement.x > left.placement.x })
        }
    }

    /** 新公開的牌加入中央那一排時，原有的牌在同一排內平移重新置中，新牌從桌上沒有的狀態落下。 */
    @Test
    fun `a newly revealed tile re-centers the row`() {
        val reserved = List(4) { FakeIdentifiedTileFactory.create(HONORS[it]) }
        val state = FakeTableStateFactory.create(players = Wind.entries.map { FakeMahjongPlayerFactory.create(it) }, reservedWallTiles = reserved)
        val before = TableTileArrangement.arrange(input(state).copy(faceUpWallTileIds = setOf(reserved[0].id)))
        val after = TableTileArrangement.arrange(input(state).copy(faceUpWallTileIds = setOf(reserved[0].id, reserved[2].id)))

        val motions = TableStepMotionPlanner.plan(before, after, dropsOnArrival = { it !in before })

        assertEquals(
            expected = setOf(reserved[0].id to TileMotionKind.SLIDE, reserved[2].id to TileMotionKind.DROP),
            actual = motions.mapTo(mutableSetOf()) { it.tileId to it.kind },
        )
    }

    /** 沒有實體牌牆又散放牌河時，牌河只替規則宣告的張數在桌子中央留位，翻開的牌超過宣告時擺牌直接拒絕。 */
    @Test
    fun `a scattered river rejects more face-up wall tiles than the rule declares`() {
        val reserved = List(2) { FakeIdentifiedTileFactory.create(HONORS[it]) }
        val state = FakeTableStateFactory.create(players = Wind.entries.map { FakeMahjongPlayerFactory.create(it) }, reservedWallTiles = reserved)
        val scattered = input(state).copy(tileLayout = TableTileLayoutProfile(discardArea = TableDiscardArea.SCATTERED), faceUpWallTileLimit = 1)

        TableTileArrangement.arrange(scattered.copy(faceUpWallTileIds = setOf(reserved[0].id)))
        assertFailsWith<IllegalStateException> { TableTileArrangement.arrange(scattered.copy(faceUpWallTileIds = reserved.mapTo(linkedSetOf()) { it.id })) }
    }

    /** 北向、沒有牌牆投影的擺放輸入。 */
    private fun input(state: TableState) = TableTileArrangementInput(
        controllerX = 0,
        controllerY = 64,
        controllerZ = 0,
        tableFacing = MahjongTableFacing.NORTH,
        seatLayout = MahjongTableSeatLayout.forPlayerCount(state.players.size),
        table = state.toArrangementState(),
        tileLayout = TableTileLayoutProfile.STANDARD,
        handPoseStates = emptyList(),
        wallProjection = null,
        wallClearance = null,
        faceUpWallTileIds = emptySet(),
    )

    private companion object {
        /** 超過一層的捨牌數。 */
        const val MANY_DISCARDS = 60

        /** 牌牆每面的墩數。 */
        const val WALL_STACKS = 17

        /** 中央位置比較使用的誤差容許值。 */
        const val CENTER_EPSILON = 1.0e-9

        /** 桌子中心的世界 X。 */
        const val CENTER_X = 0.5

        /** 桌子中心的世界 Z。 */
        const val CENTER_Z = 0.5

        /** 正要交給其他玩家的牌區。 */
        const val PASSING_AREA = "test:passing"

        /** 擺在副露後面的移出牌區。 */
        const val OTHER_AREA = "test:set_aside"

        /** 互相可以區分的字牌，用來建立保留區的牌。 */
        val HONORS: List<Tile> = listOf(Tile.Honor.East, Tile.Honor.South, Tile.Honor.West, Tile.Honor.North, Tile.Honor.Red, Tile.Honor.Green)
    }
}
