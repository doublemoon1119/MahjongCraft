package com.doublemoon1119.mahjongcraft.rules.guobiao.platform.minecraft

import com.doublemoon1119.mahjongcraft.flow.common.game.model.WinSettlementDetailEntry
import com.doublemoon1119.mahjongcraft.flow.common.game.model.WinSettlementQuantity
import com.doublemoon1119.mahjongcraft.platform.minecraft.api.settlement.v0.EntryEmphasis
import com.doublemoon1119.mahjongcraft.platform.minecraft.api.settlement.v0.FallbackWinSettlementDetailTextFormatter
import com.doublemoon1119.mahjongcraft.platform.minecraft.api.settlement.v0.PresentationValue
import com.doublemoon1119.mahjongcraft.platform.minecraft.api.settlement.v0.WinSettlementDetailTextFormatter
import com.doublemoon1119.mahjongcraft.rules.guobiao.flow.GuobiaoWinSettlementIds
import com.doublemoon1119.mahjongcraft.rules.guobiao.platform.minecraft.text.GuobiaoFanTranslationKeys
import com.doublemoon1119.mahjongcraft.rules.guobiao.platform.minecraft.text.GuobiaoTranslationKeys

/** 國標麻將和牌詳情的顯示文字。 */
object GuobiaoWinSettlementDetailTexts {
    /** 以強調樣式顯示的最低番數。 */
    const val HIGHLIGHT_FAN: Int = 24

    /** 將番種 ID 與番數轉成玩家可讀文字：「清一色 24 番」。單一番種 [HIGHLIGHT_FAN] 番以上時以強調樣式顯示。 */
    val fanText: WinSettlementDetailTextFormatter = object : WinSettlementDetailTextFormatter {
        override fun quantities(quantities: List<WinSettlementQuantity>): PresentationValue.TextValue = FallbackWinSettlementDetailTextFormatter.quantities(quantities)

        override fun entries(entries: List<WinSettlementDetailEntry>): PresentationValue.EntryListValue = PresentationValue.EntryListValue(
            entries = entries.map { entry ->
                val isHighlighted = (GuobiaoWinSettlementIds.fanType(entry.id)?.fan ?: 0) >= HIGHLIGHT_FAN
                PresentationValue.EntryListValue.Entry(
                    translationKey = GuobiaoFanTranslationKeys.keyForEntry(entry.id) ?: entry.id,
                    trailingTranslationKey = GuobiaoTranslationKeys.SETTLEMENT_FAN_COUNT,
                    trailingTranslationArgument = entry.quantity?.amount?.toString(),
                    emphasis = if (isHighlighted) EntryEmphasis.HIGHLIGHTED else EntryEmphasis.NORMAL,
                )
            },
        )
    }

    /** 包含花牌的總番數：「N 番」。 */
    val fanTotalText: WinSettlementDetailTextFormatter = object : WinSettlementDetailTextFormatter {
        override fun quantities(quantities: List<WinSettlementQuantity>): PresentationValue.TextValue = quantities.singleOrNull()
            ?.takeIf { it.unitId == GuobiaoWinSettlementIds.FAN_UNIT }
            ?.let { PresentationValue.TextValue(GuobiaoTranslationKeys.SETTLEMENT_FAN_COUNT, listOf(it.amount.toString())) }
            ?: FallbackWinSettlementDetailTextFormatter.quantities(quantities)

        override fun entries(entries: List<WinSettlementDetailEntry>): PresentationValue.EntryListValue = FallbackWinSettlementDetailTextFormatter.entries(entries)
    }
}
