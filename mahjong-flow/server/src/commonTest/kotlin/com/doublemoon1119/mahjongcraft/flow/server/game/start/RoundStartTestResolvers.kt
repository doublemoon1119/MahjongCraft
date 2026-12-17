package com.doublemoon1119.mahjongcraft.flow.server.game.start

import com.doublemoon1119.mahjongcraft.flow.common.game.model.PendingRuleDecision
import com.doublemoon1119.mahjongcraft.flow.common.game.model.RuleDecisionInputSpec
import com.doublemoon1119.mahjongcraft.flow.common.game.model.RuleDecisionStep
import com.doublemoon1119.mahjongcraft.flow.common.game.model.RuleDecisionTiming
import com.doublemoon1119.mahjongcraft.flow.server.api.extension.v0.RuleDecisionResolution
import com.doublemoon1119.mahjongcraft.flow.server.api.extension.v0.RuleDecisionResolver
import com.doublemoon1119.mahjongcraft.flow.server.game.ruledecision.RuleDecisionResolverRegistry
import com.doublemoon1119.mahjongcraft.logic.module.MahjongRuleModule
import com.doublemoon1119.mahjongcraft.logic.table.TableState
import com.doublemoon1119.mahjongcraft.rules.riichi.logic.config.RiichiRuleModuleIds

/** 在每局開始時開啟不需玩家輸入的步驟，其他時間點不開。 */
internal object RoundStartAutoResolver : RuleDecisionResolver {
    /** 這個步驟的識別碼。 */
    const val STEP_ID: String = "test:round_start_auto"

    override val ruleModuleId: String = RiichiRuleModuleIds.RIICHI

    override fun begin(timing: RuleDecisionTiming, tableState: TableState, ruleModule: MahjongRuleModule<*>) = RuleDecisionStep(stepId = STEP_ID, stepIndex = 0, inputSpecsByPlayerId = emptyMap()).takeIf { timing == RuleDecisionTiming.ROUND_START }

    override fun resolve(tableState: TableState, decision: PendingRuleDecision, ruleModule: MahjongRuleModule<*>) = RuleDecisionResolution(tableState, null)
}

/** 在每局開始時要第一位玩家確認，卻沒有提供選擇時間：開窗時違反規則契約。 */
internal object RoundStartUntimedResolver : RuleDecisionResolver {
    override val ruleModuleId: String = RiichiRuleModuleIds.RIICHI

    override fun begin(timing: RuleDecisionTiming, tableState: TableState, ruleModule: MahjongRuleModule<*>) = RuleDecisionStep(
        stepId = "test:round_start_untimed",
        stepIndex = 0,
        inputSpecsByPlayerId = mapOf(tableState.players.first().id to RuleDecisionInputSpec.Confirmation),
    ).takeIf { timing == RuleDecisionTiming.ROUND_START }

    override fun resolve(tableState: TableState, decision: PendingRuleDecision, ruleModule: MahjongRuleModule<*>) = RuleDecisionResolution(tableState, null)
}

/**
 * 只登記一個解析器的已凍結登記表。
 *
 * @param resolver 要登記的解析器。
 * @return 登記表。
 */
internal fun singleResolverRegistry(resolver: RuleDecisionResolver): RuleDecisionResolverRegistry = RuleDecisionResolverRegistry().apply {
    register(resolver)
    freeze()
}
