package com.doublemoon1119.mahjongcraft.ai

import com.doublemoon1119.mahjongcraft.ai.api.extension.v0.AiDecisionContext
import com.doublemoon1119.mahjongcraft.ai.api.extension.v0.AiDecisionPhase
import com.doublemoon1119.mahjongcraft.ai.api.extension.v0.ExtensionGameActionAiDefinition
import com.doublemoon1119.mahjongcraft.logic.base.ExtensionGameAction
import com.doublemoon1119.mahjongcraft.logic.config.MahjongRuleConfig
import com.doublemoon1119.mahjongcraft.logic.module.MahjongRuleModule
import com.doublemoon1119.mahjongcraft.logic.registry.platform.MahjongModuleRegistryImpl
import com.doublemoon1119.mahjongcraft.logic.table.toSnapshot
import com.doublemoon1119.mahjongcraft.rules.riichi.logic.config.RiichiRuleConfig
import com.doublemoon1119.mahjongcraft.rules.riichi.testing.FakeRiichiTableStateFactory
import com.doublemoon1119.mahjongcraft.rules.taiwan.logic.config.TaiwanRuleConfig
import com.doublemoon1119.mahjongcraft.rules.testing.registerBundledRuleModules
import com.doublemoon1119.mahjongcraft.testing.logic.table.FakeMahjongPlayerFactory
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFailsWith
import kotlin.test.assertFalse
import kotlin.test.assertNull
import kotlin.uuid.Uuid
/** 驗證擴充動作 AI handler 收到的規則模組與這一局的設定一致。 */
class ExtensionGameActionAiRegistryTest {
    private val moduleRegistry = MahjongModuleRegistryImpl().also(::registerBundledRuleModules)

    /** handler 收到的規則模組依決策情境的對局設定解析，不同規則的對局各自拿到自己的模組。 */
    @Test
    fun `handler receives the rule module of the game`() {
        val receivedModules = mutableListOf<MahjongRuleModule<*>>()
        val registry = ExtensionGameActionAiRegistry(moduleRegistry).apply {
            register(
                definition = ExtensionGameActionAiDefinition(TestAction::class) { _, _, module ->
                    receivedModules += module
                    emptyList()
                },
            )
            freeze()
        }
        val riichiConfig = RiichiRuleConfig()
        val taiwanConfig = TaiwanRuleConfig()

        registry.createCandidates(TestAction, contextWith(riichiConfig))
        registry.createCandidates(TestAction, contextWith(taiwanConfig))

        assertEquals(listOf(riichiConfig, taiwanConfig), receivedModules.map { it.config })
    }

    /** 沒有登記 handler 的動作不解析規則模組，直接回傳空清單。 */
    @Test
    fun `unregistered action returns no candidates without resolving a module`() {
        val registry = ExtensionGameActionAiRegistry(MahjongModuleRegistryImpl()).apply { freeze() }

        assertEquals(emptyList(), registry.createCandidates(TestAction, contextWith(RiichiRuleConfig())))
        assertNull(registry.registrationKeys.firstOrNull())
    }

    /** 登記了 handler 的動作在規則沒有登記時丟出契約寫明的 [IllegalStateException]，不呼叫 handler。 */
    @Test
    fun `registered action with an unregistered rule fails before the handler runs`() {
        var handlerCalled = false
        val registry = ExtensionGameActionAiRegistry(MahjongModuleRegistryImpl()).apply {
            register(
                definition = ExtensionGameActionAiDefinition(TestAction::class) { _, _, _ ->
                    handlerCalled = true
                    emptyList()
                },
            )
            freeze()
        }

        assertFailsWith<IllegalStateException> { registry.createCandidates(TestAction, contextWith(RiichiRuleConfig())) }
        assertFalse(handlerCalled)
    }

    /**
     * 以 [config] 對局建立的決策情境。
     *
     * @param config 此測試局使用的規則設定。
     * @return 對應規則設定的決策情境。
     */
    private fun contextWith(config: MahjongRuleConfig): AiDecisionContext {
        val selfId = Uuid.random()
        val table = FakeRiichiTableStateFactory.create(players = listOf(FakeMahjongPlayerFactory.create(id = selfId)), config = config)
        return AiDecisionContext(
            snapshot = table.toSnapshot(setOf(selfId)),
            selfId = selfId,
            phase = AiDecisionPhase.OwnTurn,
            legalActions = emptyList(),
        )
    }

    /** 測試用擴充動作。 */
    private data object TestAction : ExtensionGameAction {
        override val id: String = "test:action"
    }
}
