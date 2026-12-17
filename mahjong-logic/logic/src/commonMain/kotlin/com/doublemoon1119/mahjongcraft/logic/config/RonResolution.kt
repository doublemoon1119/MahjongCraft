package com.doublemoon1119.mahjongcraft.logic.config

/**
 * 一炮多響（同一張牌有多位玩家宣告榮和）時，單一情境下的結算方式。
 */
enum class RonResolution {
    /** 頭跳：宣告的玩家中，只由順位離放銃者最近的玩家和牌，其餘宣告視為未成立。 */
    NEAREST_WINNER,

    /** 多家和：所有宣告的玩家各自和牌，放銃者分別支付每一位贏家。 */
    ALL_WINNERS,

    /** 途中流局：本局直接流局，宣告的玩家都不計分。 */
    ABORTIVE_DRAW,
}
