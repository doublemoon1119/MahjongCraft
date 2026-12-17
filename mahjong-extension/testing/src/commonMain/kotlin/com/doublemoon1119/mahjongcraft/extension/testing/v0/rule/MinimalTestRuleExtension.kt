package com.doublemoon1119.mahjongcraft.extension.testing.v0.rule

import com.doublemoon1119.mahjongcraft.extension.MahjongExtension
import com.doublemoon1119.mahjongcraft.format.persistence.api.registration.v0.PersistenceRegistrars
import com.doublemoon1119.mahjongcraft.format.protocol.api.registration.v0.NetworkDtoRegistrars
import com.doublemoon1119.mahjongcraft.logic.api.registration.v0.MahjongModuleRegistrar
import com.doublemoon1119.mahjongcraft.logic.module.MahjongModuleDefinition

/**
 * 登記最簡測試規則的擴充，供測試核心流程不依賴任何正式規則。
 *
 * 規則內容見 [MinimalTestRuleConfig]：一萬到六萬各四張的牌山，起手一張，摸到與手牌相同的牌就能自摸，沒有吃碰槓與榮和。
 */
object MinimalTestRuleExtension : MahjongExtension {
    override val id: String = MinimalTestRuleIds.EXTENSION

    override fun registerRuleModules(registry: MahjongModuleRegistrar) {
        registry.register(
            definition = MahjongModuleDefinition(
                configClass = MinimalTestRuleConfig::class,
                id = MinimalTestRuleIds.RULE_MODULE,
                factory = { config, id -> MinimalTestRuleModule(id = id, config = config) },
            ),
        )
    }

    override fun registerNetworkDtos(registries: NetworkDtoRegistrars) = registerMinimalTestNetworkDtos(registries)

    override fun registerPersistenceDtos(registries: PersistenceRegistrars) = registerMinimalTestPersistenceDtos(registries)
}
