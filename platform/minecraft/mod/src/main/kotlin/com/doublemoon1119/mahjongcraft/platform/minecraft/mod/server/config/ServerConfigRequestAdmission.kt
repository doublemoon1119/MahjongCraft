package com.doublemoon1119.mahjongcraft.platform.minecraft.mod.server.config

import com.doublemoon1119.mahjongcraft.platform.minecraft.config.ServerConfigResponseResult
import com.doublemoon1119.mahjongcraft.platform.minecraft.config.ServerConfigSetting

/** 伺服器檢查一次設定要求之後的處理方式。 */
internal sealed interface ServerConfigRequestAdmission {
    /**
     * 不修改設定，直接回覆。
     *
     * @property result 回覆的結果。
     * @property detail 失敗的原因。沒有時為空字串。
     */
    data class Replied(val result: ServerConfigResponseResult, val detail: String = "") : ServerConfigRequestAdmission

    /**
     * 修改設定。
     *
     * @property baseline 修改時根據的值，包含每一項要改的設定。
     * @property changes 要改的設定與標準的值。
     */
    data class Change(
        val baseline: Map<ServerConfigSetting, String>,
        val changes: Map<ServerConfigSetting, String>,
    ) : ServerConfigRequestAdmission
}
