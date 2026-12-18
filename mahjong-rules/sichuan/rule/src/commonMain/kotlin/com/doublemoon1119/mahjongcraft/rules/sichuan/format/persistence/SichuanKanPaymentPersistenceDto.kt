package com.doublemoon1119.mahjongcraft.rules.sichuan.format.persistence

import kotlinx.serialization.SerialName
import kotlinx.serialization.Serializable

/**
 * 一筆槓錢的 persistence DTO。
 *
 * @property receiverId 收槓錢玩家的標準 UUID 字串。
 * @property kanTileId 槓宣告的牌的標準 UUID 字串。
 * @property paymentsByPlayerId 付款玩家的標準 UUID 字串與付出的分數。
 */
@Serializable
@SerialName("sichuan_kan_payment")
data class SichuanKanPaymentPersistenceDto(
    val receiverId: String,
    val kanTileId: String,
    val paymentsByPlayerId: Map<String, Int>,
)
