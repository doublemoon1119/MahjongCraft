package com.doublemoon1119.mahjongcraft.rules.hongkong.platform.minecraft

import com.doublemoon1119.mahjongcraft.flow.common.game.model.WinSettlementDetailEntry
import com.doublemoon1119.mahjongcraft.flow.common.game.model.WinSettlementQuantity
import com.doublemoon1119.mahjongcraft.platform.minecraft.api.settlement.v0.EntryEmphasis
import com.doublemoon1119.mahjongcraft.platform.minecraft.api.settlement.v0.FallbackWinSettlementDetailTextFormatter
import com.doublemoon1119.mahjongcraft.platform.minecraft.api.settlement.v0.PresentationValue
import com.doublemoon1119.mahjongcraft.platform.minecraft.api.settlement.v0.WinSettlementDetailTextFormatter
import com.doublemoon1119.mahjongcraft.rules.hongkong.flow.HongKongWinSettlementIds
import com.doublemoon1119.mahjongcraft.rules.hongkong.platform.minecraft.text.HongKongFanTranslationKeys
import com.doublemoon1119.mahjongcraft.rules.hongkong.platform.minecraft.text.HongKongTranslationKeys

/** 香港麻將食糊詳情的顯示文字。 */
object HongKongWinSettlementDetailTexts {
    /** 將番種 ID 與番數轉成玩家可讀文字：「清一色 7 番」。例牌以強調樣式顯示。 */
    val fanText: WinSettlementDetailTextFormatter = object : WinSettlementDetailTextFormatter {
        override fun quantities(quantities: List<WinSettlementQuantity>): PresentationValue.TextValue = FallbackWinSettlementDetailTextFormatter.quantities(quantities)

        override fun entries(entries: List<WinSettlementDetailEntry>): PresentationValue.EntryListValue = PresentationValue.EntryListValue(
            entries = entries.map { entry ->
                val isHighlighted = HongKongWinSettlementIds.fanType(entry.id)?.isLimit == true
                PresentationValue.EntryListValue.Entry(
                    translationKey = HongKongFanTranslationKeys.keyForEntry(entry.id) ?: entry.id,
                    trailingTranslationKey = HongKongTranslationKeys.SETTLEMENT_FAN_COUNT,
                    trailingTranslationArgument = entry.quantity?.amount?.toString(),
                    emphasis = if (isHighlighted) EntryEmphasis.HIGHLIGHTED else EntryEmphasis.NORMAL,
                )
            },
        )
    }

    /** 套用上限後的總番數：「N 番」。 */
    val fanTotalText: WinSettlementDetailTextFormatter = object : WinSettlementDetailTextFormatter {
        override fun quantities(quantities: List<WinSettlementQuantity>): PresentationValue.TextValue = quantities.singleOrNull()
            ?.takeIf { it.unitId == HongKongWinSettlementIds.FAN_UNIT }
            ?.let { PresentationValue.TextValue(HongKongTranslationKeys.SETTLEMENT_FAN_COUNT, listOf(it.amount.toString())) }
            ?: FallbackWinSettlementDetailTextFormatter.quantities(quantities)

        override fun entries(entries: List<WinSettlementDetailEntry>): PresentationValue.EntryListValue = FallbackWinSettlementDetailTextFormatter.entries(entries)
    }
}
