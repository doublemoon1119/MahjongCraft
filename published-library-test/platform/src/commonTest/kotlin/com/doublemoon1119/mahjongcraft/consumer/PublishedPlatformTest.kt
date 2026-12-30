package com.doublemoon1119.mahjongcraft.consumer

import com.doublemoon1119.mahjongcraft.ai.BuiltInAiStrategyKeys
import com.doublemoon1119.mahjongcraft.ai.ExtensionGameActionAiRegistry
import com.doublemoon1119.mahjongcraft.ai.MahjongAiStrategyRegistryImpl
import com.doublemoon1119.mahjongcraft.ai.RegisteredAiStrategyServices
import com.doublemoon1119.mahjongcraft.ai.RuleDecisionAiRegistry
import com.doublemoon1119.mahjongcraft.ai.expectation.OpponentModelRegistry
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
import com.doublemoon1119.mahjongcraft.format.persistence.registry.emptyPersistenceRegistries
import com.doublemoon1119.mahjongcraft.format.protocol.conversion.platform.DefaultNetworkDtoRegistries
import com.doublemoon1119.mahjongcraft.logic.MahjongCraftPlatformApi
import com.doublemoon1119.mahjongcraft.logic.registry.ComponentRegistryImpl
import com.doublemoon1119.mahjongcraft.logic.registry.platform.MahjongModuleRegistryImpl
import com.doublemoon1119.mahjongcraft.logic.registry.platform.TileTypeRegistryImpl
import kotlin.test.Test
import kotlin.test.assertTrue

/** 以發布的函式庫像平台一樣建立擴充登記。這些是平台 API，使用者要明確同意。 */
@OptIn(MahjongCraftPlatformApi::class)
class PublishedPlatformTest {
    /** 只宣告擴充 API 與伺服器流程就能建立全部登記處，並完成登記。 */
    @Test
    fun aPlatformSetsUpTheExtensionRegistries() {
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

        MahjongExtensionBootstrap.registerAndFreeze(extensions = emptyList(), registries = registries, failurePolicy = ExtensionFailurePolicy.Default)

        assertTrue(registries.moduleRegistry.getAllModuleIds().isEmpty())
    }
}
