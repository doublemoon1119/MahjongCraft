package com.doublemoon1119.mahjongcraft.rules.sichuan.logic.config

/** 換三張時把牌交給哪一家。 */
enum class SichuanExchangeDirection {
    /** 每局開局時從下家、對家、上家中隨機選一個方向，四人都交給同一方向。 */
    RANDOM,

    /** 交給下家。 */
    NEXT_PLAYER,

    /** 交給對家。 */
    OPPOSITE_PLAYER,

    /** 交給上家。 */
    PREVIOUS_PLAYER,
}
