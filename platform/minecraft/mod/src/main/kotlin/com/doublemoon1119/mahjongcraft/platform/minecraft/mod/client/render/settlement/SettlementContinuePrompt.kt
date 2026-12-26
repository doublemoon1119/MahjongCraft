package com.doublemoon1119.mahjongcraft.platform.minecraft.mod.client.render.settlement

import com.doublemoon1119.mahjongcraft.platform.minecraft.text.MinecraftMessageKeys

/**
 * 打這一場的玩家在滑鼠模式中看到的換頁提示。
 *
 * @property translationKey 提示文字的 translation key。
 */
internal enum class SettlementContinuePrompt(val translationKey: String) {
    /** 還沒表示看完，可以點空白處。 */
    CONTINUE(MinecraftMessageKeys.SETTLEMENT_CONTINUE_HINT),

    /** 已經看完，其他玩家還在看。只有自己看得到，不顯示人數與名稱。 */
    WAITING(MinecraftMessageKeys.SETTLEMENT_WAITING_HINT),
}
