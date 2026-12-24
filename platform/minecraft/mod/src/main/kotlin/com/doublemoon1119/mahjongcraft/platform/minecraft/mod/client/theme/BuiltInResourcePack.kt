package com.doublemoon1119.mahjongcraft.platform.minecraft.mod.client.theme

import net.minecraft.network.chat.Component

/**
 * 模組附帶的資源包。各載入器在啟動時登記，預設不啟用，玩家可以在原版的資源包選單選取。
 *
 * - 帶有主題標記的資源包另外列在主題選單，一次只能使用一個。
 * - 沒有標記的資源包可以與任何主題一起使用。
 *
 * @property folder 資源包在模組檔案 `resourcepacks` 資料夾中的名稱。
 * @property titleKey 資源包名稱的翻譯鍵。
 */
enum class BuiltInResourcePack(val folder: String, val titleKey: String) {
    /** 主題：木紋與綠色絨布的介面背景，以及木紋牌背。 */
    WOODEN(folder = "wooden", titleKey = "mahjongcraft.theme.wooden"),

    /** 只更換牌面的圖案，不是主題。 */
    TRADITIONAL_TILE_FACES(folder = "traditional_tile_faces", titleKey = "mahjongcraft.resource_pack.traditional_tile_faces"),
    ;

    /** 資源包在模組檔案中的位置。 */
    val location: String
        get() = "resourcepacks/$folder"

    /** 資源包選單顯示的名稱。 */
    val title: Component
        get() = Component.translatable(titleKey)
}
