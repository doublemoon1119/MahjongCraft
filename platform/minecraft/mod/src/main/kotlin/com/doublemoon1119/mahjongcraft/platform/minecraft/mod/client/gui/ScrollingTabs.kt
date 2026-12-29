package com.doublemoon1119.mahjongcraft.platform.minecraft.mod.client.gui

import net.minecraft.network.chat.Component

/**
 * 可以左右捲動的分類頁籤列。放不下全部頁籤時，選中或取得鍵盤焦點的頁籤會捲到看得見的位置。
 *
 * @property stripOf 依頁籤數量與捲動像素數建立頁籤列版面。
 */
internal class ScrollingTabs(private val stripOf: (tabCount: Int, scroll: Int) -> TabStripLayout) {
    /** 向左捲動的像素數。 */
    private var scroll = 0

    /** 下次建立頁籤時是否捲到選中的頁籤。 */
    private var revealSelected = true

    /** 目前顯示的頁籤。 */
    private var tabs: List<TabWidget> = emptyList()

    /** 下次建立頁籤時捲到選中的頁籤，例如視窗大小改變後。 */
    fun revealSelectedNext() {
        revealSelected = true
    }

    /**
     * 目前捲動位置的頁籤列版面。
     *
     * @param tabCount 頁籤數量。
     * @return 頁籤列版面。
     */
    fun strip(tabCount: Int): TabStripLayout = stripOf(tabCount, scroll)

    /**
     * 建立頁籤，由畫面加入控制項。
     *
     * @param labels 各頁籤的名稱，依顯示順序排列。
     * @param selectedIndex 選中的頁籤。
     * @param onSelect 選擇其他頁籤時執行的動作，參數為頁籤順序。
     * @return 建立的頁籤。
     */
    fun create(labels: List<Component>, selectedIndex: Int, onSelect: (Int) -> Unit): List<TabWidget> {
        if (revealSelected) {
            scroll = strip(labels.size).scrollRevealing(selectedIndex)
            revealSelected = false
        }
        val strip = strip(labels.size)
        scroll = strip.effectiveScroll
        tabs = labels.mapIndexed { index, label ->
            val selected = index == selectedIndex
            TabWidget(
                x = strip.tabX(index),
                y = strip.tabY(selected),
                width = strip.tabWidth,
                height = strip.tabHeight(selected),
                message = label,
                selected = selected,
                clipLeft = strip.left,
                clipRight = strip.right,
                onFocus = { scrollTo(strip(labels.size), strip(labels.size).scrollRevealing(index)) },
                onSelect = {
                    revealSelected = true
                    onSelect(index)
                },
            )
        }
        return tabs
    }

    /**
     * 處理滾輪：游標在放不下的頁籤列上時左右捲動。
     *
     * @param tabCount 頁籤數量。
     * @param mouseX 游標水平位置。
     * @param mouseY 游標垂直位置。
     * @param amount 滾輪位移。
     * @return 已處理時為 true。
     */
    fun mouseScrolled(tabCount: Int, mouseX: Double, mouseY: Double, amount: Double): Boolean {
        val strip = strip(tabCount)
        if (!strip.contains(mouseX, mouseY) || strip.maximumScroll <= 0) return false
        scrollTo(strip, strip.scrollByWheel(amount))
        return true
    }

    /**
     * 捲動頁籤列。直接移動現有的頁籤，保留鍵盤焦點。
     *
     * @param strip 目前的頁籤列版面。
     * @param next 新的捲動像素數。
     */
    private fun scrollTo(strip: TabStripLayout, next: Int) {
        scroll = next
        val moved = strip.copy(scroll = next)
        tabs.forEachIndexed { index, tab -> tab.x = moved.tabX(index) }
    }
}
