package com.doublemoon1119.mahjongcraft.rules.guobiao.logic.shape

/** 和牌張在一種拆法中完成的位置，不考慮整手牌聽幾種牌。 */
enum class GuobiaoWinCompletion {
    /** 以三完成一二三，或以七完成七八九。 */
    Edge,

    /** 完成順子的中間張。 */
    Closed,

    /** 完成雀頭。 */
    Pair,

    /** 其他位置，例如兩面、刻子或組合龍的一部分。 */
    Other,
}
