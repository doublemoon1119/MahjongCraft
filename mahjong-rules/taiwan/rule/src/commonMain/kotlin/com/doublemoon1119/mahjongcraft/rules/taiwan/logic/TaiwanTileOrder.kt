package com.doublemoon1119.mahjongcraft.rules.taiwan.logic

import com.doublemoon1119.mahjongcraft.logic.base.Tile
import com.doublemoon1119.mahjongcraft.logic.base.TileOrder
import com.doublemoon1119.mahjongcraft.rules.taiwan.logic.tile.TaiwanTileTypes

/**
 * 台灣麻將標準排序策略。
 *
 * 排序權重：
 * 1. 數牌：萬 (10+) > 筒 (20+) > 條 (30+)。
 * 2. 字牌：風牌 (41-44) > 三元牌 (45-47，順序為中、發、白)。
 * 3. 花牌：四季 (81-84) > 四君子 (85-88)。
 * 4. 尚未由台灣規則定義排序的擴充牌暫列於既有花牌之後。
 */
object TaiwanTileOrder : TileOrder {
    override fun compare(a: Tile, b: Tile): Int = getWeight(a).compareTo(getWeight(b))

    /**
     * 取得牌的排序權重。
     *
     * @param tile 要排序的牌。
     * @return 依本檔規則排序的數值權重。
     */
    @Suppress("DEPRECATION") // 台灣麻將在 0.5.0 改用 FlowerTiles 之前仍使用這些花牌。
    private fun getWeight(tile: Tile): Double = when (tile) {
        is Tile.Numeric -> {
            val suitBase = when (tile.suit) {
                Tile.Suit.Character -> 10.0
                Tile.Suit.Dot -> 20.0
                Tile.Suit.Bamboo -> 30.0
            }
            suitBase + tile.value.toDouble()
        }
        is Tile.Honor -> when (tile) {
            Tile.Honor.East -> 41.0
            Tile.Honor.South -> 42.0
            Tile.Honor.West -> 43.0
            Tile.Honor.North -> 44.0
            Tile.Honor.Red -> 45.0 // 台麻順序：中
            Tile.Honor.Green -> 46.0 // 發
            Tile.Honor.White -> 47.0 // 白
        }
        is Tile.Extension -> TaiwanTileTypes.orderIndex(tile)?.let { 81.0 + it } ?: 100.0
    }
}
