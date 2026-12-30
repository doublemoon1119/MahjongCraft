package com.doublemoon1119.mahjongcraft.format.protocol.message

import kotlinx.serialization.SerialName
import kotlinx.serialization.Serializable

/**
 * 對局數據的查詢條件。
 *
 * @property ruleModuleId 規則模組 ID。null 時查詢最近打過的規則。
 * @property humans 依真人玩家人數的篩選。
 * @property recentMatchLimit 只計算最近結束的幾場。null 時計算全部。
 */
@Serializable
@SerialName("statistics_conditions")
data class StatisticsConditionsDto(
    val ruleModuleId: String?,
    val humans: StatisticsHumanFilterDto,
    val recentMatchLimit: Int?,
)
