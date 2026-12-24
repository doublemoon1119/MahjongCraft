package com.doublemoon1119.mahjongcraft.platform.minecraft.mod.client.config.screen

import com.doublemoon1119.mahjongcraft.platform.minecraft.mod.client.gui.FormScreenLayout
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertTrue

/** 主題畫面的版面。 */
class ThemeScreenLayoutTest {
    /** 換主題的一列水平置中，由上往下的各區塊互不重疊。 */
    @Test
    fun `places the parts from top to bottom without overlap`() {
        listOf(320 to 240, 428 to 240, 640 to 360, 960 to 540).forEach { (width, height) ->
            val layout = layout(width, height)
            val name = "$width x $height"
            assertEquals(width, layout.previousX + layout.nextX + FormScreenLayout.BUTTON_HEIGHT, name)
            assertTrue(layout.pagerTop + FormScreenLayout.BUTTON_HEIGHT <= layout.tabs.top, name)
            assertTrue(layout.tabs.lineY < layout.previewTop, name)
            assertTrue(layout.previewHeight > layout.captionHeight(lines = 2), name)
            assertTrue(layout.previewBottom <= layout.statusTop, name)
            assertTrue(layout.packButtonTop + FormScreenLayout.BUTTON_HEIGHT <= layout.frame.fieldsBottom, name)
            assertTrue(layout.frame.contentLeft + layout.statusWidth <= layout.packButtonLeft, name)
        }
    }

    /** 視窗變矮時只有預覽框縮小，換主題的一列與頁籤不動。 */
    @Test
    fun `a shorter window only shrinks the preview`() {
        val tall = layout(width = 640, height = 360)
        val short = layout(width = 640, height = 300)
        assertEquals(tall.pagerTop, short.pagerTop)
        assertEquals(tall.tabs, short.tabs)
        assertEquals(60, tall.previewHeight - short.previewHeight)
        assertEquals(tall.frame.footerY - tall.statusTop, short.frame.footerY - short.statusTop)
    }

    /** 視窗極矮時預覽框的高度不會是負數。 */
    @Test
    fun `a tiny window hides the preview`() {
        assertEquals(0, layout(width = 320, height = 120).previewHeight)
    }

    /**
     * 建立測試用的版面。
     *
     * @param width 視窗寬度。
     * @param height 視窗高度。
     * @return 狀態文字最多兩行的版面。
     */
    private fun layout(width: Int, height: Int): ThemeScreenLayout = ThemeScreenLayout(
        frame = FormScreenLayout(
            windowWidth = width,
            windowHeight = height,
            hasPageSwitch = false,
            hasRuleRow = false,
            hasTabs = false,
        ),
        statusLines = 2,
    )
}
