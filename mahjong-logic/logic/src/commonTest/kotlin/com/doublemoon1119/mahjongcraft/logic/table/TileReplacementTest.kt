package com.doublemoon1119.mahjongcraft.logic.table

import com.doublemoon1119.mahjongcraft.logic.base.GameAction
import com.doublemoon1119.mahjongcraft.logic.base.IdentifiedTile
import com.doublemoon1119.mahjongcraft.logic.base.Tile
import com.doublemoon1119.mahjongcraft.logic.base.Wind
import com.doublemoon1119.mahjongcraft.rules.riichi.testing.FakeRiichiTableStateFactory
import com.doublemoon1119.mahjongcraft.testing.logic.base.FakeIdentifiedTileFactory
import com.doublemoon1119.mahjongcraft.testing.logic.table.FakeMahjongPlayerFactory
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFailsWith
import kotlin.test.assertNotNull
import kotlin.test.assertNull
import kotlin.uuid.Uuid

/** 驗證公開移出一張牌與補牌進手的桌況變化。 */
class TileReplacementTest {
    /** 手上的立牌。 */
    private val held = FakeIdentifiedTileFactory.create(Tile.Honor.East)

    /** 第一張要移出的立牌。 */
    private val setAside = FakeIdentifiedTileFactory.create(Tile.Honor.White)

    /** 摸牌位的牌。 */
    private val drawn = FakeIdentifiedTileFactory.create(Tile.Honor.Green)

    /** 依序移出立牌與摸到的牌，兩張都進同一個牌區並公開，沒有移出的牌留在手上。 */
    @Test
    fun `revealing tiles moves them from the hand to the area`() {
        val state = table()
        val playerId = state.players.first().id

        val first = assertNotNull(state.revealTileToArea(playerId, setAside, AREA_ID, GameAction.Pass))
        val second = assertNotNull(first.revealTileToArea(playerId, drawn, AREA_ID, GameAction.Pass))

        val firstHand = first.players.first().hand
        assertEquals(listOf(held), firstHand.tiles)
        assertEquals(drawn, firstHand.lastDrawn)
        val player = second.players.first()
        assertEquals(listOf(held), player.hand.standingTiles)
        assertNull(player.hand.lastDrawn)
        assertEquals(listOf(setAside, drawn), player.tileAreas[AREA_ID]?.tiles)
        assertEquals(listOf<GameAction>(GameAction.Pass, GameAction.Pass), player.actionHistory.takeLast(2))
        assertEquals(state.publicTileEvidenceIds + setAside.id + drawn.id, second.publicTileEvidenceIds)
        assertEquals(state.players.drop(1), second.players.drop(1))
    }

    /** 牌不在這位玩家手中，或玩家不在桌上時不移出。 */
    @Test
    fun `tiles outside the hand are not revealed`() {
        val state = table()

        assertNull(state.revealTileToArea(state.players.first().id, FakeIdentifiedTileFactory.create(Tile.Honor.Red), AREA_ID, GameAction.Pass))
        assertNull(state.revealTileToArea(state.players[1].id, setAside, AREA_ID, GameAction.Pass))
        assertNull(state.revealTileToArea(Uuid.random(), setAside, AREA_ID, GameAction.Pass))
    }

    /** 補到的牌放在摸牌位，原有的摸牌併入立牌，牌牆換成取走補牌後的牌牆。 */
    @Test
    fun `a replacement tile enters the drawn slot`() {
        val state = table()
        val playerId = state.players.first().id
        val (tile, wall) = state.tileWall.draw()
        val replacement: IdentifiedTile = assertNotNull(tile)

        val result = state.drawReplacementTile(playerId = playerId, tile = replacement, tileWall = wall)

        val player = result.tableState.players.first()
        assertEquals(replacement, result.tile)
        assertEquals(listOf(held, setAside, drawn), player.hand.tiles)
        assertEquals(replacement, player.hand.lastDrawn)
        assertEquals(GameAction.Draw, player.actionHistory.last())
        assertEquals(wall, result.tableState.tileWall)
        assertEquals(state.reservedWallTiles, result.tableState.reservedWallTiles)
        assertFailsWith<IllegalArgumentException> { state.drawReplacementTile(playerId = Uuid.random(), tile = replacement, tileWall = wall) }
    }

    /**
     * 建立第一位玩家持有兩張立牌與一張摸牌的桌況。
     *
     * @return 測試桌況。
     */
    private fun table(): TableState {
        val holder = FakeMahjongPlayerFactory.create(Wind.EAST).let { it.copy(hand = it.hand.copy(tiles = listOf(held, setAside), lastDrawn = drawn)) }
        return FakeRiichiTableStateFactory.create(players = listOf(holder, FakeMahjongPlayerFactory.create(Wind.SOUTH)), turnPhase = TurnPhase.AwaitingAction)
    }

    private companion object {
        /** 接收移出牌張的測試牌區。 */
        const val AREA_ID = "test:set_aside"
    }
}
