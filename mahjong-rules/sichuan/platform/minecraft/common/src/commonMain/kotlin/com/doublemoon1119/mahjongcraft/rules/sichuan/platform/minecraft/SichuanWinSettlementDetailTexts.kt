package com.doublemoon1119.mahjongcraft.rules.sichuan.platform.minecraft

import com.doublemoon1119.mahjongcraft.flow.common.game.model.WinSettlementDetailEntry
import com.doublemoon1119.mahjongcraft.flow.common.game.model.WinSettlementQuantity
import com.doublemoon1119.mahjongcraft.platform.minecraft.api.settlement.v0.EntryEmphasis
import com.doublemoon1119.mahjongcraft.platform.minecraft.api.settlement.v0.FallbackWinSettlementDetailTextFormatter
import com.doublemoon1119.mahjongcraft.platform.minecraft.api.settlement.v0.PresentationValue
import com.doublemoon1119.mahjongcraft.platform.minecraft.api.settlement.v0.WinSettlementDetailTextFormatter
import com.doublemoon1119.mahjongcraft.rules.sichuan.flow.SichuanWinSettlementIds
import com.doublemoon1119.mahjongcraft.rules.sichuan.platform.minecraft.text.SichuanFanTranslationKeys
import com.doublemoon1119.mahjongcraft.rules.sichuan.platform.minecraft.text.SichuanTranslationKeys

/** 四川麻將和牌詳情的顯示文字。 */
object SichuanWinSettlementDetailTexts {
    /**
     * 將番種 ID 與番數轉成玩家可讀文字：「清一色 2 番」。
     *
     * 沒有番數的條目（天胡、地胡）直接以封頂計，以強調樣式顯示並接「封頂」。
     */
    val fanText: WinSettlementDetailTextFormatter = object : WinSettlementDetailTextFormatter {
        override fun quantities(quantities: List<WinSettlementQuantity>): PresentationValue.TextValue = FallbackWinSettlementDetailTextFormatter.quantities(quantities)

        override fun entries(entries: List<WinSettlementDetailEntry>): PresentationValue.EntryListValue = PresentationValue.EntryListValue(
            entries = entries.map { entry ->
                val fan = entry.quantity?.takeIf { it.unitId == SichuanWinSettlementIds.FAN_UNIT }
                PresentationValue.EntryListValue.Entry(
                    translationKey = SichuanFanTranslationKeys.keyForEntry(entry.id) ?: entry.id,
                    trailingTranslationKey = if (fan == null) SichuanTranslationKeys.SETTLEMENT_FAN_CAP else SichuanTranslationKeys.SETTLEMENT_FAN_COUNT,
                    trailingTranslationArgument = fan?.amount?.toString(),
                    emphasis = if (fan == null) EntryEmphasis.HIGHLIGHTED else EntryEmphasis.NORMAL,
                )
            },
        )
    }

    /** 計入付款的番數：「N 番」。 */
    val fanTotalText: WinSettlementDetailTextFormatter = object : WinSettlementDetailTextFormatter {
        override fun quantities(quantities: List<WinSettlementQuantity>): PresentationValue.TextValue = quantities.singleOrNull()
            ?.takeIf { it.unitId == SichuanWinSettlementIds.FAN_UNIT }
            ?.let { PresentationValue.TextValue(SichuanTranslationKeys.SETTLEMENT_FAN_COUNT, listOf(it.amount.toString())) }
            ?: FallbackWinSettlementDetailTextFormatter.quantities(quantities)

        override fun entries(entries: List<WinSettlementDetailEntry>): PresentationValue.EntryListValue = FallbackWinSettlementDetailTextFormatter.entries(entries)
    }
}
