package com.doublemoon1119.mahjongcraft.platform.minecraft.room

import com.doublemoon1119.mahjongcraft.flow.common.game.model.RuleDecisionConfig
import com.doublemoon1119.mahjongcraft.logic.config.MahjongRuleConfig

/**
 * 查詢規則在某份設定下需要的規則選擇預設時間，供房間設定畫面決定是否顯示規則選擇時間欄位。
 *
 * 正式環境從伺服器登記的規則選擇流程查詢；只需要設定畫面的測試可以直接提供結果。
 */
fun interface RuleDecisionDefaults {
    /**
     * @param ruleModuleId 規則模組 ID。
     * @param ruleConfig 規則設定。
     * @return 預設時間；規則在這份設定下不需要規則選擇時為 null。
     */
    fun find(ruleModuleId: String, ruleConfig: MahjongRuleConfig): RuleDecisionConfig?

    companion object {
        /** 任何規則都不需要規則選擇。 */
        val NONE: RuleDecisionDefaults = RuleDecisionDefaults { _, _ -> null }
    }
}
