package com.doublemoon1119.mahjongcraft.flow.server.game.automation

import com.doublemoon1119.mahjongcraft.ai.MahjongAiStrategyRegistryImpl
import com.doublemoon1119.mahjongcraft.ai.api.extension.v0.AiDecisionContext
import com.doublemoon1119.mahjongcraft.ai.api.extension.v0.MahjongAiStrategy
import com.doublemoon1119.mahjongcraft.ai.api.extension.v0.MahjongAiStrategyDefinition
import com.doublemoon1119.mahjongcraft.flow.common.error.platform.ExtensionFailurePolicy
import com.doublemoon1119.mahjongcraft.flow.common.game.model.Game
import com.doublemoon1119.mahjongcraft.flow.common.game.model.GameCommand
import com.doublemoon1119.mahjongcraft.flow.common.game.model.GameFlowConfig
import com.doublemoon1119.mahjongcraft.flow.common.game.model.PendingRuleDecision
import com.doublemoon1119.mahjongcraft.flow.common.game.model.RuleDecisionConfig
import com.doublemoon1119.mahjongcraft.flow.common.game.model.RuleDecisionInputSpec
import com.doublemoon1119.mahjongcraft.flow.common.game.model.RuleDecisionStep
import com.doublemoon1119.mahjongcraft.flow.common.game.model.RuleDecisionTiming
import com.doublemoon1119.mahjongcraft.flow.server.api.extension.v0.RuleDecisionResolution
import com.doublemoon1119.mahjongcraft.flow.server.api.extension.v0.RuleDecisionResolver
import com.doublemoon1119.mahjongcraft.flow.server.game.policy.GameVisibilityPolicyImpl
import com.doublemoon1119.mahjongcraft.flow.server.game.ruledecision.RuleDecisionCapture
import com.doublemoon1119.mahjongcraft.flow.server.game.ruledecision.RuleDecisionResolverRegistry
import com.doublemoon1119.mahjongcraft.logic.base.Wind
import com.doublemoon1119.mahjongcraft.logic.config.MahjongRuleConfig
import com.doublemoon1119.mahjongcraft.logic.module.MahjongModuleDefinition
import com.doublemoon1119.mahjongcraft.logic.module.MahjongRuleModule
import com.doublemoon1119.mahjongcraft.logic.registry.platform.MahjongModuleRegistryImpl
import com.doublemoon1119.mahjongcraft.logic.table.TableState
import com.doublemoon1119.mahjongcraft.rules.riichi.logic.RiichiRuleModule
import com.doublemoon1119.mahjongcraft.rules.riichi.logic.config.RiichiRuleConfig
import com.doublemoon1119.mahjongcraft.rules.riichi.logic.config.RiichiRuleModuleIds
import com.doublemoon1119.mahjongcraft.rules.riichi.testing.FakeRiichiTableStateFactory
import com.doublemoon1119.mahjongcraft.rules.testing.bundledCoreExtensionRegistries
import com.doublemoon1119.mahjongcraft.rules.testing.emptyAiStrategyServices
import com.doublemoon1119.mahjongcraft.testing.flow.common.game.testMatchSeed
import com.doublemoon1119.mahjongcraft.testing.logic.table.FakeMahjongPlayerFactory
import kotlinx.coroutines.test.runTest
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertIs
import kotlin.test.assertNull
import kotlin.test.assertSame
import kotlin.test.assertTrue
import kotlin.time.Duration.Companion.seconds
import kotlin.uuid.Uuid

/** [RuleDecisionAiDriver] 的選人與擷取。 */
class RuleDecisionAiDriverTest {

    /** 選人只讀規則選擇與玩家資料，不建立規則模組；規則模組到擷取時才建立。 */
    @Test
    fun `selection creates no rule module`() = runTest {
        val fixtures = Fixtures(resolvers = RuleDecisionResolverRegistry().apply { register(ConfirmationResolver) })
        val aiId = Uuid.random()
        val game = ruleDecisionGame(aiId)

        val participant = fixtures.driver.nextParticipant(game)

        assertEquals(aiId, participant)
        assertEquals(0, fixtures.moduleCreations)

        assertIs<RuleDecisionCapture.Pending>(fixtures.driver.capture(game, aiId))
        assertTrue(fixtures.moduleCreations > 0)
    }

    /** 規則沒有解析器時，仍選得出參與者，擷取結果為 null，選擇視窗維持等待。 */
    @Test
    fun `capture without a resolver leaves the rule decision waiting`() = runTest {
        val fixtures = Fixtures(resolvers = RuleDecisionResolverRegistry())
        val aiId = Uuid.random()
        val game = ruleDecisionGame(aiId)

        assertEquals(aiId, fixtures.driver.nextParticipant(game))
        assertNull(fixtures.driver.capture(game, aiId))
    }

