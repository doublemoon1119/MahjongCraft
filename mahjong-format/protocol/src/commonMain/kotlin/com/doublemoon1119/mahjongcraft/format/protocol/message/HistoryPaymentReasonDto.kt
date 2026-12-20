package com.doublemoon1119.mahjongcraft.format.protocol.message

import kotlinx.serialization.SerialName
import kotlinx.serialization.Serializable

/**
 * Replay 中一位玩家因同一個原因收付分數的 DTO。
 *
 * @property reasonId 原因識別碼。
 * @property amount 這位玩家因這個原因增減的分數，收入為正、付出為負。
 */
@Serializable
@SerialName("history_payment_reason")
data class HistoryPaymentReasonDto(
    val reasonId: String,
    val amount: Int,
)
