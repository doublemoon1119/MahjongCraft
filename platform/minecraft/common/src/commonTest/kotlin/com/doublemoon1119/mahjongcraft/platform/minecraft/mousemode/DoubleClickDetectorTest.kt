package com.doublemoon1119.mahjongcraft.platform.minecraft.mousemode

import kotlin.test.Test
import kotlin.test.assertFalse
import kotlin.test.assertTrue
import kotlin.time.Duration.Companion.milliseconds
import kotlin.time.Duration.Companion.seconds

/** 驗證連點兩下的判斷。 */
class DoubleClickDetectorTest {
    /** 被測試的對象，間隔最多四百毫秒。 */
    private val detector = DoubleClickDetector(interval = 400.milliseconds)

    /** 夠近的兩次點擊算連點，第三次從頭計算。 */
    @Test
    fun `two quick clicks count once`() {
        assertFalse(detector.click(1.seconds))
        assertTrue(detector.click(1.4.seconds))
        assertFalse(detector.click(1.5.seconds))
    }

    /** 隔太久的兩次點擊不算，後一次可以和再下一次配對。 */
    @Test
    fun `slow clicks do not count`() {
        assertFalse(detector.click(1.seconds))
        assertFalse(detector.click(1.5.seconds))
        assertTrue(detector.click(1.7.seconds))
    }

    /** 中間點了別的東西就不算。 */
    @Test
    fun `a click elsewhere breaks the pair`() {
        detector.click(1.seconds)
        detector.reset()

        assertFalse(detector.click(1.1.seconds))
    }
}
