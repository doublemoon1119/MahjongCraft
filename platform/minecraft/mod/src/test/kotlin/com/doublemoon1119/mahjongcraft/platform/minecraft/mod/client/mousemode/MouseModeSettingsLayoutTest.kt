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

            val left = layout.footerButton(index = 0, count = 2)
            val right = layout.footerButton(index = 1, count = 2)
            assertEquals(layout.labelLeft, left.left())
            assertTrue(left.right() < right.left())
            assertTrue(right.right() <= layout.panel.right() - MouseModeSettingsLayout.PADDING)
        }
    }

    /** 需要捲動時控制項才往左讓出捲軸的位置，否則與最下方的按鈕靠右對齊。 */
    @Test
    fun `controls make room for the scrollbar only when it is needed`() {
        val fitting = layout(screenWidth = 640, maximumBottom = 260)
        assertEquals(fitting.footerButton(index = 1, count = 2).right(), fitting.controlLeft + MouseModeSettingsLayout.CONTROL_WIDTH)

        val scrolling = layout(screenWidth = 480, maximumBottom = 150)
        assertTrue(scrolling.controlLeft + MouseModeSettingsLayout.CONTROL_WIDTH < scrolling.scrollbarLeft)
        assertTrue(scrolling.scrollbarLeft < scrolling.panel.right())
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

    /** 按鈕在下半部時面板往上展開，在左半部時與按鈕的左側對齊，不超出畫面。 */
    @Test
    fun `the panel follows the button to the other side`() {
        val button = ScreenRectangle(20, 200, BUTTON_WIDTH, MouseModeSettingsLayout.BUTTON_HEIGHT)
        val layout = MouseModeSettingsLayout(screenWidth = 640, screenHeight = SCREEN_HEIGHT, maximumBottom = 150, button = button, rowCount = ROWS)

        assertEquals(button.left(), layout.panel.left())
        assertTrue(layout.panel.bottom() <= button.top(), "Expected the panel above the button: ${layout.panel}")
        assertTrue(layout.panel.top() >= 0, "Expected the panel on the screen: ${layout.panel}")
        assertEquals(ROWS, layout.visibleRows)
    }

    /** 按鈕在最小的畫面中的任何地方，面板都完整留在畫面內，不蓋住按鈕，往下展開時也不蓋住手牌。 */
    @Test
    fun `the panel stays on the screen wherever the button is`() {
        for (left in 0..320 - BUTTON_WIDTH step 11) {
            for (top in 0..240 - MouseModeSettingsLayout.BUTTON_HEIGHT step 5) {
                val button = ScreenRectangle(left, top, BUTTON_WIDTH, MouseModeSettingsLayout.BUTTON_HEIGHT)
                val panel = MouseModeSettingsLayout(screenWidth = 320, screenHeight = 240, maximumBottom = 142, button = button, rowCount = ROWS).panel

                assertTrue(panel.left() >= 0 && panel.top() >= 0 && panel.right() <= 320 && panel.bottom() <= 240, "Expected $panel on the screen for $button")
                assertTrue(panel.bottom() <= button.top() || panel.top() >= button.bottom(), "Expected $panel beside $button")
                assertTrue(panel.top() < button.top() || panel.bottom() <= 178, "Expected $panel above the hand for $button")
            }
        }
    }

    /** 右界與下界不算在範圍內，相鄰的東西不會同時被指到。 */
    @Test
    fun `an area covers its left and top edges only`() {
        val area = ScreenRectangle(10, 20, 30, 40)

        assertTrue(area.covers(10.0, 20.0))
        assertFalse(area.covers(40.0, 30.0))
        assertFalse(area.covers(20.0, 60.0))
    }

    /** 按鈕在右上角、有 [ROWS] 個選項的位置。 */
    private fun layout(screenWidth: Int, maximumBottom: Int) = MouseModeSettingsLayout(
        screenWidth = screenWidth,
        screenHeight = SCREEN_HEIGHT,
        maximumBottom = maximumBottom,
        button = ScreenRectangle(screenWidth - BUTTON_WIDTH - 4, 4, BUTTON_WIDTH, MouseModeSettingsLayout.BUTTON_HEIGHT),
        rowCount = ROWS,
    )

    private companion object {
        /** 選項的數量。 */
        const val ROWS: Int = 8

        /** 設定按鈕的寬度。 */
        const val BUTTON_WIDTH: Int = 60

        /** 畫面高度。 */
        const val SCREEN_HEIGHT: Int = 270
    }
}
