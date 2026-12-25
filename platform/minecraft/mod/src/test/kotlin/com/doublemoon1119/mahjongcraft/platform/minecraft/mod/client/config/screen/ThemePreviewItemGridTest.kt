package com.doublemoon1119.mahjongcraft.platform.minecraft.mod.client.config.screen

import kotlin.test.Test
import kotlin.test.assertEquals

/** 驗證物品圖示需要的高度。 */
class ThemePreviewItemGridTest {
    /** 最後一列沒有排滿時仍然佔一整列。 */
    @Test
    fun `a partly filled row takes a whole row`() {
        assertEquals(ThemePreviewItemGrid.CELL_SIZE, ThemePreviewItemGrid.height(1))
        assertEquals(ThemePreviewItemGrid.CELL_SIZE, ThemePreviewItemGrid.height(ThemePreviewItemGrid.COLUMNS))
        assertEquals(ThemePreviewItemGrid.CELL_SIZE * 2, ThemePreviewItemGrid.height(ThemePreviewItemGrid.COLUMNS + 1))
    }
}
