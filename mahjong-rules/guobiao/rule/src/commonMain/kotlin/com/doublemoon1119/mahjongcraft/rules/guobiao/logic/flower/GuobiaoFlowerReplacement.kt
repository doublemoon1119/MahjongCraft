package com.doublemoon1119.mahjongcraft.rules.guobiao.logic.flower

import com.doublemoon1119.mahjongcraft.logic.base.GameAction
import com.doublemoon1119.mahjongcraft.logic.base.IdentifiedTile
import com.doublemoon1119.mahjongcraft.logic.table.PlayerDraw
import com.doublemoon1119.mahjongcraft.logic.table.TableState
import com.doublemoon1119.mahjongcraft.logic.table.TileReplacementRounds
import com.doublemoon1119.mahjongcraft.rules.guobiao.logic.action.GUOBIAO_REVEAL_FLOWER_ACTION
import com.doublemoon1119.mahjongcraft.rules.guobiao.logic.config.GuobiaoPlayerTileAreaIds
import com.doublemoon1119.mahjongcraft.rules.guobiao.logic.tile.GuobiaoTileTypes
import com.doublemoon1119.mahjongcraft.rules.guobiao.logic.wall.GuobiaoReplacementWall
import kotlin.uuid.Uuid

/** 國標麻將亮出花牌與從牌牆尾端補牌的方式。補花途中不會暫停。 */
object GuobiaoFlowerReplacement : TileReplacementRounds.Rules<Nothing> {
    override fun isSetAside(tile: IdentifiedTile): Boolean = GuobiaoTileTypes.isFlower(tile.tile)

    override fun setAside(tableState: TableState, playerId: Uuid, tile: IdentifiedTile): TableState = requireNotNull(reveal(tableState, playerId, tile)) {
        "Selected flower could not be revealed"
    }

    /**
     * 亮出玩家手中的花牌，尚不補牌。
     *
     * @param tableState 亮出前的桌況。
     * @param playerId 持有花牌的玩家。
     * @param flower 要亮出的花牌。
     * @return 亮出後的桌況。不是花牌，或牌不在這位玩家手中時為 null。
     */
    fun reveal(tableState: TableState, playerId: Uuid, flower: IdentifiedTile): TableState? {
        val player = tableState.players.firstOrNull { it.id == playerId } ?: return null
        if (!isSetAside(flower) || flower !in player.hand.standingTiles) return null
        val flowers = player.tileAreas[GuobiaoPlayerTileAreaIds.FLOWERS]?.tiles.orEmpty() + flower
        val updated = player.copy(
            hand = player.hand.copy(
                tiles = player.hand.tiles.filterNot { it.id == flower.id },
                lastDrawn = player.hand.lastDrawn?.takeUnless { it.id == flower.id },
            ),
            tileAreas = player.tileAreas.withArea(GuobiaoPlayerTileAreaIds.FLOWERS, flowers),
        ).recordAction(GUOBIAO_REVEAL_FLOWER_ACTION)
        return tableState.copy(
            players = tableState.players.map { if (it.id == playerId) updated else it },
            publicTileEvidenceIds = tableState.publicTileEvidenceIds + flower.id,
        )
    }

    /** 補到的牌放在摸牌位，摸牌位原有的牌併入立牌。 */
    override fun replace(
        tableState: TableState,
        playerId: Uuid,
        replacementsRemaining: Int,
    ): PlayerDraw? {
        val drawn = GuobiaoReplacementWall.draw(tableState, replacementsDue = replacementsRemaining)
        val tile = drawn.tile ?: return null
        val updated = tableState.copy(
            players = tableState.players.map { player ->
                if (player.id == playerId) {
                    player.copy(hand = player.hand.copy(tiles = player.hand.tiles + listOfNotNull(player.hand.lastDrawn), lastDrawn = tile))
                        .recordAction(GameAction.Draw)
                } else {
                    player
                }
            },
            tileWall = drawn.wall,
            physicalWallLayout = tableState.physicalWallLayout?.retainOnly(drawn.wall.getAllTiles().mapTo(mutableSetOf()) { it.id }),
        )
        return PlayerDraw(tableState = updated, tile = tile)
    }
}
