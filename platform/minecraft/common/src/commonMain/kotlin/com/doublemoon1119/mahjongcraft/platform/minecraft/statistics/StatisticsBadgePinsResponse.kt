package com.doublemoon1119.mahjongcraft.platform.minecraft.statistics

import com.doublemoon1119.mahjongcraft.format.protocol.message.HistoryQueryErrorCodeDto
import kotlinx.serialization.Serializable

/**
 * 改變釘選徽章的 S2C 回覆。
 *
 * @property requestId 對應要求的識別碼。
 * @property errorCode 沒有做到時的穩定錯誤碼。成功時為 null。
 * @property pinnedIds 保存的順序。失敗時為 null。
 */
@Serializable
data class StatisticsBadgePinsResponse(
    val requestId: String,
    val errorCode: HistoryQueryErrorCodeDto?,
    val pinnedIds: List<String>?,
)
