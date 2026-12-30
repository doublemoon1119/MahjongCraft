package com.doublemoon1119.mahjongcraft.format.protocol.message

import kotlinx.serialization.SerialName
import kotlinx.serialization.Serializable

/**
 * 查詢對局數據的 C2S 要求。查詢其他玩家時由伺服器判斷能不能查看。
 *
 * @property requestId 配對非同步回覆的請求識別碼。
 * @property playerId 要查詢的玩家 UUID。null 時查詢自己。
 * @property conditions 查詢條件。
 */
@Serializable
@SerialName("player_statistics_request")
data class PlayerStatisticsRequestDto(
    val requestId: String,
    val playerId: String?,
    val conditions: StatisticsConditionsDto,
)
