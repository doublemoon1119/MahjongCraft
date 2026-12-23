package com.doublemoon1119.mahjongcraft.rules.guobiao.logic.shape

import com.doublemoon1119.mahjongcraft.logic.base.Tile

/** 一種完整的和牌拆法。 */
sealed interface GuobiaoWinningShape {
    /**
     * 四副牌加雀頭，或組合龍加一副牌與雀頭。
     *
     * @property groups 順子、刻子與槓，包含已宣告的副露。一般型有四副，組合龍有一副。
     * @property pair 雀頭的牌面。
     * @property knittedStraight 組合龍的九張牌。一般型為空。
     * @property completion 和牌張完成的位置。
     */
    data class Grouped(
        val groups: List<GuobiaoHandGroup>,
        val pair: Tile,
        val knittedStraight: List<Tile.Numeric>,
        val completion: GuobiaoWinCompletion,
    ) : GuobiaoWinningShape

    /** 七個對子。四張相同的牌可以算兩對。 */
    data object SevenPairs : GuobiaoWinningShape

    /** 十三種一、九與字牌各一張，其中一種再多一張。 */
    data object ThirteenOrphans : GuobiaoWinningShape

    /** 十四張互不相同、由字牌與不靠的數牌組成的牌。包含全不靠與七星不靠。 */
    data object HonorsAndKnittedTiles : GuobiaoWinningShape
}
