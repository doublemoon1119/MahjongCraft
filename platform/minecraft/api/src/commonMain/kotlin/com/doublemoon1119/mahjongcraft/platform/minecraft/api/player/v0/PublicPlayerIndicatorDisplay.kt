package com.doublemoon1119.mahjongcraft.platform.minecraft.api.player.v0

import com.doublemoon1119.mahjongcraft.platform.minecraft.api.tile.v0.TileFaceRange

/**
 * 玩家相關公開標記在 Minecraft 面板使用的本地化名稱與 RGB 顏色。
 *
 * 公開標記包括座位上的公開 indicator 與其 option，以及胡牌結算排行中的付款原因。兩者都是規則提供、
 * 所有玩家與旁觀者都能看到的完整 namespaced ID。
 *
 * @property translationKey 公開標記名稱的翻譯鍵。帶數值的公開標記以數值作為翻譯參數，例如「連 %s」。
 * @property colorRgb 顯示公開標記時使用的 RGB 顏色。
 * @property icon 畫在名稱前面的桌面物件圖示。沒有時只顯示文字。
 * @property tileRange 畫在名稱後面的一段牌面，例如定缺的花色。沒有時只顯示文字。不能與 [icon] 同時使用。
 */
data class PublicPlayerIndicatorDisplay(
    val translationKey: String,
    val colorRgb: Int = 0xFFE08A,
    val icon: PublicPlayerIndicatorIcon? = null,
    val tileRange: TileFaceRange? = null,
) {
    init {
        require(translationKey.isNotBlank()) { "Public indicator translation key must not be blank" }
        require(colorRgb in 0..0xFFFFFF) { "Public indicator color must be RGB" }
        require(icon == null || tileRange == null) { "Public indicator cannot show both an icon and a tile range" }
    }
}
