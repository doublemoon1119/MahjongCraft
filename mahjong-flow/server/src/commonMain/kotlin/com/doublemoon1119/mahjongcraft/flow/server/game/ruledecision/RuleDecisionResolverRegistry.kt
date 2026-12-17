package com.doublemoon1119.mahjongcraft.flow.server.game.ruledecision

import com.doublemoon1119.mahjongcraft.flow.common.game.model.RuleDecisionConfig
import com.doublemoon1119.mahjongcraft.flow.server.api.extension.v0.RuleDecisionResolver
import com.doublemoon1119.mahjongcraft.flow.server.api.registration.v0.RuleDecisionResolverRegistrar
import com.doublemoon1119.mahjongcraft.logic.config.MahjongRuleConfig
import com.doublemoon1119.mahjongcraft.logic.id.NamespacedId
/** 規則選擇解析器的可凍結註冊表。擴充只透過 [RuleDecisionResolverRegistrar] 登記。 */
class RuleDecisionResolverRegistry : RuleDecisionResolverRegistrar {
    /** 依規則模組 ID 索引的解析器。 */
    private val resolvers = mutableMapOf<String, RuleDecisionResolver>()

    /** 是否已禁止後續註冊。 */
    private var frozen = false

    /** 目前已登記規則模組 ID 的快照。 */
    override val registrationKeys: Set<String> get() = resolvers.keys.toSet()

    /**
     * 登記一個規則模組的解析器。ID 格式錯誤、重複或註冊表凍結時會失敗。
     *
     * @param resolver 要登記的選擇流程解析器。
     */
    override fun register(resolver: RuleDecisionResolver) {
        check(!frozen) { "Rule decision resolver registry is frozen" }
        NamespacedId.requireValid(resolver.ruleModuleId) {
            "Rule decision rule module ID must be namespaced: ${resolver.ruleModuleId}"
        }
        require(resolver.ruleModuleId !in resolvers) {
            "Rule decision resolver already registered for ${resolver.ruleModuleId}"
        }
        resolvers[resolver.ruleModuleId] = resolver
    }

    /**
     * 取得指定規則模組的解析器。
     *
     * @param ruleModuleId 規則模組識別碼。
     * @return 對應的解析器。未登記時為 null。
     */
    fun find(ruleModuleId: String): RuleDecisionResolver? = resolvers[ruleModuleId]

    /**
     * 依完整規則設定取得規則選擇的預設設定。
     *
     * @param ruleModuleId 規則模組識別碼。
     * @param ruleConfig 目前對局使用的規則設定。
     * @return 需要規則選擇時間時的預設設定。不需要時為 null。
     */
    fun findDefaultConfig(ruleModuleId: String, ruleConfig: MahjongRuleConfig): RuleDecisionConfig? = resolvers[ruleModuleId]?.ruleDecisionConfig(ruleConfig)

    /** 凍結此註冊表。 */
    fun freeze() {
        frozen = true
    }
}
