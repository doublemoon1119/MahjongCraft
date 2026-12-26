package com.doublemoon1119.mahjongcraft.platform.minecraft.mod.client.config.screen

/** 指令可以直接開啟的設定相關畫面。 */
enum class ClientConfigCommandTarget {
    /** 設定畫面本身。 */
    SETTINGS,

    /** 主題畫面，返回時回到設定畫面。 */
    THEMES,

    /** HUD 位置編輯器，返回時回到設定畫面。 */
    HUD_LAYOUT,
}
