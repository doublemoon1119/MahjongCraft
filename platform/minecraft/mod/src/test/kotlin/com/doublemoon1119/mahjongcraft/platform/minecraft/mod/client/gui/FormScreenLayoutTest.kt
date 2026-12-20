package com.doublemoon1119.mahjongcraft.platform.minecraft.mod.client.gui

import com.doublemoon1119.mahjongcraft.platform.minecraft.mod.client.gui.scroll.VerticalScrollbar
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertNotNull
import kotlin.test.assertNull
import kotlin.test.assertTrue

/** 驗證設定類畫面寬版與窄版的版面計算。 */
class FormScreenLayoutTest {
    /** 一列正好放得下時可見，少一像素時欄位與捲軸都隱藏。 */
    @Test
    fun `requires the full height of a field before exposing it`() {
        for (width in listOf(200, 640)) {
            val frame = FormScreenLayout(windowWidth = width, windowHeight = 400, hasPageSwitch = true, hasRuleRow = true)
            val height = frame.windowHeight - frame.fieldsBottom + frame.fieldControlY(frame.fieldsTop) + FormScreenLayout.BUTTON_HEIGHT
            val fits = frame.copy(windowHeight = height)
            val short = frame.copy(windowHeight = height - 1)

            assertEquals(1, fits.visibleFieldCount)
            assertEquals(0, short.visibleFieldCount)
            assertEquals(0, short.scrollbar(fieldCount = 10, scrollIndex = 0).maximumScroll)
        }
    }

    /** 視窗寬 480 時與設計稿相同：左右邊距 12、內容寬 456。 */
    @Test
    fun `regular layout uses twelve pixel margins`() {
        val layout = FormScreenLayout(windowWidth = 480, windowHeight = 270, hasPageSwitch = true, hasRuleRow = true)

        assertFalse(layout.isCompact)
        assertEquals(12, layout.contentLeft)
        assertEquals(456, layout.contentWidth)
        assertEquals(468, layout.contentRight)
    }

    /** 視窗更寬時內容寬度不超過 456 並水平置中。 */
    @Test
    fun `content width is capped and centred on wide windows`() {
        val layout = FormScreenLayout(windowWidth = 960, windowHeight = 540, hasPageSwitch = false, hasRuleRow = false)

        assertEquals(456, layout.contentWidth)
        assertEquals(252, layout.contentLeft)
        assertEquals(708, layout.contentRight)
        assertEquals(960, layout.contentLeft + layout.contentRight)
    }

    /** 寬版控制項寬 150 並靠右，標籤與控制項之間保留 8，每列相距 24。 */
    @Test
    fun `regular rows place the label left and a fixed width control right`() {
        val layout = FormScreenLayout(windowWidth = 480, windowHeight = 270, hasPageSwitch = true, hasRuleRow = true)

        assertEquals(150, layout.controlWidth)
        assertEquals(318, layout.controlLeft)
        assertEquals(298, layout.labelWidth)
        assertEquals(24, layout.fieldRowTop(1) - layout.fieldRowTop(0))
        assertEquals(layout.fieldRowTop(0), layout.fieldControlY(layout.fieldRowTop(0)))
        assertEquals(layout.fieldRowTop(0) + 6, layout.fieldLabelY(layout.fieldRowTop(0)))
    }

    /** 數值欄位的減號、輸入框、加號合計與其他控制項同寬。 */
    @Test
    fun `integer controls fill the control width`() {
        val layout = FormScreenLayout(windowWidth = 480, windowHeight = 270, hasPageSwitch = true, hasRuleRow = true)

        assertEquals(layout.controlLeft, layout.integerMinusX)
        assertEquals(layout.integerMinusX + 20 + 4, layout.integerTextX)
        assertEquals(102, layout.integerTextWidth)
        assertEquals(layout.integerTextX + layout.integerTextWidth + 4, layout.integerPlusX)
        assertEquals(layout.controlLeft + layout.controlWidth, layout.integerPlusX + 20)
    }

    /** 寬度小於 400 時改用窄版：邊距 18，標籤在上、控制項在下並佔滿內容寬度。 */
    @Test
    fun `compact layout stacks the label above a full width control`() {
        val layout = FormScreenLayout(windowWidth = 320, windowHeight = 360, hasPageSwitch = true, hasRuleRow = true)

        assertTrue(layout.isCompact)
        assertEquals(18, layout.contentLeft)
        assertEquals(284, layout.contentWidth)
        assertEquals(layout.contentWidth, layout.controlWidth)
        assertEquals(layout.contentLeft, layout.controlLeft)
        assertEquals(layout.contentWidth, layout.labelWidth)
        val rowTop = layout.fieldRowTop(0)
        assertEquals(rowTop, layout.fieldLabelY(rowTop))
        assertEquals(rowTop + 12, layout.fieldControlY(rowTop))
        assertEquals(39, layout.fieldRowTop(1) - rowTop)
        assertFalse(FormScreenLayout(windowWidth = 400, windowHeight = 360, hasPageSwitch = true, hasRuleRow = true).isCompact)
    }

