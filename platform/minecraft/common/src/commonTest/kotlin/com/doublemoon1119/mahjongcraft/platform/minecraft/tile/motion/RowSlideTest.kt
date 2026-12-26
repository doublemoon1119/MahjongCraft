package com.doublemoon1119.mahjongcraft.platform.minecraft.tile.motion

import kotlin.test.Test
import kotlin.test.assertEquals

/** 驗證整排牌一起滑動時剩下的距離。 */
class RowSlideTest {
    /** 全部往同一個方向移動時，共同的部分是最短的那段。 */
    @Test
    fun `a row that moves together has a common distance`() {
        assertEquals(0.5, remainingRowSlide(displayed = listOf(1.5, 3.0, 2.5), settled = listOf(1.0, 2.0, 2.0)), 1e-9)
        assertEquals(-1.0, remainingRowSlide(displayed = listOf(0.0, 1.0), settled = listOf(1.0, 2.0)), 1e-9)
    }

    /** 牌只是互相補位或交換順序時沒有共同的距離。 */
    @Test
    fun `tiles that only close a gap or swap have none`() {
        assertEquals(0.0, remainingRowSlide(displayed = listOf(0.5, 3.5), settled = listOf(1.0, 3.0)))
        assertEquals(0.0, remainingRowSlide(displayed = listOf(2.0, 1.0), settled = listOf(1.0, 2.0)))
        assertEquals(0.0, remainingRowSlide(displayed = listOf(1.0), settled = emptyList()))
    }
}
