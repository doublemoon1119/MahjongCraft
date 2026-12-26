package com.doublemoon1119.mahjongcraft.platform.minecraft.mod.client.mousemode

import com.doublemoon1119.mahjongcraft.platform.minecraft.mod.client.gui.scroll.ScrollbarLayout
import com.doublemoon1119.mahjongcraft.platform.minecraft.mod.client.gui.scroll.VerticalScrollbar
import net.minecraft.client.gui.navigation.ScreenRectangle

/**
 * 從滑鼠模式的設定按鈕展開的面板的位置。
 *
 * - 按鈕在畫面上半部時往下展開，最多到指定的高度，不蓋住自己的手牌與操作按鈕。在下半部，或下方放不下而上方放得下時往上展開。
 * - 按鈕在畫面右半部時與按鈕的右側對齊，在左半部時與左側對齊。
 * - 放不下全部選項時可以捲動。畫面太矮時仍至少顯示 [MINIMUM_ROWS] 列。
 *
 * @param screenWidth 畫面寬度。
 * @param screenHeight 畫面高度。
 * @param maximumBottom 往下展開時最多到哪裡。
 * @property button 設定按鈕。
 * @property rowCount 全部選項的數量。
 */
internal class MouseModeSettingsLayout(
    screenWidth: Int,
    screenHeight: Int,
    maximumBottom: Int,
    val button: ScreenRectangle,
    private val rowCount: Int,
) {
    /** 按鈕上方可以放面板的高度。 */
    private val roomAbove: Int = button.top() - GAP - MARGIN

    /** 按鈕下方可以放面板的高度。 */
    private val roomBelow: Int = maximumBottom - button.bottom() - GAP

    /** 面板是否往上展開。 */
    private val opensUp: Boolean = button.top() + button.bottom() > screenHeight || roomBelow < MINIMUM_HEIGHT && roomAbove >= MINIMUM_HEIGHT

    /** 面板的寬度。 */
    private val width: Int = WIDTH.coerceAtMost(screenWidth - MARGIN * 2)

    /** 同時看得到幾列。 */
    val visibleRows: Int = (((if (opensUp) roomAbove else roomBelow) - PADDING * 2 - FOOTER_HEIGHT) / ROW_HEIGHT)
        .coerceIn(MINIMUM_ROWS.coerceAtMost(rowCount), rowCount)

    /** 面板的高度。 */
    private val height: Int = PADDING * 2 + visibleRows * ROW_HEIGHT + FOOTER_HEIGHT

    /** 面板，不超出畫面。 */
    val panel: ScreenRectangle = ScreenRectangle(
        (if (button.left() + button.right() >= screenWidth) button.right() - width else button.left()).coerceIn(0, (screenWidth - width).coerceAtLeast(0)),
        (if (opensUp) button.top() - GAP - height else button.bottom() + GAP).coerceIn(0, (screenHeight - height).coerceAtLeast(0)),
        width,
        height,
    )

    /** 選項名稱的左界。 */
    val labelLeft: Int = panel.left() + PADDING

    /** 控制項的左界。放得下全部選項時與最下方的按鈕靠右對齊，需要捲動時往左讓出捲軸的位置。 */
    val controlLeft: Int = panel.right() - PADDING - (if (visibleRows < rowCount) SCROLLBAR_SPACE else 0) - CONTROL_WIDTH

    /** 選項名稱可以使用的寬度。 */
    val labelWidth: Int = (controlLeft - PADDING - labelLeft).coerceAtLeast(1)

    /** 最下方按鈕列的上界。 */
    val footerTop: Int = panel.bottom() - PADDING - CONTROL_HEIGHT

    /**
     * 最下方並排的一顆按鈕。
     *
     * @param index 由左至右的第幾顆，從 0 開始。
     * @param count 總共幾顆。
     * @return 按鈕的範圍。
     */
    fun footerButton(index: Int, count: Int): ScreenRectangle {
        val buttonWidth = (panel.width() - PADDING * 2 - FOOTER_GAP * (count - 1)) / count
        return ScreenRectangle(labelLeft + index * (buttonWidth + FOOTER_GAP), footerTop, buttonWidth, CONTROL_HEIGHT)
    }

    /**
     * 看得到的第幾列的控制項上界。
     *
     * @param index 從看得到的第一列算起，從 0 開始。
     * @return 上界。
     */
    fun controlTop(index: Int): Int = panel.top() + PADDING + index * ROW_HEIGHT

    /**
     * 捲軸的位置。
     *
     * @param scrollIndex 看得到的第一列是第幾個選項。
     * @return 捲軸的軌道與滑塊。
     */
    fun scrollbar(scrollIndex: Int): ScrollbarLayout = ScrollbarLayout(
        trackTop = controlTop(0),
        trackBottom = controlTop(visibleRows - 1) + CONTROL_HEIGHT,
        itemCount = rowCount,
        visibleItemCount = visibleRows,
        scrollIndex = scrollIndex,
        minimumThumbHeight = VerticalScrollbar.MINIMUM_THUMB_HEIGHT,
    )

    /** 捲軸的左界。 */
    val scrollbarLeft: Int = panel.right() - PADDING - VerticalScrollbar.WIDTH + 1

    /**
     * 游標是否在捲軸上。
     *
     * @param mouseX 游標水平座標。
     * @param mouseY 游標垂直座標。
     * @return 在捲軸或它旁邊的空白時為 true，不判斷是否需要捲動。
     */
    fun isOverScrollbar(mouseX: Double, mouseY: Double): Boolean = mouseX >= controlLeft + CONTROL_WIDTH && mouseX < panel.right() && mouseY >= controlTop(0) && mouseY < footerTop

    internal companion object {
        /** 與畫面邊緣的距離。 */
        const val MARGIN: Int = 4

        /** 設定按鈕的高度。 */
        const val BUTTON_HEIGHT: Int = 20

        /** 面板的寬度。 */
        const val WIDTH: Int = 236

        /** 一列中控制項的寬度。 */
        const val CONTROL_WIDTH: Int = 108

        /** 控制項的高度。 */
        const val CONTROL_HEIGHT: Int = 16

        /** 相鄰兩列的距離。 */
        const val ROW_HEIGHT: Int = 18

        /** 面板內側的留白。 */
        const val PADDING: Int = 5

        /** 至少顯示幾列。 */
        const val MINIMUM_ROWS: Int = 2

        /** 按鈕與面板的距離。 */
        private const val GAP: Int = 2

        /** 選項下方按鈕列佔的高度。 */
        private const val FOOTER_HEIGHT: Int = CONTROL_HEIGHT + 4

        /** 顯示最少列數時面板的高度。 */
        private const val MINIMUM_HEIGHT: Int = PADDING * 2 + MINIMUM_ROWS * ROW_HEIGHT + FOOTER_HEIGHT

        /** 最下方相鄰按鈕的距離。 */
        private const val FOOTER_GAP: Int = 4

        /** 需要捲動時，控制項右邊留給捲軸的寬度。 */
        private const val SCROLLBAR_SPACE: Int = 6
    }
}
