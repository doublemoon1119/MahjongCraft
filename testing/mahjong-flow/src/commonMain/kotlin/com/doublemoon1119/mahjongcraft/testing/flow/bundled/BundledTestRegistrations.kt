package com.doublemoon1119.mahjongcraft.testing.flow.bundled

import com.doublemoon1119.mahjongcraft.ai.BuiltInAiStrategyKeys
import com.doublemoon1119.mahjongcraft.ai.ExtensionGameActionAiRegistry
import com.doublemoon1119.mahjongcraft.ai.MahjongAiStrategyRegistry
import com.doublemoon1119.mahjongcraft.ai.MahjongAiStrategyRegistryImpl
import com.doublemoon1119.mahjongcraft.ai.RegisteredAiStrategyServices
import com.doublemoon1119.mahjongcraft.ai.api.extension.AiStrategyServices
import com.doublemoon1119.mahjongcraft.ai.expectation.OpponentModelRegistry
import com.doublemoon1119.mahjongcraft.bundled.BuiltInMahjongExtension
import com.doublemoon1119.mahjongcraft.bundled.BundledMahjongExtensions
import com.doublemoon1119.mahjongcraft.extension.CoreExtensionRegistries
import com.doublemoon1119.mahjongcraft.extension.MahjongExtension
import com.doublemoon1119.mahjongcraft.extension.MahjongExtensionBootstrap
import com.doublemoon1119.mahjongcraft.flow.common.error.internal.ExtensionFailurePolicy
import com.doublemoon1119.mahjongcraft.flow.common.game.event.internal.GameEventPublicMarkerResolverRegistry
import com.doublemoon1119.mahjongcraft.flow.common.game.service.WinCelebrationCueFailureReporter
import com.doublemoon1119.mahjongcraft.flow.common.game.service.WinCelebrationCueResolverRegistry
import com.doublemoon1119.mahjongcraft.flow.common.game.service.WinCelebrationCueResolverRegistryImpl
import com.doublemoon1119.mahjongcraft.flow.network.dto.rule.internal.DefaultNetworkDtoRegistries
import com.doublemoon1119.mahjongcraft.flow.network.dto.rule.internal.NetworkDtoRegistries
import com.doublemoon1119.mahjongcraft.flow.network.dto.rule.internal.NetworkJson
import com.doublemoon1119.mahjongcraft.flow.persistence.format.component.registerBuiltInComponentPersistence
import com.doublemoon1119.mahjongcraft.flow.persistence.format.registry.PersistenceRegistries
import com.doublemoon1119.mahjongcraft.flow.persistence.format.registry.emptyPersistenceRegistries
import com.doublemoon1119.mahjongcraft.flow.server.game.history.generation.HeadlessHistoryRegistries
import com.doublemoon1119.mahjongcraft.flow.server.game.orchestration.ExtensionGameActionCommandFactoryRegistry
import com.doublemoon1119.mahjongcraft.flow.server.game.orchestration.ExtensionGameCommandExecutorRegistry
import com.doublemoon1119.mahjongcraft.flow.server.game.orchestration.PostActionExhaustiveDrawResolverRegistry
import com.doublemoon1119.mahjongcraft.flow.server.game.orchestration.PostReactionRoundOutcomeResolverRegistry
import com.doublemoon1119.mahjongcraft.flow.server.game.orchestration.RuleDecisionResolverRegistry
import com.doublemoon1119.mahjongcraft.flow.server.game.orchestration.WinRoundContinuationResolverRegistry
import com.doublemoon1119.mahjongcraft.flow.server.game.service.WinSettlementDetailFailureReporter
import com.doublemoon1119.mahjongcraft.flow.server.game.service.WinSettlementDetailResolverRegistry
import com.doublemoon1119.mahjongcraft.logic.component.ComponentRegistryImpl
import com.doublemoon1119.mahjongcraft.logic.module.MahjongModuleRegistry
import com.doublemoon1119.mahjongcraft.logic.module.internal.MahjongModuleRegistryImpl
import com.doublemoon1119.mahjongcraft.logic.tile.internal.TileTypeRegistryImpl

/** 測試用：在單一 registry 登記所有隨 MahjongCraft 發布之規則 extension 的規則模組。 */
fun MahjongModuleRegistry.registerBundledRuleModules() {
    BundledMahjongExtensions.all.forEach { it.registerRuleModules(this) }
}

/** 測試用：登記所有隨 MahjongCraft 發布之規則 extension 的網路 DTO。 */
fun NetworkDtoRegistries.registerBundledNetworkDtos() {
    BundledMahjongExtensions.all.forEach { it.registerNetworkDtos(this) }
}

/** 測試用：建立已登記所有隨 MahjongCraft 發布之規則 extension 網路 DTO 的網路格式。 */
fun bundledNetworkJson(): NetworkJson = NetworkJson(DefaultNetworkDtoRegistries().apply { registerBundledNetworkDtos() })

/** 測試用：建立已登記所有隨 MahjongCraft 發布之規則 extension 存檔 mapper、尚未凍結的 persistence registries。 */
fun bundledPersistenceRegistries(): PersistenceRegistries = emptyPersistenceRegistries().apply {
    registerBuiltInComponentPersistence(components)
    BundledMahjongExtensions.all.forEach { it.registerPersistenceDtos(this) }
}

