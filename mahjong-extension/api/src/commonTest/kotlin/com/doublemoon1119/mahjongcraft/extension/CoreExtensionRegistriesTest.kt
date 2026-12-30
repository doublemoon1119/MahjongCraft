package com.doublemoon1119.mahjongcraft.extension

import com.doublemoon1119.mahjongcraft.ai.ExtensionGameActionAiRegistry
import com.doublemoon1119.mahjongcraft.ai.MahjongAiStrategyRegistryImpl
import com.doublemoon1119.mahjongcraft.ai.RandomAiStrategy
import com.doublemoon1119.mahjongcraft.ai.RuleDecisionAiRegistry
import com.doublemoon1119.mahjongcraft.ai.api.extension.v0.MahjongAiStrategyDefinition
import com.doublemoon1119.mahjongcraft.ai.api.extension.v0.OpponentModelDefinition
import com.doublemoon1119.mahjongcraft.ai.expectation.NeutralOpponentModel
import com.doublemoon1119.mahjongcraft.ai.expectation.OpponentModelRegistry
import com.doublemoon1119.mahjongcraft.extension.platform.CoreExtensionRegistries
import com.doublemoon1119.mahjongcraft.flow.api.extension.v0.GameEventPublicMarkerResolver
import com.doublemoon1119.mahjongcraft.flow.api.extension.v0.GameEventPublicMarkerResolverDefinition
import com.doublemoon1119.mahjongcraft.flow.common.error.platform.ExtensionFailurePolicy
import com.doublemoon1119.mahjongcraft.flow.common.game.event.platform.GameEventPublicMarkerResolverRegistry
import com.doublemoon1119.mahjongcraft.flow.common.game.model.WinRoundContinuationContext
import com.doublemoon1119.mahjongcraft.flow.common.game.model.WinRoundDirective
import com.doublemoon1119.mahjongcraft.flow.common.game.service.WinCelebrationCueFailureReporter
import com.doublemoon1119.mahjongcraft.flow.common.game.service.WinCelebrationCueResolverRegistryImpl
import com.doublemoon1119.mahjongcraft.flow.common.game.statistics.platform.PlayerStatisticsItemRegistry
import com.doublemoon1119.mahjongcraft.flow.server.api.extension.v0.WinRoundContinuationResolver
import com.doublemoon1119.mahjongcraft.flow.server.game.action.ExtensionGameActionCommandFactoryRegistry
import com.doublemoon1119.mahjongcraft.flow.server.game.command.ExtensionGameCommandExecutorRegistry
import com.doublemoon1119.mahjongcraft.flow.server.game.presentation.WinSettlementDetailFailureReporter
import com.doublemoon1119.mahjongcraft.flow.server.game.presentation.WinSettlementDetailResolverRegistry
import com.doublemoon1119.mahjongcraft.flow.server.game.round.PostReactionRoundOutcomeResolverRegistry
import com.doublemoon1119.mahjongcraft.flow.server.game.round.WinRoundContinuationResolverRegistry
import com.doublemoon1119.mahjongcraft.flow.server.game.ruledecision.RuleDecisionResolverRegistry
import com.doublemoon1119.mahjongcraft.flow.server.game.step.PostActionExhaustiveDrawResolverRegistry
import com.doublemoon1119.mahjongcraft.format.persistence.registry.emptyPersistenceRegistries
import com.doublemoon1119.mahjongcraft.format.protocol.conversion.platform.DefaultNetworkDtoRegistries
import com.doublemoon1119.mahjongcraft.logic.module.MahjongRuleModule
import com.doublemoon1119.mahjongcraft.logic.registry.ComponentRegistryImpl
import com.doublemoon1119.mahjongcraft.logic.registry.platform.MahjongModuleRegistryImpl
import com.doublemoon1119.mahjongcraft.logic.registry.platform.TileTypeRegistryImpl
import com.doublemoon1119.mahjongcraft.rules.riichi.extension.RiichiMahjongExtension
import com.doublemoon1119.mahjongcraft.rules.riichi.logic.config.RiichiRuleModuleIds
import com.doublemoon1119.mahjongcraft.rules.testing.bundledCoreExtensionRegistries
import com.doublemoon1119.mahjongcraft.rules.testing.emptyAiStrategyServices
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFailsWith
import kotlin.test.assertTrue

/** 驗證 [CoreExtensionRegistries] 的集中凍結入口與診斷快照。 */
class CoreExtensionRegistriesTest {
    /** 驗證 [CoreExtensionRegistries.freezeAll] 會凍結具有公開狀態的 core registry，AI 策略與對手模型 registry 也不能再登記。 */
    @Test
    fun `freeze all freezes every core registry`() {
        val registries = registries()
        registries.aiStrategyRegistry.register(MahjongAiStrategyDefinition(RandomAiStrategy.KEY) { RandomAiStrategy(it) })

        registries.freezeAll()

        assertTrue(registries.tileTypeRegistry.isFrozen)
        assertTrue(registries.winSettlementDetailResolverRegistry.isFrozen)
        assertTrue(registries.gameEventPublicMarkerResolverRegistry.isFrozen)
        assertTrue(registries.playerStatisticsItemRegistry.isFrozen)
        assertFailsWith<IllegalStateException> {
            registries.aiStrategyRegistry.register(MahjongAiStrategyDefinition("example:late") { RandomAiStrategy(it) })
        }
        assertFailsWith<IllegalStateException> {
            registries.opponentModelRegistry.register(OpponentModelDefinition("example:late") { _, depth -> NeutralOpponentModel(depth) })
        }
    }

