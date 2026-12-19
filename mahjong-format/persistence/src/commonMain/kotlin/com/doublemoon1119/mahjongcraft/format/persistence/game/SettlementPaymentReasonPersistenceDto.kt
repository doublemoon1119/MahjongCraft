package com.doublemoon1119.mahjongcraft.format.persistence.game

import kotlinx.serialization.SerialName
import kotlinx.serialization.Serializable

/**
 * 一位玩家因同一個原因收付分數的 persistence DTO。
 *
 * @property reasonId 完整 namespaced 原因 ID。
 * @property amount 這位玩家因這個原因增減的分數，收入為正、付出為負。
 */
@Serializable
@SerialName("settlement_payment_reason")
data class SettlementPaymentReasonPersistenceDto(
    val reasonId: String,
    val amount: Int,
)
