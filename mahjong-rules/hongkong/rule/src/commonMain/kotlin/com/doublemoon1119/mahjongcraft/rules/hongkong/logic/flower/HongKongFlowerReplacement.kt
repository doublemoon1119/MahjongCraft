package com.doublemoon1119.mahjongcraft.rules.hongkong.logic.flower

import com.doublemoon1119.mahjongcraft.logic.base.IdentifiedTile
import com.doublemoon1119.mahjongcraft.logic.table.PlayerDraw
import com.doublemoon1119.mahjongcraft.logic.table.TableState
import com.doublemoon1119.mahjongcraft.logic.table.TileReplacementRounds
import com.doublemoon1119.mahjongcraft.logic.table.drawReplacementTile
import com.doublemoon1119.mahjongcraft.logic.table.revealTileToArea
import com.doublemoon1119.mahjongcraft.rules.hongkong.logic.action.HONG_KONG_REVEAL_FLOWER_ACTION
import com.doublemoon1119.mahjongcraft.rules.hongkong.logic.config.HongKongPlayerTileAreaIds
import com.doublemoon1119.mahjongcraft.rules.hongkong.logic.tile.HongKongTileTypes
import com.doublemoon1119.mahjongcraft.rules.hongkong.logic.wall.HongKongReplacementWall
import kotlin.uuid.Uuid

/**
 * 香港麻將亮出花牌與從牌牆尾端補牌的方式。
 *
 * 可以花糊的玩家亮出第七或第八張花牌後，在補牌之前暫停，等待他決定是否花糊。
 *
 * @property askedPlayerId 這次補花可以花糊的玩家。開局補花時只有莊家，其他人要等到第一次摸牌前才詢問。牌局中是摸牌的玩家。
 */
class HongKongFlowerReplacement(private val askedPlayerId: Uuid) : TileReplacementRounds.Rules<Unit> {
    override fun isSetAside(tile: IdentifiedTile): Boolean = HongKongTileTypes.isFlower(tile.tile)

    override fun setAside(tableState: TableState, playerId: Uuid, tile: IdentifiedTile): TableState = requireNotNull(reveal(tableState, playerId, tile)) {
        "Selected flower could not be revealed"
    }

    /** 補到的牌放在摸牌位，摸牌位原有的牌併入立牌。 */
    override fun replace(
        tableState: TableState,
        playerId: Uuid,
        replacementsRemaining: Int,
    ): PlayerDraw? {
        val drawn = HongKongReplacementWall.draw(tableState, replacementsDue = replacementsRemaining)
        val tile = drawn.tile ?: return null
        return tableState.drawReplacementTile(playerId = playerId, tile = tile, tileWall = drawn.wall)
    }

    override fun pauseAfterSetAside(tableState: TableState, playerId: Uuid, tiles: List<IdentifiedTile>): Unit? = Unit.takeIf { playerId == askedPlayerId && canWin(tableState, playerId) }

    /** 不需要指定玩家的補花操作。 */
    companion object {
        /** 可以花糊的最少花牌張數。 */
        private const val MINIMUM_FLOWERS_TO_WIN: Int = 7

        /**
         * 判斷玩家亮出的花牌是否足夠花糊。
         *
         * @param tableState 花牌已亮出的桌況。
         * @param playerId 玩家。
         * @return 有七張或八張花牌時為 true。
         */
        fun canWin(tableState: TableState, playerId: Uuid): Boolean = flowersOf(tableState, playerId).size >= MINIMUM_FLOWERS_TO_WIN

        /**
         * 取得玩家已亮出的花牌。
         *
         * @param tableState 目前桌況。
         * @param playerId 玩家。
         * @return 依亮出順序排列的花牌。
         */
        fun flowersOf(tableState: TableState, playerId: Uuid): List<IdentifiedTile> = tableState.players.first { it.id == playerId }
            .tileAreas[HongKongPlayerTileAreaIds.FLOWERS]
            ?.tiles
            .orEmpty()

        /**
         * 亮出玩家手中的花牌，尚不補牌。
         *
         * @param tableState 亮出前的桌況。
         * @param playerId 持有花牌的玩家。
         * @param flower 要亮出的花牌。
         * @return 亮出後的桌況。不是花牌，或牌不在這位玩家手中時為 null。
         */
        fun reveal(tableState: TableState, playerId: Uuid, flower: IdentifiedTile): TableState? {
            if (!HongKongTileTypes.isFlower(flower.tile)) return null
            return tableState.revealTileToArea(playerId, flower, HongKongPlayerTileAreaIds.FLOWERS, HONG_KONG_REVEAL_FLOWER_ACTION)
        }
    }
}
