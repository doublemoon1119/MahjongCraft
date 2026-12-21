package com.doublemoon1119.mahjongcraft.example

import com.doublemoon1119.mahjongcraft.ai.api.extension.v0.MahjongAiStrategyDefinition
import com.doublemoon1119.mahjongcraft.ai.api.registration.v0.MahjongAiStrategyRegistrar
import com.doublemoon1119.mahjongcraft.example.action.registerExamplePairingRevealHandFactory
import com.doublemoon1119.mahjongcraft.example.action.registerExamplePairingRevealHandHandler
import com.doublemoon1119.mahjongcraft.example.ai.ExampleAiStrategyIds
import com.doublemoon1119.mahjongcraft.example.ai.ExampleCautiousAiStrategy
import com.doublemoon1119.mahjongcraft.example.ai.ExampleTsumogiriAiStrategy
import com.doublemoon1119.mahjongcraft.example.decision.ExamplePairingRuleDecisionResolver
import com.doublemoon1119.mahjongcraft.example.format.registerExampleNetworkDtos
import com.doublemoon1119.mahjongcraft.example.format.registerExamplePersistenceDtos
import com.doublemoon1119.mahjongcraft.example.pairing.ExamplePairingIds
import com.doublemoon1119.mahjongcraft.example.pairing.ExamplePairingRuleConfig
import com.doublemoon1119.mahjongcraft.example.pairing.ExamplePairingRuleModule
import com.doublemoon1119.mahjongcraft.example.pairing.registerExamplePairingComponents
import com.doublemoon1119.mahjongcraft.extension.MahjongExtension
import com.doublemoon1119.mahjongcraft.flow.server.api.extension.v0.WinSettlementDetailResolverDefinition
import com.doublemoon1119.mahjongcraft.flow.server.api.registration.v0.ExtensionGameActionCommandFactoryRegistrar
import com.doublemoon1119.mahjongcraft.flow.server.api.registration.v0.ExtensionGameCommandExecutorRegistrar
import com.doublemoon1119.mahjongcraft.flow.server.api.registration.v0.RuleDecisionResolverRegistrar
import com.doublemoon1119.mahjongcraft.flow.server.api.registration.v0.WinSettlementDetailResolverRegistrar
import com.doublemoon1119.mahjongcraft.format.persistence.api.registration.v0.PersistenceRegistrars
import com.doublemoon1119.mahjongcraft.format.protocol.api.registration.v0.NetworkDtoRegistrars
import com.doublemoon1119.mahjongcraft.logic.api.registration.v0.ComponentRegistrar
import com.doublemoon1119.mahjongcraft.logic.api.registration.v0.MahjongModuleRegistrar
import com.doublemoon1119.mahjongcraft.logic.api.registration.v0.TileTypeRegistrar
import com.doublemoon1119.mahjongcraft.logic.module.MahjongModuleDefinition
import com.doublemoon1119.mahjongcraft.logic.tile.TileTypeDefinition

/** 平台無關的範例擴充入口。平台轉接層可繼承並補上自己的呈現與原生整合。 */
open class ExampleMahjongExtension : MahjongExtension {
    override val id: String = ExampleExtensionIds.EXTENSION

    /** 透過公開工廠登記簡易配對規則，不依賴任何內建規則模組。 */
    override fun registerRuleModules(registry: MahjongModuleRegistrar) {
        registry.register(
            definition = MahjongModuleDefinition(
                configClass = ExamplePairingRuleConfig::class,
                id = ExamplePairingIds.RULE_MODULE,
                factory = { config, id -> ExamplePairingRuleModule(id = id, config = config) },
            ),
        )
    }

    /** 登記倒置一萬的獨立牌種身分。 */
    override fun registerTileTypes(registry: TileTypeRegistrar) {
        registry.register(TileTypeDefinition(id = ExamplePairingIds.INVERTED_ONE_MAN))
    }

    /** 登記加分牌、攤牌狀態與公開牌面標記，以及前兩者的生命週期。 */
    override fun registerComponents(registry: ComponentRegistrar) = registerExamplePairingComponents(registry)

    /** 登記範例的規則、計分與局數設定，以及流局原因、擴充動作與指令的網路格式。 */
    override fun registerNetworkDtos(registries: NetworkDtoRegistrars) = registerExampleNetworkDtos(registries)

    /** 登記獨立的保存格式，供權威存檔與歷史沿用。 */
    override fun registerPersistenceDtos(registries: PersistenceRegistrars) = registerExamplePersistenceDtos(registries)

    /** 登記不重新計算規則的摸切策略，以及沿用內建期望值策略的謹慎策略。範例規則預設使用謹慎策略。 */
    override fun registerAiStrategies(registry: MahjongAiStrategyRegistrar) {
        registry.register(MahjongAiStrategyDefinition(key = ExampleAiStrategyIds.TSUMOGIRI) { ExampleTsumogiriAiStrategy() })
        registry.register(MahjongAiStrategyDefinition(key = ExampleAiStrategyIds.CAUTIOUS, factory = ExampleCautiousAiStrategy::create))
        registry.registerRuleDefault(ruleModuleId = ExamplePairingIds.RULE_MODULE, strategyKey = ExampleAiStrategyIds.CAUTIOUS)
    }

    /** 登記攤牌動作的命令建立方式。 */
    override fun registerGameActionCommandFactories(registry: ExtensionGameActionCommandFactoryRegistrar) = registerExamplePairingRevealHandFactory(registry)

    /** 登記攤牌動作的權威處理器。 */
    override fun registerGameCommandHandlers(registry: ExtensionGameCommandExecutorRegistrar) = registerExamplePairingRevealHandHandler(registry)

    /** 登記依換牌選項決定是否啟用的規則選擇。 */
    override fun registerRuleDecisionResolvers(registry: RuleDecisionResolverRegistrar) {
        registry.register(ExamplePairingRuleDecisionResolver())
    }

    /** 登記只描述實際付款點數的結算詳情。 */
    override fun registerWinSettlementDetailResolvers(registry: WinSettlementDetailResolverRegistrar) {
        registry.register(
            definition = WinSettlementDetailResolverDefinition(
                ruleModuleId = ExamplePairingIds.RULE_MODULE,
                resolver = ExamplePairingWinSettlementDetailResolver,
            ),
        )
    }
}
