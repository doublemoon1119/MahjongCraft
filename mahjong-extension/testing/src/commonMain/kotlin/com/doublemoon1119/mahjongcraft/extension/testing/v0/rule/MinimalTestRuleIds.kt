package com.doublemoon1119.mahjongcraft.extension.testing.v0.rule

/** [MinimalTestRuleExtension] 使用的固定識別碼。 */
object MinimalTestRuleIds {
    /** 所有識別碼的命名空間。 */
    const val NAMESPACE: String = "mahjongcraft_testing"

    /** 擴充識別碼。 */
    const val EXTENSION: String = "$NAMESPACE:minimal_rule"

    /** 規則模組識別碼。 */
    const val RULE_MODULE: String = "$NAMESPACE:minimal"

    /** 規則設定的保存與網路型別。 */
    const val RULE_CONFIG: String = "$NAMESPACE:minimal/rule_config"

    /** 計分設定的網路型別。 */
    const val SCORE_CONFIG: String = "$NAMESPACE:minimal/score_config"

    /** 局數的網路型別。 */
    const val GAME_LENGTH: String = "$NAMESPACE:minimal/game_length"

    /** 牌山摸完的流局原因。 */
    const val EXHAUSTIVE_DRAW: String = "$NAMESPACE:minimal/exhaustive_draw"

    /** 牌河的保存型別。 */
    const val DISCARD_PILE: String = "$NAMESPACE:minimal/discard_pile"
}
