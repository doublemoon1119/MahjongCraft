package com.doublemoon1119.mahjongcraft.platform.minecraft.api.statistics.v0

/**
 * 玩家統計項目在對局數據畫面使用的名稱與數值格式。
 *
 * @property nameKey 項目名稱的翻譯鍵。
 * @property tooltipKey 說明怎麼計算的翻譯鍵。
 * @property fractionDigits 平均值顯示的小數位數。比例固定以百分比顯示，不受影響。
 */
data class PlayerStatisticsItemDisplay(
    val nameKey: String,
    val tooltipKey: String,
    val fractionDigits: Int = 1,
) {
    init {
        require(nameKey.isNotBlank() && tooltipKey.isNotBlank()) { "Player statistics item translation keys must not be blank" }
        require(fractionDigits in 0..2) { "Player statistics averages can show at most two fraction digits" }
    }
}
