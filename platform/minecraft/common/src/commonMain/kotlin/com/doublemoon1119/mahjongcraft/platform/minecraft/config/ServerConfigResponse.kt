package com.doublemoon1119.mahjongcraft.platform.minecraft.config

import kotlinx.serialization.Serializable

/**
 * 伺服器對 [ServerConfigRequest] 的回覆。
 *
 * @property requestId 對應要求的識別碼。
 * @property result 處理結果。
 * @property values 處理後生效的全部值，以 [ServerConfigSetting.id] 為鍵。沒有權限時為空。
 * @property ruleModuleIds 伺服器可以開放的規則模組 ID。沒有權限時為空。
 * @property detail 失敗的原因。沒有失敗時為空字串。
 */
@Serializable
data class ServerConfigResponse(
    val requestId: String,
    val result: ServerConfigResponseResult,
    val values: Map<String, String>,
    val ruleModuleIds: List<String>,
    val detail: String,
)
