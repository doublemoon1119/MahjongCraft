package com.doublemoon1119.mahjongcraft.platform.minecraft.theme

/**
 * 主題更換的部分。玩家在每一類各選一個主題。
 *
 * @property markerName 資源包標記中代表這一類的文字。
 */
enum class ThemeCategory(val markerName: String) {
    /** 畫面、HUD 與世界中面板的背景。 */
    INTERFACE("interface"),
}
