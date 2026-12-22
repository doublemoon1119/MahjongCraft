package com.doublemoon1119.mahjongcraft.ai

import com.doublemoon1119.mahjongcraft.ai.api.extension.v0.MahjongAiStrategy
import com.doublemoon1119.mahjongcraft.ai.api.registration.v0.MahjongAiStrategyRegistrar

/**
 * AI 策略登記中心介面，管理策略 key 與其建構方式的對照關係。
 *
 * 設計刻意比照 `MahjongModuleRegistry`：開放註冊，
 * 內建策略與第三方策略使用相同的登記流程。策略所需的網址、提示內容或憑證等設定，
 * 由建構函式的閉包持有，不放入對局狀態或快照。擴充只透過 [MahjongAiStrategyRegistrar] 登記，解析與凍結由 MahjongCraft 使用。
 */
interface MahjongAiStrategyRegistry : MahjongAiStrategyRegistrar {

    /** 預設策略的識別碼，適用所有規則。規則沒有可用的預設策略時使用它。 */
    val defaultKey: String

    /** 以 [registerRuleDefault] 指定的規則預設策略，以規則模組識別碼索引，依指定的順序排列且不重複，不論策略能不能使用。 */
    val ruleDefaults: Map<String, List<String>>

    /**
     * 取得 [ruleModuleId] 的預設策略。
     *
     * @param ruleModuleId 規則模組識別碼。
     * @return 規則指定的策略。沒有指定、被指定了不同的策略，或指定的策略沒有登記、不適用這條規則時為 [defaultKey]。
     */
    fun defaultKeyFor(ruleModuleId: String): String

    /**
     * 列出不能使用的規則預設策略。在所有登記完成後呼叫。
     *
     * @return 策略沒有登記或不適用該規則的項目，依指定的順序排列。被指定了不同策略的規則列在 [conflictingRuleDefaults]。
     */
    fun unusableRuleDefaults(): List<UnusableRuleDefault>

    /**
     * 列出被指定了不同預設策略的規則。在所有登記完成後呼叫。
     *
     * @return 這些規則與被指定的策略，依第一次指定的順序排列。
     */
    fun conflictingRuleDefaults(): List<ConflictingRuleDefault>

    /**
     * 禁止後續註冊。由啟動流程在所有內建與第三方登記完成後呼叫。
     *
     * @throws IllegalStateException 預設策略沒有登記，或只適用部分規則。
     */
    fun freeze()

    /**
     * 解析 [ruleModuleId] 使用的策略。[key] 為 null、未登記或不適用這條規則時改用 [defaultKeyFor] 的策略。
     *
     * @param key 要求的策略識別碼。null 表示使用規則的預設策略。
     * @param ruleModuleId 對局使用的規則模組識別碼。
     * @return 對應建構函式產生的策略。
     * @throws NoSuchElementException 要求的策略不能使用，且預設策略也尚未登記。
     */
    fun resolve(key: String?, ruleModuleId: String): MahjongAiStrategy

    /**
     * 判斷 [key] 能不能用在 [ruleModuleId]，不建立策略。
     *
     * @param key 要檢查的策略識別碼。
     * @param ruleModuleId 規則模組識別碼。
     * @return 可以使用、只適用其他規則，或沒有登記。
     */
    fun availabilityOf(key: String, ruleModuleId: String): AiStrategyAvailability

    /**
     * 列出適用 [ruleModuleId] 的策略。
     *
     * @param ruleModuleId 規則模組識別碼。
     * @return 策略識別碼，依註冊順序排列。
     */
    fun getStrategyKeysFor(ruleModuleId: String): Set<String>

    /** 目前已註冊的所有策略 key，不分適用的規則，依註冊順序排列。 */
    fun getAllStrategyKeys(): Set<String>
}