    /** 驗證公開事件標記 resolver 會出現在 bootstrap 診斷快照。 */
    @Test
    fun `registration snapshot tracks public event marker resolvers`() {
        val registries = registries()
        val before = registries.registrationSnapshot()
        registries.gameEventPublicMarkerResolverRegistry.register(
            definition = GameEventPublicMarkerResolverDefinition("example:pairing", object : GameEventPublicMarkerResolver {}),
        )

        assertEquals(
            expected = listOf(
                element = ExtensionRegistrationCategory(
                    id = "mahjongcraft:game_event_public_marker_resolver",
                    displayName = "Game Event Public Marker Resolver",
                    registrationIds = listOf("example:pairing"),
                ),
            ),
            actual = before.additionsSince(registries.registrationSnapshot()),
        )
    }

    /** 驗證診斷快照包含對手模型，新登記的規則會出現在前後快照的差異中。 */
    @Test
    fun `registration snapshot tracks opponent models`() {
        val registries = registries()
        val before = registries.registrationSnapshot()
        RiichiMahjongExtension.registerOpponentModels(registries.opponentModelRegistry)

        assertEquals(
            expected = listOf(
                element = ExtensionRegistrationCategory(
                    id = "mahjongcraft:opponent_model",
                    displayName = "Opponent Model",
                    registrationIds = listOf(RiichiRuleModuleIds.RIICHI, RiichiRuleModuleIds.THREE_PLAYER),
                ),
            ),
            actual = before.additionsSince(registries.registrationSnapshot()),
        )
    }

    /** 驗證診斷快照包含 AI 策略與規則的預設策略，新登記的項目會出現在前後快照的差異中。 */
    @Test
    fun `registration snapshot tracks ai strategies`() {
        val registries = registries()
        val before = registries.registrationSnapshot()
        registries.aiStrategyRegistry.register(MahjongAiStrategyDefinition(RandomAiStrategy.KEY) { RandomAiStrategy(it) })

        registries.aiStrategyRegistry.registerRuleDefault("example:rule", RandomAiStrategy.KEY)

        assertEquals(
            expected = listOf(ExtensionRegistrationCategory("mahjongcraft:ai_strategy", "AI Strategy", listOf(RandomAiStrategy.KEY, "rule_default:example:rule=${RandomAiStrategy.KEY}"))),
            actual = before.additionsSince(registries.registrationSnapshot()),
        )
    }

    /** 驗證胡牌後續 resolver 的診斷快照保留規則模組與 resolver 的完整登記身分。 */
    @Test
    fun `registration snapshot keeps scoped continuation resolver keys`() {
        val registries = registries()
        registries.winRoundContinuationResolverRegistry.register(
            resolver = scopedResolver(id = "example:shared", ruleModuleId = "example:first"),
        )
        registries.winRoundContinuationResolverRegistry.register(
            resolver = scopedResolver(id = "example:shared", ruleModuleId = "example:second"),
        )

        val category = registries.registrationSnapshot().toCategories().single {
            it.id == CoreExtensionRegistrationCategoryIds.WIN_ROUND_CONTINUATION_RESOLVER
        }

        assertEquals(
            expected = listOf("example:first/example:shared", "example:second/example:shared"),
            actual = category.registrationIds,
        )
    }

    /** 建立只用於診斷快照測試的胡牌後續 resolver。 */
    private fun scopedResolver(id: String, ruleModuleId: String): WinRoundContinuationResolver = object : WinRoundContinuationResolver {
        override val id: String = id
        override val ruleModuleId: String = ruleModuleId
        override val priority: Int = 0

        override fun resolve(context: WinRoundContinuationContext, ruleModule: MahjongRuleModule<*>): WinRoundDirective? = null
    }

    /** 所有子 registry 皆為空的測試集合。 */
    private fun registries(): CoreExtensionRegistries = CoreExtensionRegistries(
        moduleRegistry = MahjongModuleRegistryImpl(),
        tileTypeRegistry = TileTypeRegistryImpl(),
        componentRegistry = ComponentRegistryImpl(),
        networkRegistries = DefaultNetworkDtoRegistries(),
        persistenceRegistries = emptyPersistenceRegistries(),
        winCelebrationCueResolverRegistry = WinCelebrationCueResolverRegistryImpl(ExtensionFailurePolicy.Default, WinCelebrationCueFailureReporter.NONE),
        gameActionAiRegistry = ExtensionGameActionAiRegistry(MahjongModuleRegistryImpl()),
        aiStrategyRegistry = MahjongAiStrategyRegistryImpl(defaultKey = RandomAiStrategy.KEY, services = emptyAiStrategyServices()),
        opponentModelRegistry = OpponentModelRegistry(),
        ruleDecisionAiRegistry = RuleDecisionAiRegistry(),
        gameActionCommandFactoryRegistry = ExtensionGameActionCommandFactoryRegistry(),
        gameCommandRegistry = ExtensionGameCommandExecutorRegistry(),
        postReactionRoundOutcomeResolverRegistry = PostReactionRoundOutcomeResolverRegistry(),
        postActionExhaustiveDrawResolverRegistry = PostActionExhaustiveDrawResolverRegistry(),
        ruleDecisionResolverRegistry = RuleDecisionResolverRegistry(),
        winRoundContinuationResolverRegistry = WinRoundContinuationResolverRegistry(),
        winSettlementDetailResolverRegistry = WinSettlementDetailResolverRegistry(bundledCoreExtensionRegistries().componentRegistry, ExtensionFailurePolicy.Default, WinSettlementDetailFailureReporter.NONE),
        gameEventPublicMarkerResolverRegistry = GameEventPublicMarkerResolverRegistry(),
        playerStatisticsItemRegistry = PlayerStatisticsItemRegistry(),
    )
}
