package com.doublemoon1119.mahjongcraft.platform.minecraft.mod.entity.settlement

import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertTrue

/** 驗證收付明細輪流展開的時間。 */
class SettlementBreakdownTimingTest {
    /** 沒有人有明細時不多留時間。 */
    @Test
    fun `no breakdown means no extra time`() {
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
