package com.doublemoon1119.mahjongcraft.platform.minecraft.mod.client.loader

/**
 * 原版指令補全清單目前是否展開。各版本的 `CommandSuggestionsMixin` 讓原版的指令補全實作這個介面。
 */
interface CommandSuggestionListState {
    /**
     * 指令補全清單是否展開。
     *
     * @return 清單顯示中時為 true。
     */
    fun mahjongcraftSuggestionListVisible(): Boolean
}
