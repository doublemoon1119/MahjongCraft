package com.doublemoon1119.mahjongcraft.platform.minecraft.mod.client.render.celebration

/**
 * showcase 編隊的尺寸參數，單位為方塊。
 *
 * @property cardSpacing 同一翼相鄰卡片的中心距。
 * @property cardWidth 展示卡片的寬度。
 * @property winningTileWidth 和牌張的寬度。
 * @property winningTileGap 和牌張與手牌之間的間隙。
 * @property minimumWingWidth 一翼的最小寬度，讓役名標題放得下。
 * @property wingGap 相鄰兩翼之間的間隙。
 * @property groupGap 同一翼中相鄰兩組（手牌與各組副露）之間額外的間隙。
 */
data class ShowcaseFormationMetrics(
    val cardSpacing: Double,
    val cardWidth: Double,
    val winningTileWidth: Double,
    val winningTileGap: Double,
    val minimumWingWidth: Double,
    val wingGap: Double,
    val groupGap: Double = 0.0,
) {
    /**
     * 依桌上的牌縮放卡片相關的尺寸。一翼的最小寬度與相鄰兩翼的間隙跟著標題，維持不變。
     *
     * @param tileScale 桌上的牌相對標準大小的縮放倍率。
     * @return 卡片寬度、中心距、和牌張與各組間隙都乘上倍率的尺寸。
     */
    fun scaledForTiles(tileScale: Double): ShowcaseFormationMetrics = copy(
        cardSpacing = cardSpacing * tileScale,
        cardWidth = cardWidth * tileScale,
        winningTileWidth = winningTileWidth * tileScale,
        winningTileGap = winningTileGap * tileScale,
        groupGap = groupGap * tileScale,
    )
}
