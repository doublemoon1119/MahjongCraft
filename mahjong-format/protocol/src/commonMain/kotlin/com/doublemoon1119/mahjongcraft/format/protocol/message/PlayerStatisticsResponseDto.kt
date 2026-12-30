package com.doublemoon1119.mahjongcraft.format.protocol.message

import kotlinx.serialization.SerialName
import kotlinx.serialization.Serializable

/**
 * 自己對局數據的 S2C 回覆。
 *
 * @property requestId 對應要求的識別碼。
 * @property errorCode 查詢失敗時的穩定錯誤碼。成功時為 null。
 * @property playedRuleModuleIds 打完過對局的規則模組 ID，最近打過的在前。
 * @property ruleModuleId [statistics] 所屬的規則模組 ID。沒有打完過任何對局或查詢失敗時為 null。
 * @property statistics 符合條件的對局數據。沒有打完過任何對局或查詢失敗時為 null。
 * @property importInProgress 是否正在由牌譜補算過去的對局，此時的對局數據還不完整。
 */
@Serializable
@SerialName("player_statistics_response")
data class PlayerStatisticsResponseDto(
    val requestId: String,
    val errorCode: HistoryQueryErrorCodeDto?,
    val playedRuleModuleIds: List<String>,
    val ruleModuleId: String?,
    val statistics: PlayerStatisticsDto?,
    val importInProgress: Boolean,
)
