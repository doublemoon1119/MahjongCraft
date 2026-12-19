package com.doublemoon1119.mahjongcraft.platform.minecraft.mod.client.history

import com.doublemoon1119.mahjongcraft.format.protocol.message.HistoryPaymentReasonDto
import com.doublemoon1119.mahjongcraft.logic.module.SettlementPaymentReasonIds
import com.doublemoon1119.mahjongcraft.logic.table.RoundCompletionClassification
import com.doublemoon1119.mahjongcraft.platform.minecraft.mod.client.history.HistoryReplaySettlementPages.Entry
import com.doublemoon1119.mahjongcraft.platform.minecraft.mod.client.history.HistoryReplaySettlementPages.Page
import com.doublemoon1119.mahjongcraft.platform.minecraft.mod.client.history.HistoryReplaySettlementPages.Segment
import com.doublemoon1119.mahjongcraft.platform.minecraft.mod.client.history.HistoryReplaySettlementPages.TotalRow
import kotlin.test.Test
import kotlin.test.assertEquals

class HistoryReplaySettlementPagesTest {
    private companion object {
        const val WIN = "test:win"
        const val DEAL_IN = "test:deal_in"
        const val SELF_DRAWN_ON = "test:self_drawn_on"
        val REASONS = SettlementPaymentReasonIds(win = WIN, dealIn = DEAL_IN, selfDrawnOn = SELF_DRAWN_ON)
    }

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
        val entries = listOf(Entry(3, win = true, roundEnd = null), Entry(8, win = false, roundEnd = wallAfterWins))

