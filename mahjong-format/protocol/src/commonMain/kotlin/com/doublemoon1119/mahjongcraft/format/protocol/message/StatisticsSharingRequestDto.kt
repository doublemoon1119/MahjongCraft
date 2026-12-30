package com.doublemoon1119.mahjongcraft.format.protocol.message

import kotlinx.serialization.SerialName
import kotlinx.serialization.Serializable

/**
 * 改變自己的對局數據公開與分享狀態的 C2S 要求。玩家身分取自連線。
 *
 * @property requestId 配對非同步回覆的請求識別碼。
 * @property action 要做的動作。
 * @property conditions 分享時對方開啟後看到的條件。
 */
@Serializable
@SerialName("statistics_sharing_request")
data class StatisticsSharingRequestDto(
    val requestId: String,
    val action: StatisticsSharingActionDto,
    val conditions: StatisticsConditionsDto,
)
