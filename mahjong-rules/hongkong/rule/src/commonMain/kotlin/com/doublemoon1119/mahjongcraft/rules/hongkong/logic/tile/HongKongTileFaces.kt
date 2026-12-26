package com.doublemoon1119.mahjongcraft.rules.hongkong.logic.tile

import com.doublemoon1119.mahjongcraft.logic.base.Tile

/** 香港麻將的數牌與字牌牌面。 */
internal object HongKongTileFaces {
    /** 東、南、西、北。 */
    val WINDS: List<Tile> = listOf(Tile.Honor.East, Tile.Honor.South, Tile.Honor.West, Tile.Honor.North)

    /** 中、發、白。 */
    val DRAGONS: List<Tile> = listOf(Tile.Honor.Red, Tile.Honor.Green, Tile.Honor.White)

    /** 依萬、筒、條、風牌、三元牌排列的三十四種牌面。 */
    val ALL: List<Tile> = Tile.Suit.entries.flatMap { suit -> (1..9).map { Tile.Numeric(suit, it) } } + WINDS + DRAGONS

    /** 十三種一、九與字牌。 */
    val ORPHANS: Set<Tile> = ALL.filterTo(mutableSetOf()) { it !is Tile.Numeric || it.value == 1 || it.value == 9 }
}
