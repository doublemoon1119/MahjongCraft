package com.doublemoon1119.mahjongcraft.ai

import com.doublemoon1119.mahjongcraft.ai.expectation.OpponentModelRegistry
import com.doublemoon1119.mahjongcraft.logic.registry.platform.MahjongModuleRegistryImpl
import com.doublemoon1119.mahjongcraft.logic.table.toSnapshot
import com.doublemoon1119.mahjongcraft.rules.riichi.logic.config.RiichiRuleConfig
import com.doublemoon1119.mahjongcraft.rules.riichi.testing.FakeRiichiTableStateFactory
import com.doublemoon1119.mahjongcraft.testing.logic.table.FakeMahjongPlayerFactory
import kotlin.test.Test
import kotlin.test.assertFailsWith

/** 驗證登記表提供的 AI 策略服務遵守公開契約。 */
class RegisteredAiStrategyServicesTest {
    /** 對局設定對應的規則沒有登記時，取得規則模組丟出契約寫明的 [IllegalStateException]。 */
    @Test
    fun `a rule that is not registered fails with the documented exception`() {
        val moduleRegistry = MahjongModuleRegistryImpl()
        val services = RegisteredAiStrategyServices(
            moduleRegistry = moduleRegistry,
            extensionActionRegistry = ExtensionGameActionAiRegistry(moduleRegistry),
            opponentModelRegistry = OpponentModelRegistry(),
            ruleDecisionAiRegistry = RuleDecisionAiRegistry(),
        )
        val player = FakeMahjongPlayerFactory.create()
        val snapshot = FakeRiichiTableStateFactory.create(players = listOf(player), config = RiichiRuleConfig()).toSnapshot(visibleHandPlayerIds = setOf(player.id))

        assertFailsWith<IllegalStateException> { services.ruleModule(snapshot) }
    }
}
