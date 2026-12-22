package com.doublemoon1119.mahjongcraft.flow.server.room

import com.doublemoon1119.mahjongcraft.ai.BuiltInAiStrategyKeys
import com.doublemoon1119.mahjongcraft.ai.MahjongAiStrategyRegistryImpl
import com.doublemoon1119.mahjongcraft.ai.api.extension.v0.MahjongAiStrategyDefinition
import com.doublemoon1119.mahjongcraft.logic.config.MahjongRuleConfig
import com.doublemoon1119.mahjongcraft.rules.testing.emptyAiStrategyServices

/**
 * 建立只登記識別碼的策略，策略本身不會被建立。預設策略為 [BuiltInAiStrategyKeys.BEGINNER]。
 *
 * 規則由 [testRuleModuleId] 判斷，起胡限制不同的設定視為不同的規則。
 *
 * @param keys 除了預設策略之外，適用所有規則的策略。
 * @param ruleBoundKeys 只適用部分規則的策略與它適用的規則。
 * @param ruleDefaults 指定了預設策略的規則與那個策略。
 * @return 使用這些策略的檢查。
 */
internal fun testRoomAiStrategies(
    vararg keys: String,
    ruleBoundKeys: Map<String, Set<String>> = emptyMap(),
    ruleDefaults: Map<String, String> = emptyMap(),
): RoomAiStrategies = RoomAiStrategies(
    registry = MahjongAiStrategyRegistryImpl(defaultKey = BuiltInAiStrategyKeys.BEGINNER, services = emptyAiStrategyServices()).apply {
        (setOf(BuiltInAiStrategyKeys.BEGINNER) + keys).forEach { key ->
            register(MahjongAiStrategyDefinition(key) { error("Strategies are not created in this test") })
        }
        ruleBoundKeys.forEach { (key, ruleModuleIds) ->
            register(MahjongAiStrategyDefinition(key, ruleModuleIds) { error("Strategies are not created in this test") })
        }
        ruleDefaults.forEach { (ruleModuleId, strategyKey) -> registerRuleDefault(ruleModuleId, strategyKey) }
        freeze()
    },
    ruleModuleIdOf = ::testRuleModuleId,
)

/**
 * 測試規則的識別碼，依起胡限制區分。
 *
 * @param config 規則設定。
 * @return 規則模組識別碼。
 */
internal fun testRuleModuleId(config: MahjongRuleConfig): String = "test:rule_${config.minimumWinConstraint}"
