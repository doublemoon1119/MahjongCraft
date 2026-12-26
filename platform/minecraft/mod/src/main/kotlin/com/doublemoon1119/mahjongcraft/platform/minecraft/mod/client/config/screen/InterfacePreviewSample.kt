package com.doublemoon1119.mahjongcraft.platform.minecraft.mod.client.config.screen

import com.doublemoon1119.mahjongcraft.platform.minecraft.background.InterfaceBackground
import com.doublemoon1119.mahjongcraft.platform.minecraft.theme.MinecraftThemeScreenKeys

/**
 * 主題預覽中，畫面與 HUD 的一組範例。
 *
 * @property translationKey 頁名的翻譯鍵。
 * @property backgrounds 這一頁畫出的介面背景。
 */
internal enum class InterfacePreviewSample(
    val translationKey: String,
    val backgrounds: Set<InterfaceBackground>,
) {
    /** 選單與按鈕。 */
    MENUS(
        translationKey = MinecraftThemeScreenKeys.PREVIEW_MENUS,
        backgrounds = setOf(
            InterfaceBackground.SCREEN,
            InterfaceBackground.TAB,
            InterfaceBackground.TAB_SELECTED,
            InterfaceBackground.CARD,
            InterfaceBackground.CARD_HOVER,
            InterfaceBackground.BUTTON,
            InterfaceBackground.BUTTON_DISABLED,
            InterfaceBackground.SELECTOR,
            InterfaceBackground.DROPDOWN,
        ),
    ),

    /** 對局中的提示。 */
    HUD(
        translationKey = MinecraftThemeScreenKeys.PREVIEW_HUD,
        backgrounds = setOf(
            InterfaceBackground.HUD_DECISION,
            InterfaceBackground.HUD_ANALYSIS,
            InterfaceBackground.HUD_AUTOMATIC,
            InterfaceBackground.CARD,
            InterfaceBackground.BUTTON,
        ),
    ),

    /** 滑鼠模式的牌桌與畫面上的資訊。 */
    MOUSE_MODE(
        translationKey = MinecraftThemeScreenKeys.PREVIEW_MOUSE_MODE,
        backgrounds = setOf(
            InterfaceBackground.WORLD_ROUND_INFO,
            InterfaceBackground.WORLD_PLAYER_INFO,
            InterfaceBackground.WORLD_TILE_POPUP,
            InterfaceBackground.WORLD_DICE,
            InterfaceBackground.BUTTON,
            InterfaceBackground.BUTTON_DISABLED,
        ),
    ),
}
