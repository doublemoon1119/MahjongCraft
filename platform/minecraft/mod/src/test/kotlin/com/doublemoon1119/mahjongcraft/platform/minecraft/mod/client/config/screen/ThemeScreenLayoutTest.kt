package com.doublemoon1119.mahjongcraft.platform.minecraft.mod.client.config.screen

import com.doublemoon1119.mahjongcraft.platform.minecraft.mod.client.gui.FormScreenLayout
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertTrue

/** 主題畫面的版面。 */
class ThemeScreenLayoutTest {
    /** 一般視窗不必捲動，選擇器水平置中。 */
    @Test
    fun `regular windows show everything without scrolling`() {
        val layout = layout(width = 640, height = 360)
        assertEquals(0, layout.scrollbar(layout.totalHeight, scroll = 0.0).maximumScroll)
        assertEquals(640, layout.selectorLeft * 2 + layout.selectorWidth)
    }

    /** 小視窗的文字較長時，可以捲到最後一個按鈕。 */
    @Test
    fun `small windows scroll to the last button`() {
        val layout = layout(width = 320, height = 240, warningLines = 8)
        assertTrue(layout.scrollbar(layout.totalHeight, scroll = 0.0).maximumScroll > 0)
        val bottom = layout.clampScroll(scroll = Double.MAX_VALUE, contentHeight = layout.totalHeight)
        assertTrue(layout.packButtonY + FormScreenLayout.BUTTON_HEIGHT - bottom <= layout.contentHeight)
    }

    /** 提醒的行數只會把下方的段落往下推。 */
    @Test
    fun `a warning moves the next section down`() {
        val clear = layout(width = 640, height = 360)
        val covered = clear.copy(warningLines = 2)
        assertEquals(clear.selectorY, covered.selectorY)
        assertEquals(2 * ThemeScreenLayout.LINE_HEIGHT, covered.packHeadingY - clear.packHeadingY)
    }

    /**
     * 建立測試用的版面。
     *
     * @param width 視窗寬度。
     * @param height 視窗高度。
     * @param warningLines 提醒的行數。
     * @return 說明各兩行的版面。
     */
    private fun layout(width: Int, height: Int, warningLines: Int = 0): ThemeScreenLayout = ThemeScreenLayout(
        frame = FormScreenLayout(
            windowWidth = width,
            windowHeight = height,
            hasPageSwitch = false,
            hasRuleRow = false,
            hasTabs = false,
        ),
        descriptionLines = 2,
        warningLines = warningLines,
        packDescriptionLines = 2,
    )
}
