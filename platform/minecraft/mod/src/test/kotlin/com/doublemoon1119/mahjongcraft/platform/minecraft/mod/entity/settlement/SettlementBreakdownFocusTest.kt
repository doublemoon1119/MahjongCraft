package com.doublemoon1119.mahjongcraft.platform.minecraft.mod.entity.settlement

import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNull
import kotlin.test.assertTrue

/** 驗證結算排名的明細區像輪播一樣輪流顯示，以及看著時的跳轉與暫停。 */
class SettlementBreakdownFocusTest {
    private val settled = 0.0
    private val start = settled + SettlementBreakdownTiming.EXPAND_DELAY_TICKS
    private val done = SettlementBreakdownTiming.EXPAND_TICKS.toDouble()
    private val turnOrder = listOf("a" to 2, "b" to 0, "c" to 1)
    private val turnA = SettlementBreakdownTiming.turnTicks(2).toDouble()
    private val turnC = SettlementBreakdownTiming.turnTicks(1).toDouble()

    /** 輪流開始前全部收起，視線也不會展開任何一行，也沒有指示器。 */
    @Test
    fun `nothing expands before the turns start`() {
        val focus = SettlementBreakdownFocus<String>()

        assertTrue(focus.update(start - 1.0, settled, turnOrder, gazed = "c").values.all { it == 0f })
        assertNull(focus.indicator)
    }

    /** 沒有看著時照名次輪流，換人時上一位收起、下一位展開，最後一位之後回到第一位。 */
    @Test
    fun `turns move on and wrap around`() {
        val focus = SettlementBreakdownFocus<String>()
        focus.update(start, settled, turnOrder, gazed = null)
        assertEquals(1f, focus.update(start + done, settled, turnOrder, gazed = null)["a"])

        val next = start + turnA
        focus.update(next, settled, turnOrder, gazed = null)
        val levels = focus.update(next + done, settled, turnOrder, gazed = null)
        assertEquals(1f, levels["c"])
        assertEquals(0f, levels["a"] ?: 0f)

        focus.update(next + turnC, settled, turnOrder, gazed = null)
        assertEquals(1f, focus.update(next + turnC + done, settled, turnOrder, gazed = null)["a"])
    }

    /** 畫面很久才更新一次時，換人照播放時間算，第一次畫出來就已經展開好。 */
    @Test
    fun `turns follow the played time even when frames are sparse`() {
        val focus = SettlementBreakdownFocus<String>()

        assertEquals(1f, focus.update(start + done, settled, turnOrder, gazed = null)["a"])
        val levels = focus.update(start + turnA + done, settled, turnOrder, gazed = null)
        assertEquals(1f, levels["c"])
        assertEquals(0f, levels["a"] ?: 0f)
    }

    /** 指示器的點是有明細的玩家，目前這位的進度隨播放時間增加。 */
    @Test
    fun `the indicator fills with the played time`() {
        val focus = SettlementBreakdownFocus<String>()
        focus.update(start + turnA / 2, settled, turnOrder, gazed = null)

        assertEquals(SettlementBreakdownIndicator(count = 2, current = 0, progress = 0.5f), focus.indicator)
    }

    /** 只有一位玩家有明細時不顯示指示器。 */
    @Test
    fun `a single breakdown has no indicator`() {
        val focus = SettlementBreakdownFocus<String>()
        focus.update(start + 1.0, settled, listOf("a" to 2, "b" to 0), gazed = null)

        assertNull(focus.indicator)
    }

    /** 看著有明細的一行時跳到那一行，進度從 0 開始並停住；看著沒有明細的一行不算。 */
    @Test
    fun `the gazed row jumps there and pauses at zero`() {
        val focus = SettlementBreakdownFocus<String>()
        focus.update(start + 1.0, settled, turnOrder, gazed = null)
        focus.update(start + 2.0, settled, turnOrder, gazed = "c")

        assertEquals(1f, focus.drawEveryTick(start + 2.0, start + 2.0 + turnC * 2, gazed = "c")["c"])
        assertEquals(SettlementBreakdownIndicator(count = 2, current = 1, progress = 0f), focus.indicator)
        focus.update(start + 3.0 + turnC * 2, settled, turnOrder, gazed = "b")
        assertEquals(1, focus.indicator?.current)
    }

