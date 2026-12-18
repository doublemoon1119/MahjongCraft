package com.doublemoon1119.mahjongcraft.ai.api.extension.v0

/**
 * 把規則模組綁定到它專屬的 AI 規則選擇方式。
 *
 * @property ruleModuleId 對應規則模組的 namespaced 識別碼。
 * @property handler 這個規則的 AI 規則選擇方式。
 */
data class RuleDecisionAiDefinition(
    val ruleModuleId: String,
    val handler: RuleDecisionAiHandler,
)
