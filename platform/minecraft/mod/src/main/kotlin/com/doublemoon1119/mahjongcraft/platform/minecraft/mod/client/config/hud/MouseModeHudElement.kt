package com.doublemoon1119.mahjongcraft.platform.minecraft.mod.client.config.hud

import com.doublemoon1119.mahjongcraft.platform.minecraft.config.MinecraftClientConfigScreenKeys

/**
 * 滑鼠模式中可以調整位置的 HUD。
 *
 * @property translationKey 名稱的翻譯鍵。
 */
enum class MouseModeHudElement(val translationKey: String) {
    /** 本局資訊。 */
    ROUND_INFO(MinecraftClientConfigScreenKeys.HUD_LAYOUT_ROUND_INFO),

    /** 自動操作清單。 */
    AUTOMATIC_CONTROL(MinecraftClientConfigScreenKeys.HUD_LAYOUT_AUTOMATIC_CONTROL_STATUS),

    /** 對面那一家的資訊。 */
    PLAYER_ACROSS(MinecraftClientConfigScreenKeys.HUD_LAYOUT_PLAYER_ACROSS),

    /** 左邊那一家的資訊。 */
    PLAYER_LEFT(MinecraftClientConfigScreenKeys.HUD_LAYOUT_PLAYER_LEFT),

    /** 右邊那一家的資訊。 */
    PLAYER_RIGHT(MinecraftClientConfigScreenKeys.HUD_LAYOUT_PLAYER_RIGHT),

    /** 自己的資訊。 */
    PLAYER_SELF(MinecraftClientConfigScreenKeys.HUD_LAYOUT_PLAYER_SELF),

    /** 操作按鈕。 */
    ACTIONS(MinecraftClientConfigScreenKeys.HUD_LAYOUT_ACTIONS),

    /** 倒數。 */
    COUNTDOWN(MinecraftClientConfigScreenKeys.HUD_LAYOUT_COUNTDOWN),

    /** 手牌分析。 */
    HAND_ANALYSIS(MinecraftClientConfigScreenKeys.HUD_LAYOUT_DISCARD_ANALYSIS),

    /** 展開設定面板的按鈕。 */
    SETTINGS_BUTTON(MinecraftClientConfigScreenKeys.HUD_LAYOUT_SETTINGS_BUTTON),
}
