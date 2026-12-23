package com.doublemoon1119.mahjongcraft.platform.minecraft.mod.client.debug.autotest.harness

import net.minecraft.client.gui.screens.Screen

/** 這次執行中列出所有已安裝模組的畫面，由各載入器的 debug 入口在登記自動測試時放入 [current]。 */
internal interface AutotestModList {
    /**
     * 建立模組清單，但不打開。
     *
     * @param parent 打開清單的畫面。
     * @return 模組清單的畫面。
     */
    fun createList(parent: Screen): Screen

    /**
     * 建立清單中本 mod 的「設定」按鈕要打開的畫面，但不打開。
     *
     * @param list [createList] 建立的模組清單。
     * @return 設定畫面。本 mod 沒有登記設定畫面時為 null。
     */
    fun createSettings(list: Screen): Screen?

    companion object {
        /** 這次執行的模組清單。沒有時為 null，例如沒有安裝 ModMenu 的 Fabric。 */
        var current: AutotestModList? = null
    }
}
