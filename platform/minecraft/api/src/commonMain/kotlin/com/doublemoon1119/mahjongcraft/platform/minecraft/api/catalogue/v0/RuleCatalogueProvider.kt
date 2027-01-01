package com.doublemoon1119.mahjongcraft.platform.minecraft.api.catalogue.v0
import com.doublemoon1119.mahjongcraft.logic.config.MahjongRuleConfig

/**
 * 規則自訂說明目錄的來源。只組成說明資料，不執行權威規則判定。
 *
 * 同一條規則也要登記 `GameConfigPresentationDefinition`，一般說明使用它的預設設定，缺少時啟動失敗。
 */
interface RuleCatalogueProvider {
    /** 對應的 namespaced 規則模組識別碼。 */
    val ruleModuleId: String

    /**
     * 依配置建立目錄。不支援該配置型別時回傳 null，不以預設配置冒充成功。
     *
     * @param config 所選規則的實際配置。沒有房間或牌譜可對照的一般說明使用 `GameConfigPresentationDefinition.defaultRuleConfig`。
     * @return 說明目錄，或不支援配置時的 null。
     */
    fun catalogue(config: MahjongRuleConfig): RuleCatalogue?
}
