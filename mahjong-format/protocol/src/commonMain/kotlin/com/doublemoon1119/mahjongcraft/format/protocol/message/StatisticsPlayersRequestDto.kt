package com.doublemoon1119.mahjongcraft.format.protocol.message

import kotlinx.serialization.SerialName
import kotlinx.serialization.Serializable

/**
 * 尋找可以查看對局數據的其他玩家的 C2S 要求。
 *
 * @property requestId 配對非同步回覆的請求識別碼。
 * @property nameQuery 玩家名稱的一部分。空白時只列出線上玩家。
 */
@Serializable
@SerialName("statistics_players_request")
data class StatisticsPlayersRequestDto(
    val requestId: String,
    val nameQuery: String,
)
