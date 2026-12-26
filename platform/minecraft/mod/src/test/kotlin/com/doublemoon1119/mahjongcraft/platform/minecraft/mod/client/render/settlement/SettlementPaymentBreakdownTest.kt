package com.doublemoon1119.mahjongcraft.platform.minecraft.mod.client.render.settlement

import com.doublemoon1119.mahjongcraft.platform.minecraft.mod.client.render.settlement.SettlementPaymentBreakdown.MergedReason
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertTrue

/** 驗證整局合計的收付明細合併同一原因、同方向的多筆。 */
class SettlementPaymentBreakdownTest {
    /** 兩次和牌的收入合成一行並標出筆數；支出另列一行，不與收入抵銷；順序依第一筆出現的位置。 */
    @Test
    fun `same reasons in the same direction merge in first appearance order`() {
        val merged = SettlementPaymentBreakdown.mergedReasons(listOf("win" to 8, "kan" to 2, "win" to 24, "win" to -4))

        assertEquals(listOf(MergedReason("win", 32, 2), MergedReason("kan", 2, 1), MergedReason("win", -4, 1)), merged)
    }

    /** 在牌桌上方時，太長的名稱把金額往右推，面板跟著變寬，名稱不截短。 */
    @Test
    fun `a long label widens the panel above the table`() {
        val columns = arrange(labelWidth = 400f, screenShare = 0f)

        assertFalse(columns.cuts(400f))
        assertEquals(columns.amountRightX + PADDING, columns.panelHalfWidth)
        assertTrue(columns.panelHalfWidth > HALF_WIDTH)
    }

    /** 固定在畫面上時面板寬度不變，只截短放不下的名稱。 */
    @Test
    fun `a long label is cut when the panel is fixed on the screen`() {
        val columns = arrange(labelWidth = 400f, screenShare = 1f)

        assertEquals(HALF_WIDTH, columns.panelHalfWidth)
        assertEquals(DELTA_RIGHT, columns.amountRightX)
        assertTrue(columns.cuts(400f))
        assertFalse(columns.cuts(100f))
    }

    /** 名稱放得下時兩種位置的版面相同。 */
    @Test
    fun `short labels look the same in both places`() {
        assertEquals(arrange(labelWidth = 60f, screenShare = 0f), arrange(labelWidth = 60f, screenShare = 1f))
    }

    /** 由高度找出第幾行，第一行上方不算任何一行。 */
    @Test
    fun `a height finds its line`() {
        assertTrue(SettlementPaymentBreakdown.lineAt(5f) < 0)
        assertEquals(0, SettlementPaymentBreakdown.lineAt(SettlementPaymentBreakdown.FIRST_LINE_Y))
        assertEquals(1, SettlementPaymentBreakdown.lineAt(SettlementPaymentBreakdown.FIRST_LINE_Y + SettlementPaymentBreakdown.LINE_HEIGHT))
    }

    /** 以固定的面板大小排列明細。 */
    private fun arrange(labelWidth: Float, screenShare: Float) = SettlementPaymentBreakdown.arrange(
        labelLeftX = -120f,
        labelWidth = labelWidth,
        amountWidth = 30f,
        deltaRightX = DELTA_RIGHT,
        panelHalfWidth = HALF_WIDTH,
        panelPadding = PADDING,
        screenShare = screenShare,
    )

    private companion object {
        /** 不含明細時的面板半寬。 */
        const val HALF_WIDTH = 160f

        /** 面板左右留白。 */
        const val PADDING = 10f

        /** 總變化欄右界。 */
        const val DELTA_RIGHT = 150f
    }
}
