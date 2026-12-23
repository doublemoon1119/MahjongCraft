package com.doublemoon1119.mahjongcraft.rules.guobiao.logic.tile

import com.doublemoon1119.mahjongcraft.logic.base.Tile

/** 三十四種數牌與字牌的牌面集合。 */
internal object GuobiaoTileFaces {
    /** 東、南、西、北。 */
    val WINDS: List<Tile.Honor> = listOf(Tile.Honor.East, Tile.Honor.South, Tile.Honor.West, Tile.Honor.North)

    /** 中、發、白。 */
    val DRAGONS: List<Tile.Honor> = listOf(Tile.Honor.Red, Tile.Honor.Green, Tile.Honor.White)

    /** 七種字牌。 */
    val HONORS: List<Tile.Honor> = WINDS + DRAGONS

    /** 依萬、筒、條、風牌、箭牌排列的三十四種牌面。 */
    val ALL: List<Tile> = Tile.Suit.entries.flatMap { suit -> (1..9).map { Tile.Numeric(suit, it) } } + HONORS

    /** 十三么需要的十三種牌面。 */
    val ORPHANS: Set<Tile> = ALL.filter(::isTerminalOrHonor).toSet()

    /** 綠一色可用的牌面。 */
    val GREEN: Set<Tile> = listOf(2, 3, 4, 6, 8).map { Tile.Numeric(Tile.Suit.Bamboo, it) }.toSet() + Tile.Honor.Green

    /** 推不倒可用的牌面。 */
    val REVERSIBLE: Set<Tile> = listOf(1, 2, 3, 4, 5, 8, 9).map { Tile.Numeric(Tile.Suit.Dot, it) }.toSet() +
        listOf(2, 4, 5, 6, 8, 9).map { Tile.Numeric(Tile.Suit.Bamboo, it) } +
        Tile.Honor.White

    /** 組合龍的六種花色排法，每種為九張牌：三種花色分別取一四七、二五八、三六九。 */
    val KNITTED_STRAIGHTS: List<List<Tile.Numeric>> = Tile.Suit.entries.flatMap { first ->
        (Tile.Suit.entries - first).map { second ->
            val third = Tile.Suit.entries.single { it != first && it != second }
            listOf(first, second, third).flatMapIndexed { offset, suit -> listOf(1, 4, 7).map { Tile.Numeric(suit, it + offset) } }
        }
    }

    /** 牌面在 [ALL] 中的位置。 */
    private val INDICES: Map<Tile, Int> = ALL.withIndex().associate { it.value to it.index }

    /**
     * 判斷牌面是否為一、九的數牌。
     *
     * @param tile 要檢查的牌面。
     * @return 是一或九時為 true。
     */
    fun isTerminal(tile: Tile): Boolean = tile is Tile.Numeric && (tile.value == 1 || tile.value == 9)

    /**
     * 判斷牌面是否為一、九的數牌或字牌。
     *
     * @param tile 要檢查的牌面。
     * @return 是一、九或字牌時為 true。
     */
    fun isTerminalOrHonor(tile: Tile): Boolean = tile is Tile.Honor || isTerminal(tile)

    /**
     * 取得牌面在固定順序中的位置。
     *
     * @param tile 數牌或字牌。
     * @return 在 [ALL] 中的位置。
     */
    fun indexOf(tile: Tile): Int = INDICES.getValue(tile)
}
