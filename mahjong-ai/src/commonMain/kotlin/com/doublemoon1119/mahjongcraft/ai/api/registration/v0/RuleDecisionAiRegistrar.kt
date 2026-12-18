package com.doublemoon1119.mahjongcraft.ai.api.registration.v0

import com.doublemoon1119.mahjongcraft.ai.api.extension.v0.RuleDecisionAiDefinition

/** 擴充登記規則專屬 AI 規則選擇方式時取得的登記介面。查詢與凍結由 MahjongCraft 進行。 */
interface RuleDecisionAiRegistrar {
    /** 目前已登記的規則模組 ID，依登記順序排列。 */
    val registrationKeys: Set<String>

    /**
     * 登記 [definition] 指定規則的 AI 規則選擇方式。
     *
     * @param definition 規則模組識別碼與選擇方式。
     * @throws IllegalStateException 登記表已凍結。
     * @throws IllegalArgumentException 規則模組 ID 不是 namespaced 識別碼，或這個規則已登記。
     */
    fun register(definition: RuleDecisionAiDefinition)
}
