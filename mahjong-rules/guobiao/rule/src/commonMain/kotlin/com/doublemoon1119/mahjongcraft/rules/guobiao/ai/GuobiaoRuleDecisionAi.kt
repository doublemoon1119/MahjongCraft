package com.doublemoon1119.mahjongcraft.rules.guobiao.ai

import com.doublemoon1119.mahjongcraft.ai.api.extension.v0.RuleDecisionAiContext
import com.doublemoon1119.mahjongcraft.ai.api.extension.v0.RuleDecisionAiHandler
import com.doublemoon1119.mahjongcraft.flow.common.game.model.RuleDecisionInputSpec
import com.doublemoon1119.mahjongcraft.flow.common.game.model.RuleDecisionSubmission
import com.doublemoon1119.mahjongcraft.logic.module.MahjongRuleModule
import com.doublemoon1119.mahjongcraft.rules.guobiao.logic.flower.GuobiaoFlowerRuleDecisionIds

/** 國標麻將的 AI 規則選擇。開局有兩張以上的花牌時全部補掉，其他情況使用預設提交，也就是補花。 */
object GuobiaoRuleDecisionAi : RuleDecisionAiHandler {
    override fun decide(context: RuleDecisionAiContext, module: MahjongRuleModule<*>): RuleDecisionSubmission? {
        val options = (context.inputSpec as? RuleDecisionInputSpec.SingleChoice)?.optionIds.orEmpty()
        return RuleDecisionSubmission.Choice(GuobiaoFlowerRuleDecisionIds.REPLACE_ALL_FLOWERS).takeIf { it.optionId in options }
    }
}
