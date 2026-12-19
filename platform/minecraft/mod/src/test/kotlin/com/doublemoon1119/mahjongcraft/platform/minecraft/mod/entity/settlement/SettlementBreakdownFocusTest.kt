package com.doublemoon1119.mahjongcraft.platform.minecraft.mod.entity.settlement

import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertTrue

/** 驗證結算排名一次只展開一位玩家，以及自動輪流與視線的優先順序。 */
class SettlementBreakdownFocusTest {
    private val settled = 0.0
    private val start = settled + SettlementBreakdownTiming.EXPAND_DELAY_TICKS
    private val done = SettlementBreakdownTiming.EXPAND_TICKS.toDouble()
    private val turnOrder = listOf("a" to 2, "b" to 0, "c" to 1)

    /** 輪流開始前全部收起，視線也不會展開任何一行。 */
    @Test
    fun `nothing expands before the turns start`() {
        val focus = SettlementBreakdownFocus<String>()

        assertTrue(focus.update(start - 1.0, settled, turnOrder, gazed = "c").values.all { it == 0f })
    }

    /** 沒有看著時照名次輪流，換人時上一位收起、下一位展開。 */
    @Test
    fun `turns move from one player to the next`() {
        val focus = SettlementBreakdownFocus<String>()
        focus.update(start, settled, turnOrder, gazed = null)
        assertEquals(1f, focus.update(start + done, settled, turnOrder, gazed = null)["a"])

        val next = start + SettlementBreakdownTiming.turnTicks(2)
        focus.update(next, settled, turnOrder, gazed = null)
        val settledLevels = focus.update(next + done, settled, turnOrder, gazed = null)
        assertEquals(1f, settledLevels["c"])
        assertEquals(0f, settledLevels["a"] ?: 0f)
    }

    /** 畫面很久才更新一次時，自動輪流照輪次開始的時間算，第一次畫出來就已經展開好。 */
    @Test
    fun `automatic turns follow the schedule even when frames are sparse`() {
        val focus = SettlementBreakdownFocus<String>()
        val next = start + SettlementBreakdownTiming.turnTicks(2)

        assertEquals(1f, focus.update(start + done, settled, turnOrder, gazed = null)["a"])
        val levels = focus.update(next + done, settled, turnOrder, gazed = null)
        assertEquals(1f, levels["c"])
        assertEquals(0f, levels["a"] ?: 0f)
    }

    /** 看著有明細的一行就展開那一行；看著沒有明細的一行或移開視線時回到自動輪流。 */
    @Test
    fun `the gazed row wins over the automatic turn`() {
        val focus = SettlementBreakdownFocus<String>()
        focus.update(start, settled, turnOrder, gazed = "c")
        assertEquals(1f, focus.update(start + done, settled, turnOrder, gazed = "c")["c"])

        focus.update(start + done, settled, turnOrder, gazed = "b")
        assertEquals(1f, focus.update(start + 2 * done, settled, turnOrder, gazed = "b")["a"])
    }

    /** 看著明細區時留在目前的玩家，輪到下一位的時間過了也不換；移開視線後回到自動輪流。 */
    @Test
    fun `looking at the breakdown keeps the current player`() {
        val focus = SettlementBreakdownFocus<String>()
        val next = start + SettlementBreakdownTiming.turnTicks(2)
        focus.update(start, settled, turnOrder, gazed = null)

        assertEquals(1f, focus.update(next + done, settled, turnOrder, gazed = null, holding = true)["a"])
        focus.update(next + done, settled, turnOrder, gazed = null)
        assertEquals(1f, focus.update(next + 2 * done, settled, turnOrder, gazed = null)["c"])
    }

    /** 換回收起到一半的玩家時，從目前的展開程度繼續展開，不會先跳回收起。 */
    @Test
    fun `switching back resumes from the current level`() {
        val focus = SettlementBreakdownFocus<String>()
        focus.update(start, settled, turnOrder, gazed = "a")
        focus.update(start + done, settled, turnOrder, gazed = "c")
        val halfway = focus.update(start + done + done / 2, settled, turnOrder, gazed = "c").getValue("a")
        val resumed = focus.update(start + done + done / 2, settled, turnOrder, gazed = "a").getValue("a")

        assertEquals(halfway, resumed)
    }
}
