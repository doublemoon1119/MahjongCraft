package com.doublemoon1119.mahjongcraft.platform.minecraft.mod.entity.settlement

import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNull
import kotlin.test.assertTrue

/** 驗證收付明細輪流展開的時間。 */
class SettlementBreakdownTimingTest {
    /** 落定閃爍結束前沒有人輪到，之後有明細的玩家依序輪到，輪完停在最後一位。 */
    @Test
    fun `players with a breakdown take turns after the settled flash`() {
        val settled = 100.0
        val lineCounts = listOf(2, 0, 1)
        val firstStart = settled + SettlementBreakdownTiming.EXPAND_DELAY_TICKS
        val secondStart = firstStart + SettlementBreakdownTiming.turnTicks(2)

        assertNull(SettlementBreakdownTiming.autoTurn(firstStart - 1.0, settled, lineCounts))
        assertEquals(0, SettlementBreakdownTiming.autoTurn(firstStart, settled, lineCounts))
        assertEquals(0, SettlementBreakdownTiming.autoTurn(secondStart - 1.0, settled, lineCounts))
        assertEquals(2, SettlementBreakdownTiming.autoTurn(secondStart, settled, lineCounts))
        assertEquals(2, SettlementBreakdownTiming.autoTurn(secondStart + 1000.0, settled, lineCounts))
    }

    /** 沒有人有明細時不輪流，也不多留時間。 */
    @Test
    fun `no breakdown means no turns`() {
        assertNull(SettlementBreakdownTiming.autoTurn(1000.0, 0.0, listOf(0, 0)))
        assertEquals(0L, SettlementBreakdownTiming.extraTicks(listOf(0, 0)))
    }

    /** 多留的時間是每位有明細的玩家輪到的時間總和，明細越多輪得越久。 */
    @Test
    fun `extra time adds up every turn`() {
        assertEquals(SettlementBreakdownTiming.turnTicks(3) + SettlementBreakdownTiming.turnTicks(1), SettlementBreakdownTiming.extraTicks(listOf(3, 0, 1)))
        assertTrue(SettlementBreakdownTiming.turnTicks(3) > SettlementBreakdownTiming.turnTicks(1))
    }

    /** 展開進度平滑地只增不減，到時間後完全展開。 */
    @Test
    fun `smooth progress never goes back`() {
        val samples = (0..20).map { SettlementBreakdownTiming.smoothProgress(it.toDouble()) }

        assertTrue(samples.zipWithNext().all { (before, after) -> after >= before })
        assertEquals(0f, samples.first())
        assertEquals(1f, samples.last())
    }
}
