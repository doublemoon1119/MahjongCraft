package com.doublemoon1119.mahjongcraft.rules.testing

import com.doublemoon1119.mahjongcraft.ai.ExtensionGameActionAiRegistry
import com.doublemoon1119.mahjongcraft.ai.RegisteredAiStrategyServices
import com.doublemoon1119.mahjongcraft.ai.RuleDecisionAiRegistry
import com.doublemoon1119.mahjongcraft.ai.api.extension.v0.AiStrategyServices
import com.doublemoon1119.mahjongcraft.ai.expectation.OpponentModelRegistry
import com.doublemoon1119.mahjongcraft.extension.MahjongExtension
import com.doublemoon1119.mahjongcraft.extension.platform.CoreExtensionRegistries
import com.doublemoon1119.mahjongcraft.extension.testing.registry.extensionTestRegistries
import com.doublemoon1119.mahjongcraft.extension.testing.registry.headlessFlowRegistries
import com.doublemoon1119.mahjongcraft.flow.common.error.platform.ExtensionFailurePolicy
import com.doublemoon1119.mahjongcraft.flow.common.game.service.WinCelebrationCueFailureReporter
import com.doublemoon1119.mahjongcraft.flow.common.game.service.WinCelebrationCueResolverRegistry
import com.doublemoon1119.mahjongcraft.flow.common.game.service.WinCelebrationCueResolverRegistryImpl
import com.doublemoon1119.mahjongcraft.flow.server.headless.HeadlessFlowRegistries
import com.doublemoon1119.mahjongcraft.format.persistence.component.registerBuiltInComponentPersistence
import com.doublemoon1119.mahjongcraft.format.persistence.component.registerBuiltInComponentViewPersistence
import com.doublemoon1119.mahjongcraft.format.persistence.game.registerBuiltInDiscardPilePersistence
import com.doublemoon1119.mahjongcraft.format.persistence.registry.PersistenceRegistries
import com.doublemoon1119.mahjongcraft.format.persistence.registry.emptyPersistenceRegistries
import com.doublemoon1119.mahjongcraft.format.protocol.conversion.platform.DefaultNetworkDtoRegistries
import com.doublemoon1119.mahjongcraft.format.protocol.conversion.platform.NetworkDtoRegistries
import com.doublemoon1119.mahjongcraft.format.protocol.conversion.platform.NetworkJson
import com.doublemoon1119.mahjongcraft.logic.registry.MahjongModuleRegistry
import com.doublemoon1119.mahjongcraft.logic.registry.platform.MahjongModuleRegistryImpl
import com.doublemoon1119.mahjongcraft.rules.guobiao.extension.GuobiaoMahjongExtension
import com.doublemoon1119.mahjongcraft.rules.hongkong.extension.HongKongMahjongExtension
import com.doublemoon1119.mahjongcraft.rules.riichi.extension.RiichiMahjongExtension
import com.doublemoon1119.mahjongcraft.rules.sichuan.extension.SichuanMahjongExtension
import com.doublemoon1119.mahjongcraft.rules.taiwan.extension.TaiwanMahjongExtension

/** 隨 MahjongCraft 發布的規則 extension，依正式登記順序排列。 */
private val bundledRuleExtensions: List<MahjongExtension> = listOf(RiichiMahjongExtension, TaiwanMahjongExtension, SichuanMahjongExtension, GuobiaoMahjongExtension, HongKongMahjongExtension)

/**
 * 測試用：在單一 registry 登記所有隨 MahjongCraft 發布之規則 extension 的規則模組。
 *
 * @param registry 接收規則模組的登記表。
 */
fun registerBundledRuleModules(registry: MahjongModuleRegistry) {
    bundledRuleExtensions.forEach { it.registerRuleModules(registry) }
}

/**
 * 測試用：登記所有隨 MahjongCraft 發布之規則 extension 的網路 DTO。
 *
 * @param registries 接收網路 DTO 的登記表。
 */
