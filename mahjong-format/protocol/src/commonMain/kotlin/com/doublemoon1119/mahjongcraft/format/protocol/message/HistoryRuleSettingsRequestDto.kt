package com.doublemoon1119.mahjongcraft.format.protocol.message

import kotlinx.serialization.SerialName
import kotlinx.serialization.Serializable

/**
 * 單場歷史規則設定查詢的 C2S 請求。
 *
 *
 * @property requestId 配對非同步回覆的請求識別碼。
 * @property matchId 要查詢的對局識別碼。
 * @property scope 要查詢的資料範圍。
 */
@Serializable
@SerialName("history_rule_settings_request")
data class HistoryRuleSettingsRequestDto(
    val requestId: String,
    val matchId: String,
    val scope: HistoryQueryScopeDto,
)
