package com.doublemoon1119.mahjongcraft.extension.testing.v0.rule

import com.doublemoon1119.mahjongcraft.logic.base.ExhaustiveDrawReason

/** 最簡測試規則牌山摸完時的流局原因。 */
internal data object MinimalTestExhaustiveDrawReason : ExhaustiveDrawReason {
    override val id: String = MinimalTestRuleIds.EXHAUSTIVE_DRAW
}
