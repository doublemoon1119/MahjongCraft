package com.doublemoon1119.mahjongcraft.rules.hongkong.logic

import com.doublemoon1119.mahjongcraft.logic.base.Tile
import com.doublemoon1119.mahjongcraft.logic.base.TileOrder
import com.doublemoon1119.mahjongcraft.rules.hongkong.logic.tile.HongKongTileFaces
import com.doublemoon1119.mahjongcraft.rules.hongkong.logic.tile.HongKongTileTypes

/** 香港麻將的理牌順序：萬、筒、條、風牌、三元牌、花牌。其他牌排在最後。 */
object HongKongTileOrder : TileOrder {
    /** 每種牌面的排序權重。 */
    private val WEIGHTS: Map<Tile, Int> = (HongKongTileFaces.ALL + HongKongTileTypes.ALL.map { Tile.Extension(it) }).withIndex().associate { it.value to it.index }

    override fun compare(a: Tile, b: Tile): Int = weightOf(a).compareTo(weightOf(b))

    /**
     * 取得牌的排序權重。
     *
     * @param tile 要排序的牌。
     * @return 數值越小排得越前面。
     */
    private fun weightOf(tile: Tile): Int = WEIGHTS[tile] ?: WEIGHTS.size
}
