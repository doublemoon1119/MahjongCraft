package com.doublemoon1119.mahjongcraft.platform.minecraft.mod.entity

import com.doublemoon1119.mahjongcraft.platform.minecraft.animation.MotionSlide
import com.doublemoon1119.mahjongcraft.platform.minecraft.animation.MotionSlideCorner
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNull

/** 驗證平移路線轉成同步用的文字後能完整還原。 */
class MotionSlideTextTest {
    /** 轉折點的順序與數值、圓角半徑不變，直線平移與沒有路線不會混淆。 */
    @Test
    fun `slides survive a round trip`() {
        val turning = MotionSlide(listOf(MotionSlideCorner(1.25, -0.5, 45.0f), MotionSlideCorner(-1.25, 0.5, -135.0f)))

        assertEquals(turning, MotionSlideText.read(MotionSlideText.write(turning)))
        assertEquals(turning.copy(cornerRadius = 0.5), MotionSlideText.read(MotionSlideText.write(turning.copy(cornerRadius = 0.5))))
        assertEquals(MotionSlide(), MotionSlideText.read(MotionSlideText.write(MotionSlide())))
        assertNull(MotionSlideText.read(MotionSlideText.write(null)))
    }
}
