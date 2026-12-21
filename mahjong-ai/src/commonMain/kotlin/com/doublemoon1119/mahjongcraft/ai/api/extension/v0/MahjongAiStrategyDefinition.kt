package com.doublemoon1119.mahjongcraft.ai.api.extension.v0

/**
 * 保存策略識別碼、適用的規則與建立函式。登記時不建立策略，每次解析時建立獨立實例。
 *
 * 只為特定規則設計的策略應列出 [ruleModuleIds]。玩家在其他規則的房間裡選不到它，房間改成不適用的規則時，使用它的 AI 會改用新規則的預設策略。
 *
 * @property key 策略的 namespaced 識別碼。
 * @param ruleModuleIds 適用的規則模組識別碼，至少一個。null 表示適用所有規則。可以列出尚未登記的規則，例如由另一個可選模組提供的規則。
 * @property factory 每次解析策略時建立獨立實例的工廠，收到平台提供給策略的執行期服務。可能被不同對局同時呼叫，
 *   所以必須能跨執行緒使用。
 */
class MahjongAiStrategyDefinition(
    val key: String,
    ruleModuleIds: Set<String>?,
    val factory: (AiStrategyServices) -> MahjongAiStrategy,
) {
    /**
     * 建立適用所有規則的策略。
     *
     * @param key 策略的 namespaced 識別碼。
     * @param factory 建立策略實例的工廠。
     */
    constructor(key: String, factory: (AiStrategyServices) -> MahjongAiStrategy) : this(key, null, factory)

    /** 適用的規則模組識別碼。null 表示適用所有規則。 */
    val ruleModuleIds: Set<String>? = ruleModuleIds?.toSet()
}