    /** AI 的策略不適用這場的規則時，請求交給這條規則的預設策略。 */
    @Test
    fun `a strategy for another rule gives way to the default of the rule`() = runTest {
        val fixtures = Fixtures(resolvers = RuleDecisionResolverRegistry().apply { register(ConfirmationResolver) })
        val ruleDefault = object : MahjongAiStrategy {
            override suspend fun decideGameCommand(context: AiDecisionContext): GameCommand = error("Not asked in this test")
        }
        fixtures.strategyRegistry.apply {
            register(MahjongAiStrategyDefinition("test:other_rule_only", setOf(RiichiRuleModuleIds.THREE_PLAYER)) { error("Not for this rule") })
            register(MahjongAiStrategyDefinition("test:rule_default", setOf(RiichiRuleModuleIds.RIICHI)) { ruleDefault })
            registerRuleDefault(RiichiRuleModuleIds.RIICHI, "test:rule_default")
        }
        val aiId = Uuid.random()

        val captured = assertIs<RuleDecisionCapture.Pending>(fixtures.driver.capture(ruleDecisionGame(aiId, strategyKey = "test:other_rule_only"), aiId))

        assertSame(ruleDefault, captured.strategy)
    }

    /**
     * 建立等待 [aiId] 確認的規則選擇。
     *
     * @param aiId 需要確認的 AI。
     * @param strategyKey 這位 AI 的策略。
     * @return 測試遊戲。
     */
    private fun ruleDecisionGame(aiId: Uuid, strategyKey: String = STRATEGY_KEY): Game = Game(
        tableState = FakeRiichiTableStateFactory.create(
            players = listOf(
                FakeMahjongPlayerFactory.create(initialSeat = Wind.EAST),
                FakeMahjongPlayerFactory.create(id = aiId, initialSeat = Wind.SOUTH),
            ),
            config = RiichiRuleConfig(),
        ),
        aiPlayerStrategyKeys = mapOf(aiId to strategyKey),
        flowConfig = GameFlowConfig(ruleDecision = RuleDecisionConfig(30.seconds)),
        pendingRuleDecision = PendingRuleDecision.open(
            step = RuleDecisionStep(
                stepId = "test:confirm",
                stepIndex = 0,
                inputSpecsByPlayerId = mapOf(aiId to RuleDecisionInputSpec.Confirmation),
            ),
            timing = RuleDecisionTiming.ROUND_START,
        ),
        matchSeed = testMatchSeed(0),
    )

    /**
     * 計算規則模組建立次數的受測環境。
     *
     * @param resolvers 規則選擇解析器登記中心。
     * @property moduleCreations 日麻規則模組被建立的次數。
     * @property strategyRegistry 解析 AI 策略的登記。
     * @property driver 受測的規則選擇驅動。
     */
    private class Fixtures(resolvers: RuleDecisionResolverRegistry) {
        var moduleCreations = 0
            private set
        private val moduleRegistry = MahjongModuleRegistryImpl().apply {
            register(
                definition = MahjongModuleDefinition(RiichiRuleConfig::class, RiichiRuleModuleIds.RIICHI) { config, id ->
                    moduleCreations++
                    RiichiRuleModule(id, config)
                },
            )
        }
        val strategyRegistry = MahjongAiStrategyRegistryImpl(defaultKey = STRATEGY_KEY, services = emptyAiStrategyServices()).apply {
            register(MahjongAiStrategyDefinition(STRATEGY_KEY) { NoCommandStrategy })
        }
        val driver = RuleDecisionAiDriver(
            moduleRegistry = moduleRegistry,
            resolverRegistry = resolvers,
            aiStrategyRegistry = strategyRegistry,
            visibilityPolicy = GameVisibilityPolicyImpl(moduleRegistry, componentRegistry = bundledCoreExtensionRegistries().componentRegistry),
            decisionExecutor = AiDecisionExecutor.direct(failurePolicy = ExtensionFailurePolicy.Default),
        )
    }

    /** 只用於擷取、不會被詢問的策略。 */
    private object NoCommandStrategy : MahjongAiStrategy {
        override suspend fun decideGameCommand(context: AiDecisionContext): GameCommand = error("Not asked in these tests")
    }

    /** 收齊確認後不改桌況的規則選擇解析器。 */
    private object ConfirmationResolver : RuleDecisionResolver {
        override val ruleModuleId: String = RiichiRuleModuleIds.RIICHI

        override fun ruleDecisionConfig(ruleConfig: MahjongRuleConfig): RuleDecisionConfig = RuleDecisionConfig(30.seconds)

        override fun begin(timing: RuleDecisionTiming, tableState: TableState, ruleModule: MahjongRuleModule<*>): RuleDecisionStep? = null

        override fun resolve(
            tableState: TableState,
            decision: PendingRuleDecision,
            ruleModule: MahjongRuleModule<*>,
        ): RuleDecisionResolution = RuleDecisionResolution(tableState, nextStep = null)
    }

    /** 測試策略的登記資訊。 */
    private companion object {
        /** 測試 AI 的策略識別碼。 */
        const val STRATEGY_KEY = "test:no_command"
    }
}
