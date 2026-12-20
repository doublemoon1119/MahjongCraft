package com.doublemoon1119.mahjongcraft.logic.table

/** 本局權威結果的規則中立分類。 */
enum class RoundCompletionClassification {
    /** 胡牌或與胡牌等價的結果。 */
    WIN,

    /** 一般荒牌流局：本局沒有人胡過牌就摸完牌牆。 */
    EXHAUSTIVE_DRAW,

    /**
     * 本局有人胡牌後繼續打，之後才摸完牌牆，例如四川麻將的血戰到底。不算流局。
     *
     * 牌牆摸完時的結算與 [EXHAUSTIVE_DRAW] 相同，由規則的流局結算處理仍在牌局中的玩家，帶有流局原因。
     */
    WALL_EXHAUSTED_AFTER_WINS,

    /** 途中流局。 */
    ABORTIVE_DRAW,

    /** 第三方規則提供、核心不進一步解讀的結果。 */
    EXTENSION,

    /** 指令直接結束本局（[RoundConclusion.ForcedEnd]）：不算胡牌也不算流局，沒有得利者與責任玩家。 */
    FORCED_END,
}
