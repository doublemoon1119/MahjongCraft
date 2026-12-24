package com.doublemoon1119.mahjongcraft.platform.minecraft.mod.client.theme

import net.minecraft.network.chat.Component

/**
 * 模組附帶的主題資源包。各載入器在啟動時登記，預設不啟用，玩家可以在主題選單或原版的資源包選單選取。
 *
 * @property folder 資源包在模組檔案 `resourcepacks` 資料夾中的名稱。
 * @property titleKey 資源包名稱的翻譯鍵。
 */
enum class BuiltInThemePack(val folder: String, val titleKey: String) {
    /** 木紋邊框與綠色絨布的介面背景。 */
    WOOD_AND_FELT(folder = "wood_and_felt", titleKey = "mahjongcraft.theme.wood_and_felt"),
    ;

    /** 資源包在模組檔案中的位置。 */
    val location: String
        get() = "resourcepacks/$folder"

    /** 資源包選單顯示的名稱。 */
    val title: Component
        get() = Component.translatable(titleKey)
}
