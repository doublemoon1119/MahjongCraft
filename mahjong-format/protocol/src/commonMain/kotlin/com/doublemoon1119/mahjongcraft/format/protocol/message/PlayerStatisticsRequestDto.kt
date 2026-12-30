package com.doublemoon1119.mahjongcraft.format.protocol.message

import kotlinx.serialization.SerialName
import kotlinx.serialization.Serializable

/**
 * 查詢自己對局數據的 C2S 要求。玩家身分取自連線，不由要求攜帶。
 *
 * @property requestId 配對非同步回覆的請求識別碼。
 * @property ruleModuleId 要查詢的規則模組 ID。null 時查詢最近打過的規則。
 * @property humans 依真人玩家人數的篩選。
 * @property recentMatchLimit 只計算最近結束的幾場。null 時計算全部。
 */
@Serializable
@SerialName("player_statistics_request")
data class PlayerStatisticsRequestDto(
    val requestId: String,
    val ruleModuleId: String?,
    val humans: StatisticsHumanFilterDto,
    val recentMatchLimit: Int?,
)
