package com.doublemoon1119.mahjongcraft.platform.minecraft.mod.server.character

import com.doublemoon1119.mahjongcraft.ai.MahjongAiStrategyRegistryImpl
import com.doublemoon1119.mahjongcraft.ai.api.extension.v0.MahjongAiStrategyDefinition
import com.doublemoon1119.mahjongcraft.rules.testing.emptyAiStrategyServices
import kotlin.test.Test
import kotlin.test.assertFalse
import kotlin.test.assertTrue

/** [acceptsParticipant] 的測試。 */
class ParticipantStrategyTest {
    /** 只適用 `test:rule` 的策略。 */
    private val strategies = MahjongAiStrategyRegistryImpl(defaultKey = "test:bound", services = emptyAiStrategyServices()).apply {
        register(MahjongAiStrategyDefinition("test:bound", setOf("test:rule")) { error("Strategies are not created in this test") })
    }

    /** 加入房間時策略必須適用它的規則；已是成員的實體在房間換規則後仍可留下。 */
    @Test
    fun `a rule change does not remove a seated participant`() {
        assertTrue(strategies.acceptsParticipant("test:bound", admittingRuleModuleId = "test:rule"))
        assertFalse(strategies.acceptsParticipant("test:bound", admittingRuleModuleId = "test:other_rule"))
        assertTrue(strategies.acceptsParticipant("test:bound", admittingRuleModuleId = null))
    }

    /** 沒有登記的策略不能參與，不論是否已是成員。 */
    @Test
    fun `an unregistered strategy is never accepted`() {
        assertFalse(strategies.acceptsParticipant("test:missing", admittingRuleModuleId = "test:rule"))
        assertFalse(strategies.acceptsParticipant("test:missing", admittingRuleModuleId = null))
    }
}
