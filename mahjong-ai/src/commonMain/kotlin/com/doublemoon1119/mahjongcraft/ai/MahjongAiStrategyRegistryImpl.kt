package com.doublemoon1119.mahjongcraft.ai

import com.doublemoon1119.mahjongcraft.ai.api.extension.v0.AiStrategyServices
import com.doublemoon1119.mahjongcraft.ai.api.extension.v0.MahjongAiStrategy
import com.doublemoon1119.mahjongcraft.ai.api.extension.v0.MahjongAiStrategyDefinition
import com.doublemoon1119.mahjongcraft.logic.id.NamespacedId

/**
 * [MahjongAiStrategyRegistry] 的預設實作。建構時是空的對照表，不預先塞入任何策略。要新增策略，
 * 直接呼叫 [register] 即可，不需要修改這個類別。內建策略（例如 [RandomAiStrategy]）也是透過
 * [registerBuiltInAiStrategies] 呼叫 [register] 登記，跟第三方策略走同一套流程。
 *
 * @property defaultKey 沒有可用的策略時的退回 key。由呼叫端決定要退回哪個內建策略，這個類別本身
 *           不預設任何特定策略。
 * @property services 建立策略時交給策略工廠的執行期服務。
 */
class MahjongAiStrategyRegistryImpl(
    override val defaultKey: String,
    private val services: AiStrategyServices,
) : MahjongAiStrategyRegistry {
    /** 依註冊順序保存的策略。 */
    private val strategiesByKey = linkedMapOf<String, RegisteredStrategy>()

    override val ruleDefaults: Map<String, List<String>>
        get() = defaultKeysByRule.mapValues { (_, keys) -> keys.toList() }

    /** 依指定順序保存的規則預設策略。同一條規則可能被指定了不同的策略。 */
    private val defaultKeysByRule = linkedMapOf<String, LinkedHashSet<String>>()

    /** 是否已禁止後續註冊。 */
    private var frozen = false

    override fun register(definition: MahjongAiStrategyDefinition) {
        check(!frozen) { "AI strategy registry is frozen" }
        NamespacedId.requireValid(definition.key) { "AI strategy key must be namespaced: ${definition.key}" }
        val ruleModuleIds = definition.ruleModuleIds?.toSet()
        if (ruleModuleIds != null) {
            require(ruleModuleIds.isNotEmpty()) { "AI strategy must apply to at least one rule: ${definition.key}" }
            ruleModuleIds.forEach { ruleModuleId ->
                NamespacedId.requireValid(ruleModuleId) { "Rule module ID of AI strategy ${definition.key} must be namespaced: $ruleModuleId" }
            }
        }
        require(definition.key !in strategiesByKey) { "AI strategy already registered: ${definition.key}" }
        strategiesByKey[definition.key] = RegisteredStrategy(ruleModuleIds, definition.factory)
    }

    override fun registerRuleDefault(ruleModuleId: String, strategyKey: String) {
        check(!frozen) { "AI strategy registry is frozen" }
        NamespacedId.requireValid(ruleModuleId) { "Rule module ID of a default AI strategy must be namespaced: $ruleModuleId" }
        NamespacedId.requireValid(strategyKey) { "Default AI strategy of $ruleModuleId must be namespaced: $strategyKey" }
        defaultKeysByRule.getOrPut(ruleModuleId) { linkedSetOf() } += strategyKey
    }

    override fun defaultKeyFor(ruleModuleId: String): String = agreedDefault(ruleModuleId)?.takeIf { availabilityOf(it, ruleModuleId) == AiStrategyAvailability.AVAILABLE } ?: defaultKey

    override fun unusableRuleDefaults(): List<UnusableRuleDefault> = defaultKeysByRule.keys
        .mapNotNull { ruleModuleId -> agreedDefault(ruleModuleId)?.let { UnusableRuleDefault(ruleModuleId, it, availabilityOf(it, ruleModuleId)) } }
        .filter { it.availability != AiStrategyAvailability.AVAILABLE }

    override fun conflictingRuleDefaults(): List<ConflictingRuleDefault> = defaultKeysByRule
        .filterValues { it.size > 1 }
        .map { (ruleModuleId, keys) -> ConflictingRuleDefault(ruleModuleId, keys.toList()) }

    override fun freeze() {
        val default = checkNotNull(strategiesByKey[defaultKey]) { "Default AI strategy is not registered: $defaultKey" }
        check(default.ruleModuleIds == null) { "Default AI strategy must apply to every rule: $defaultKey" }
        frozen = true
    }

    override fun resolve(key: String?, ruleModuleId: String): MahjongAiStrategy {
        val requested = strategiesByKey[key]?.takeIf { it.appliesTo(ruleModuleId) }
        return (requested ?: strategiesByKey.getValue(defaultKeyFor(ruleModuleId))).factory(services)
    }

    override fun availabilityOf(key: String, ruleModuleId: String): AiStrategyAvailability {
        val strategy = strategiesByKey[key] ?: return AiStrategyAvailability.UNKNOWN
        return if (strategy.appliesTo(ruleModuleId)) AiStrategyAvailability.AVAILABLE else AiStrategyAvailability.NOT_FOR_RULE
    }

    override fun getStrategyKeysFor(ruleModuleId: String): Set<String> = strategiesByKey.filterValues { it.appliesTo(ruleModuleId) }.keys.toSet()

    override fun getAllStrategyKeys(): Set<String> = strategiesByKey.keys.toSet()

    /**
     * 取得所有指定都相同時的規則預設策略。
     *
     * @param ruleModuleId 規則模組識別碼。
     * @return 唯一被指定的策略。沒有指定，或被指定了不同的策略時為 null。
     */
    private fun agreedDefault(ruleModuleId: String): String? = defaultKeysByRule[ruleModuleId]?.singleOrNull()

    /**
     * 登記時記下的策略內容。適用規則另存一份，不受擴充手上的策略描述影響。
     *
     * @property ruleModuleIds 適用的規則模組識別碼。null 表示適用所有規則。
     * @property factory 建立策略實例的工廠。
     */
    private class RegisteredStrategy(
        val ruleModuleIds: Set<String>?,
        val factory: (AiStrategyServices) -> MahjongAiStrategy,
    ) {
        /**
         * 判斷策略是否適用指定規則。
         *
         * @param ruleModuleId 規則模組識別碼。
         * @return 適用時為 true。
         */
        fun appliesTo(ruleModuleId: String): Boolean = ruleModuleIds?.contains(ruleModuleId) ?: true
    }
}
