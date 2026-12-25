package com.doublemoon1119.mahjongcraft.platform.minecraft.mod.client.gui.indicator

import kotlin.test.Test
import kotlin.test.assertEquals

/** 換頁指示器的形狀。 */
class PageIndicatorTest {
    /** 指示器的寬度與實際畫出的範圍一致，不受目前是哪一項影響。 */
    @Test
    fun `the width covers every drawn part`() {
        repeat(3) { current ->
            var right = 0f
            PageIndicator.forEachRectangle(count = 3, current = current, progress = 1f, left = 0f, top = 0f) { _, end, _, _, _, _ -> right = maxOf(right, end) }
            assertEquals(PageIndicator.width(count = 3), right)
        }
    }
}
