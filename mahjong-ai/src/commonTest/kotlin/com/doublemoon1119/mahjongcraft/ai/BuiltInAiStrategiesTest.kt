package com.doublemoon1119.mahjongcraft.ai

import com.doublemoon1119.mahjongcraft.ai.api.expectation.v0.InformationLevel
import com.doublemoon1119.mahjongcraft.ai.expectation.ExpectedValueAiStrategy
import com.doublemoon1119.mahjongcraft.ai.expectation.OpponentModelRegistry
import com.doublemoon1119.mahjongcraft.logic.registry.platform.MahjongModuleRegistryImpl
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertIs

/** 驗證內建 AI 策略的登記內容。 */
class BuiltInAiStrategiesTest {
    /** 依初級、中級、高級、隨機出牌的順序登記 AI 策略，且各自解析成對應的資訊等級。 */
    @Test
    fun `registers the three expected value levels then random`() {
        val moduleRegistry = MahjongModuleRegistryImpl()
        val services = RegisteredAiStrategyServices(
            moduleRegistry = moduleRegistry,
            extensionActionRegistry = ExtensionGameActionAiRegistry(moduleRegistry),
            opponentModelRegistry = OpponentModelRegistry(),
            ruleDecisionAiRegistry = RuleDecisionAiRegistry(),
        )
        val registry = MahjongAiStrategyRegistryImpl(defaultKey = BuiltInAiStrategyKeys.BEGINNER, services = services).apply {
            registerBuiltInAiStrategies(this)
        }

        assertEquals(
            expected = listOf(BuiltInAiStrategyKeys.BEGINNER, BuiltInAiStrategyKeys.INTERMEDIATE, BuiltInAiStrategyKeys.ADVANCED, RandomAiStrategy.KEY),
            actual = registry.getAllStrategyKeys().toList(),
        )
        assertIs<RandomAiStrategy>(registry.resolve(RandomAiStrategy.KEY, "test:rule"))
        assertEquals(InformationLevel.BEGINNER, assertIs<ExpectedValueAiStrategy>(registry.resolve(BuiltInAiStrategyKeys.BEGINNER, "test:rule")).level)
        assertEquals(InformationLevel.INTERMEDIATE, assertIs<ExpectedValueAiStrategy>(registry.resolve(BuiltInAiStrategyKeys.INTERMEDIATE, "test:rule")).level)
        assertEquals(InformationLevel.ADVANCED, assertIs<ExpectedValueAiStrategy>(registry.resolve(BuiltInAiStrategyKeys.ADVANCED, "test:rule")).level)
        assertEquals(InformationLevel.BEGINNER, assertIs<ExpectedValueAiStrategy>(registry.resolve("unknown", "test:rule")).level)
    }
}
