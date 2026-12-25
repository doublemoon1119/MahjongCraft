package com.doublemoon1119.mahjongcraft.platform.minecraft.mod.entity

import com.doublemoon1119.mahjongcraft.platform.minecraft.animation.MotionSlide
import com.doublemoon1119.mahjongcraft.platform.minecraft.animation.MotionSlideCorner
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNull

/** 驗證平移路線寫入 NBT 後能完整還原。 */
class MotionSlideNbtTest {
    /** 轉折點的順序與數值、圓角半徑不變，直線平移與沒有路線不會混淆。 */
    @Test
    fun `slides survive a round trip`() {
        val turning = MotionSlide(listOf(MotionSlideCorner(1.25, -0.5, 45.0f), MotionSlideCorner(-1.25, 0.5, -135.0f)))

        assertEquals(turning, MotionSlideNbt.read(MotionSlideNbt.write(turning)))
        assertEquals(turning.copy(cornerRadius = 0.5), MotionSlideNbt.read(MotionSlideNbt.write(turning.copy(cornerRadius = 0.5))))
        assertEquals(MotionSlide(), MotionSlideNbt.read(MotionSlideNbt.write(MotionSlide())))
        assertNull(MotionSlideNbt.read(MotionSlideNbt.write(null)))
    }

    /** 存檔中沒有圓角半徑的路線以預設半徑還原。 */
    @Test
    fun `slides saved without a corner radius use the default one`() {
        val turning = MotionSlide(listOf(MotionSlideCorner(1.25, -0.5, 45.0f)))
        val nbt = MotionSlideNbt.write(turning).apply { remove("CornerRadius") }

        assertEquals(turning, MotionSlideNbt.read(nbt))
    }
}
