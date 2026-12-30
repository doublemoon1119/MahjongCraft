package com.doublemoon1119.mahjongcraft.extension.testing.registry

import com.doublemoon1119.mahjongcraft.ai.BuiltInAiStrategyKeys
import com.doublemoon1119.mahjongcraft.ai.ExtensionGameActionAiRegistry
import com.doublemoon1119.mahjongcraft.ai.MahjongAiStrategyRegistryImpl
import com.doublemoon1119.mahjongcraft.ai.RegisteredAiStrategyServices
import com.doublemoon1119.mahjongcraft.ai.RuleDecisionAiRegistry
import com.doublemoon1119.mahjongcraft.ai.expectation.OpponentModelRegistry
import com.doublemoon1119.mahjongcraft.extension.MahjongExtension
import com.doublemoon1119.mahjongcraft.extension.MahjongExtensionBootstrap
import com.doublemoon1119.mahjongcraft.extension.platform.CoreExtensionRegistries
import com.doublemoon1119.mahjongcraft.flow.common.error.platform.ExtensionFailurePolicy
import com.doublemoon1119.mahjongcraft.flow.common.game.event.platform.GameEventPublicMarkerResolverRegistry
import com.doublemoon1119.mahjongcraft.flow.common.game.service.WinCelebrationCueFailureReporter
import com.doublemoon1119.mahjongcraft.flow.common.game.service.WinCelebrationCueResolverRegistryImpl
import com.doublemoon1119.mahjongcraft.flow.common.game.statistics.platform.PlayerStatisticsItemRegistry
import com.doublemoon1119.mahjongcraft.flow.server.game.action.ExtensionGameActionCommandFactoryRegistry
import com.doublemoon1119.mahjongcraft.flow.server.game.command.ExtensionGameCommandExecutorRegistry
import com.doublemoon1119.mahjongcraft.flow.server.game.presentation.WinSettlementDetailFailureReporter
import com.doublemoon1119.mahjongcraft.flow.server.game.presentation.WinSettlementDetailResolverRegistry
import com.doublemoon1119.mahjongcraft.flow.server.game.round.PostReactionRoundOutcomeResolverRegistry
import com.doublemoon1119.mahjongcraft.flow.server.game.round.WinRoundContinuationResolverRegistry
import com.doublemoon1119.mahjongcraft.flow.server.game.ruledecision.RuleDecisionResolverRegistry
import com.doublemoon1119.mahjongcraft.flow.server.game.step.PostActionExhaustiveDrawResolverRegistry
import com.doublemoon1119.mahjongcraft.flow.server.headless.HeadlessFlowRegistries
import com.doublemoon1119.mahjongcraft.format.persistence.registry.emptyPersistenceRegistries
import com.doublemoon1119.mahjongcraft.format.protocol.conversion.platform.DefaultNetworkDtoRegistries
import com.doublemoon1119.mahjongcraft.logic.registry.ComponentRegistryImpl
import com.doublemoon1119.mahjongcraft.logic.registry.platform.MahjongModuleRegistryImpl
import com.doublemoon1119.mahjongcraft.logic.registry.platform.TileTypeRegistryImpl

/**
 * 以規則中立的內建整合與 [extensions] 完成登記並凍結的完整 registry，與正式伺服器走同一次公開 bootstrap。
 *
 * @param extensions 依此順序登記的 extension。
 * @return 已凍結的 registry。
 * @throws com.doublemoon1119.mahjongcraft.extension.MahjongExtensionRegistrationException 任一 extension 登記失敗。
 */
fun extensionTestRegistries(extensions: List<MahjongExtension>): CoreExtensionRegistries {
    val moduleRegistry = MahjongModuleRegistryImpl()
    val gameActionAiRegistry = ExtensionGameActionAiRegistry(moduleRegistry)
    val opponentModelRegistry = OpponentModelRegistry()
    val ruleDecisionAiRegistry = RuleDecisionAiRegistry()
    val componentRegistry = ComponentRegistryImpl()
    val registries = CoreExtensionRegistries(
        moduleRegistry = moduleRegistry,
        tileTypeRegistry = TileTypeRegistryImpl(),
        componentRegistry = componentRegistry,
        networkRegistries = DefaultNetworkDtoRegistries(),
        persistenceRegistries = emptyPersistenceRegistries(),
        winCelebrationCueResolverRegistry = WinCelebrationCueResolverRegistryImpl(ExtensionFailurePolicy.Default, WinCelebrationCueFailureReporter.NONE),
        gameActionAiRegistry = gameActionAiRegistry,
        aiStrategyRegistry = MahjongAiStrategyRegistryImpl(
            defaultKey = BuiltInAiStrategyKeys.BEGINNER,
            services = RegisteredAiStrategyServices(
                moduleRegistry = moduleRegistry,
                extensionActionRegistry = gameActionAiRegistry,
                opponentModelRegistry = opponentModelRegistry,
                ruleDecisionAiRegistry = ruleDecisionAiRegistry,
            ),
        ),
        opponentModelRegistry = opponentModelRegistry,
        ruleDecisionAiRegistry = ruleDecisionAiRegistry,
        gameActionCommandFactoryRegistry = ExtensionGameActionCommandFactoryRegistry(),
        gameCommandRegistry = ExtensionGameCommandExecutorRegistry(),
        postReactionRoundOutcomeResolverRegistry = PostReactionRoundOutcomeResolverRegistry(),
        postActionExhaustiveDrawResolverRegistry = PostActionExhaustiveDrawResolverRegistry(),
        ruleDecisionResolverRegistry = RuleDecisionResolverRegistry(),
        winRoundContinuationResolverRegistry = WinRoundContinuationResolverRegistry(),
        winSettlementDetailResolverRegistry = WinSettlementDetailResolverRegistry(componentRegistry, ExtensionFailurePolicy.Default, WinSettlementDetailFailureReporter.NONE),
        gameEventPublicMarkerResolverRegistry = GameEventPublicMarkerResolverRegistry(),
        playerStatisticsItemRegistry = PlayerStatisticsItemRegistry(),
    )
    MahjongExtensionBootstrap.registerAndFreeze(
        extensions = extensions,
        registries = registries,
        failurePolicy = ExtensionFailurePolicy.Default,
    )
    return registries
}

/**
 * 無頭流程使用的 registry，取自這組已完成登記的 registry。
 *
 * @receiver 已完成登記並凍結的 registry。
 * @return 無頭流程使用的 registry。
 */
fun CoreExtensionRegistries.headlessFlowRegistries(): HeadlessFlowRegistries = HeadlessFlowRegistries(
    moduleRegistry = moduleRegistry,
    componentRegistry = componentRegistry,
    aiStrategyRegistry = aiStrategyRegistry,
    winCelebrationCueResolverRegistry = winCelebrationCueResolverRegistry,
    postActionExhaustiveDrawResolverRegistry = postActionExhaustiveDrawResolverRegistry,
    postReactionRoundOutcomeResolverRegistry = postReactionRoundOutcomeResolverRegistry,
    winRoundContinuationResolverRegistry = winRoundContinuationResolverRegistry,
    winSettlementDetailResolverRegistry = winSettlementDetailResolverRegistry,
    gameCommandRegistry = gameCommandRegistry,
    gameActionCommandFactoryRegistry = gameActionCommandFactoryRegistry,
    ruleDecisionResolverRegistry = ruleDecisionResolverRegistry,
)
