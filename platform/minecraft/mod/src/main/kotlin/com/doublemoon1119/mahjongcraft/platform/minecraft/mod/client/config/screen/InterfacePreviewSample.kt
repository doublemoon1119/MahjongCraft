package com.doublemoon1119.mahjongcraft.platform.minecraft.mod.client.config.screen

import com.doublemoon1119.mahjongcraft.platform.minecraft.background.InterfaceBackground
import com.doublemoon1119.mahjongcraft.platform.minecraft.mod.vanilla.resourceId
import com.doublemoon1119.mahjongcraft.platform.minecraft.theme.MinecraftThemeScreenKeys
import net.minecraft.resources.ResourceLocation

/**
 * 主題預覽中，畫面與 HUD 的一組範例。
 *
 * @property translationKey 頁名的翻譯鍵。
 * @property backgrounds 這一頁畫出的介面背景。
 */
internal enum class InterfacePreviewSample(
    val translationKey: String,
    private val backgrounds: Set<InterfaceBackground>,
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
    ;

    /**
     * 主題是否更換了這一頁的外觀。
     *
     * @param files 主題提供的外觀檔案。
     * @return 至少更換一張底圖時為 true。
     */
    fun isChangedBy(files: Set<ResourceLocation>): Boolean = backgrounds.any { resourceId("mahjongcraft", it.texturePath) in files }
}
