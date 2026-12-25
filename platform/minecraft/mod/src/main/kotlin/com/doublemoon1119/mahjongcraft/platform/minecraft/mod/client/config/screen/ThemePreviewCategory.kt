package com.doublemoon1119.mahjongcraft.platform.minecraft.mod.client.config.screen

import com.doublemoon1119.mahjongcraft.platform.minecraft.theme.MinecraftThemeScreenKeys

/**
 * 主題預覽的分類，依頁籤順序排列。
 *
 * @property translationKey 頁籤名稱的翻譯鍵。
 * @property unchangedKey 說明主題沒有更換這一頁的翻譯鍵。
 * @property afterApplyKey 說明套用後才看得到這一頁的翻譯鍵。套用前一定看得到時為 null。
 */
internal enum class ThemePreviewCategory(
    val translationKey: String,
    val unchangedKey: String,
    val afterApplyKey: String?,
) {
    /** 畫面與 HUD。 */
    INTERFACE(
        translationKey = MinecraftThemeScreenKeys.PREVIEW_INTERFACE,
        unchangedKey = MinecraftThemeScreenKeys.PREVIEW_INTERFACE_UNCHANGED,
        afterApplyKey = null,
    ),

    /** 桌上的用品與麻將機器人。 */
    ENTITIES(
        translationKey = MinecraftThemeScreenKeys.PREVIEW_ENTITIES,
        unchangedKey = MinecraftThemeScreenKeys.PREVIEW_ENTITIES_UNCHANGED,
        afterApplyKey = MinecraftThemeScreenKeys.PREVIEW_ENTITIES_AFTER_APPLY,
    ),

    /** 麻將桌與麻將凳。 */
    BLOCKS(
        translationKey = MinecraftThemeScreenKeys.PREVIEW_BLOCKS,
        unchangedKey = MinecraftThemeScreenKeys.PREVIEW_BLOCKS_UNCHANGED,
        afterApplyKey = MinecraftThemeScreenKeys.PREVIEW_BLOCKS_AFTER_APPLY,
    ),

    /** 物品圖示。 */
    ITEMS(
        translationKey = MinecraftThemeScreenKeys.PREVIEW_ITEMS,
        unchangedKey = MinecraftThemeScreenKeys.PREVIEW_ITEMS_UNCHANGED,
        afterApplyKey = MinecraftThemeScreenKeys.PREVIEW_ITEMS_AFTER_APPLY,
    ),

    /** 擺好的牌桌。 */
    SCENES(
        translationKey = MinecraftThemeScreenKeys.PREVIEW_SCENES,
        unchangedKey = MinecraftThemeScreenKeys.PREVIEW_SCENES_UNCHANGED,
        afterApplyKey = MinecraftThemeScreenKeys.PREVIEW_SCENES_AFTER_APPLY,
    ),
}
