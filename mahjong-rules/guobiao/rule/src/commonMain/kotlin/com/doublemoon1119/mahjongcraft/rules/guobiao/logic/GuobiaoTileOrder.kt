package com.doublemoon1119.mahjongcraft.rules.guobiao.logic

import com.doublemoon1119.mahjongcraft.logic.base.FlowerTiles
import com.doublemoon1119.mahjongcraft.logic.base.Tile
import com.doublemoon1119.mahjongcraft.logic.base.TileOrder
import com.doublemoon1119.mahjongcraft.rules.guobiao.logic.tile.GuobiaoTileFaces

/** 國標麻將的理牌順序：萬、筒、條、風牌、箭牌、花牌。其他牌排在最後。 */
object GuobiaoTileOrder : TileOrder {
    override fun compare(a: Tile, b: Tile): Int = weightOf(a).compareTo(weightOf(b))

    /**
     * 取得牌的排序權重。
     *
     * @param tile 要排序的牌。
     * @return 數值越小排得越前面。
     */
    private fun weightOf(tile: Tile): Int = when (tile) {
        is Tile.Numeric, is Tile.Honor -> GuobiaoTileFaces.indexOf(tile)
        is Tile.Extension -> GuobiaoTileFaces.ALL.size + (FlowerTiles.ALL.indexOf(tile.typeId).takeIf { it >= 0 } ?: FlowerTiles.ALL.size)
    }
}