        assertEquals(emptyList(), HistoryReplaySettlementPages.pages(entries, step = 4))
    }

    /** 本局結束後依先後列出每次胡牌，最後一頁是整局合計。 */
    @Test
    fun `the round end pages through every win then the total`() {
        val entries = listOf(Entry(3, win = true, roundEnd = null), Entry(8, win = true, roundEnd = null), Entry(9, win = false, roundEnd = win))

        val expected = listOf(Page.Settlement(3), Page.Settlement(8), Page.RoundTotal(listOf(3, 8)))
        assertEquals(expected, HistoryReplaySettlementPages.pages(entries, step = 10))
    }

    /** 只有一次胡牌時只有那一頁，沒有合計。 */
    @Test
    fun `a single win has one page`() {
        val entries = listOf(Entry(3, win = true, roundEnd = null), Entry(4, win = false, roundEnd = win))

        assertEquals(listOf(Page.Settlement(3)), HistoryReplaySettlementPages.pages(entries, step = 4))
        assertEquals(listOf(Page.Settlement(3)), HistoryReplaySettlementPages.pages(entries, step = 5))
    }

    /** 胡牌後摸完牌牆時，合計包含流局那一筆。 */
    @Test
    fun `the wall running out after wins totals the draw too`() {
        val entries = listOf(Entry(3, win = true, roundEnd = null), Entry(8, win = false, roundEnd = wallAfterWins))

        assertEquals(listOf(Page.Settlement(3), Page.RoundTotal(listOf(3, 8))), HistoryReplaySettlementPages.pages(entries, step = 9))
    }

    /** 沒有人胡牌的流局只有流局那一頁。 */
    @Test
    fun `a draw without wins has one page`() {
        assertEquals(listOf(Page.Settlement(8)), HistoryReplaySettlementPages.pages(listOf(Entry(8, win = false, roundEnd = draw)), step = 9))
    }

    /** 合計依先後接起收付：沒列出的玩家依收支與自摸或榮和補上和牌、被自摸或放槍，合計後只有其中一項的玩家不列。 */
    @Test
    fun `the total joins payments in order`() {
        val ron = Segment(scoreChanges = mapOf(0 to 8000, 1 to -8000, 2 to 0), reasons = emptyMap(), win = true)
        val tsumo = Segment(
            scoreChanges = mapOf(0 to -1000, 1 to -1300, 2 to 2300),
            reasons = mapOf(
                1 to listOf(HistoryPaymentReasonDto(SELF_DRAWN_ON, -1000), HistoryPaymentReasonDto("test:honba", -300)),
                2 to listOf(HistoryPaymentReasonDto(WIN, 2000), HistoryPaymentReasonDto("test:honba", 300)),
            ),
            win = true,
            tsumo = true,
        )

        val totals = HistoryReplaySettlementPages.roundTotal(listOf(ron, tsumo), reasonIds = REASONS)

        assertEquals(TotalRow(7000, listOf(HistoryPaymentReasonDto(WIN, 8000), HistoryPaymentReasonDto(SELF_DRAWN_ON, -1000))), totals[0])
        val discarderReasons = listOf(
            HistoryPaymentReasonDto(DEAL_IN, -8000),
            HistoryPaymentReasonDto(SELF_DRAWN_ON, -1000),
            HistoryPaymentReasonDto("test:honba", -300),
        )
        assertEquals(TotalRow(-9300, discarderReasons), totals[1])
        assertEquals(TotalRow(2300, listOf(HistoryPaymentReasonDto(WIN, 2000), HistoryPaymentReasonDto("test:honba", 300))), totals[2])
    }

    /** 結算之間有即時收付時，分數變化以整段的實際變化為準，收付加不起來的玩家不列收付。 */
    @Test
    fun `a payment between settlements uses the actual change and drops the lines that do not add up`() {
        val ron = Segment(scoreChanges = mapOf(0 to 8000, 1 to -8000, 2 to 0), reasons = emptyMap(), win = true)
        val tsumo = Segment(
            scoreChanges = mapOf(0 to -1000, 1 to -1000, 2 to 2000),
            reasons = mapOf(0 to listOf(HistoryPaymentReasonDto(SELF_DRAWN_ON, -1000)), 2 to listOf(HistoryPaymentReasonDto(WIN, 2000))),
            win = true,
            tsumo = true,
        )
        // 兩次胡牌之間第三位玩家收了第一位玩家 500 點。
        val spanChanges = mapOf(0 to 6500, 1 to -9000, 2 to 2500)

        val totals = HistoryReplaySettlementPages.roundTotal(listOf(ron, tsumo), reasonIds = REASONS, spanChanges = spanChanges)

        assertEquals(TotalRow(6500, emptyList()), totals[0])
        assertEquals(TotalRow(-9000, listOf(HistoryPaymentReasonDto(DEAL_IN, -8000), HistoryPaymentReasonDto(SELF_DRAWN_ON, -1000))), totals[1])
        assertEquals(TotalRow(2500, emptyList()), totals[2])
    }

    /** 只贏過一次榮和的玩家與只放槍一次的玩家都不列收付：那一項就是分數變化本身。 */
    @Test
    fun `a single win payment is not listed`() {
        val ron = Segment(scoreChanges = mapOf(0 to 8000, 1 to -8000), reasons = emptyMap(), win = true)

        val expected = mapOf(0 to TotalRow(8000, emptyList()), 1 to TotalRow(-8000, emptyList()))
        assertEquals(expected, HistoryReplaySettlementPages.roundTotal(listOf(ron), reasonIds = REASONS))
    }

    /** 流局結算沒有逐項列出、分數又有變化的玩家，合計只列分數變化。 */
    @Test
    fun `an unexplained draw change drops the payment lines`() {
        val won = Segment(scoreChanges = mapOf(0 to 1000, 1 to -1000), reasons = emptyMap(), win = true)
        val drawn = Segment(scoreChanges = mapOf(0 to 0, 1 to 500), reasons = emptyMap(), win = false)

        val expected = mapOf(0 to TotalRow(1000, emptyList()), 1 to TotalRow(-500, emptyList()))
        assertEquals(expected, HistoryReplaySettlementPages.roundTotal(listOf(won, drawn), reasonIds = REASONS))
    }
}
