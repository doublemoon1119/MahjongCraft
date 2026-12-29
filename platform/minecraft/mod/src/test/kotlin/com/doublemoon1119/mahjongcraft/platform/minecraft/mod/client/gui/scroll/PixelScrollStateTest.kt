package com.doublemoon1119.mahjongcraft.platform.minecraft.mod.client.gui.scroll

import com.doublemoon1119.mahjongcraft.platform.minecraft.mod.client.catalogue.RuleCatalogueScreenLayout
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertTrue

/** 以規則一覽的內容區驗證像素捲動的滾輪、捲軸拖曳與重設行為。 */
class PixelScrollStateTest {
    /** 測試用畫面幾何。 */
    private val layout = RuleCatalogueScreenLayout.measure(
        width = 320,
        height = 240,
        clearWidth = 36,
        sourceLabelWidth = null,
    )

    /** 超出一頁的內容高度。 */
    private val contentHeight = layout.contentBounds.height * 4

    /** 滾輪在頂端與底端都停住，不會超出範圍。 */
    @Test
    fun `wheel stops at both ends`() {
        val state = PixelScrollState()

        state.scrollBy(amount = 1.0, layout = layout, contentHeight = contentHeight)
        assertEquals(0.0, state.offset)
        state.scrollBy(amount = -1.0, layout = layout, contentHeight = contentHeight)
        assertEquals(PixelScrollState.SCROLL_STEP.toDouble(), state.offset)
        state.scrollBy(amount = -1000.0, layout = layout, contentHeight = contentHeight)
        assertEquals(layout.maximumScroll(contentHeight).toDouble(), state.offset)
    }

    /** 內容不超過一頁時按下捲軸不會開始拖曳。 */
    @Test
    fun `short content cannot be dragged`() {
        val state = PixelScrollState()

        assertFalse(state.press(mouseY = layout.scrollbarBounds.y + 5.0, layout = layout, contentHeight = 10))
        assertFalse(state.isDragging)
    }

    /** 按在滑塊上拖曳時保留抓取位置，不會先跳一下。 */
    @Test
    fun `dragging the thumb keeps the grab position`() {
        val state = PixelScrollState()
        val thumbTop = layout.scrollbar(contentHeight = contentHeight, scroll = 0.0).thumbTop

        assertTrue(state.press(mouseY = thumbTop + 3.0, layout = layout, contentHeight = contentHeight))
        assertEquals(0.0, state.offset)
        assertTrue(state.drag(mouseY = thumbTop + 3.0, layout = layout, contentHeight = contentHeight))
        assertEquals(0.0, state.offset)
    }

    /** 內容捲到中間時按下滑塊的任何位置都不會移動內容，不受滑塊位置取整影響，偏移帶小數時也一樣。 */
    @Test
    fun `pressing the thumb keeps a scrolled offset`() {
        for (offset in 0..layout.maximumScroll(contentHeight) step 7) {
            val state = PixelScrollState()
            state.restore(offset + 0.6)
            val bar = layout.scrollbar(contentHeight = contentHeight, scroll = state.offset)

            assertTrue(state.press(mouseY = bar.thumbTop + bar.thumbHeight / 2.0, layout = layout, contentHeight = contentHeight))

            assertEquals(layout.clampScroll(scroll = offset + 0.6, contentHeight = contentHeight), state.offset)
        }
    }

    /** 恢復的位置超出範圍時，讀到內容後才限制，拖曳狀態不變。 */
    @Test
    fun `clamp limits a restored offset`() {
        val state = PixelScrollState()
        state.restore(layout.maximumScroll(contentHeight) + 50.0)

        state.clamp(layout = layout, contentHeight = contentHeight)

        assertEquals(layout.maximumScroll(contentHeight).toDouble(), state.offset)
        assertFalse(state.isDragging)
    }

    /** 按在軌道空白處時滑塊中心移到游標位置。 */
    @Test
    fun `pressing the track jumps toward the pointer`() {
        val state = PixelScrollState()

        assertTrue(state.press(mouseY = layout.scrollbarBounds.bottom - 1.0, layout = layout, contentHeight = contentHeight))
        assertTrue(state.offset > 0.0)
    }

    /** 拖曳到捲軸外仍持續跟隨並停在邊界，放開後不再跟隨。 */
    @Test
    fun `dragging continues outside the track until release`() {
        val state = PixelScrollState()
        val thumbTop = layout.scrollbar(contentHeight = contentHeight, scroll = 0.0).thumbTop

        state.press(mouseY = thumbTop + 1.0, layout = layout, contentHeight = contentHeight)
        state.drag(mouseY = layout.height + 500.0, layout = layout, contentHeight = contentHeight)
        assertEquals(layout.maximumScroll(contentHeight).toDouble(), state.offset)
        state.drag(mouseY = -500.0, layout = layout, contentHeight = contentHeight)
        assertEquals(0.0, state.offset)
        assertTrue(state.release())
        assertFalse(state.drag(mouseY = layout.height.toDouble(), layout = layout, contentHeight = contentHeight))
        assertEquals(0.0, state.offset)
        assertFalse(state.release())
    }

    /** 篩選改變時回到頂端並結束拖曳。 */
    @Test
    fun `reset returns to top and stops dragging`() {
        val state = PixelScrollState()
        state.scrollBy(amount = -3.0, layout = layout, contentHeight = contentHeight)
        state.press(mouseY = layout.scrollbarBounds.y + 1.0, layout = layout, contentHeight = contentHeight)

        state.reset()

        assertEquals(0.0, state.offset)
        assertFalse(state.isDragging)
    }

    /** 視窗尺寸改變時保留位置但限制在新範圍內，並結束拖曳。 */
    @Test
    fun `relayout keeps the offset within the new range`() {
        val state = PixelScrollState()
        state.scrollBy(amount = -1000.0, layout = layout, contentHeight = contentHeight)
        state.press(mouseY = layout.scrollbarBounds.bottom - 1.0, layout = layout, contentHeight = contentHeight)
        val taller = RuleCatalogueScreenLayout.measure(
            width = 320,
            height = 480,
            clearWidth = 36,
            sourceLabelWidth = null,
        )

        state.relayout(layout = taller, contentHeight = contentHeight)

        assertEquals(taller.maximumScroll(contentHeight).toDouble(), state.offset)
        assertFalse(state.isDragging)
        state.scrollBy(amount = -1.0, layout = layout, contentHeight = contentHeight)
        state.relayout(layout = layout, contentHeight = layout.contentBounds.height)
        assertEquals(0.0, state.offset)
    }
}
