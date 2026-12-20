package com.doublemoon1119.mahjongcraft.platform.minecraft.api.player.v0

import com.doublemoon1119.mahjongcraft.platform.minecraft.api.table.v0.TablePropContent

/**
 * 公開標記前面畫的圖示：一種桌面物件與它的內容，畫成與桌上那個物件相同外觀的物品圖示。
 *
 * 例如日麻的本場數使用 100 點點棒的圖示。
 *
 * @property kind 桌面物件種類，與規則描述桌上物件使用的種類相同。
 * @property content 物件內容，決定畫出哪一種外觀。
 */
data class PublicPlayerIndicatorIcon(
    val kind: String,
    val content: TablePropContent,
) {
    init {
        require(kind.isNotBlank()) { "Public indicator icon kind must not be blank" }
    }
}
