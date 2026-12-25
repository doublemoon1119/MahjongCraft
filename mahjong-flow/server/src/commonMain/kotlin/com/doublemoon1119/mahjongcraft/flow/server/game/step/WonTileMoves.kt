package com.doublemoon1119.mahjongcraft.flow.server.game.step

import com.doublemoon1119.mahjongcraft.flow.common.game.model.WonTileMove
import com.doublemoon1119.mahjongcraft.logic.base.IdentifiedTile
import com.doublemoon1119.mahjongcraft.logic.table.MahjongPlayer
import com.doublemoon1119.mahjongcraft.logic.table.TableState
import kotlin.uuid.Uuid

/**
 * 決定 [tileId] 這張和下的牌要移到哪一位贏家面前。
 *
 * 牌在其中一位贏家那裡時留給他，否則給從持有者下家起算的第一位贏家。
 *
 * @receiver 和牌結算後的桌況。
 * @param tileId 這次和下的牌。
 * @param winnerPlayerIds 這次一起成立的所有贏家。
 * @param areaId 贏家放和牌張的牌區識別碼。
 * @return 要移動的牌。牌不在任何玩家的手牌、牌河最後一張或移出牌區時為 null。
 */
internal fun TableState.wonTileMove(tileId: Uuid, winnerPlayerIds: Set<Uuid>, areaId: String): WonTileMove? {
    val holderId = players.firstOrNull { it.withoutTile(tileId) != null }?.id ?: return null
    val receiverId = if (holderId in winnerPlayerIds) holderId else playersInTurnOrderFrom(holderId, winnerPlayerIds).first()
    return WonTileMove(tileId = tileId, winnerPlayerId = receiverId, areaId = areaId)
}

/**
 * 把 [move] 的牌從目前的位置移到贏家的牌區，接在區域內原有的牌之後。
 *
 * @receiver 移牌前的桌況。
 * @param move 要移動的牌。
 * @return 移牌後的桌況。牌已不在可以移走的位置時原樣回傳。
 */
internal fun TableState.withWonTileMoved(move: WonTileMove): TableState {
    val (holder, tile) = players.firstNotNullOfOrNull { it.withoutTile(move.tileId) } ?: return this
    val removed = players.map { if (it.id == holder.id) holder else it }
    return copy(
        players = removed.map { player ->
            if (player.id != move.winnerPlayerId) return@map player
            player.copy(tileAreas = player.tileAreas.withArea(move.areaId, player.tileAreas[move.areaId]?.tiles.orEmpty() + tile))
        },
    )
}

/**
 * 從手牌、牌河最後一張還沒被取走的牌，或移出牌區拿走一張牌。從牌河拿走時留下已取走的紀錄。
 *
 * @receiver 可能持有這張牌的玩家。
 * @param tileId 要拿走的牌。
 * @return 拿走後的玩家與那張牌。玩家沒有可以拿走的這張牌時為 null。
 */
private fun MahjongPlayer.withoutTile(tileId: Uuid): Pair<MahjongPlayer, IdentifiedTile>? {
    hand.discardById(tileId)?.let { return copy(hand = it.hand) to it.tile }
    discardPile.entries.lastOrNull()?.takeIf { it.tile.id == tileId && !it.isTaken }?.let { return copy(discardPile = discardPile.takeLast()) to it.tile }
    val area = tileAreas.areas.firstOrNull { area -> area.tiles.any { it.id == tileId } } ?: return null
    return copy(tileAreas = tileAreas.withArea(area.id, area.tiles.filterNot { it.id == tileId })) to area.tiles.first { it.id == tileId }
}
