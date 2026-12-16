package com.doublemoon1119.mahjongcraft.platform.minecraft.mod.entity.tile

import com.doublemoon1119.mahjongcraft.flow.common.game.model.Game
import kotlin.uuid.Uuid

/** 玩家右鍵一張受牌局管理的牌時，在送出指令之前的判斷結果。 */
internal sealed interface ManagedTileInteraction {
    /** 牌屬於已經結束或換掉的那一場，或場地已沒有對局：回報桌況已改變。 */
    data object TableChanged : ManagedTileInteraction

    /** 牌不是這位玩家目前的手牌：回報操作不合法。 */
    data object NotOwnHandTile : ManagedTileInteraction

    /**
     * 送出手牌互動。
     *
     * @property tileId 牌 ID。
     * @property matchId 牌所屬的場次。
     */
    data class Dispatch(val tileId: Uuid, val matchId: Uuid) : ManagedTileInteraction

    companion object {
        /**
         * 依場地目前的對局判斷這次互動。
         *
         * @param game 場地目前的對局；沒有對局時為 null。
         * @param matchId 牌所屬的場次。
         * @param playerId 互動的玩家。
         * @param tileId 牌 ID。
         * @return 判斷結果。
         */
        fun decide(game: Game?, matchId: Uuid, playerId: Uuid, tileId: Uuid): ManagedTileInteraction {
            if (game?.matchId != matchId) return TableChanged
            val isOwnHandTile = game.tableState
                .players
                .firstOrNull { it.id == playerId }
                ?.hand
                ?.standingTiles
                ?.any { it.id == tileId } == true
            return if (isOwnHandTile) Dispatch(tileId, matchId) else NotOwnHandTile
        }
    }
}
