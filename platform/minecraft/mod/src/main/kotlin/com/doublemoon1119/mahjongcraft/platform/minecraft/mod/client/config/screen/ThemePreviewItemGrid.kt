package com.doublemoon1119.mahjongcraft.platform.minecraft.mod.client.config.screen

/** 主題預覽中物品圖示的排列。 */
internal object ThemePreviewItemGrid {
    /** 每一列的物品數。 */
    const val COLUMNS: Int = 9

    /** 每一頁的列數。 */
    private const val ROWS: Int = 6

    /** 每一頁最多的物品數。 */
    const val CAPACITY: Int = COLUMNS * ROWS

    /** 每一格的邊長。 */
    const val CELL_SIZE: Int = 18

    /** 圖示的邊長。 */
    const val ICON_SIZE: Int = 16

    /** 圖示與格子邊緣的距離。 */
    const val ICON_INSET: Int = 1

    /** 整排格子的寬度。 */
    const val WIDTH: Int = COLUMNS * CELL_SIZE

    /**
     * 放下指定數量的物品需要的高度。
     *
     * @param count 物品數。
     * @return 高度。
     */
    fun height(count: Int): Int = (count + COLUMNS - 1) / COLUMNS * CELL_SIZE
}
