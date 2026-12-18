package com.doublemoon1119.mahjongcraft.ai

import com.doublemoon1119.mahjongcraft.ai.api.extension.v0.RuleDecisionAiContext
import com.doublemoon1119.mahjongcraft.ai.api.extension.v0.RuleDecisionAiDefinition
import com.doublemoon1119.mahjongcraft.ai.api.extension.v0.RuleDecisionAiHandler
import com.doublemoon1119.mahjongcraft.ai.api.extension.v0.defaultSubmission
import com.doublemoon1119.mahjongcraft.ai.api.registration.v0.RuleDecisionAiRegistrar
import com.doublemoon1119.mahjongcraft.flow.common.game.model.RuleDecisionSubmission
import com.doublemoon1119.mahjongcraft.logic.id.NamespacedId
import com.doublemoon1119.mahjongcraft.logic.module.MahjongRuleModule

/**
 * 依規則模組 ID 管理 AI 規則選擇方式的可凍結登記表。擴充只透過 [RuleDecisionAiRegistrar] 登記。
 *
 * 沒有登記的規則，或登記的選擇方式不處理這個步驟時，使用預設提交（[RuleDecisionAiContext.defaultSubmission]）。
 */
class RuleDecisionAiRegistry : RuleDecisionAiRegistrar {
    /** 依規則模組 ID 索引的選擇方式。 */
    private val handlersByRuleModuleId = linkedMapOf<String, RuleDecisionAiHandler>()

    /** 是否已禁止後續登記。 */
    private var frozen = false

    override val registrationKeys: Set<String> get() = handlersByRuleModuleId.keys.toSet()

    override fun register(definition: RuleDecisionAiDefinition) {
        check(!frozen) { "Rule decision AI registry is frozen" }
        NamespacedId.requireValid(definition.ruleModuleId) { "Rule module ID must be namespaced: ${definition.ruleModuleId}" }
        require(definition.ruleModuleId !in handlersByRuleModuleId) { "Rule decision AI already registered for ${definition.ruleModuleId}" }
        handlersByRuleModuleId[definition.ruleModuleId] = definition.handler
    }

    /** 禁止後續登記。既有登記仍可用於 [decide]。 */
    fun freeze() {
        frozen = true
    }

    /**
     * 以 [module] 登記的選擇方式決定提交內容。
     *
     * @param context 本次選擇步驟的可見資訊與可提交選項。
     * @param module 本局使用的規則模組。
     * @return 登記的選擇方式的提交。沒有登記或不處理這個步驟時為預設提交（[RuleDecisionAiContext.defaultSubmission]）。不攔截選擇方式丟出的例外。
     */
    fun decide(context: RuleDecisionAiContext, module: MahjongRuleModule<*>): RuleDecisionSubmission = handlersByRuleModuleId[module.id]?.decide(context, module) ?: context.defaultSubmission()
}
