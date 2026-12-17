package com.doublemoon1119.mahjongcraft.platform.minecraft.room

/**
 * 伺服器設定開放給新房間、選規則與開局使用的規則。所有規則照常登記，進行中的對局、存檔與牌譜重播不受影響。
 *
 * - 設定清單為空時，所有可選的規則都開放。
 * - 清單中不認識、或目前不可選的 ID 不影響其他規則，列在 [ignoredRuleModuleIds] 供伺服器記錄警告。
 * - 清單裡沒有任何可選的規則時，視同沒有設定、全部開放，避免伺服器無法開房。
 *
 * @property openRuleModuleIds 開放的規則。有設定時依設定的順序，第一條是預設規則不開放時的替代；沒有設定時依可選規則的順序。
 * @property ignoredRuleModuleIds 設定中不認識或目前不可選的 ID，依設定的順序。
 */
class SelectableRules private constructor(
    val openRuleModuleIds: List<String>,
    val ignoredRuleModuleIds: List<String>,
) {
    /**
     * 規則是否開放。
     *
     * @param ruleModuleId 規則模組 ID。
     * @return 開放時為 true。
     */
    fun isOpen(ruleModuleId: String): Boolean = ruleModuleId in openRuleModuleIds

    /** 依設定與可選規則決定開放的規則。 */
    companion object {
        /**
         * 依伺服器設定決定開放的規則。
         *
         * @param configured 伺服器設定列出的規則 ID，可能有重複或不認識的 ID。
         * @param selectable 目前登記且可在房間畫面選取的規則 ID，依登記順序。
         * @return 開放的規則與被忽略的設定。
         */
        fun resolve(configured: List<String>, selectable: List<String>): SelectableRules {
            val requested = configured.distinct()
            val open = requested.filter { it in selectable }
            return SelectableRules(
                openRuleModuleIds = open.ifEmpty { selectable.distinct() },
                ignoredRuleModuleIds = requested.filterNot { it in selectable },
            )
        }
    }
}
