package com.doublemoon1119.mahjongcraft.extension.testing.v0.rule

import com.doublemoon1119.mahjongcraft.logic.base.Tile
import com.doublemoon1119.mahjongcraft.logic.base.TileOrder
import com.doublemoon1119.mahjongcraft.logic.base.TileValue
import com.doublemoon1119.mahjongcraft.logic.table.TileComposition
import com.doublemoon1119.mahjongcraft.logic.table.TileCompositionEntry
import com.doublemoon1119.mahjongcraft.logic.table.TileWallFactory

/** 牌山使用的萬子點數。 */
internal val MINIMAL_TEST_TILE_VALUES: IntRange = 1..6

/** 每種牌的張數。 */
private const val COPIES_PER_TILE = 4

/** 依萬子點數排序；牌山之外的牌排在最後。 */
internal object MinimalTestTileOrder : TileOrder {
    override fun compare(first: Tile, second: Tile): Int = weight(first).compareTo(weight(second))

    /** 牌面的排序權重。 */
    private fun weight(tile: Tile): Int = (tile as? Tile.Numeric)?.value ?: Int.MAX_VALUE
}

/** 一萬到六萬各四張的牌山。 */
internal object MinimalTestWallFactory : TileWallFactory {
    override fun composition(): TileComposition = TileComposition(
        entries = MINIMAL_TEST_TILE_VALUES.map { value -> TileCompositionEntry(TileValue(Tile.Numeric(Tile.Suit.Character, value)), COPIES_PER_TILE) },
    )
}
