package com.doublemoon1119.mahjongcraft.platform.minecraft.mod.client.mousemode

import net.minecraft.client.KeyMapping
import net.minecraft.client.gui.screens.Screen

/** 滑鼠模式開啟完整客戶端設定的方式，由設定畫面提供。 */
interface MouseModeSettingsOpener {
    /** 開啟客戶端設定的按鍵。 */
    val openKey: KeyMapping

    /**
     * 立即開啟客戶端設定，返回時回到 [returnScreen]。
     *
     * @param returnScreen 開啟設定的畫面。
     */
    fun openFrom(returnScreen: Screen)
}
