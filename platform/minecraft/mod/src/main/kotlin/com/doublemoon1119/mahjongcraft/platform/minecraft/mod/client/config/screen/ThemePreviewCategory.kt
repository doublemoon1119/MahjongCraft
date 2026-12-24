package com.doublemoon1119.mahjongcraft.platform.minecraft.mod.client.config.screen

import com.doublemoon1119.mahjongcraft.platform.minecraft.theme.MinecraftThemeScreenKeys

/**
 * 主題預覽的分類，依頁籤順序排列。
 *
 * @property translationKey 頁籤名稱的翻譯鍵。
 * @property pages 這一類的預覽頁，依換頁順序排列。
 */
internal enum class ThemePreviewCategory(
    val translationKey: String,
    val pages: List<ThemePreviewPage>,
) {
    /** 畫面與 HUD。 */
    INTERFACE(MinecraftThemeScreenKeys.PREVIEW_INTERFACE, listOf(ThemePreviewPage.MENUS, ThemePreviewPage.HUD)),
}