/** 測試用：建立已登記所有隨 MahjongCraft 發布之規則 extension 胡牌演出提示、並已凍結的 registry。 */
fun bundledWinCelebrationCueResolverRegistry(): WinCelebrationCueResolverRegistry = WinCelebrationCueResolverRegistryImpl(ExtensionFailurePolicy.Default, WinCelebrationCueFailureReporter.NONE).apply {
    BundledMahjongExtensions.all.forEach { it.registerWinCelebrationCueResolvers(this) }
    freeze()
}

/**
 * 測試用：以這組 registry 提供給 AI 策略的執行期服務。
 *
 * @return 使用 [CoreExtensionRegistries.moduleRegistry]、[CoreExtensionRegistries.gameActionAiRegistry] 與
 *   [CoreExtensionRegistries.opponentModelRegistry] 的服務。
 */
fun CoreExtensionRegistries.aiStrategyServices(): AiStrategyServices = RegisteredAiStrategyServices(
    moduleRegistry = moduleRegistry,
    extensionActionRegistry = gameActionAiRegistry,
    opponentModelRegistry = opponentModelRegistry,
)

/**
 * 測試用：所有登記表都是空的 AI 策略執行期服務，給只登記或解析策略、不讓策略實際決策的測試使用。
 *
 * @return 沒有任何規則、擴充動作轉換方式與對手模型的服務。
 */
fun emptyAiStrategyServices(): AiStrategyServices {
    val moduleRegistry = MahjongModuleRegistryImpl()
    return RegisteredAiStrategyServices(
        moduleRegistry = moduleRegistry,
        extensionActionRegistry = ExtensionGameActionAiRegistry(moduleRegistry),
        opponentModelRegistry = OpponentModelRegistry(),
    )
}

/** 測試用：以 [BuiltInMahjongExtension] 登記內建 AI 策略。 */
fun MahjongAiStrategyRegistry.registerBuiltInAiStrategies() {
    BuiltInMahjongExtension().registerAiStrategies(this)
}

/**
 * 測試用：以 [BuiltInMahjongExtension] 與所有隨 MahjongCraft 發布之規則 extension 完成登記並凍結的完整 registry。
 *
 * @param additionalExtensions 額外參與同一次公開 bootstrap 的測試或第三方 extension。
 */
fun bundledCoreExtensionRegistries(additionalExtensions: List<MahjongExtension> = emptyList()): CoreExtensionRegistries {
    val moduleRegistry = MahjongModuleRegistryImpl()
    val gameActionAiRegistry = ExtensionGameActionAiRegistry(moduleRegistry)
    val opponentModelRegistry = OpponentModelRegistry()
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
            ),
        ),
        opponentModelRegistry = opponentModelRegistry,
        gameActionCommandFactoryRegistry = ExtensionGameActionCommandFactoryRegistry(),
        gameCommandRegistry = ExtensionGameCommandExecutorRegistry(),
        postReactionRoundOutcomeResolverRegistry = PostReactionRoundOutcomeResolverRegistry(),
        postActionExhaustiveDrawResolverRegistry = PostActionExhaustiveDrawResolverRegistry(),
        ruleDecisionResolverRegistry = RuleDecisionResolverRegistry(),
        winRoundContinuationResolverRegistry = WinRoundContinuationResolverRegistry(),
        winSettlementDetailResolverRegistry = WinSettlementDetailResolverRegistry(componentRegistry, ExtensionFailurePolicy.Default, WinSettlementDetailFailureReporter.NONE),
        gameEventPublicMarkerResolverRegistry = GameEventPublicMarkerResolverRegistry(),
    )
    MahjongExtensionBootstrap.registerAndFreeze(
        extensions = BundledMahjongExtensions.all + additionalExtensions,
        registries = registries,
        builtIn = BuiltInMahjongExtension(),
        failurePolicy = ExtensionFailurePolicy.Default,
    )
    return registries
}

/**
 * 測試用：以 [bundledCoreExtensionRegistries] 建立無頭歷史生成使用的 registry。
 *
 * @param registries 已完成登記的內建 registry；預設建立新的一份。
 * @return 無頭歷史生成使用的 registry。
 */
fun bundledHeadlessHistoryRegistries(registries: CoreExtensionRegistries = bundledCoreExtensionRegistries()): HeadlessHistoryRegistries = HeadlessHistoryRegistries(
    moduleRegistry = registries.moduleRegistry,
    componentRegistry = registries.componentRegistry,
    aiStrategyRegistry = registries.aiStrategyRegistry,
    winCelebrationCueResolverRegistry = registries.winCelebrationCueResolverRegistry,
    postActionExhaustiveDrawResolverRegistry = registries.postActionExhaustiveDrawResolverRegistry,
    postReactionRoundOutcomeResolverRegistry = registries.postReactionRoundOutcomeResolverRegistry,
    winRoundContinuationResolverRegistry = registries.winRoundContinuationResolverRegistry,
    winSettlementDetailResolverRegistry = registries.winSettlementDetailResolverRegistry,
    gameCommandRegistry = registries.gameCommandRegistry,
    ruleDecisionResolverRegistry = registries.ruleDecisionResolverRegistry,
)
