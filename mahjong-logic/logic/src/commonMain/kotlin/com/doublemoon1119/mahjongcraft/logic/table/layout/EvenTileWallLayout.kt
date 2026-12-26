package com.doublemoon1119.mahjongcraft.logic.table.layout

import com.doublemoon1119.mahjongcraft.logic.base.IdentifiedTile

/**
 * 四面等長、沒有保留區的牌牆，所有牌都可以摸。供開槓或補花時從牌牆尾端補牌的規則使用。
 *
 * @property stacksPerSide 每面牌牆的墩數。
 */
class EvenTileWallLayout(val stacksPerSide: Int) : TileWallLayout {
    init {
        require(stacksPerSide > 0) { "Stacks per side must be positive: $stacksPerSide" }
    }

    /** 依序為莊家面前、左側、對側與右側的牌牆，也就是摸牌前進的方向。 */
    override fun sideArrangement(dealerSeatIndex: Int): TileWallSideArrangement = TileWallSideArrangement(
        reference = TileWallSideReference.DEALER,
        quarterTurns = listOf(0, 3, 2, 1),
    )

    override fun sideStackCounts(): List<Int> = List(WallRingLayoutSupport.FOUR_SIDE_COUNT) { stacksPerSide }

    override fun resolve(shuffledTiles: List<IdentifiedTile>, opening: WallOpening): TileWallLayoutResult = WallRingLayoutSupport.resolve(
        shuffledTiles = shuffledTiles,
        opening = opening,
        sideStackCounts = sideStackCounts(),
        reservedWallStacks = 0,
    )
}
