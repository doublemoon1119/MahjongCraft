package com.doublemoon1119.mahjongcraft.rules.sichuan.logic.component

import kotlin.uuid.Uuid

/**
 * 這一局收到的一筆槓錢，供呼叫轉移與流局退槓錢使用。
 *
 * @property receiverId 收槓錢的玩家。
 * @property kanTileId 這次槓宣告的牌。
 * @property paymentsByPlayerId 各付款者付出的分數，皆為正數。
 */
data class SichuanKanPayment(
    val receiverId: Uuid,
    val kanTileId: Uuid,
    val paymentsByPlayerId: Map<Uuid, Int>,
) {
    init {
        require(paymentsByPlayerId.isNotEmpty() && paymentsByPlayerId.values.all { it > 0 }) { "A kan payment needs positive payments" }
        require(receiverId !in paymentsByPlayerId) { "A player cannot pay their own kan" }
    }

    /** 這筆槓錢的總額。 */
    val total: Int get() = paymentsByPlayerId.values.sum()
}
