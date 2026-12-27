package com.doublemoon1119.mahjongcraft.platform.minecraft.mod.server.game.decision

import com.doublemoon1119.mahjongcraft.flow.common.game.model.RuleDecisionSubmission
import com.doublemoon1119.mahjongcraft.platform.minecraft.text.RuleDecisionInputProblem

/** 指令回答規則選擇時的解析結果。 */
internal sealed interface RuleDecisionInput {
    /**
     * 符合這次的選擇，可以提交。
     *
     * @property submission 提交內容。
     */
    data class Valid(val submission: RuleDecisionSubmission) : RuleDecisionInput

    /**
     * 不符合這次的選擇，不提交。
     *
     * @property problem 不符合的原因。
     */
    data class Invalid(val problem: RuleDecisionInputProblem) : RuleDecisionInput
}
