package com.doublemoon1119.mahjongcraft.ai.api.registration.v0

import com.doublemoon1119.mahjongcraft.ai.api.extension.v0.MahjongAiStrategyDefinition

/** 擴充登記 AI 策略時取得的登記介面。解析與凍結由 MahjongCraft 進行。 */
interface MahjongAiStrategyRegistrar {
    /**
     * 登記策略描述。每次解析時呼叫其中的建立函式，讓各策略實例獨立保存自己的狀態。
     *
     * 凍結後或識別碼重複時拒絕登記，不覆寫先前擴充提供的策略。
     *
     * @param definition 策略 key 與每次解析時建立策略的延遲工廠。
     * @throws IllegalStateException 登記中心已凍結。
     * @throws IllegalArgumentException [definition] 的 key 已被使用或不是 namespaced ID。
     */
    fun register(definition: MahjongAiStrategyDefinition)

    /**
     * 指定一條規則的預設策略，沒有選擇策略的 AI 使用它。沒有指定的規則使用 MahjongCraft 的預設策略。
     *
     * - 與 [register] 的先後順序不影響結果。策略與規則都可以由另一個可選擴充提供，登記時不需要存在。
     * - 所有擴充登記完成後，策略仍沒有登記或不適用這條規則時，改用 MahjongCraft 的預設策略，平台啟動時會記錄警告。
     * - 幾個擴充為同一條規則指定了不同的策略時，這些策略都不採用，改用 MahjongCraft 的預設策略，平台啟動時會記錄警告。
     *   結果不受擴充載入順序影響，適用這條規則的策略仍可以在房間裡選擇。指定相同的策略不算衝突。
     *
     * @param ruleModuleId 規則模組識別碼。
     * @param strategyKey 這條規則預設使用的策略。
     * @throws IllegalStateException 登記中心已凍結。
     * @throws IllegalArgumentException 任一識別碼不是 namespaced ID。
     */
    fun registerRuleDefault(ruleModuleId: String, strategyKey: String)
}
