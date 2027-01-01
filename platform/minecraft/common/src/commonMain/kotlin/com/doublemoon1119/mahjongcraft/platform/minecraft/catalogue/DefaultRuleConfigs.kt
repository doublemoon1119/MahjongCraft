package com.doublemoon1119.mahjongcraft.platform.minecraft.catalogue

import com.doublemoon1119.mahjongcraft.logic.config.MahjongRuleConfig

/**
 * 查詢規則的預設設定，供沒有房間或牌譜可對照的一般說明使用。
 *
 * 正式環境取自規則登記的設定呈現；只需要說明目錄的測試可以直接提供結果。
 */
fun interface DefaultRuleConfigs {
    /**
     * @param ruleModuleId 規則模組 ID。
     * @return 預設設定；規則沒有登記設定呈現時為 null。
     */
    fun find(ruleModuleId: String): MahjongRuleConfig?
}
