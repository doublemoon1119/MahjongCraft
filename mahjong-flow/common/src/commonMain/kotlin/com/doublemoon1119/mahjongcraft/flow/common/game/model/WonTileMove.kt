package com.doublemoon1119.mahjongcraft.flow.common.game.model

import com.doublemoon1119.mahjongcraft.logic.id.NamespacedId
import kotlin.uuid.Uuid

/**
 * 和牌後本局繼續時，等和牌呈現結束後要移到贏家面前的牌。在判定本局繼續的那一筆寫入決定並保存，之後不重新推導。
 *
 * @property tileId 這次和下的牌。
 * @property winnerPlayerId 收下這張牌的贏家。
 * @property areaId 贏家放這張牌的牌區識別碼。
 */
data class WonTileMove(
    val tileId: Uuid,
    val winnerPlayerId: Uuid,
    val areaId: String,
) {
    init {
        NamespacedId.requireValid(areaId) { "Won tile area ID must be namespaced: $areaId" }
    }
}
