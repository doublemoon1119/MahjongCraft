package com.doublemoon1119.mahjongcraft.platform.minecraft.mod.entity

import com.doublemoon1119.mahjongcraft.platform.minecraft.animation.MotionSlide
import com.doublemoon1119.mahjongcraft.platform.minecraft.animation.MotionSlideCorner
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNull

/** 驗證平移路線寫入 NBT 後能完整還原。 */
class MotionSlideNbtTest {
    /** 轉折點的順序與數值不變，直線平移與沒有路線不會混淆。 */
    @Test
    fun `slides survive a round trip`() {
        val turning = MotionSlide(listOf(MotionSlideCorner(1.25, -0.5, 45.0f), MotionSlideCorner(-1.25, 0.5, -135.0f)))

        assertEquals(turning, MotionSlideNbt.read(MotionSlideNbt.write(turning)))
        assertEquals(MotionSlide(), MotionSlideNbt.read(MotionSlideNbt.write(MotionSlide())))
        assertNull(MotionSlideNbt.read(MotionSlideNbt.write(null)))
    }
}
