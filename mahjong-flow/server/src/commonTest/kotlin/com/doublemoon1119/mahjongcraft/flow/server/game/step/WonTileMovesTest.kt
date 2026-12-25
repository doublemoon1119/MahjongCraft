package com.doublemoon1119.mahjongcraft.flow.server.game.step

import com.doublemoon1119.mahjongcraft.flow.common.game.model.WonTileMove
import com.doublemoon1119.mahjongcraft.logic.base.Hand
import com.doublemoon1119.mahjongcraft.logic.base.IdentifiedTile
import com.doublemoon1119.mahjongcraft.logic.base.Tile
import com.doublemoon1119.mahjongcraft.logic.base.Wind
import com.doublemoon1119.mahjongcraft.logic.table.MahjongPlayer
import com.doublemoon1119.mahjongcraft.logic.table.TableState
import com.doublemoon1119.mahjongcraft.testing.logic.base.FakeIdentifiedTileFactory
import com.doublemoon1119.mahjongcraft.testing.logic.table.FakeMahjongPlayerFactory
import com.doublemoon1119.mahjongcraft.testing.logic.table.FakeTableStateFactory
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNotNull
import kotlin.test.assertNull

/** 和牌後本局繼續時，和牌張的收下者與移動。 */
class WonTileMovesTest {
    /** 自摸的牌從摸牌位移到自己面前，立牌不變；已經離開這一局的贏家也一樣。 */
    @Test
    fun `a self drawn tile moves from the drawn slot to the winner`() {
        val won = tile()
        listOf(false, true).forEach { finished ->
            val base = table().edit(1) { it.copy(hand = Hand(tiles = listOf(tile()), lastDrawn = won)) }
            val state = if (finished) base.copy(finishedPlayerIds = setOf(base.players[1].id)) else base

            val moved = state.moveWon(won, 1)

            assertNull(moved.players[1].hand.lastDrawn)
            assertEquals(state.players[1].hand.tiles, moved.players[1].hand.tiles)
            assertEquals(listOf(won), moved.wonTiles(1))
        }
    }

    /** 榮和的牌移到贏家面前，牌河留下已取走的紀錄，打牌順序不變。 */
    @Test
    fun `a claimed discard moves to the winner and stays in the river as taken`() {
        val won = tile()
        val state = table().discard(0, tile()).discard(0, won)

        val moved = state.moveWon(won, 2)

        assertEquals(listOf(won), moved.wonTiles(2))
        assertEquals(listOf(false, true), moved.players[0].discardPile.entries.map { it.isTaken })
        assertEquals(state.discardOrder, moved.discardOrder)
    }

    /** 多人和同一張牌時，牌只放在從被和的玩家下家起算的第一位贏家面前，不是座位編號最小的贏家。 */
    @Test
    fun `several winners share one tile in front of the first winner after the holder`() {
        val won = tile()

        val moved = table().discard(2, won).moveWon(won, 0, 1, 3)

        assertEquals(listOf(emptyList(), emptyList(), emptyList(), listOf(won)), moved.players.indices.map { moved.wonTiles(it) })
    }

    /** 之後再和的牌接在原本的牌後面，之前的牌不動。已經移走的牌再移一次不會改變。 */
    @Test
    fun `earlier won tiles stay in place and later ones follow`() {
        val first = tile()
        val second = tile()
        val once = table().discard(0, first).moveWon(first, 1)
        assertEquals(once, once.withWonTileMoved(WonTileMove(first.id, once.players[1].id, AREA)))

        val twice = once.discard(2, second).moveWon(second, 1)

        assertEquals(listOf(first, second), twice.wonTiles(1))
    }

    /** 和的牌在別的移出牌區時（例如補花），只移走那一張，其餘的牌留在原區。 */
    @Test
    fun `a tile won from another set aside area leaves that area`() {
        val won = tile()
        val kept = tile()
        val state = table().edit(0) { it.copy(tileAreas = it.tileAreas.withArea(OTHER_AREA, listOf(kept, won))) }

        val moved = state.moveWon(won, 1)

        assertEquals(listOf(kept), moved.players[0].tileAreas[OTHER_AREA]?.tiles)
        assertEquals(listOf(won), moved.wonTiles(1))
    }

    /** 牌不在桌上，或牌河中的牌已被取走、不是最後一張時，不移動。 */
    @Test
    fun `a tile that cannot be taken is not moved`() {
        val covered = tile()
        val taken = tile()
        val state = table().discard(0, covered).discard(0, tile()).discard(1, taken).edit(1) { it.copy(discardPile = it.discardPile.takeLast()) }

        listOf(covered, taken, tile()).forEach { target ->
            assertNull(state.wonTileMove(target.id, setOf(state.players[2].id), AREA))
            assertEquals(state, state.withWonTileMoved(WonTileMove(target.id, state.players[2].id, AREA)))
        }
    }

    /** 由指定座位的贏家和下一張牌並移牌。 */
    private fun TableState.moveWon(tile: IdentifiedTile, vararg winnerSeats: Int): TableState = withWonTileMoved(
        move = assertNotNull(wonTileMove(tile.id, winnerSeats.mapTo(mutableSetOf()) { players[it].id }, AREA)),
    )

    /** 指定座位的玩家面前的和牌張。 */
    private fun TableState.wonTiles(seat: Int): List<IdentifiedTile> = players[seat].tileAreas[AREA]?.tiles.orEmpty()

    /** 指定座位的玩家打出一張牌。 */
    private fun TableState.discard(seat: Int, tile: IdentifiedTile): TableState = copy(
        players = players.mapIndexed { index, player -> if (index == seat) player.copy(discardPile = player.discardPile.discardTile(tile)) else player },
        discardOrder = discardOrder + tile.id,
    )

    /** 改寫指定座位的玩家。 */
    private fun TableState.edit(seat: Int, transform: (MahjongPlayer) -> MahjongPlayer): TableState = copy(
        players = players.mapIndexed { index, player -> if (index == seat) transform(player) else player },
    )

    /** 四人桌。 */
    private fun table(): TableState = FakeTableStateFactory.create(players = Wind.entries.map { FakeMahjongPlayerFactory.create(it) })

    /** 一張新的牌。 */
    private fun tile(): IdentifiedTile = FakeIdentifiedTileFactory.create(Tile.Numeric(Tile.Suit.Dot, 5))

    private companion object {
        /** 測試用的和牌張牌區。 */
        const val AREA = "test:won_tiles"

        /** 測試用的另一個移出牌區。 */
        const val OTHER_AREA = "test:flowers"
    }
}