    /** 區塊由上到下依序為頁面切換、規則列、頁籤、欄位、狀態文字與底部按鈕，彼此不重疊。 */
    @Test
    fun `sections stack from top to bottom without overlapping`() {
        listOf(480 to 270, 320 to 240, 960 to 540).forEach { (width, height) ->
            val layout = FormScreenLayout(windowWidth = width, windowHeight = height, hasPageSwitch = true, hasRuleRow = true)
            val row = assertNotNull(layout.ruleRow)

            assertTrue(row.top >= FormScreenLayout.PAGE_SWITCH_Y + 20, "Rule row overlaps the page switch at $width x $height")
            assertTrue(row.dividerY >= row.selectorY + 20)
            assertTrue(layout.tabsTop > row.dividerY)
            assertTrue(layout.fieldsTop > layout.tabsTop + TabStripLayout.SELECTED_HEIGHT)
            assertTrue(layout.fieldsBottom <= layout.statusY)
            assertTrue(layout.statusY + 9 <= layout.footerY)
            assertEquals(height - 28, layout.footerY)
            val lastRowTop = layout.fieldRowTop(layout.visibleFieldCount - 1)
            assertTrue(layout.fieldControlY(lastRowTop) + 20 <= layout.fieldsBottom, "Last visible row overflows at $width x $height")
        }
    }

    /** 沒有頁面切換與規則列的畫面，頁籤緊接在標題下方，欄位區因此較高。 */
    @Test
    fun `screens without page switch or rule row start the tabs under the title`() {
        val client = FormScreenLayout(windowWidth = 480, windowHeight = 270, hasPageSwitch = false, hasRuleRow = false)
        val room = FormScreenLayout(windowWidth = 480, windowHeight = 270, hasPageSwitch = true, hasRuleRow = true)

        assertNull(client.ruleRow)
        assertEquals(26, client.tabsTop)
        assertTrue(client.visibleFieldCount > room.visibleFieldCount)
    }

    /** 寬版規則列排成一列：規則選擇器靠左並接著規則一覽按鈕，玩法選擇器靠右對齊內容右界。 */
    @Test
    fun `regular rule row keeps the rule left and the variant right`() {
        val layout = FormScreenLayout(
            windowWidth = 480,
            windowHeight = 270,
            hasPageSwitch = true,
            hasRuleRow = true,
            ruleLabelWidth = 22,
            variantLabelWidth = 37,
        )
        val row = assertNotNull(layout.ruleRow)

        assertEquals(150, row.selectorWidth)
        assertEquals(layout.contentLeft, row.ruleLabelX)
        assertEquals(layout.contentLeft + 22 + 6, row.ruleSelectorX)
        assertEquals(row.ruleSelectorX + 150 + 4, row.catalogueX)
        assertEquals(20, row.catalogueSize)
        assertEquals(layout.contentRight - 150, row.variantSelectorX)
        assertEquals(row.variantSelectorX - 6 - 37, row.variantLabelX)
        assertEquals(row.top, row.selectorY)
        assertTrue(row.catalogueX + row.catalogueSize <= row.variantLabelX)
    }

    /** 寬版放不下兩個 150 寬的選擇器時，兩者一起縮窄，規則與玩法兩組仍不重疊。 */
    @Test
    fun `regular rule row narrows both selectors when space runs out`() {
        val layout = FormScreenLayout(
            windowWidth = 400,
            windowHeight = 270,
            hasPageSwitch = true,
            hasRuleRow = true,
            ruleLabelWidth = 22,
            variantLabelWidth = 37,
        )
        val row = assertNotNull(layout.ruleRow)

        assertTrue(row.selectorWidth < 150)
        assertTrue(row.catalogueX + row.catalogueSize + 12 <= row.variantLabelX)
        assertEquals(layout.contentRight, row.variantSelectorX + row.selectorWidth)
    }

    /** 窄版規則列分成兩欄：標籤在上、選擇器在下佔滿欄寬，規則一覽按鈕縮小放在規則標籤列右端。 */
    @Test
    fun `compact rule row uses two columns`() {
        val layout = FormScreenLayout(
            windowWidth = 320,
            windowHeight = 360,
            hasPageSwitch = true,
            hasRuleRow = true,
            ruleLabelWidth = 22,
            variantLabelWidth = 37,
        )
        val row = assertNotNull(layout.ruleRow)

        assertEquals(140, row.selectorWidth)
        assertEquals(layout.contentLeft, row.ruleSelectorX)
        assertEquals(layout.contentRight - 140, row.variantSelectorX)
        assertEquals(row.variantSelectorX, row.variantLabelX)
        assertEquals(row.top + 17, row.selectorY)
        assertEquals(14, row.catalogueSize)
        assertEquals(row.ruleSelectorX + 140, row.catalogueX + row.catalogueSize)
        assertEquals(row.top, row.catalogueY)
        assertTrue(row.ruleSelectorX + row.selectorWidth < row.variantSelectorX)
    }

