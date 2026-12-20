package com.doublemoon1119.mahjongcraft.rules.sichuan.logic

import com.doublemoon1119.mahjongcraft.logic.base.Tile
import com.doublemoon1119.mahjongcraft.logic.base.TileOrder

/** 四川麻將的手牌排序：萬、筒、條，各花色由 1 到 9。其他牌排在最後。 */
object SichuanTileOrder : TileOrder {
    override fun compare(t1: Tile, t2: Tile): Int = weight(t1).compareTo(weight(t2))

    /**
     * 取得牌的排序權重。
     *
     * @param tile 要排序的牌。
     * @return 排序權重。
     */
    private fun weight(tile: Tile): Int = when (tile) {
        is Tile.Numeric -> tile.suit.ordinal * SUIT_SPAN + tile.value
        else -> Int.MAX_VALUE
    }

    /** 每個花色佔用的權重範圍。 */
    private const val SUIT_SPAN = 10
}
