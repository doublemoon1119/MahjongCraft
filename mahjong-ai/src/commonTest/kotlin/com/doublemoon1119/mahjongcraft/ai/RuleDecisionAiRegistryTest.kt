package com.doublemoon1119.mahjongcraft.ai

import com.doublemoon1119.mahjongcraft.ai.api.extension.v0.RuleDecisionAiContext
import com.doublemoon1119.mahjongcraft.ai.api.extension.v0.RuleDecisionAiDefinition
import com.doublemoon1119.mahjongcraft.ai.expectation.ExpectationFixtures
import com.doublemoon1119.mahjongcraft.ai.expectation.OpponentModelRegistry
import com.doublemoon1119.mahjongcraft.flow.common.game.model.RuleDecisionInputSpec
import com.doublemoon1119.mahjongcraft.flow.common.game.model.RuleDecisionSubmission
import com.doublemoon1119.mahjongcraft.flow.common.game.model.RuleDecisionTiming
import com.doublemoon1119.mahjongcraft.logic.table.toSnapshot
import com.doublemoon1119.mahjongcraft.rules.riichi.logic.RiichiRuleModule
import com.doublemoon1119.mahjongcraft.rules.riichi.logic.config.RiichiRuleConfig
import com.doublemoon1119.mahjongcraft.rules.riichi.logic.config.RiichiRuleModuleIds
import com.doublemoon1119.mahjongcraft.rules.riichi.testing.FakeRiichiTableStateFactory
import com.doublemoon1119.mahjongcraft.testing.logic.table.FakeMahjongPlayerFactory
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFailsWith

/** 驗證規則選擇的 AI 登記表依規則選用登記的選擇方式，沒有時使用預設提交。 */
class RuleDecisionAiRegistryTest {
    /** 本局規則模組。 */
    private val module = RiichiRuleModule(RiichiRuleModuleIds.RIICHI, RiichiRuleConfig())

    /** 規則登記的選擇方式決定提交內容。 */
    @Test
    fun `a registered handler decides the submission`() {
        val registry = RuleDecisionAiRegistry().apply { register(RuleDecisionAiDefinition(module.id) { _, _ -> CHOSEN }) }

        assertEquals(CHOSEN, registry.decide(context(), module))
    }

    /** 選擇方式不處理這個步驟，或規則沒有登記時，使用預設提交。 */
    @Test
    fun `the rule default is used when no handler decides`() {
        val declining = RuleDecisionAiRegistry().apply { register(RuleDecisionAiDefinition(module.id) { _, _ -> null }) }

        assertEquals(RULE_DEFAULT, declining.decide(context(), module))
        assertEquals(RULE_DEFAULT, RuleDecisionAiRegistry().decide(context(), module))
    }

    /** 策略服務把選擇交給這一局規則登記的選擇方式。 */
    @Test
    fun `strategy services route the decision to the rule of the match`() {
        val moduleRegistry = ExpectationFixtures.moduleRegistry
        val services = RegisteredAiStrategyServices(
            moduleRegistry = moduleRegistry,
            extensionActionRegistry = ExtensionGameActionAiRegistry(moduleRegistry),
            opponentModelRegistry = OpponentModelRegistry(),
            ruleDecisionAiRegistry = RuleDecisionAiRegistry().apply { register(RuleDecisionAiDefinition(module.id) { _, _ -> CHOSEN }) },
        )

        assertEquals(CHOSEN, services.ruleDecision(context()))
    }

    /** 同一個規則不能登記兩次，凍結後不能再登記。 */
    @Test
    fun `duplicate and late registrations fail`() {
        val registry = RuleDecisionAiRegistry().apply { register(RuleDecisionAiDefinition(module.id) { _, _ -> null }) }

        assertFailsWith<IllegalArgumentException> { registry.register(RuleDecisionAiDefinition(module.id) { _, _ -> null }) }
        registry.freeze()
        assertFailsWith<IllegalStateException> { registry.register(RuleDecisionAiDefinition("example:late") { _, _ -> null }) }
    }

    /**
     * 建立一位玩家的規則選擇情境。
     *
     * @return 情境。
     */
    private fun context(): RuleDecisionAiContext {
        val player = FakeMahjongPlayerFactory.create()
        return RuleDecisionAiContext(
            snapshot = FakeRiichiTableStateFactory.create(players = listOf(player), config = RiichiRuleConfig()).toSnapshot(visibleHandPlayerIds = setOf(player.id)),
            selfId = player.id,
            timing = RuleDecisionTiming.ROUND_START,
            stepId = "example:step",
            inputSpec = RuleDecisionInputSpec.SingleChoice(optionIds = listOf("example:first", "example:second")),
        )
    }

    /** 測試常數。 */
    private companion object {
        /** 依輸入規格產生的預設提交：第一個選項。 */
        val RULE_DEFAULT = RuleDecisionSubmission.Choice("example:first")

        /** 登記的選擇方式的提交。 */
        val CHOSEN = RuleDecisionSubmission.Choice("example:second")
    }
}
