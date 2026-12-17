package com.doublemoon1119.mahjongcraft.platform.minecraft.tile.layout

/**
 * 一個座位牌區的內容，給 [MahjongTableAreaLayout] 算整桌的牌區。
 *
 * @property melds 依宣告順序排列的副露。
 * @property setAsideTileCount 接在副露後面的移出牌張數。
 * @property standingTileCount 立牌張數，不含摸牌位。
 */
data class MahjongSeatAreaContent(
    val melds: List<MahjongMeldTileGroup>,
    val setAsideTileCount: Int,
    val standingTileCount: Int,
)