    /** 蹲著看一行時把面板轉出畫面，面板不在畫面上的這段時間照常播放，回到畫面時不再停住。 */
    @Test
    fun `time away from the screen is played even after a pause`() {
        val focus = SettlementBreakdownFocus<String>()
        val gazedAt = start + 1.0
        focus.update(start, settled, turnOrder, gazed = null)
        focus.update(gazedAt, settled, turnOrder, gazed = "c")

        focus.update(gazedAt + turnC / 2, settled, turnOrder, gazed = null)
        assertEquals(SettlementBreakdownIndicator(count = 2, current = 1, progress = 0.5f), focus.indicator)
    }

    /** 視線離開後從停住的地方繼續，播完換下一位。 */
    @Test
    fun `leaving the row resumes from where it paused`() {
        val focus = SettlementBreakdownFocus<String>()
        val gazedAt = start + 1.0
        focus.update(start, settled, turnOrder, gazed = null)
        focus.update(gazedAt, settled, turnOrder, gazed = "c")
        val leftAt = gazedAt + 100.0
        focus.drawEveryTick(gazedAt, leftAt, gazed = "c")
        focus.update(leftAt, settled, turnOrder, gazed = null)

        focus.update(leftAt + turnC / 2, settled, turnOrder, gazed = null)
        assertEquals(SettlementBreakdownIndicator(count = 2, current = 1, progress = 0.5f), focus.indicator)
        focus.update(leftAt + turnC, settled, turnOrder, gazed = null)
        assertEquals(0, focus.indicator?.current)
    }

    /** 看著明細區時進度停住，不換人；移開視線後繼續。 */
    @Test
    fun `looking at the breakdown pauses the turn`() {
        val focus = SettlementBreakdownFocus<String>()
        val halfway = start + turnA / 2
        focus.update(start, settled, turnOrder, gazed = null)
        focus.update(halfway, settled, turnOrder, gazed = null, holding = true)

        assertEquals(1f, focus.drawEveryTick(halfway, halfway + turnA * 3, gazed = null, holding = true)["a"])
        assertEquals(0.5f, focus.indicator?.progress)
        focus.update(halfway + turnA * 3, settled, turnOrder, gazed = null)
        focus.update(halfway + turnA * 3 + turnA / 2, settled, turnOrder, gazed = null)
        assertEquals(1, focus.indicator?.current)
    }

    /** 點一位玩家就停在那一位，再點一次繼續輪流。 */
    @Test
    fun `a clicked row stays until it is clicked again`() {
        val focus = SettlementBreakdownFocus<String>()
        focus.click(count = 3, target = "c", turnOrder = turnOrder)
        assertNull(focus.pinned, "Clicks made before the panel appeared do not count")
        focus.update(start, settled, turnOrder, gazed = null)

        focus.click(count = 4, target = "c", turnOrder = turnOrder)
        assertEquals(1f, focus.drawEveryTick(from = start, to = start + turnC * 3, gazed = null)["c"])

        focus.click(count = 5, target = "c", turnOrder = turnOrder)
        assertEquals(1f, focus.drawEveryTick(from = start + turnC * 3, to = start + turnC * 4 + done + 1.0, gazed = null)["a"])
    }

    /** 點沒有明細的玩家、其他地方，或離開滑鼠模式時都不再停住。 */
    @Test
    fun `clicking elsewhere or leaving mouse mode releases the row`() {
        val focus = SettlementBreakdownFocus<String>()
        focus.click(count = 0, target = null, turnOrder = turnOrder)
        focus.click(count = 1, target = "c", turnOrder = turnOrder)
        focus.click(count = 1, target = null, turnOrder = turnOrder)
        assertEquals("c", focus.pinned)
        focus.click(count = 2, target = "b", turnOrder = turnOrder)
        assertNull(focus.pinned)

        focus.click(count = 3, target = "a", turnOrder = turnOrder)
        focus.click(count = null, target = null, turnOrder = turnOrder)
        assertNull(focus.pinned)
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

    /**
     * 從 [from] 到 [to] 每個 tick 畫一次面板，像面板一直在畫面上一樣。
     *
     * @param from 上一次畫面的 tick。
     * @param to 最後一次畫面的 tick。
     * @param gazed 這段時間玩家看著的那一行。
     * @param holding 這段時間玩家是否看著明細區。
     * @return 最後一次畫面的展開程度。
     */
    private fun SettlementBreakdownFocus<String>.drawEveryTick(from: Double, to: Double, gazed: String?, holding: Boolean = false): Map<String, Float> {
        var tick = from
        while (tick + 1.0 < to) {
            tick += 1.0
            update(tick, settled, turnOrder, gazed = gazed, holding = holding)
        }
        return update(to, settled, turnOrder, gazed = gazed, holding = holding)
    }
}
