package com.doublemoon1119.mahjongcraft.rules.riichi.platform.minecraft

import com.doublemoon1119.mahjongcraft.flow.common.game.model.WinSettlementDetailEntry
import com.doublemoon1119.mahjongcraft.flow.common.game.model.WinSettlementQuantity
import com.doublemoon1119.mahjongcraft.platform.minecraft.api.settlement.v0.EntryEmphasis
import com.doublemoon1119.mahjongcraft.platform.minecraft.api.settlement.v0.PresentationValue
import com.doublemoon1119.mahjongcraft.rules.riichi.flow.RiichiWinSettlementIds
import com.doublemoon1119.mahjongcraft.rules.riichi.logic.yaku.RiichiYakuType
import com.doublemoon1119.mahjongcraft.rules.riichi.platform.minecraft.text.RiichiTranslationKeys
import com.doublemoon1119.mahjongcraft.rules.riichi.platform.minecraft.text.RiichiYakuTranslationKeys
import kotlin.test.Test
import kotlin.test.assertEquals

/** [RiichiWinSettlementDetailTexts] 把日麻詳情語意值轉成既有翻譯鍵的測試。 */
class RiichiWinSettlementDetailTextsTest {
    /** 一般役種右側為翻數，役滿右側為倍數名稱並強調，流局滿貫沒有右側值。 */
    @Test
    fun `yaku entries show han yakuman multipliers and plain entries`() {
        val entries = RiichiWinSettlementDetailTexts.yaku.entries(
            entries = listOf(
                RiichiWinSettlementIds.yakuEntry(RiichiYakuType.Tanyao, 1),
                RiichiWinSettlementIds.yakumanEntry(RiichiYakuType.Daisangen, 1),
                RiichiWinSettlementIds.yakumanEntry(RiichiYakuType.KokushiMusou13Wait, 2),
                WinSettlementDetailEntry(RiichiWinSettlementIds.NAGASHI_MANGAN),
            ),
        ).entries

        assertEquals(
            expected = listOf(
                PresentationValue.EntryListValue.Entry(
                    translationKey = RiichiYakuTranslationKeys.keyFor(RiichiYakuType.Tanyao),
                    trailingTranslationKey = RiichiTranslationKeys.SETTLEMENT_HAN,
                    trailingTranslationArgument = "1",
                ),
                PresentationValue.EntryListValue.Entry(
                    translationKey = RiichiYakuTranslationKeys.keyFor(RiichiYakuType.Daisangen),
                    trailingTranslationKey = "mahjongcraft.riichi.settlement.yakuman_1x",
                    emphasis = EntryEmphasis.HIGHLIGHTED,
                ),
                PresentationValue.EntryListValue.Entry(
                    translationKey = RiichiYakuTranslationKeys.keyFor(RiichiYakuType.KokushiMusou13Wait),
                    trailingTranslationKey = "mahjongcraft.riichi.settlement.yakuman_2x",
                    emphasis = EntryEmphasis.HIGHLIGHTED,
                ),
                PresentationValue.EntryListValue.Entry(translationKey = RiichiYakuTranslationKeys.NAGASHI_MANGAN),
            ),
            actual = entries,
        )
    }

    /** 沒有專屬名稱的役滿倍數使用帶倍數參數的通用名稱。 */
    @Test
    fun `large yakuman multipliers use the generic name with the multiplier`() {
        val total = RiichiWinSettlementDetailTexts.yakumanTotal.quantities(listOf(WinSettlementQuantity(RiichiWinSettlementIds.YAKUMAN, 7)))

        assertEquals(PresentationValue.TextValue("mahjongcraft.riichi.settlement.yakuman_nx", listOf("7")), total)
    }

    /** 有符數時顯示翻與符，否則只顯示翻。 */
    @Test
    fun `han fu shows fu only when present`() {
        assertEquals(
            expected = PresentationValue.TextValue(RiichiTranslationKeys.SETTLEMENT_HAN_FU, listOf("3", "30")),
            actual = RiichiWinSettlementDetailTexts.hanFu.quantities(
                quantities = listOf(WinSettlementQuantity(RiichiWinSettlementIds.HAN, 3), WinSettlementQuantity(RiichiWinSettlementIds.FU, 30)),
            ),
        )
        assertEquals(
            expected = PresentationValue.TextValue(RiichiTranslationKeys.SETTLEMENT_HAN, listOf("6")),
            actual = RiichiWinSettlementDetailTexts.hanFu.quantities(listOf(WinSettlementQuantity(RiichiWinSettlementIds.HAN, 6))),
        )
    }

    /** 無法辨識的單位與條目以 ID 與原始數值顯示。 */
    @Test
    fun `unrecognized units fall back to identifiers and raw amounts`() {
        assertEquals(
            expected = PresentationValue.TextValue("2 custom:point"),
            actual = RiichiWinSettlementDetailTexts.hanFu.quantities(listOf(WinSettlementQuantity("custom:point", 2))),
        )
        assertEquals(
            expected = PresentationValue.EntryListValue.Entry(translationKey = "custom:pattern", trailingText = "4 custom:point"),
            actual = RiichiWinSettlementDetailTexts.yaku.entries(listOf(WinSettlementDetailEntry("custom:pattern", WinSettlementQuantity("custom:point", 4)))).entries.single(),
        )
    }

    /** 和牌大小優先顯示役滿倍數，其次是滿貫以上的級距，不到滿貫時顯示翻符。 */
    @Test
    fun `the size names yakuman and limits before han and fu`() {
        fun hanFu(han: Int, fu: Int) = RiichiWinSettlementDetailTexts.sizeText(
            quantities = mapOf(
                pair = RiichiWinSettlementIds.HAN_FU_FIELD to listOf(WinSettlementQuantity(RiichiWinSettlementIds.HAN, han), WinSettlementQuantity(RiichiWinSettlementIds.FU, fu)),
            ),
        )
        val yakuman = mapOf(RiichiWinSettlementIds.YAKUMAN_TOTAL_FIELD to listOf(WinSettlementQuantity(RiichiWinSettlementIds.YAKUMAN, 2)))

        assertEquals(PresentationValue.TextValue("mahjongcraft.riichi.settlement.yakuman_2x"), RiichiWinSettlementDetailTexts.sizeText(yakuman))
        assertEquals(PresentationValue.TextValue(RiichiTranslationKeys.SETTLEMENT_LIMIT_BAIMAN), hanFu(han = 8, fu = 30))
        assertEquals(PresentationValue.TextValue(RiichiTranslationKeys.SETTLEMENT_LIMIT_MANGAN), hanFu(han = 4, fu = 40))
        assertEquals(PresentationValue.TextValue(RiichiTranslationKeys.SETTLEMENT_HAN_FU, listOf("4", "30")), hanFu(han = 4, fu = 30))
        assertEquals(null, RiichiWinSettlementDetailTexts.sizeText(emptyMap()))
    }
}
