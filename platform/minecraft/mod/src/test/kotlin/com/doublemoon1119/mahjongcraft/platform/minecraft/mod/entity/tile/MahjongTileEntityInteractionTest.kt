package com.doublemoon1119.mahjongcraft.platform.minecraft.mod.entity.tile

import com.doublemoon1119.mahjongcraft.flow.common.game.model.Game
import com.doublemoon1119.mahjongcraft.flow.common.game.model.GameFlowConfig
import com.doublemoon1119.mahjongcraft.logic.base.Hand
import com.doublemoon1119.mahjongcraft.logic.base.IdentifiedTile
import com.doublemoon1119.mahjongcraft.logic.base.Tile
import com.doublemoon1119.mahjongcraft.testing.logic.table.FakeMahjongPlayerFactory
import com.doublemoon1119.mahjongcraft.testing.logic.table.FakeTableStateFactory
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.uuid.Uuid

/** 受牌局管理的牌被右鍵時，送出指令之前的場次與手牌判斷。 */
class MahjongTileEntityInteractionTest {
    /** 互動的玩家。 */
    private val playerId = Uuid.random()

    /** 玩家手上的牌。 */
    private val handTile = IdentifiedTile(Uuid.random(), Tile.Honor.Red)

    /** 場地目前的對局。 */
    private val game = Game(
        tableState = FakeTableStateFactory.create(
            players = listOf(
                FakeMahjongPlayerFactory.create(id = playerId, hand = Hand(tiles = listOf(handTile))),
                FakeMahjongPlayerFactory.create(),
            ),
        ),
        flowConfig = GameFlowConfig(),
    )

    /** 牌屬於別的場次，或場地沒有對局時：回報桌況已改變，不送出。 */
    @Test
    fun `a tile from another match or a venue without a game reports a changed table`() {
        assertEquals(ManagedTileInteraction.TableChanged, ManagedTileInteraction.decide(game, Uuid.random(), playerId, handTile.id))
        assertEquals(ManagedTileInteraction.TableChanged, ManagedTileInteraction.decide(null, game.matchId, playerId, handTile.id))
    }

    /** 同一場但不是這位玩家的手牌：回報操作不合法。 */
    @Test
    fun `a tile that is not the player's hand tile is rejected`() {
        assertEquals(ManagedTileInteraction.NotOwnHandTile, ManagedTileInteraction.decide(game, game.matchId, playerId, Uuid.random()))
        assertEquals(ManagedTileInteraction.NotOwnHandTile, ManagedTileInteraction.decide(game, game.matchId, Uuid.random(), handTile.id))
    }

    /** 同一場、玩家自己的手牌：以這張牌與這一場送出。 */
    @Test
    fun `the player's own hand tile of the current match is dispatched`() {
        assertEquals(
            expected = ManagedTileInteraction.Dispatch(tileId = handTile.id, matchId = game.matchId),
            actual = ManagedTileInteraction.decide(game, game.matchId, playerId, handTile.id),
        )
    }
}
