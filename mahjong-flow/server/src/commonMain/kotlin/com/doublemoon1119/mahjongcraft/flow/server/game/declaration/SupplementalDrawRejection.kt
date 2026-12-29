package com.doublemoon1119.mahjongcraft.flow.server.game.declaration

import com.doublemoon1119.mahjongcraft.flow.common.game.model.GameError
import com.doublemoon1119.mahjongcraft.flow.common.game.model.RoundDecisionBasis
import com.doublemoon1119.mahjongcraft.logic.table.SupplementalDrawReasonIds
import kotlin.uuid.Uuid

/**
 * 把補牌被拒絕的原因轉成遊戲錯誤。牌山摸完時回報 [GameError.WallExhausted]，其他原因回報 [GameError.UnsupportedAction]。
 *
 * @param gameId 牌桌識別碼。
 * @param playerId 宣告的玩家。
 * @param reasonId 拒絕的原因。
 * @param basis 判斷時讀到的對局依據。只有牌山摸完時需要。
 * @return 對應的遊戲錯誤。
 */
internal fun supplementalDrawError(gameId: Uuid, playerId: Uuid, reasonId: String, basis: RoundDecisionBasis?): GameError = if (reasonId == SupplementalDrawReasonIds.WALL_EXHAUSTED) {
    GameError.WallExhausted(gameId, checkNotNull(basis))
} else {
    GameError.UnsupportedAction(gameId, playerId, reasonId)
}
