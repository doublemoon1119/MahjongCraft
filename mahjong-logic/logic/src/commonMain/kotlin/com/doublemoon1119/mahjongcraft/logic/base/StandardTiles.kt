package com.doublemoon1119.mahjongcraft.logic.base

/**
 * 數牌與字牌共 34 種標準牌，不含花牌等規則自己的牌種。各清單都不能修改。
 *
 * 這是內建的牌種，不代表規則使用的整副牌。規則只用其中一部分時自行挑選，例如四川麻將只用數牌。
 */
object StandardTiles {
    /** 依萬子、筒子、索子，各由一到九排列的 27 種數牌。 */
    val SUITED: List<Tile.Numeric> = buildList {
        Tile.Suit.entries.forEach { suit -> (1..9).forEach { value -> add(Tile.Numeric(suit, value)) } }
    }

    /** 東、南、西、北四種風牌。 */
    val WINDS: List<Tile.Honor> = buildList {
        add(Tile.Honor.East)
        add(Tile.Honor.South)
        add(Tile.Honor.West)
        add(Tile.Honor.North)
    }

    /** 白、發、中三種三元牌。 */
    val DRAGONS: List<Tile.Honor> = buildList {
        add(Tile.Honor.White)
        add(Tile.Honor.Green)
        add(Tile.Honor.Red)
    }

    /** 依 [SUITED]、[WINDS]、[DRAGONS] 排列的 34 種標準牌。 */
    val ALL: List<Tile> = buildList {
        addAll(SUITED)
        addAll(WINDS)
        addAll(DRAGONS)
    }
}
