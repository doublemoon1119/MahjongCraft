package com.doublemoon1119.mahjongcraft.rules.riichi.platform.minecraft

import com.doublemoon1119.mahjongcraft.flow.common.game.model.WinSettlementDetailEntry
import com.doublemoon1119.mahjongcraft.flow.common.game.model.WinSettlementQuantity
import com.doublemoon1119.mahjongcraft.platform.minecraft.api.settlement.v0.EntryEmphasis
import com.doublemoon1119.mahjongcraft.platform.minecraft.api.settlement.v0.FallbackWinSettlementDetailTextFormatter
import com.doublemoon1119.mahjongcraft.platform.minecraft.api.settlement.v0.PresentationValue
import com.doublemoon1119.mahjongcraft.platform.minecraft.api.settlement.v0.WinSettlementDetailTextFormatter
import com.doublemoon1119.mahjongcraft.rules.riichi.flow.RiichiWinSettlementIds
import com.doublemoon1119.mahjongcraft.rules.riichi.logic.scoring.RiichiHandLimit
import com.doublemoon1119.mahjongcraft.rules.riichi.platform.minecraft.text.RiichiTranslationKeys
import com.doublemoon1119.mahjongcraft.rules.riichi.platform.minecraft.text.RiichiYakuTranslationKeys

/** 內建日麻胡牌詳情的顯示文字。 */
internal object RiichiWinSettlementDetailTexts {
    /** 有專屬名稱的役滿倍數文字，依倍數由 1 起排列。超過時使用 [RiichiTranslationKeys.SETTLEMENT_YAKUMAN_NX]。 */
    private val NAMED_YAKUMAN_KEYS: List<String> = listOf(
        RiichiTranslationKeys.SETTLEMENT_YAKUMAN_1X,
        RiichiTranslationKeys.SETTLEMENT_YAKUMAN_2X,
        RiichiTranslationKeys.SETTLEMENT_YAKUMAN_3X,
        RiichiTranslationKeys.SETTLEMENT_YAKUMAN_4X,
        RiichiTranslationKeys.SETTLEMENT_YAKUMAN_5X,
        RiichiTranslationKeys.SETTLEMENT_YAKUMAN_6X,
    )

    /** 役種欄位：役種名稱，右側為翻數或役滿倍數。役滿條目以強調樣式顯示。 */
    val yaku: WinSettlementDetailTextFormatter = object : WinSettlementDetailTextFormatter {
        override fun quantities(quantities: List<WinSettlementQuantity>): PresentationValue.TextValue = FallbackWinSettlementDetailTextFormatter.quantities(quantities)

        override fun entries(entries: List<WinSettlementDetailEntry>): PresentationValue.EntryListValue = PresentationValue.EntryListValue(
            entries = entries.map { entry ->
                val name = RiichiYakuTranslationKeys.keyForEntry(entry.id) ?: entry.id
                val quantity = entry.quantity
                when (quantity?.unitId) {
                    RiichiWinSettlementIds.HAN -> PresentationValue.EntryListValue.Entry(
                        translationKey = name,
                        trailingTranslationKey = RiichiTranslationKeys.SETTLEMENT_HAN,
                        trailingTranslationArgument = quantity.amount.toString(),
                    )
                    RiichiWinSettlementIds.YAKUMAN -> yakumanText(quantity.amount).let { text ->
                        PresentationValue.EntryListValue.Entry(
                            translationKey = name,
                            trailingTranslationKey = text.translationKey,
                            trailingTranslationArgument = text.arguments.singleOrNull(),
                            emphasis = EntryEmphasis.HIGHLIGHTED,
                        )
                    }
                    null -> PresentationValue.EntryListValue.Entry(translationKey = name)
                    else -> FallbackWinSettlementDetailTextFormatter.entries(listOf(entry)).entries.single().copy(translationKey = name)
                }
            },
        )
    }

