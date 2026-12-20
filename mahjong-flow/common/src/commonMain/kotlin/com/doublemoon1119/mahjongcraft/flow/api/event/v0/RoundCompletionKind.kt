package com.doublemoon1119.mahjongcraft.flow.api.event.v0

/** 本局完成原因的規則中立分類。 */
enum class RoundCompletionKind {
    /** 有玩家和牌。 */
    WIN,

    /** 沒有人胡牌就牌山耗盡而流局。 */
    EXHAUSTIVE_DRAW,

    /** 本局有人胡牌後繼續打，之後牌山耗盡。不算流局。 */
    WALL_EXHAUSTED_AFTER_WINS,

    /** 九種九牌、四家立直等途中流局。 */
    ABORTIVE_DRAW,

    /** 規則自訂的其他本局完成結果。 */
    SPECIAL,
}
