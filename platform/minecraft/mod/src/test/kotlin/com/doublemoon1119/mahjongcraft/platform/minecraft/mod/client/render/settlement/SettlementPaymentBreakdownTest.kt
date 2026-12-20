package com.doublemoon1119.mahjongcraft.platform.minecraft.mod.client.render.settlement

import com.doublemoon1119.mahjongcraft.platform.minecraft.mod.client.render.settlement.SettlementPaymentBreakdown.MergedReason
import kotlin.test.Test
import kotlin.test.assertEquals

/** 驗證整局合計的收付明細合併同一原因、同方向的多筆。 */
class SettlementPaymentBreakdownTest {
    /** 兩次和牌的收入合成一行並標出筆數；支出另列一行，不與收入抵銷；順序依第一筆出現的位置。 */
    @Test
    fun `same reasons in the same direction merge in first appearance order`() {
        val merged = SettlementPaymentBreakdown.mergedReasons(listOf("win" to 8, "kan" to 2, "win" to 24, "win" to -4))

        assertEquals(listOf(MergedReason("win", 32, 2), MergedReason("kan", 2, 1), MergedReason("win", -4, 1)), merged)
    }
}