    /** 翻符欄位：有符數時為「N翻 M符」，否則為「N 翻」。 */
    val hanFu: WinSettlementDetailTextFormatter = quantitiesFormatter { quantities ->
        val han = quantities.singleOrNull { it.unitId == RiichiWinSettlementIds.HAN }
        val fu = quantities.singleOrNull { it.unitId == RiichiWinSettlementIds.FU }
        when {
            han == null || quantities.size != listOfNotNull(han, fu).size -> null
            fu != null -> PresentationValue.TextValue(RiichiTranslationKeys.SETTLEMENT_HAN_FU, listOf(han.amount.toString(), fu.amount.toString()))
            else -> PresentationValue.TextValue(RiichiTranslationKeys.SETTLEMENT_HAN, listOf(han.amount.toString()))
        }
    }

    /** 役滿合計欄位：役滿、兩倍役滿等倍數名稱。 */
    val yakumanTotal: WinSettlementDetailTextFormatter = quantitiesFormatter { quantities ->
        quantities.singleOrNull()?.takeIf { it.unitId == RiichiWinSettlementIds.YAKUMAN }?.let { yakumanText(it.amount) }
    }

    /**
     * 和牌大小的稱呼：役滿倍數、滿貫以上的級距，或不到滿貫時的翻符。
     *
     * @param quantities 以詳情欄位 ID 索引的數值。
     * @return 稱呼。沒有翻符或役滿倍數時為 null。
     */
    fun sizeText(quantities: Map<String, List<WinSettlementQuantity>>): PresentationValue.TextValue? {
        quantities[RiichiWinSettlementIds.YAKUMAN_TOTAL_FIELD]?.let { return yakumanTotal.quantities(it) }
        val values = quantities[RiichiWinSettlementIds.HAN_FU_FIELD] ?: return null
        val han = values.firstOrNull { it.unitId == RiichiWinSettlementIds.HAN }?.amount
        val limit = han?.let { RiichiHandLimit.of(han = it, fu = values.firstOrNull { value -> value.unitId == RiichiWinSettlementIds.FU }?.amount ?: 0) }
        val limitKey = when (limit) {
            RiichiHandLimit.MANGAN -> RiichiTranslationKeys.SETTLEMENT_LIMIT_MANGAN
            RiichiHandLimit.HANEMAN -> RiichiTranslationKeys.SETTLEMENT_LIMIT_HANEMAN
            RiichiHandLimit.BAIMAN -> RiichiTranslationKeys.SETTLEMENT_LIMIT_BAIMAN
            RiichiHandLimit.SANBAIMAN -> RiichiTranslationKeys.SETTLEMENT_LIMIT_SANBAIMAN
            RiichiHandLimit.COUNTED_YAKUMAN -> RiichiTranslationKeys.SETTLEMENT_LIMIT_COUNTED_YAKUMAN
            null -> null
        }
        return limitKey?.let { PresentationValue.TextValue(it) } ?: hanFu.quantities(values)
    }

    /**
     * 役滿倍數的顯示文字。
     *
     * @param multiplier 役滿倍數。
     * @return 1～6 倍使用專屬名稱，其餘使用帶倍數參數的通用名稱。
     */
    private fun yakumanText(multiplier: Int): PresentationValue.TextValue = NAMED_YAKUMAN_KEYS.getOrNull(multiplier - 1)
        ?.let { PresentationValue.TextValue(it) }
        ?: PresentationValue.TextValue(RiichiTranslationKeys.SETTLEMENT_YAKUMAN_NX, listOf(multiplier.toString()))

    /**
     * 建立只處理數值的格式化器。無法辨識的數值與條目使用通用格式。
     *
     * @param format 回傳 null 表示無法辨識。
     * @return 格式化器。
     */
    private fun quantitiesFormatter(format: (List<WinSettlementQuantity>) -> PresentationValue.TextValue?): WinSettlementDetailTextFormatter = object : WinSettlementDetailTextFormatter {
        override fun quantities(quantities: List<WinSettlementQuantity>): PresentationValue.TextValue = format(quantities) ?: FallbackWinSettlementDetailTextFormatter.quantities(quantities)

        override fun entries(entries: List<WinSettlementDetailEntry>): PresentationValue.EntryListValue = FallbackWinSettlementDetailTextFormatter.entries(entries)
    }
}
