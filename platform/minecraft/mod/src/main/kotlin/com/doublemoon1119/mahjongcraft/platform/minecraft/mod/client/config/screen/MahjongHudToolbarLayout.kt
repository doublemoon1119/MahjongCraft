package com.doublemoon1119.mahjongcraft.platform.minecraft.mod.client.config.screen

import com.doublemoon1119.mahjongcraft.platform.minecraft.mod.client.gui.ButtonRowLayout

/**
 * HUD 位置編輯器的工具列與底部按鈕列版面，與原版 widget 完全分離。
 *
 * - 工具列有五個控制項：頁面、HUD、預覽情境、其他 HUD 的顯示方式與隱藏控制項。每個控制項上方留一行標籤。
 * - 寬度足夠時五個排成一列，不夠時依序改成三欄與兩欄。
 * - 底部四顆按鈕寬度足夠時排成一列，不夠時改成兩欄兩列。
 * - 離開畫面的按鈕都在右下角。
 * - 編輯器橫跨整個視窗，不限制內容寬度。
 *
 * @property screenWidth 目前 GUI scaled 畫面寬度。
 * @property screenHeight 目前 GUI scaled 畫面高度。
 */
internal data class MahjongHudToolbarLayout(
    val screenWidth: Int,
    val screenHeight: Int,
) {
    /** 工具列與底部按鈕列可用的寬度。 */
    private val contentWidth: Int = (screenWidth - MARGIN * 2).coerceAtLeast(ButtonRowLayout.minimumWidth(FOOTER_COUNT))

    /** 工具列的每一列放幾個控制項：寬度足夠時五個，其次三個，否則兩個。 */
    val columns: Int = listOf(CONTROL_COUNT, 3).firstOrNull(::fits) ?: 2

    /** 工具列的列數。 */
    val rows: Int = (CONTROL_COUNT + columns - 1) / columns

    /** 工具列每一列的欄位分配。 */
    private val grid = ButtonRowLayout(left = MARGIN, width = contentWidth, buttonCount = columns)

    /** 底部的每一列放幾顆按鈕：寬度足夠時四顆，否則兩顆。 */
    val footerColumns: Int = if (fits(FOOTER_COUNT)) FOOTER_COUNT else 2

    /** 底部按鈕列的列數。 */
    val footerRows: Int = FOOTER_COUNT / footerColumns

    /** 底部每一列的欄位分配。 */
    private val footerGrid = ButtonRowLayout(left = MARGIN, width = contentWidth, buttonCount = footerColumns)

    /** 工具列下界。 */
    val toolbarBottom: Int = TOP + rows * (CAPTION_HEIGHT + BUTTON_HEIGHT) + (rows - 1) * ROW_GAP

    /** 底部按鈕列第一列的上界。 */
    val footerTop: Int = (screenHeight - FOOTER_BOTTOM_MARGIN - footerRows * BUTTON_HEIGHT - (footerRows - 1) * ROW_GAP).coerceAtLeast(toolbarBottom)

    /**
     * 取得工具列控制項的範圍。
     *
     * @param index 控制項順序：[PAGE]、[HUD]、[SCENARIO]、[VISIBILITY]、[HIDE_CONTROLS]。
     * @return 控制項本身的範圍，不含上方的標籤。
     */
    fun control(index: Int): Area {
        require(index in 0 until CONTROL_COUNT) { "HUD toolbar has no control at index $index" }
        val row = index / columns
        val column = index % columns
        return Area(
            x = grid.buttonX(column),
            y = TOP + row * (CAPTION_HEIGHT + BUTTON_HEIGHT + ROW_GAP) + CAPTION_HEIGHT,
            width = grid.buttonWidth(column),
            height = BUTTON_HEIGHT,
        )
    }

    /**
     * 取得控制項上方標籤文字的 Y 座標。
     *
     * @param index 控制項順序。
     * @return 標籤文字的 Y 座標。
     */
    fun captionY(index: Int): Int = control(index).y - CAPTION_HEIGHT + 1

    /**
     * 取得底部按鈕的範圍。兩列時前兩顆在上、後兩顆在下。
     *
     * @param index 按鈕順序，與設定頁底部按鈕相同。
     * @return 按鈕的範圍。
     */
    fun footerButton(index: Int): Area {
        require(index in 0 until FOOTER_COUNT) { "HUD editor footer has no button at index $index" }
        val row = index / footerColumns
        val column = index % footerColumns
        return Area(
            x = footerGrid.buttonX(column),
            y = footerTop + row * (BUTTON_HEIGHT + ROW_GAP),
            width = footerGrid.buttonWidth(column),
            height = BUTTON_HEIGHT,
        )
    }

    /**
     * 這麼多個控制項能不能排成一列。
     *
     * @param count 控制項數量。
     * @return 每個都有足夠的寬度時為 true。
     */
    private fun fits(count: Int): Boolean = (contentWidth - ButtonRowLayout.BUTTON_GAP * (count - 1)) / count >= MIN_CONTROL_WIDTH

    /**
     * 矩形範圍。
     *
     * @property x 左界。
     * @property y 上界。
     * @property width 寬度。
     * @property height 高度。
     */
    data class Area(val x: Int, val y: Int, val width: Int, val height: Int) {
        /** 右界。 */
        val right: Int get() = x + width

        /** 下界。 */
        val bottom: Int get() = y + height

        /**
         * 判斷座標是否落在範圍內。
         *
         * @param pointX 水平座標。
         * @param pointY 垂直座標。
         * @return 落在範圍內時為 true。
         */
        fun contains(pointX: Double, pointY: Double): Boolean = pointX >= x && pointX < right && pointY >= y && pointY < bottom
    }

    /** 版位常數與控制項順序。 */
    internal companion object {
        /** 左右邊距。 */
        const val MARGIN = 12

        /** 工具列上界，位於標題下方。 */
        const val TOP = 22

        /** 控制項上方標籤所佔的高度。 */
        const val CAPTION_HEIGHT = 11

        /** 按鈕高度。 */
        const val BUTTON_HEIGHT = 20

        /** 兩列之間的垂直間距。 */
        const val ROW_GAP = 4

        /** 控制項排成一列時，每個控制項至少要有的寬度。 */
        const val MIN_CONTROL_WIDTH = 90

        /** 底部按鈕列與視窗底部的距離。 */
        const val FOOTER_BOTTOM_MARGIN = 8

        /** 工具列控制項的數量。 */
        const val CONTROL_COUNT = 5

        /** 底部按鈕的數量。 */
        const val FOOTER_COUNT = 4

        /** 頁面按鈕。 */
        const val PAGE = 0

        /** HUD 選擇器。 */
        const val HUD = 1

        /** 預覽情境按鈕。 */
        const val SCENARIO = 2

        /** 其他 HUD 顯示方式按鈕。 */
        const val VISIBILITY = 3

        /** 隱藏控制項按鈕。 */
        const val HIDE_CONTROLS = 4
    }
}
