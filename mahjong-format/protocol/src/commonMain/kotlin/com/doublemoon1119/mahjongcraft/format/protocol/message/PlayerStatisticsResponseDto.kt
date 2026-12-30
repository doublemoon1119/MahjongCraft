package com.doublemoon1119.mahjongcraft.format.protocol.message

import kotlinx.serialization.SerialName
import kotlinx.serialization.Serializable

/**
 * 一位玩家的對局數據的 S2C 回覆。
 *
 * @property requestId 對應要求的識別碼。
 * @property errorCode 查詢失敗時的穩定錯誤碼。成功時為 null。
 * @property playerName 這位玩家的名稱。查詢失敗時為 null。
 * @property access 可以查看的理由。查詢失敗時為 null。
 * @property playedRuleModuleIds 打完過對局的規則模組 ID，最近打過的在前。
 * @property ruleModuleId [statistics] 所屬的規則模組 ID。沒有打完過任何對局或查詢失敗時為 null。
 * @property statistics 符合條件的對局數據。沒有打完過任何對局或查詢失敗時為 null。
 * @property importInProgress 是否正在由牌譜補算過去的對局，此時的對局數據還不完整。
 * @property recordingEnabled 伺服器目前是否記錄新的對局。
 * @property sharing 自己的公開與分享狀態。查詢其他玩家，或這個世界沒有開放給其他玩家時為 null。
 */
@Serializable
@SerialName("player_statistics_response")
data class PlayerStatisticsResponseDto(
    val requestId: String,
    val errorCode: HistoryQueryErrorCodeDto?,
    val playerName: String?,
    val access: StatisticsAccessDto?,
    val playedRuleModuleIds: List<String>,
    val ruleModuleId: String?,
    val statistics: PlayerStatisticsDto?,
    val importInProgress: Boolean,
    val recordingEnabled: Boolean,
    val sharing: StatisticsSharingDto?,
)
