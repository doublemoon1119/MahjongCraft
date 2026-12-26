package com.doublemoon1119.mahjongcraft.platform.minecraft.mod.client.mousemode

import net.minecraft.client.gui.navigation.ScreenRectangle
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertTrue

/** 驗證滑鼠模式設定按鈕與面板的位置。 */
class MouseModeSettingsLayoutTest {
    /** 按鈕在右上角，面板從它下方展開，全部選項放得下時不用捲動。 */
    @Test
    fun `the panel opens below the button in the corner`() {
        val layout = layout(screenWidth = 640, maximumBottom = 260)

        assertEquals(640 - MouseModeSettingsLayout.MARGIN, layout.button.right())
        assertEquals(layout.button.right(), layout.panel.right())
        assertTrue(layout.panel.top() >= layout.button.bottom())
        assertEquals(ROWS, layout.visibleRows)
        assertEquals(0, layout.scrollbar(0).maximumScroll)
    }

    /** 面板停在手牌與操作按鈕上方，放不下的選項以捲動顯示。 */
    @Test
    fun `the panel stops above the hand and scrolls`() {
        val layout = layout(screenWidth = 480, maximumBottom = 150)

        assertTrue(layout.panel.bottom() <= 150, "Expected the panel to stop above the hand: ${layout.panel}")
        assertTrue(layout.visibleRows < ROWS)
        assertEquals(ROWS - layout.visibleRows, layout.scrollbar(0).maximumScroll)
    }

    /** 每一列與最下方的按鈕依序排列，不重疊也不超出面板。 */
    @Test
    fun `rows and the footer stay inside the panel`() {
        listOf(480 to 150, 640 to 260, 320 to 60).forEach { (width, bottom) ->
            val layout = layout(width, bottom)
            val lastRowBottom = layout.controlTop(layout.visibleRows - 1) + MouseModeSettingsLayout.CONTROL_HEIGHT

            assertTrue(layout.controlTop(0) > layout.panel.top())
            assertTrue(lastRowBottom <= layout.footerTop, "Expected the last row above the footer at $width x $bottom")
            assertTrue(layout.footerTop + MouseModeSettingsLayout.CONTROL_HEIGHT < layout.panel.bottom())
            assertTrue(layout.labelLeft + layout.labelWidth < layout.controlLeft)
            assertTrue(layout.controlLeft + MouseModeSettingsLayout.CONTROL_WIDTH < layout.scrollbarLeft)
            assertTrue(layout.scrollbarLeft < layout.panel.right())

            val left = layout.footerButton(index = 0, count = 2)
            val right = layout.footerButton(index = 1, count = 2)
            assertEquals(layout.labelLeft, left.left())
            assertTrue(left.right() < right.left())
            assertTrue(right.right() <= layout.panel.right() - MouseModeSettingsLayout.PADDING)
        }
    }

    /** 捲軸旁邊的空白也能抓，最後一列的控制項與最下方的按鈕不算在內。 */
    @Test
    fun `the scrollbar can be grabbed beside the controls`() {
        val layout = layout(screenWidth = 480, maximumBottom = 150)
        val row = layout.controlTop(1).toDouble()

        assertTrue(layout.isOverScrollbar(layout.scrollbarLeft.toDouble(), row))
        assertFalse(layout.isOverScrollbar(layout.controlLeft.toDouble(), row))
        assertFalse(layout.isOverScrollbar(layout.scrollbarLeft.toDouble(), layout.footerTop.toDouble()))
    }

    /** 右界與下界不算在範圍內，相鄰的東西不會同時被指到。 */
    @Test
    fun `an area covers its left and top edges only`() {
        val area = ScreenRectangle(10, 20, 30, 40)

        assertTrue(area.covers(10.0, 20.0))
        assertFalse(area.covers(40.0, 30.0))
        assertFalse(area.covers(20.0, 60.0))
    }

    /** 有 [ROWS] 個選項的位置。 */
    private fun layout(screenWidth: Int, maximumBottom: Int) = MouseModeSettingsLayout(screenWidth, maximumBottom, buttonWidth = 34, rowCount = ROWS)

    private companion object {
        /** 選項的數量。 */
        const val ROWS: Int = 8
    }
}
