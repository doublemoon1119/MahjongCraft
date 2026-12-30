package com.doublemoon1119.mahjongcraft.format.protocol.message

import kotlinx.serialization.SerialName
import kotlinx.serialization.Serializable

/**
 * 其他玩家清單的 S2C 回覆。
 *
 * @property requestId 對應要求的識別碼。
 * @property errorCode 查詢失敗時的穩定錯誤碼。成功時為 null。
 * @property players 符合的玩家，線上玩家在前。
 */
@Serializable
@SerialName("statistics_players_response")
data class StatisticsPlayersResponseDto(
    val requestId: String,
    val errorCode: HistoryQueryErrorCodeDto?,
    val players: List<StatisticsPlayerRowDto>,
)