    /** 欄位捲軸畫在內容右側的邊距內，命中範圍比繪製範圍稍寬，且只涵蓋欄位區的高度。 */
    @Test
    fun `scrollbar sits in the margin right of the content`() {
        val layout = FormScreenLayout(windowWidth = 480, windowHeight = 270, hasPageSwitch = true, hasRuleRow = true)
        val scrollbar = layout.scrollbar(fieldCount = 20, scrollIndex = 3)

        assertEquals(layout.contentRight + 4, layout.scrollbarLeft)
        assertTrue(layout.scrollbarLeft + VerticalScrollbar.WIDTH <= 480)
        assertEquals(layout.fieldsTop, scrollbar.trackTop)
        assertEquals(layout.fieldsBottom, scrollbar.trackBottom)
        assertEquals(20 - layout.visibleFieldCount, scrollbar.maximumScroll)
        assertTrue(layout.isOverScrollbar(layout.scrollbarLeft - 2.0, layout.fieldsTop + 1.0))
        assertTrue(layout.isOverScrollbar(layout.scrollbarLeft + 4.0, layout.fieldsBottom - 1.0))
        assertFalse(layout.isOverScrollbar(layout.contentRight - 1.0, layout.fieldsTop + 1.0))
        assertFalse(layout.isOverScrollbar(layout.scrollbarLeft + 1.0, layout.fieldsBottom + 1.0))
    }

    /** 視窗極小時底部按鈕列仍能建立，不因內容寬度不足而拋出例外。 */
    @Test
    fun `footer survives a placeholder window size`() {
        val footer = FormScreenLayout(windowWidth = 1, windowHeight = 1, hasPageSwitch = false, hasRuleRow = false).footer(4)

        assertEquals(4, (0 until 4).count { footer.buttonWidth(it) >= 1 })
    }

    /** 隔列底色上下銜接、包住整列的標籤與控制項，左右不碰到捲軸。 */
    @Test
    fun `row stripes join up and cover each row`() {
        listOf(480 to 270, 320 to 360).forEach { (width, height) ->
            val layout = FormScreenLayout(windowWidth = width, windowHeight = height, hasPageSwitch = true, hasRuleRow = true)
            val first = layout.fieldStripe(0)
            val second = layout.fieldStripe(1)
            val rowTop = layout.fieldRowTop(0)

            assertEquals(first.bottom, second.top)
            assertTrue(first.top <= layout.fieldLabelY(rowTop))
            assertTrue(first.bottom >= layout.fieldControlY(rowTop) + FormScreenLayout.BUTTON_HEIGHT)
            assertTrue(first.right < layout.scrollbarLeft)
            assertTrue(first.left >= 0)
        }
    }

    /** 底色從第二列開始隔列出現，以完整清單的列號計算。 */
    @Test
    fun `stripes alternate starting from the second row`() {
        assertEquals(listOf(false, true, false, true), (0 until 4).map(RowStripe::isStriped))
    }

    /** 沒有分類頁籤時欄位區緊接在標題下方，第一列的底色不碰到標題。 */
    @Test
    fun `fields start under the title without tabs`() {
        val layout = FormScreenLayout(windowWidth = 480, windowHeight = 270, hasPageSwitch = false, hasRuleRow = false, hasTabs = false)
        val withTabs = layout.copy(hasTabs = true)

        assertEquals(FormScreenLayout.TITLE_BOTTOM, layout.fieldsTop)
        assertTrue(layout.visibleFieldCount > withTabs.visibleFieldCount)
        assertTrue(layout.fieldStripe(0).top > FormScreenLayout.TITLE_Y + FormScreenLayout.VISIBLE_TEXT_HEIGHT)
    }

    /** 頁籤上方的說明區把頁籤與欄位往下推，說明區從原本頁籤的位置開始。 */
    @Test
    fun `header area pushes the tabs down`() {
        val plain = FormScreenLayout(windowWidth = 480, windowHeight = 270, hasPageSwitch = false, hasRuleRow = false)
        val withHeader = plain.copy(headerHeight = 26)

        assertEquals(plain.tabsTop, withHeader.headerTop)
        assertEquals(plain.tabsTop + 26, withHeader.tabsTop)
        assertEquals(plain.fieldsTop + 26, withHeader.fieldsTop)
    }

    /** 圖示與同列文字看得見的部分中線一致：十像素的頭像比文字頂端高一像素。 */
    @Test
    fun `centres an icon on the visible text of its row`() {
        assertEquals(expected = 19, actual = FormScreenLayout.iconTopCenteredOnText(textTop = 20, iconHeight = 10))
        assertEquals(expected = 20, actual = FormScreenLayout.iconTopCenteredOnText(textTop = 20, iconHeight = FormScreenLayout.VISIBLE_TEXT_HEIGHT))
    }
}