fun registerBundledNetworkDtos(registries: NetworkDtoRegistries) {
    bundledRuleExtensions.forEach { it.registerNetworkDtos(registries) }
}

/** 測試用：建立已登記所有隨 MahjongCraft 發布之規則 extension 網路 DTO 的網路格式。 */
fun bundledNetworkJson(): NetworkJson = NetworkJson(DefaultNetworkDtoRegistries().also(::registerBundledNetworkDtos))

/** 測試用：建立已登記所有隨 MahjongCraft 發布之規則 extension 存檔 mapper、尚未凍結的 persistence registries。 */
fun bundledPersistenceRegistries(): PersistenceRegistries = emptyPersistenceRegistries().apply {
    registerBuiltInDiscardPilePersistence(discardPiles)
    registerBuiltInComponentPersistence(components)
    registerBuiltInComponentViewPersistence(componentViews)
    bundledRuleExtensions.forEach { it.registerPersistenceDtos(this) }
}

/** 測試用：建立已登記所有隨 MahjongCraft 發布之規則 extension 胡牌演出提示、並已凍結的 registry。 */
fun bundledWinCelebrationCueResolverRegistry(): WinCelebrationCueResolverRegistry = WinCelebrationCueResolverRegistryImpl(ExtensionFailurePolicy.Default, WinCelebrationCueFailureReporter.NONE).apply {
    bundledRuleExtensions.forEach { it.registerWinCelebrationCueResolvers(this) }
    freeze()
}

/**
 * 測試用：以這組 registry 提供給 AI 策略的執行期服務。
 *
 * @return 使用 [CoreExtensionRegistries.moduleRegistry]、[CoreExtensionRegistries.gameActionAiRegistry]、
 *   [CoreExtensionRegistries.opponentModelRegistry] 與 [CoreExtensionRegistries.ruleDecisionAiRegistry] 的服務。
 */
fun CoreExtensionRegistries.aiStrategyServices(): AiStrategyServices = RegisteredAiStrategyServices(
    moduleRegistry = moduleRegistry,
    extensionActionRegistry = gameActionAiRegistry,
    opponentModelRegistry = opponentModelRegistry,
    ruleDecisionAiRegistry = ruleDecisionAiRegistry,
)

/**
 * 測試用：所有登記表都是空的 AI 策略執行期服務，給只登記或解析策略、不讓策略實際決策的測試使用。
 *
 * @return 沒有任何規則、擴充動作轉換方式、對手模型與規則選擇方式的服務。
 */
fun emptyAiStrategyServices(): AiStrategyServices {
    val moduleRegistry = MahjongModuleRegistryImpl()
    return RegisteredAiStrategyServices(
        moduleRegistry = moduleRegistry,
        extensionActionRegistry = ExtensionGameActionAiRegistry(moduleRegistry),
        opponentModelRegistry = OpponentModelRegistry(),
        ruleDecisionAiRegistry = RuleDecisionAiRegistry(),
    )
}

/**
 * 測試用：以規則中立的內建整合與所有隨 MahjongCraft 發布之規則 extension 完成登記並凍結的完整 registry。
 *
 * @param additionalExtensions 額外參與同一次公開 bootstrap 的測試或第三方 extension。
 */
fun bundledCoreExtensionRegistries(additionalExtensions: List<MahjongExtension> = emptyList()): CoreExtensionRegistries = extensionTestRegistries(bundledRuleExtensions + additionalExtensions)

/**
 * 測試用：以 [bundledCoreExtensionRegistries] 建立無頭流程使用的 registry。
 *
 * @param registries 已完成登記的內建 registry；預設建立新的一份。
 * @return 無頭流程使用的 registry。
 */
fun bundledHeadlessFlowRegistries(registries: CoreExtensionRegistries = bundledCoreExtensionRegistries()): HeadlessFlowRegistries = registries.headlessFlowRegistries()
