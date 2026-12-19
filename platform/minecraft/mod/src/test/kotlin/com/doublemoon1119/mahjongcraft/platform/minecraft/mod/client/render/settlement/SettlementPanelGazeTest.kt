package com.doublemoon1119.mahjongcraft.platform.minecraft.mod.client.render.settlement

import com.doublemoon1119.mahjongcraft.platform.minecraft.dice.DiceAnimationVector
import kotlin.math.cos
import kotlin.math.sin
import kotlin.math.tan
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNull

/** 驗證準星落在面朝鏡頭的面板哪一點、哪一行，以及面板碰到桌面時墊高多少。 */
class SettlementPanelGazeTest {
    /** 鏡頭朝南（+z）時正上方與正左方的方向。 */
    private val look = DiceAnimationVector(0.0, 0.0, 1.0)
    private val up = DiceAnimationVector(0.0, 1.0, 0.0)
    private val left = DiceAnimationVector(1.0, 0.0, 0.0)

    /** 面板原點在準星上方時，準星落在面板原點下方；面板在左邊時，準星落在面板原點右邊。 */
    @Test
    fun `the crosshair lands opposite to the panel offset`() {
        val below = SettlementPanelGaze.pointOnPanel(DiceAnimationVector(0.0, 1.0, 10.0), look, up, left, SCALE)!!
        assertEquals(0f, below.first, TOLERANCE)
        assertEquals(1f / SCALE, below.second, TOLERANCE)

        val right = SettlementPanelGaze.pointOnPanel(DiceAnimationVector(2.0, 0.0, 10.0), look, up, left, SCALE)!!
        assertEquals(2f / SCALE, right.first, TOLERANCE)
        assertEquals(0f, right.second, TOLERANCE)
    }

    /** 面板直立時，往下看準星就沿著面板往下移，落點與俯角的正切成正比。 */
    @Test
    fun `looking down moves the crosshair down an upright panel`() {
        val angle = 0.2
        val lookingDown = DiceAnimationVector(0.0, -sin(angle), cos(angle))
        val point = SettlementPanelGaze.pointOnPanel(
            offset = DiceAnimationVector(0.0, 0.0, 10.0),
            look = lookingDown,
            up = up,
            left = left,
            scale = SCALE,
            normal = DiceAnimationVector(0.0, 0.0, -1.0),
        )!!

        assertEquals(0f, point.first, TOLERANCE)
        assertEquals((10.0 * tan(angle) / SCALE).toFloat(), point.second, 0.01f)
    }

    /** 面板在鏡頭後方或太遠時不算看著。 */
    @Test
    fun `panels behind or far away are not gazed at`() {
        assertNull(SettlementPanelGaze.pointOnPanel(DiceAnimationVector(0.0, 0.0, -5.0), look, up, left, SCALE))
        assertNull(SettlementPanelGaze.pointOnPanel(DiceAnimationVector(0.0, 0.0, 100.0), look, up, left, SCALE))
    }

    /** 準星在某一行的上下緣之間、且在面板寬度內時才算看著那一行。 */
    @Test
    fun `the row under the crosshair is found within the panel`() {
        val rows = listOf(Triple("a", 0f, 16f), Triple("b", 16f, 40f))

        assertEquals("b", SettlementPanelGaze.rowAt(10f to 20f, 50f, rows))
        assertEquals("a", SettlementPanelGaze.rowAt(-10f to 0f, 50f, rows))
        assertNull(SettlementPanelGaze.rowAt(60f to 20f, 50f, rows))
        assertNull(SettlementPanelGaze.rowAt(0f to 41f, 50f, rows))
        assertNull(SettlementPanelGaze.rowAt(null, 50f, rows))
    }

    /** 準星在一段高度內、且在面板寬度內時才算落在範圍內，例如看著明細區。 */
    @Test
    fun `a point is within a band only inside the panel width`() {
        assertEquals(true, SettlementPanelGaze.within(0f to 50f, 40f, 40f, 80f))
        assertEquals(false, SettlementPanelGaze.within(0f to 90f, 40f, 40f, 80f))
        assertEquals(false, SettlementPanelGaze.within(45f to 50f, 40f, 40f, 80f))
        assertEquals(false, SettlementPanelGaze.within(null, 40f, 40f, 80f))
    }

    /** 換人時上一位在前半淡出、下一位在後半淡入，兩位不會同時看得到。 */
    @Test
    fun `players in the breakdown area never show at once`() {
        (0..10).map { it / 10f }.forEach { progress ->
            val leaving = SettlementPaymentBreakdown.areaAlpha(1f - progress)
            val arriving = SettlementPaymentBreakdown.areaAlpha(progress)
            assertEquals(0f, minOf(leaving, arriving))
        }
        assertEquals(0f, SettlementPaymentBreakdown.areaHeight(0))
    }

    /** 面板最高的樣子會碰到桌面時，墊高超出的部分；碰不到時不墊高。 */
    @Test
    fun `the panel rises only by what would reach the table`() {
        val allowed = ((2.0 - SettlementPanelLift.TABLE_CLEARANCE) / SCALE).toFloat()

        assertEquals(0f, SettlementPanelLift.raise(allowed - 10f, 2.0, SCALE))
        assertEquals(15f, SettlementPanelLift.raise(allowed + 15f, 2.0, SCALE), TOLERANCE)
    }

    private companion object {
        const val SCALE = 0.02f
        const val TOLERANCE = 0.001f
    }
}
