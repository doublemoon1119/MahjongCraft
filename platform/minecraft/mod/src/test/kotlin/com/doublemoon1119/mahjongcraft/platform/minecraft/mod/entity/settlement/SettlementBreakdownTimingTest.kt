package com.doublemoon1119.mahjongcraft.platform.minecraft.mod.entity.settlement

import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertTrue

/** 驗證收付明細在名次落定閃爍之後才展開，以及有明細時多留的時間。 */
class SettlementBreakdownTimingTest {
    /** 落定閃爍結束前不展開，之後在展開時間內平滑長到全開。 */
    @Test
    fun `expands only after the settled flash`() {
        val settled = 100.0
        val expandStart = settled + SettlementBreakdownTiming.EXPAND_DELAY_TICKS

        assertEquals(0f, SettlementBreakdownTiming.expansion(settled, settled))
        assertEquals(0f, SettlementBreakdownTiming.expansion(expandStart, settled))
        val halfway = SettlementBreakdownTiming.expansion(expandStart + SettlementBreakdownTiming.EXPAND_TICKS / 2.0, settled)
        assertEquals(0.5f, halfway, absoluteTolerance = 0.001f)
        assertEquals(1f, SettlementBreakdownTiming.expansion(expandStart + SettlementBreakdownTiming.EXPAND_TICKS, settled))
        assertEquals(1f, SettlementBreakdownTiming.expansion(expandStart + 1000.0, settled))
    }

    /** 展開途中進度只增不減。 */
    @Test
    fun `expansion never goes back`() {
        val samples = (0..40).map { SettlementBreakdownTiming.expansion(it.toDouble(), 0.0) }

        assertTrue(samples.zipWithNext().all { (before, after) -> after >= before })
    }

    /** 只有面板有明細時才多留時間。 */
    @Test
    fun `adds reading time only with a breakdown`() {
        assertEquals(SettlementBreakdownTiming.EXTRA_READING_TICKS, SettlementBreakdownTiming.extraTicks(hasBreakdown = true))
        assertEquals(0L, SettlementBreakdownTiming.extraTicks(hasBreakdown = false))
    }
}
