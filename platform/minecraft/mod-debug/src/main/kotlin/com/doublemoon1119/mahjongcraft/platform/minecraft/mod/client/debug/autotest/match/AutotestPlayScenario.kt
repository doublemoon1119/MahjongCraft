package com.doublemoon1119.mahjongcraft.platform.minecraft.mod.client.debug.autotest.match

/**
 * `play` 步驟這一輪的情境，由系統屬性選擇。
 *
 * @property idleEntry 為 true 時先結束牌桌上進行中的一場，從閒置的房間進入；false 時從進行中的一場進入。
 * @property failAfterStart 為 true 時在固定的一場開局確認之後讓步驟失敗，檢查之後的步驟不再執行。
 */
internal data class AutotestPlayScenario(val idleEntry: Boolean, val failAfterStart: Boolean) {
    /** 讀取情境。 */
    companion object {
        /** 選擇進入狀態的系統屬性：`active` 或 `idle`。 */
        const val ENTRY_PROPERTY = "mahjongcraft.autotest.playEntry"

        /** 選擇注入失敗的系統屬性：`none` 或 `afterStart`。 */
        const val FAULT_PROPERTY = "mahjongcraft.autotest.playFault"

        /**
         * 從屬性值讀出情境。沒有指定的屬性使用預設值：進行中進入、不注入失敗。
         *
         * @param property 依名稱讀出屬性值；沒有時為 null。
         * @return 情境。
         * @throws IllegalArgumentException 屬性值不是可用的值時。
         */
        fun read(property: (String) -> String? = System::getProperty): AutotestPlayScenario {
            val entry = property(ENTRY_PROPERTY) ?: "active"
            val fault = property(FAULT_PROPERTY) ?: "none"
            require(entry == "active" || entry == "idle") { "$ENTRY_PROPERTY must be active or idle: $entry" }
            require(fault == "none" || fault == "afterStart") { "$FAULT_PROPERTY must be none or afterStart: $fault" }
            return AutotestPlayScenario(idleEntry = entry == "idle", failAfterStart = fault == "afterStart")
        }
    }
}
