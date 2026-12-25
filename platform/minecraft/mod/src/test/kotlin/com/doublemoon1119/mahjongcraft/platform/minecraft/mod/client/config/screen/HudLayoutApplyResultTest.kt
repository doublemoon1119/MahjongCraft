package com.doublemoon1119.mahjongcraft.platform.minecraft.mod.client.config.screen

import com.doublemoon1119.mahjongcraft.platform.minecraft.config.MinecraftClientConfigScreenKeys
import com.doublemoon1119.mahjongcraft.platform.minecraft.mod.client.config.MahjongClientConfigUpdateResult
import com.doublemoon1119.mahjongcraft.platform.minecraft.mod.client.handorder.ClientAutoSortHandPreferenceUpdateResult
import com.doublemoon1119.mahjongcraft.platform.minecraft.text.MinecraftMessageKeys
import kotlin.test.Test
import kotlin.test.assertEquals

/** 驗證 [HudLayoutApplyResult] 分開回報本機保存與伺服器同步。 */
class HudLayoutApplyResultTest {
    /** 本機保存失敗時，配置未保存，訊息也這樣說明。 */
    @Test
    fun `a failed save is reported as not saved`() {
        val failure = MahjongClientConfigUpdateResult.Failure(message = "denied", cause = IllegalStateException("denied"))

        assertEquals(
            expected = HudLayoutApplyResult(saved = false, failureKey = MinecraftClientConfigScreenKeys.SAVE_FAILED),
            actual = HudLayoutApplyResult.of(ClientAutoSortHandPreferenceUpdateResult.SaveFailed(failure)),
        )
    }

    /** 已保存但同步失敗時，配置算已保存，訊息說明同步失敗。 */
    @Test
    fun `a failed sync is reported as saved but not synchronized`() {
        assertEquals(
            expected = HudLayoutApplyResult(saved = true, failureKey = MinecraftMessageKeys.AUTOMATIC_CONTROL_PREFERENCE_SYNC_FAILED),
            actual = HudLayoutApplyResult.of(ClientAutoSortHandPreferenceUpdateResult.SyncFailed(false, IllegalStateException("offline"))),
        )
    }

    /** 成功時配置已保存，沒有失敗訊息。 */
    @Test
    fun `a successful result is saved without a failure`() {
        val applied = HudLayoutApplyResult(saved = true, failureKey = null)

        assertEquals(applied, HudLayoutApplyResult.of(ClientAutoSortHandPreferenceUpdateResult.Updated(true)))
        assertEquals(applied, HudLayoutApplyResult.of(ClientAutoSortHandPreferenceUpdateResult.Unchanged(true)))
    }
}
