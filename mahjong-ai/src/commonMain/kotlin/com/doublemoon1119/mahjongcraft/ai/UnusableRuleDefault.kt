package com.doublemoon1119.mahjongcraft.ai

/**
 * 不能使用的規則預設策略。這條規則改用預設策略 [MahjongAiStrategyRegistry.defaultKey]。
 *
 * @property ruleModuleId 指定了預設策略的規則。
 * @property strategyKey 指定的策略。
 * @property availability 不能使用的原因。
 */
data class UnusableRuleDefault(
    val ruleModuleId: String,
    val strategyKey: String,
    val availability: AiStrategyAvailability,
)
