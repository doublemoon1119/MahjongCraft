package com.doublemoon1119.mahjongcraft.platform.minecraft.api.statistics.v0

import com.doublemoon1119.mahjongcraft.flow.common.game.model.WinSettlementQuantity
import com.doublemoon1119.mahjongcraft.platform.minecraft.api.settlement.v0.PresentationValue

/**
 * 一個規則的和牌在對局數據畫面使用的文字。條目名稱沿用和牌詳情欄位登記的結算文字。
 *
 * @property ruleModuleId 完整規則模組識別碼。
 * @property patternsNameKey 和牌條目達成次數的標題翻譯鍵，例如日麻的「役種達成次數」。
 * @property amountEntryIds 名稱後面另外列出數值的條目 ID，例如日麻的寶牌張數。
 * @property sizeText 以詳情欄位 ID 索引的數值取得和牌大小的文字，例如日麻的「倍滿」。沒有文字時為 null，只顯示得分。
 */
data class StatisticsWinDisplayDefinition(
    val ruleModuleId: String,
    val patternsNameKey: String,
    val amountEntryIds: Set<String> = emptySet(),
    val sizeText: (Map<String, List<WinSettlementQuantity>>) -> PresentationValue.TextValue? = { null },
) {
    init {
        require(patternsNameKey.isNotBlank()) { "The name of the win patterns must not be blank" }
    }
}
