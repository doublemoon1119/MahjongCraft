package com.doublemoon1119.mahjongcraft.rules.sichuan.logic.wall

import com.doublemoon1119.mahjongcraft.logic.base.Tile
import com.doublemoon1119.mahjongcraft.logic.base.TileValue
import com.doublemoon1119.mahjongcraft.logic.table.TileComposition
import com.doublemoon1119.mahjongcraft.logic.table.TileCompositionEntry
import com.doublemoon1119.mahjongcraft.logic.table.TileWallFactory

/** 四川麻將的牌組：萬、筒、條各 1 到 9，每種 4 張，共 108 張，沒有字牌與花牌。 */
object SichuanWallFactory : TileWallFactory {
    override fun composition(): TileComposition = TileComposition(
        entries = Tile.Suit.entries.flatMap { suit ->
            (1..9).map { value -> TileCompositionEntry(TileValue(Tile.Numeric(suit, value)), COPIES_PER_TILE) }
        },
    )

    /** 每種牌的張數。 */
    private const val COPIES_PER_TILE = 4
}
