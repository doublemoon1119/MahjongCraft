package com.doublemoon1119.mahjongcraft.platform.minecraft.mod.client.automatic

/** 打開設定畫面的自動操作分類。 */
fun interface AutomaticControlSettingsOpener {
    /** 直接開啟自動操作分類，關閉後回到遊戲。 */
    fun openAutomatic()
}
