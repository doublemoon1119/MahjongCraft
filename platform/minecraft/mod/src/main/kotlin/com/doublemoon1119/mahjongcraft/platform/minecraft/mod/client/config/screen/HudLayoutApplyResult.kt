package com.doublemoon1119.mahjongcraft.platform.minecraft.mod.client.config.screen

import com.doublemoon1119.mahjongcraft.platform.minecraft.config.MinecraftClientConfigScreenKeys
import com.doublemoon1119.mahjongcraft.platform.minecraft.mod.client.handorder.ClientAutoSortHandPreferenceUpdateResult
import com.doublemoon1119.mahjongcraft.platform.minecraft.text.MinecraftMessageKeys

/**
 * 從 HUD 位置編輯器套用配置的結果。本機保存與伺服器同步分開回報。
 *
 * @property saved 配置是否已保存在本機。
 * @property failureKey 失敗訊息的翻譯鍵。沒有失敗時為 null。
 */
internal data class HudLayoutApplyResult(val saved: Boolean, val failureKey: String?) {
    companion object {
        /**
         * 沒有嘗試保存就被擋下。
         *
         * @param failureKey 說明原因的翻譯鍵。
         */
        fun blocked(failureKey: String): HudLayoutApplyResult = HudLayoutApplyResult(saved = false, failureKey = failureKey)

        /**
         * 依完整草稿的保存與同步結果建立。
         *
         * @param result 保存與同步結果。
         */
        fun of(result: ClientAutoSortHandPreferenceUpdateResult): HudLayoutApplyResult = when (result) {
            is ClientAutoSortHandPreferenceUpdateResult.SaveFailed ->
                HudLayoutApplyResult(saved = false, failureKey = MinecraftClientConfigScreenKeys.SAVE_FAILED)
            is ClientAutoSortHandPreferenceUpdateResult.SyncFailed ->
                HudLayoutApplyResult(saved = true, failureKey = MinecraftMessageKeys.AUTOMATIC_CONTROL_PREFERENCE_SYNC_FAILED)
            is ClientAutoSortHandPreferenceUpdateResult.Updated, is ClientAutoSortHandPreferenceUpdateResult.Unchanged ->
                HudLayoutApplyResult(saved = true, failureKey = null)
        }
    }
}
