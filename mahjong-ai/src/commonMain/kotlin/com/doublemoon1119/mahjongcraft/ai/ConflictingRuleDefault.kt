package com.doublemoon1119.mahjongcraft.ai

/**
 * 被指定了不同預設策略的規則。這些策略都不採用，這條規則改用預設策略 [MahjongAiStrategyRegistry.defaultKey]。
 *
 * @property ruleModuleId 規則模組識別碼。
 * @property strategyKeys 各擴充指定的策略，依指定的順序排列，不重複。
 */
data class ConflictingRuleDefault(
    val ruleModuleId: String,
    val strategyKeys: List<String>,
)
