package com.doublemoon1119.mahjongcraft.rules.hongkong.ai

import com.doublemoon1119.mahjongcraft.ai.api.extension.v0.RuleDecisionAiContext
import com.doublemoon1119.mahjongcraft.ai.api.extension.v0.RuleDecisionAiHandler
import com.doublemoon1119.mahjongcraft.flow.common.game.event.PublicGameActionIds
import com.doublemoon1119.mahjongcraft.flow.common.game.model.RuleDecisionInputSpec
import com.doublemoon1119.mahjongcraft.flow.common.game.model.RuleDecisionSubmission
import com.doublemoon1119.mahjongcraft.logic.module.MahjongRuleModule

/** 香港麻將的 AI 規則選擇，可以花糊時一律食糊。 */
object HongKongRuleDecisionAi : RuleDecisionAiHandler {
    override fun decide(context: RuleDecisionAiContext, module: MahjongRuleModule<*>): RuleDecisionSubmission? {
        val options = (context.inputSpec as? RuleDecisionInputSpec.SingleChoice)?.optionIds.orEmpty()
        return RuleDecisionSubmission.Choice(PublicGameActionIds.TSUMO).takeIf { it.optionId in options }
    }
}
