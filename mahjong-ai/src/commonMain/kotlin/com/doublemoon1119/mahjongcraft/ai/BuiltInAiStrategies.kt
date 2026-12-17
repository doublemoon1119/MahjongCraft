package com.doublemoon1119.mahjongcraft.ai

import com.doublemoon1119.mahjongcraft.ai.api.expectation.v0.InformationLevel
import com.doublemoon1119.mahjongcraft.ai.api.extension.v0.MahjongAiStrategyDefinition
import com.doublemoon1119.mahjongcraft.ai.api.registration.v0.MahjongAiStrategyRegistrar
import com.doublemoon1119.mahjongcraft.ai.expectation.ExpectedValueAiStrategy

/**
 * 登記 MahjongCraft 內建的 AI 策略。
 *
 * 依初級、中級、高級、隨機出牌的順序登記，列出策略時依此順序呈現。
 *
 * @param registry 接收內建策略的 AI 策略登記表。
 */
fun registerBuiltInAiStrategies(registry: MahjongAiStrategyRegistrar) {
    mapOf(
        BuiltInAiStrategyKeys.BEGINNER to InformationLevel.BEGINNER,
        BuiltInAiStrategyKeys.INTERMEDIATE to InformationLevel.INTERMEDIATE,
        BuiltInAiStrategyKeys.ADVANCED to InformationLevel.ADVANCED,
    ).forEach { (key, level) ->
        registry.register(
            definition = MahjongAiStrategyDefinition(key) { services -> ExpectedValueAiStrategy(level = level, services = services) },
        )
    }
    registry.register(MahjongAiStrategyDefinition(RandomAiStrategy.KEY) { services -> RandomAiStrategy(services = services) })
}
