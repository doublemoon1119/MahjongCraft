package com.doublemoon1119.mahjongcraft.flow.api.event.v0

/** 結算的種類。 */
enum class RoundSettlementKind {
    /** 和牌。 */
    WIN,

    /** 流局結算，包含途中流局，以及本局有人胡牌後繼續打、之後牌山耗盡時的結算。 */
    DRAW,

    /** 規則提供的特殊結果，例如日麻的流局滿貫。 */
    SPECIAL,
}
