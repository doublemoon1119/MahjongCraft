package com.doublemoon1119.mahjongcraft.logic.table

import com.doublemoon1119.mahjongcraft.logic.base.GameAction
import com.doublemoon1119.mahjongcraft.logic.base.IdentifiedTile
import kotlin.uuid.Uuid

/**
 * 把玩家手中的一張牌公開移到他的獨立牌區並記錄動作，尚不補牌，例如亮出花牌。
 *
 * 移出的是立牌時，摸牌位的牌留在摸牌位。
 *
 * @param playerId 持有這張牌的玩家。
 * @param tile 要移出的牌。
 * @param areaId 接收這張牌的牌區識別碼。
 * @param action 記錄在玩家身上的動作。
 * @return 移出後的桌況。牌不在這位玩家手中時為 null。
 */
fun TableState.revealTileToArea(playerId: Uuid, tile: IdentifiedTile, areaId: String, action: GameAction): TableState? {
    val player = players.firstOrNull { it.id == playerId } ?: return null
    val hand = player.hand
    if (tile !in hand.standingTiles) return null
    val updated = player.copy(
        hand = hand.copy(
            tiles = hand.tiles.filterNot { it.id == tile.id },
            lastDrawn = hand.lastDrawn?.takeUnless { it.id == tile.id },
        ),
        tileAreas = player.tileAreas.withArea(areaId, player.tileAreas[areaId]?.tiles.orEmpty() + tile),
    ).recordAction(action)
    return copy(
        players = players.map { if (it.id == playerId) updated else it },
        publicTileEvidenceIds = publicTileEvidenceIds + tile.id,
    )
}

/**
 * 把補到的牌放進玩家的摸牌位並記錄摸牌，摸牌位原有的牌併入立牌。實體牌牆只留下仍在牆上的牌。
 *
 * 補牌從哪裡取得、取走後剩下哪些牌由規則決定。
 *
 * @param playerId 補牌的玩家，必須在桌上。
 * @param tile 補到的牌。
 * @param tileWall 取走補牌後的牌牆。
 * @param reservedWallTiles 取走補牌後的保留區。
 * @return 補牌的結果。
 */
fun TableState.drawReplacementTile(
    playerId: Uuid,
    tile: IdentifiedTile,
    tileWall: TileWall,
    reservedWallTiles: List<IdentifiedTile> = this.reservedWallTiles,
): PlayerDraw {
    require(players.any { it.id == playerId }) { "Replacement player must be at the table" }
    val remainingWallTileIds = (tileWall.getAllTiles() + reservedWallTiles).mapTo(mutableSetOf()) { it.id }
    return PlayerDraw(
        tableState = copy(
            players = players.map { player ->
                if (player.id == playerId) {
                    player.copy(hand = player.hand.copy(tiles = player.hand.standingTiles, lastDrawn = tile)).recordAction(GameAction.Draw)
                } else {
                    player
                }
            },
            tileWall = tileWall,
            reservedWallTiles = reservedWallTiles,
            physicalWallLayout = physicalWallLayout?.retainOnly(remainingWallTileIds),
        ),
        tile = tile,
    )
}
