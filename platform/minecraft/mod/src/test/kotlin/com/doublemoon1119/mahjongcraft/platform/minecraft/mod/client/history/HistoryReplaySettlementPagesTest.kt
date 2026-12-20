package com.doublemoon1119.mahjongcraft.platform.minecraft.mod.client.history

import com.doublemoon1119.mahjongcraft.format.protocol.message.HistoryPaymentReasonDto
import com.doublemoon1119.mahjongcraft.format.protocol.message.HistoryRoundTotalRowDto
import com.doublemoon1119.mahjongcraft.logic.table.RoundCompletionClassification
import com.doublemoon1119.mahjongcraft.platform.minecraft.mod.client.history.HistoryReplaySettlementPages.Entry
import com.doublemoon1119.mahjongcraft.platform.minecraft.mod.client.history.HistoryReplaySettlementPages.Page
import com.doublemoon1119.mahjongcraft.platform.minecraft.mod.client.history.HistoryReplaySettlementPages.TotalRow
import kotlin.test.Test
import kotlin.test.assertEquals

class HistoryReplaySettlementPagesTest {
    private val win = RoundCompletionClassification.WIN.name
    private val draw = RoundCompletionClassification.EXHAUSTIVE_DRAW.name
    private val wallAfterWins = RoundCompletionClassification.WALL_EXHAUSTED_AFTER_WINS.name

    /** 還沒有結算時沒有頁面。 */
    @Test
    fun `no settlement yet means no pages`() {
        assertEquals(emptyList(), HistoryReplaySettlementPages.pages(listOf(Entry(5, win = true, roundEnd = win)), step = 5))
    }

    /** 本局之後還有人胡牌時，這次胡牌還不顯示卡片。 */
    @Test
    fun `a win before another win shows no card yet`() {
        val entries = listOf(Entry(3, win = true, roundEnd = null), Entry(8, win = true, roundEnd = win))

        assertEquals(emptyList(), HistoryReplaySettlementPages.pages(entries, step = 4))
    }

    /** 本局之後摸完牌牆時，這次胡牌也還不顯示卡片。 */
    @Test
    fun `a win before the wall runs out shows no card yet`() {
        val entries = listOf(Entry(3, win = true, roundEnd = null), Entry(8, win = false, roundEnd = wallAfterWins, total = true))

        assertEquals(emptyList(), HistoryReplaySettlementPages.pages(entries, step = 4))
    }

    /** 結束本局的胡牌已經發生、整局合計還沒記下時，只列出每次胡牌，不自行湊出合計。 */
    @Test
    fun `the final win before the total lists only the wins`() {
        val entries = listOf(Entry(3, win = true, roundEnd = null), Entry(8, win = true, roundEnd = null), Entry(9, win = false, roundEnd = win, total = true))

        assertEquals(listOf(Page.Settlement(3), Page.Settlement(8)), HistoryReplaySettlementPages.pages(entries, step = 9))
    }

    /** 記下整局合計後依先後列出每次胡牌，最後一頁是記下的合計，之後的步驟也照樣顯示。 */
    @Test
    fun `the round end pages through every win then the stored total`() {
        val entries = listOf(Entry(3, win = true, roundEnd = null), Entry(8, win = true, roundEnd = null), Entry(9, win = false, roundEnd = win, total = true))

        val expected = listOf(Page.Settlement(3), Page.Settlement(8), Page.RoundTotal(9))
        assertEquals(expected, HistoryReplaySettlementPages.pages(entries, step = 10))
        assertEquals(expected, HistoryReplaySettlementPages.pages(entries, step = 15))
    }

    /** 整局合計之後整場結束時，改顯示整場結束那一筆。 */
    @Test
    fun `the match end replaces the round pages`() {
        val entries = listOf(
            Entry(3, win = true, roundEnd = null),
            Entry(8, win = true, roundEnd = win, total = true),
            Entry(10, win = false, roundEnd = win),
            Entry(11, win = false, roundEnd = null),
        )

        assertEquals(listOf(Page.Settlement(3), Page.Settlement(8), Page.RoundTotal(8)), HistoryReplaySettlementPages.pages(entries, step = 11))
        assertEquals(listOf(Page.Settlement(11)), HistoryReplaySettlementPages.pages(entries, step = 12))
    }

    /** 只有一次胡牌時只有那一頁，沒有合計。 */
    @Test
    fun `a single win has one page`() {
        val entries = listOf(Entry(3, win = true, roundEnd = null), Entry(4, win = false, roundEnd = win))

        assertEquals(listOf(Page.Settlement(3)), HistoryReplaySettlementPages.pages(entries, step = 4))
        assertEquals(listOf(Page.Settlement(3)), HistoryReplaySettlementPages.pages(entries, step = 5))
    }

    /** 胡牌後摸完牌牆時，先列胡牌，最後是記下的合計。 */
    @Test
    fun `the wall running out after wins ends with the stored total`() {
        val entries = listOf(Entry(3, win = true, roundEnd = null), Entry(8, win = false, roundEnd = wallAfterWins, total = true))

        assertEquals(listOf(Page.Settlement(3), Page.RoundTotal(8)), HistoryReplaySettlementPages.pages(entries, step = 9))
    }

    /** 結束本局的胡牌與整局合計在同一筆交易時，那次胡牌排在合計之前。 */
    @Test
    fun `a final win in the total transaction comes before the total`() {
        val entries = listOf(Entry(3, win = true, roundEnd = null), Entry(8, win = true, roundEnd = win, total = true))

        assertEquals(listOf(Page.Settlement(3), Page.Settlement(8), Page.RoundTotal(8)), HistoryReplaySettlementPages.pages(entries, step = 9))
    }

    /** 沒有人胡牌的流局只有流局那一頁。 */
    @Test
    fun `a draw without wins has one page`() {
        assertEquals(listOf(Page.Settlement(8)), HistoryReplaySettlementPages.pages(listOf(Entry(8, win = false, roundEnd = draw)), step = 9))
    }

    /** 記下的合計照原樣轉成依座位的合計列，不重新計算。 */
    @Test
    fun `the stored total is shown as recorded`() {
        val lines = listOf(HistoryPaymentReasonDto("test:win", 8000), HistoryPaymentReasonDto("test:self_drawn_on", -1000))
        val rows = listOf(
            HistoryRoundTotalRowDto(seat = 0, previousScore = 25000, currentScore = 32000, lines = lines),
            HistoryRoundTotalRowDto(seat = 1, previousScore = 25000, currentScore = 16700, lines = emptyList()),
        )

        assertEquals(
            expected = mapOf(0 to TotalRow(7000, lines), 1 to TotalRow(-8300, emptyList())),
            actual = HistoryReplaySettlementPages.roundTotal(rows),
        )
    }
}
