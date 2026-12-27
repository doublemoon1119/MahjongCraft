package com.doublemoon1119.mahjongcraft.platform.minecraft.mod.client.render.settlement

import com.doublemoon1119.mahjongcraft.platform.minecraft.text.MinecraftMessageKeys

/** 打這一場的玩家在滑鼠模式中看到的換頁提示。 */
internal enum class SettlementContinuePrompt {
    /** 還沒表示看完，可以點擊換頁。 */
    CONTINUE,

    /** 已經看完，其他玩家還在看。只有自己看得到，不顯示人數與名稱。 */
    WAITING,
    ;

    /**
     * 提示文字的 translation key。
     *
     * @param selectable 面板上是否有可以點選查看明細的玩家。有的時候點玩家不會換頁，要說明點其他地方。
     * @return translation key。
     */
    fun translationKey(selectable: Boolean): String = when (this) {
        CONTINUE -> if (selectable) MinecraftMessageKeys.SETTLEMENT_CONTINUE_ELSEWHERE_HINT else MinecraftMessageKeys.SETTLEMENT_CONTINUE_HINT
        WAITING -> MinecraftMessageKeys.SETTLEMENT_WAITING_HINT
    }
}
