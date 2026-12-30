package com.doublemoon1119.mahjongcraft.format.protocol.message

import kotlinx.serialization.SerialName
import kotlinx.serialization.Serializable

/**
 * 改變公開與分享狀態的 S2C 回覆。
 *
 * @property requestId 對應要求的識別碼。
 * @property errorCode 沒有做到時的穩定錯誤碼。成功時為 null。
 * @property sharing 動作之後的狀態。失敗時為 null。
 */
@Serializable
@SerialName("statistics_sharing_response")
data class StatisticsSharingResponseDto(
    val requestId: String,
    val errorCode: HistoryQueryErrorCodeDto?,
    val sharing: StatisticsSharingDto?,
)
