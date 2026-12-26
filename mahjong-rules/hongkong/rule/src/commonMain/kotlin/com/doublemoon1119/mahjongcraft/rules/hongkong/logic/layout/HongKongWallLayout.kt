package com.doublemoon1119.mahjongcraft.rules.hongkong.logic.layout

import com.doublemoon1119.mahjongcraft.logic.table.layout.EvenTileWallLayout
import com.doublemoon1119.mahjongcraft.logic.table.layout.TileWallLayout
import com.doublemoon1119.mahjongcraft.rules.hongkong.logic.config.HongKongRuleConfig

/**
 * 香港麻將的四面牌牆。使用花牌時每面 18 墩，不使用時每面 17 墩。
 *
 * 沒有保留區：開槓與補花都從牌牆尾端補牌，所有牌都可以摸。
 *
 * @param config 決定是否使用花牌的規則設定。
 */
class HongKongWallLayout(config: HongKongRuleConfig) : TileWallLayout by EvenTileWallLayout(stacksPerSide(config)) {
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
