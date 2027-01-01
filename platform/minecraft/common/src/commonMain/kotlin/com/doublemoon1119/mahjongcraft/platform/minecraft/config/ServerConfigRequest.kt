package com.doublemoon1119.mahjongcraft.platform.minecraft.config

import kotlinx.serialization.Serializable

/**
 * 讀取或修改伺服器設定的 C2S 要求。能不能使用由伺服器依連線的玩家判斷。
 *
 * @property requestId 配對非同步回覆的請求識別碼。
 * @property baseline 修改時根據的值，以 [ServerConfigSetting.id] 為鍵。伺服器目前的值不同時不修改。
 * @property changes 要改的值，以 [ServerConfigSetting.id] 為鍵。空的代表只讀取。
 * @property confirmed 是否已確認會刪除牌譜或停止記錄的修改。
 */
@Serializable
data class ServerConfigRequest(
    val requestId: String,
    val baseline: Map<String, String>,
    val changes: Map<String, String>,
    val confirmed: Boolean,
) {
    /** 要求與回覆的大小限制。 */
    companion object {
        /** 包含 JSON 包裝的線路大小上限。 */
        const val MAX_BYTES: Int = 64 * 1024
    }
}
