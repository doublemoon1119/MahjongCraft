package com.doublemoon1119.mahjongcraft.platform.minecraft.mod.client.history.replay

import com.doublemoon1119.mahjongcraft.platform.minecraft.mod.client.history.HistoryPageFrame
import com.doublemoon1119.mahjongcraft.platform.minecraft.mod.client.history.HistoryScreenLayout
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertNotNull
import kotlin.test.assertNull
import kotlin.test.assertTrue

/** 驗證牌譜回放畫面在寬窄視窗與全螢幕的版面不重疊、不超出視窗。 */
class HistoryReplayLayoutTest {
    /** 寬視窗：場景在左、右欄在右，進度條與控制列在兩者下方、底部按鈕上方。 */
    @Test
    fun `wide layout keeps the side column beside the scene`() {
        val layout = HistoryReplayLayout.measure(width = 480, height = 270, labelWidth = LABEL_WIDTH, speedSelectorWidth = SPEED_WIDTH)

        assertTrue(layout.wide)
        assertNull(layout.listToggle)
        assertTrue(layout.scene.right <= layout.viewSelector.x - LABEL_WIDTH)
        assertTrue(layout.scene.right <= layout.list.x)
        assertTrue(layout.list.y >= layout.handSelector.bottom)
        assertTrue(layout.list.bottom <= layout.progress.y)
        assertTrue(layout.caption.bottom <= layout.progress.y)
        assertTrue(layout.progress.bottom <= layout.controls.y)
        assertTrue(layout.controls.bottom <= layout.footerTop)
        assertTrue(layout.listScrollbarX < 480)
        assertTrue(layout.controlButton(HistoryReplayLayout.CONTROL_BUTTONS - 1).right < layout.speedSelector().x)
    }

    /** 窄視窗：場景佔滿寬度，選擇器與交易列表疊在場景裡，交易列表由按鈕叫出。 */
    @Test
    fun `narrow layout overlays selectors and the list on the scene`() {
        val layout = HistoryReplayLayout.measure(width = 360, height = 240, labelWidth = LABEL_WIDTH, speedSelectorWidth = SPEED_WIDTH)

        assertFalse(layout.wide)
        assertNotNull(layout.listToggle)
        assertTrue(layout.viewSelector.x >= layout.scene.x && layout.handSelector.bottom <= layout.scene.bottom)
        assertTrue(layout.list.x >= layout.scene.x && layout.list.bottom <= layout.scene.bottom)
        assertTrue(layout.list.x > layout.viewSelector.right)
        assertTrue(layout.list.y >= layout.fullscreenToggle.bottom)
        assertTrue(layout.controls.bottom <= layout.footerTop)
    }

    /** 交易列放得下時延伸到捲軸的位置，與上方的按鈕對齊；需要捲動時留出捲軸。 */
    @Test
    fun `transaction rows use the scrollbar space only when nothing scrolls`() {
        val layout = HistoryReplayLayout.measure(width = 480, height = 270, labelWidth = LABEL_WIDTH, speedSelectorWidth = SPEED_WIDTH)

        val fitting = layout.listRows(contentHeight = layout.list.height)
        assertEquals(layout.soundsButton.right, fitting.right)
        assertEquals(layout.handSelector.right, fitting.right)
        assertTrue(layout.listRows(contentHeight = layout.list.height + 1).right < layout.listScrollbarX)
    }

    /** 全螢幕：場景佔滿視窗，進度條與播放控制列都在底部的控制區內，全螢幕按鈕在場景右上角。 */
    @Test
    fun `fullscreen layout fills the window and keeps controls in the bottom bar`() {
        val layout = HistoryReplayLayout.fullscreen(width = 480, height = 270, speedSelectorWidth = SPEED_WIDTH)
        val bar = assertNotNull(layout.controlBar)

        assertTrue(layout.fullscreen)
        assertTrue(layout.scene.x == 0 && layout.scene.y == 0 && layout.scene.right == 480 && layout.scene.bottom == 270)
        assertTrue(bar.y <= layout.progress.y && bar.bottom == 270)
        assertTrue(layout.progress.bottom <= layout.controls.y)
        assertTrue(layout.controls.bottom <= 270)
        assertTrue(layout.fullscreenToggle.right <= 480 && layout.fullscreenToggle.bottom < bar.y)
        assertTrue(layout.controlButton(HistoryReplayLayout.CONTROL_BUTTONS - 1).right < layout.speedSelector().x)
    }

    /** 一般版面沒有底部控制區，全螢幕按鈕在場景右上角。 */
    @Test
    fun `regular layout puts the fullscreen toggle inside the scene`() {
        val layout = HistoryReplayLayout.measure(width = 480, height = 270, labelWidth = LABEL_WIDTH, speedSelectorWidth = SPEED_WIDTH)

        assertNull(layout.controlBar)
        assertTrue(layout.fullscreenToggle.x >= layout.scene.x && layout.fullscreenToggle.right <= layout.scene.right)
        assertTrue(layout.fullscreenToggle.y >= layout.scene.y && layout.fullscreenToggle.bottom <= layout.scene.bottom)
    }

