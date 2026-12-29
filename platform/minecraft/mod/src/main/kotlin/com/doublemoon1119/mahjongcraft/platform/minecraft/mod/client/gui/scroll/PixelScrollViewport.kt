package com.doublemoon1119.mahjongcraft.platform.minecraft.mod.client.gui.scroll

/** 以像素捲動的內容區：提供捲軸幾何與可捲動範圍，供 [PixelScrollState] 使用。 */
internal interface PixelScrollViewport {
    /** 內容區上界。 */
    val contentTop: Int

    /** 內容區高度。 */
    val contentHeight: Int

    /**
     * 依內容總高度與目前像素偏移建立垂直捲軸。
     *
     * @param contentHeight 內容總高度，單位為像素。
     * @param scroll 目前內容偏移，單位為像素。
     * @return 以像素為單位的捲軸幾何。
     */
    fun scrollbar(contentHeight: Int, scroll: Double): ScrollbarLayout {
        val viewport = this.contentHeight.coerceAtLeast(1)
        return ScrollbarLayout(
            trackTop = contentTop,
            trackBottom = contentTop + this.contentHeight,
            itemCount = contentHeight.coerceAtLeast(viewport),
            visibleItemCount = viewport,
            scrollIndex = clampScroll(scroll = scroll, contentHeight = contentHeight).toInt(),
            minimumThumbHeight = VerticalScrollbar.MINIMUM_THUMB_HEIGHT.coerceAtMost(viewport),
        )
    }

    /**
     * 將內容偏移限制在可捲動範圍內。
     *
     * @param scroll 目前內容偏移，單位為像素。
     * @param contentHeight 內容總高度，單位為像素。
     * @return 限制後的內容偏移。
     */
    fun clampScroll(scroll: Double, contentHeight: Int): Double = scroll.coerceIn(0.0, maximumScroll(contentHeight).toDouble())

    /**
     * 內容可捲動的最大偏移。
     *
     * @param contentHeight 內容總高度，單位為像素。
     * @return 最大偏移。內容不超過一頁時為 0。
     */
    fun maximumScroll(contentHeight: Int): Int = (contentHeight - this.contentHeight).coerceAtLeast(0)

    /**
     * 將按下位置換算為滑塊內的抓取偏移，並補償滑塊位置取整的誤差，讓按下時內容不會跳動。按在軌道空白處時以滑塊中央為抓取點。
     *
     * @param contentHeight 內容總高度，單位為像素。
     * @param scroll 目前內容偏移，單位為像素。
     * @param mouseY 按下時游標的縱座標。
     * @return 抓取點與滑塊上緣的距離。
     */
    fun grabOffset(contentHeight: Int, scroll: Double, mouseY: Double): Double {
        val bar = scrollbar(contentHeight = contentHeight, scroll = scroll)
        if (bar.maximumScroll == 0 || mouseY < bar.thumbTop || mouseY >= bar.thumbTop + bar.thumbHeight) return bar.grabOffset(mouseY)
        val thumbTop = bar.trackTop + (bar.trackHeight - bar.thumbHeight) * clampScroll(scroll = scroll, contentHeight = contentHeight) / bar.maximumScroll
        return mouseY - thumbTop
    }
}
