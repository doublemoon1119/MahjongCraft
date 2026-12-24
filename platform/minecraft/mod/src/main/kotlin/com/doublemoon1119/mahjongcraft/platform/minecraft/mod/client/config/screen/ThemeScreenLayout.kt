package com.doublemoon1119.mahjongcraft.platform.minecraft.mod.client.config.screen

import com.doublemoon1119.mahjongcraft.platform.minecraft.mod.client.gui.FormScreenLayout
import com.doublemoon1119.mahjongcraft.platform.minecraft.mod.client.gui.TabStripLayout

/**
 * 主題畫面的版面。由上往下固定是換主題的一列、預覽分類頁籤、預覽框與狀態列，不需要捲動。
 *
 * - 換主題時各元件的位置不變。視窗較小時只縮小預覽框。
 * - 純資料，不依賴任何 Minecraft 型別。文字行數由呼叫端量好傳入。
 *
 * @property frame 與設定類畫面共用的外框版面。
 * @property statusLines 狀態文字換行後最多的行數，不隨目前的狀態改變。
 */
internal data class ThemeScreenLayout(
    val frame: FormScreenLayout,
    val statusLines: Int,
) {
    /** 換主題一列的寬度。 */
    private val pagerWidth: Int = frame.contentWidth.coerceAtMost(PAGER_WIDTH)

    /** 換主題一列的上界。 */
    val pagerTop: Int = frame.fieldsTop

    /** 上一個主題按鈕的左界。 */
    val previousX: Int = frame.contentLeft + (frame.contentWidth - pagerWidth) / 2

    /** 下一個主題按鈕的左界。 */
    val nextX: Int = previousX + pagerWidth - FormScreenLayout.BUTTON_HEIGHT

    /** 主題名稱的左界。 */
    val nameLeft: Int = previousX + FormScreenLayout.BUTTON_HEIGHT + GAP

    /** 主題名稱的寬度。 */
    val nameWidth: Int = (nextX - GAP - nameLeft).coerceAtLeast(1)

    /** 預覽分類頁籤列。頁籤的寬度與位置以 [TAB_SLOTS] 個頁籤計算，頁籤數量改變時不移動。 */
    val tabs: TabStripLayout = TabStripLayout(
        left = frame.contentLeft,
        width = frame.contentWidth,
        top = pagerTop + FormScreenLayout.BUTTON_HEIGHT + GAP,
        tabCount = TAB_SLOTS,
    )

    /** 開啟資源包頁面按鈕的寬度。 */
    val packButtonWidth: Int = (frame.contentWidth / 2).coerceAtMost(PACK_BUTTON_WIDTH)

    /** 開啟資源包頁面按鈕的左界。 */
    val packButtonLeft: Int = frame.contentRight - packButtonWidth

    /** 狀態文字的寬度。 */
    val statusWidth: Int = (packButtonLeft - GAP - frame.contentLeft).coerceAtLeast(1)

    /** 狀態列的高度，另外保留一行給資源包覆蓋的提醒。 */
    private val statusHeight: Int = maxOf(FormScreenLayout.BUTTON_HEIGHT, (statusLines + 1) * LINE_HEIGHT)

    /** 狀態列的上界。 */
    val statusTop: Int = frame.fieldsBottom - statusHeight

    /** 開啟資源包頁面按鈕的上界，在狀態列內垂直置中。 */
    val packButtonTop: Int = statusTop + (statusHeight - FormScreenLayout.BUTTON_HEIGHT) / 2

    /** 預覽框的左界。 */
    val previewLeft: Int = frame.contentLeft

    /** 預覽框的上界。 */
    val previewTop: Int = tabs.lineY + 1

    /** 預覽框的寬度。 */
    val previewWidth: Int = frame.contentWidth

    /** 預覽框的高度。視窗太小時為 0。 */
    val previewHeight: Int = (statusTop - GAP - previewTop).coerceAtLeast(0)

    /** 預覽框的右界。 */
    val previewRight: Int = previewLeft + previewWidth

    /** 預覽框的下界。 */
    val previewBottom: Int = previewTop + previewHeight

    /** 往後換頁箭頭的左界。 */
    val nextPageX: Int = previewRight - PAGE_ARROW_WIDTH

    /** 換頁箭頭的上界，在頁名上方的範圍內垂直置中。 */
    val pageArrowTop: Int = previewTop + ((previewHeight - CAPTION_LINE_HEIGHT - PAGE_ARROW_HEIGHT) / 2).coerceAtLeast(0)

    /**
     * 頁名與說明所佔的高度。
     *
     * @param lines 行數。
     * @return 高度。
     */
    fun captionHeight(lines: Int): Int = lines * CAPTION_LINE_HEIGHT

    /** 尺寸與間距。 */
    internal companion object {
        /** 頁籤列保留的頁籤數量：介面、實體、方塊、物品、場景。 */
        const val TAB_SLOTS: Int = 5

        /** 文字行高。 */
        const val LINE_HEIGHT: Int = 10

        /** 元件之間的間距。 */
        const val GAP: Int = 4

        /** 換主題一列的寬度上限。 */
        const val PAGER_WIDTH: Int = 220

        /** 開啟資源包頁面按鈕的寬度上限。 */
        const val PACK_BUTTON_WIDTH: Int = 130

        /** 換頁箭頭可點擊範圍的寬度。 */
        const val PAGE_ARROW_WIDTH: Int = 14

        /** 換頁箭頭可點擊範圍的高度。 */
        const val PAGE_ARROW_HEIGHT: Int = 30

        /** 預覽框底部每一行文字的高度。 */
        const val CAPTION_LINE_HEIGHT: Int = 13
    }
}