    /** 各種寬度與矮到高的視窗中，畫面上的控制項兩兩不重疊，也都在視窗內，所以點到的就是看到的那一個。 */
    @Test
    fun `visible controls never overlap from short to tall windows`() {
        for (width in listOf(214, 360, 480)) {
            for (height in 120..300) {
                val layout = HistoryReplayLayout.measure(width = width, height = height, labelWidth = LABEL_WIDTH, speedSelectorWidth = SPEED_WIDTH)
                val controls = visibleControls(layout, width, height)
                controls.forEach { (name, bounds) ->
                    assertTrue(bounds.x >= 0 && bounds.y >= 0 && bounds.right <= width && bounds.bottom <= height, "$name is outside a ${width}x$height window")
                }
                controls.forEachIndexed { index, (name, bounds) ->
                    controls.drop(index + 1).forEach { (otherName, other) ->
                        assertFalse(overlaps(bounds, other), "$name overlaps $otherName in a ${width}x$height window")
                    }
                }
            }
        }
    }

    /** 列表在矮視窗版面中隱藏後，先前開始的列表拖曳不再捲動它。 */
    @Test
    fun `a list drag stops moving the list once the list is hidden`() {
        val wide = HistoryReplayLayout.measure(width = 480, height = 270, labelWidth = LABEL_WIDTH, speedSelectorWidth = SPEED_WIDTH)
        val short = HistoryReplayLayout.measure(width = 480, height = 120, labelWidth = LABEL_WIDTH, speedSelectorWidth = SPEED_WIDTH)

        assertTrue(wide.listDragActive(dragging = true, listOpen = false))
        assertFalse(wide.listDragActive(dragging = false, listOpen = false))
        assertFalse(short.listDragActive(dragging = true, listOpen = true))
    }

    /** 放不下選擇器時只留播放控制，常見的視窗高度仍使用完整版面。 */
    @Test
    fun `only short windows drop the selectors and the list`() {
        val short = HistoryReplayLayout.measure(width = 480, height = 150, labelWidth = LABEL_WIDTH, speedSelectorWidth = SPEED_WIDTH)
        assertTrue(short.playbackOnly)
        assertFalse(short.sideControlsShown)
        assertFalse(short.listShown(listOpen = true))
        assertNull(short.listToggle)
        assertTrue(short.scene.bottom <= short.progress.y)
        for (width in listOf(360, 480)) {
            val regular = HistoryReplayLayout.measure(width = width, height = 240, labelWidth = LABEL_WIDTH, speedSelectorWidth = SPEED_WIDTH)
            assertFalse(regular.playbackOnly)
            assertTrue(regular.sideControlsShown)
        }
    }

    /**
     * 列出版面中會畫出來、可以點的控制項，以及交易說明與交易列表。窄視窗的交易列表以叫出的狀態列入。
     *
     * @param layout 受測版面。
     * @param width 視窗寬度。
     * @param height 視窗高度。
     * @return 名稱與範圍。
     */
    private fun visibleControls(layout: HistoryReplayLayout, width: Int, height: Int): List<Pair<String, HistoryScreenLayout.Bounds>> = buildList {
        repeat(HistoryReplayLayout.CONTROL_BUTTONS) { add("control button $it" to layout.controlButton(it)) }
        add("speed selector" to layout.speedSelector())
        add("progress bar" to layout.progress)
        add("fullscreen toggle" to layout.fullscreenToggle)
        val frame = HistoryPageFrame(windowWidth = width, windowHeight = height)
        repeat(HistoryPageFrame.FOOTER_SLOTS) { add("footer slot $it" to frame.footerSlot(it)) }
        layout.listToggle?.let { add("list toggle" to it) }
        if (layout.sideControlsShown) {
            add("caption" to layout.caption)
            add("view selector" to layout.viewSelector)
            add("hand selector" to layout.handSelector)
            add("visibility button" to layout.visibilityButton)
            add("sounds button" to layout.soundsButton)
        }
        if (layout.listShown(listOpen = true)) add("transaction list" to layout.list)
    }

    /**
     * 兩個範圍是否有重疊的面積。只相鄰不算重疊。
     *
     * @param a 第一個範圍。
     * @param b 第二個範圍。
     * @return 有重疊時為 true。
     */
    private fun overlaps(a: HistoryScreenLayout.Bounds, b: HistoryScreenLayout.Bounds): Boolean = a.x < b.right && b.x < a.right && a.y < b.bottom && b.y < a.bottom

    /** 測試用的尺寸。 */
    private companion object {
        /** 測試用的標籤寬度。 */
        const val LABEL_WIDTH = 24

        /** 測試用的速度選擇器寬度。 */
        const val SPEED_WIDTH = 64
    }
}
