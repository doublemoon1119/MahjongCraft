package com.doublemoon1119.mahjongcraft.rules.hongkong.logic.layout

import com.doublemoon1119.mahjongcraft.logic.base.IdentifiedTile
import com.doublemoon1119.mahjongcraft.logic.table.layout.TileWallLayout
import com.doublemoon1119.mahjongcraft.logic.table.layout.TileWallLayoutResult
import com.doublemoon1119.mahjongcraft.logic.table.layout.TileWallSideArrangement
import com.doublemoon1119.mahjongcraft.logic.table.layout.TileWallSideReference
import com.doublemoon1119.mahjongcraft.logic.table.layout.WallOpening
import com.doublemoon1119.mahjongcraft.logic.table.layout.WallRingLayoutSupport
import com.doublemoon1119.mahjongcraft.rules.hongkong.logic.config.HongKongRuleConfig

/**
 * 香港麻將的四面牌牆。使用花牌時每面 18 墩，不使用時每面 17 墩。
 *
 * 沒有保留區：開槓與補花都從牌牆尾端補牌，所有牌都可以摸。
 *
 * @param config 決定是否使用花牌的規則設定。
 */
class HongKongWallLayout(config: HongKongRuleConfig) : TileWallLayout {
    /** 每面牌牆的墩數。 */
    private val stacksPerSide: Int = stacksPerSide(config)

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

    /** 牌牆墩數的規則值。 */
    companion object {
        /** 使用花牌時每面的墩數。 */
        private const val STACKS_WITH_FLOWERS: Int = 18

        /** 不使用花牌時每面的墩數。 */
        private const val STACKS_WITHOUT_FLOWERS: Int = 17

        /**
         * 取得每面牌牆的墩數。
         *
         * @param config 決定是否使用花牌的規則設定。
         * @return 每面的墩數。
         */
        fun stacksPerSide(config: HongKongRuleConfig): Int = if (config.useFlowerTiles) STACKS_WITH_FLOWERS else STACKS_WITHOUT_FLOWERS
    }
}
