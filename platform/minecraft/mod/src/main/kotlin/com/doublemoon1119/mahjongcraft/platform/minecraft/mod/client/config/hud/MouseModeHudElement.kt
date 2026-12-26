package com.doublemoon1119.mahjongcraft.platform.minecraft.mod.client.config.hud

/** 滑鼠模式中可以調整位置的 HUD。 */
enum class MouseModeHudElement {
    /** 本局資訊。 */
    ROUND_INFO,

    /** 自動操作清單。 */
    AUTOMATIC_CONTROL,

    /** 對面那一家的資訊。 */
    PLAYER_ACROSS,

    /** 左邊那一家的資訊。 */
    PLAYER_LEFT,

    /** 右邊那一家的資訊。 */
    PLAYER_RIGHT,

    /** 自己的資訊。 */
    PLAYER_SELF,

    /** 操作按鈕。 */
    ACTIONS,

    /** 倒數。 */
    COUNTDOWN,

    /** 手牌分析。 */
    HAND_ANALYSIS,
}
