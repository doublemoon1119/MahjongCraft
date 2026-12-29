package com.doublemoon1119.mahjongcraft.platform.minecraft.mod.client.render.settlement

/**
 * 和牌與流局排名頁不同的版面與顏色。
 *
 * @property panelTop 面板上界。
 * @property firstRowY 第一列的位置。
 * @property panelPadding 面板左右內距。
 * @property rankRgb 名次數字的顏色。
 * @property revealOffset 每一列出現時從多高的地方滑下來。
 */
internal data class SettlementRankingPageStyle(
    val panelTop: Float,
    val firstRowY: Float,
    val panelPadding: Float,
    val rankRgb: Int,
    val revealOffset: Float = 0f,
)
