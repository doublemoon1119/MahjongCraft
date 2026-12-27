package com.doublemoon1119.mahjongcraft.platform.minecraft.mod.client.config.setting

import com.doublemoon1119.mahjongcraft.platform.minecraft.config.MinecraftClientConfigScreenKeys

/**
 * 列出用戶端設定時的分類，依顯示順序排列。
 *
 * @property translationKey 分類名稱的翻譯鍵。
 */
internal enum class ClientConfigSection(val translationKey: String) {
    /** HUD 顯示。 */
    HUD(MinecraftClientConfigScreenKeys.CATEGORY_HUD),

    /** 世界空間面板。 */
    GAME_PANELS(MinecraftClientConfigScreenKeys.CATEGORY_GAME_PANELS),

    /** 外觀與提示。 */
    VISUAL_FEEDBACK(MinecraftClientConfigScreenKeys.CATEGORY_VISUAL_FEEDBACK),

    /** 滑鼠模式的鏡頭與操作方式。 */
    MOUSE_MODE(MinecraftClientConfigScreenKeys.CATEGORY_MOUSE_MODE),

    /** 自動操作。 */
    AUTOMATIC(MinecraftClientConfigScreenKeys.CATEGORY_AUTOMATIC),

    /** 平常的 HUD 位置。 */
    HUD_POSITIONS(MinecraftClientConfigScreenKeys.SECTION_HUD_POSITIONS),

    /** 滑鼠模式的 HUD 位置。 */
    MOUSE_MODE_HUD_POSITIONS(MinecraftClientConfigScreenKeys.SECTION_MOUSE_MODE_HUD_POSITIONS),
}
