package com.doublemoon1119.mahjongcraft.platform.minecraft.mod.client.config.screen

import kotlin.test.Test
import kotlin.test.assertEquals

/** 驗證加減按鈕的調整。 */
class SteppedRangeTest {
    /** 每次 5、按住 Shift 每次 20 的範圍。 */
    private val range = SteppedRange(values = -20..160, step = 5, shiftStep = 20)

    /** 每次調整一格，按住 Shift 調整更多。 */
    @Test
    fun `moves by one step`() {
        assertEquals(105, range.next(current = 100, upward = true, shiftHeld = false))
        assertEquals(95, range.next(current = 100, upward = false, shiftHeld = false))
        assertEquals(120, range.next(current = 100, upward = true, shiftHeld = true))
        assertEquals(80, range.next(current = 100, upward = false, shiftHeld = true))
    }

    /** 不在格子上的值停在最近的下一格，負數也一樣。 */
    @Test
    fun `moves to the next multiple`() {
        assertEquals(110, range.next(current = 108, upward = true, shiftHeld = false))
        assertEquals(105, range.next(current = 108, upward = false, shiftHeld = false))
        assertEquals(-5, range.next(current = -8, upward = true, shiftHeld = false))
        assertEquals(-10, range.next(current = -8, upward = false, shiftHeld = false))
    }

    /** 不會超出範圍。 */
    @Test
    fun `stops at both ends`() {
        assertEquals(160, range.next(current = 160, upward = true, shiftHeld = false))
        assertEquals(-20, range.next(current = -20, upward = false, shiftHeld = true))
    }
}
