package com.doublemoon1119.mahjongcraft.platform.minecraft.figure

import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.time.Duration.Companion.milliseconds
import kotlin.time.Duration.Companion.seconds

/** 驗證人物的淡入淡出。 */
class FigureFadesTest {
    /** 受測的淡入淡出。 */
    private val fades = FigureFades()

    /** 淡入淡出以固定速度前進，不越過目標。 */
    @Test
    fun `fading moves at a fixed rate`() {
        val half = FigureOpacity.FADE / 2
        assertEquals(0.5f, FigureOpacity.approach(current = 1f, target = 0f, elapsed = half), TOLERANCE)
        assertEquals(0.5f, FigureOpacity.approach(current = 0f, target = 1f, elapsed = half), TOLERANCE)
        assertEquals(0.3f, FigureOpacity.approach(current = 0.4f, target = 0.3f, elapsed = 500.milliseconds))
    }

    /** 每個人各自從不透明開始變淡，擋住的人不再擋住時恢復。 */
    @Test
    fun `each figure fades out and back by itself`() {
        assertEquals(1f, fades.opacityOf(id = 1, target = 0f, now = 1.seconds))
        assertEquals(0.5f, fades.opacityOf(id = 1, target = 0f, now = 1.1.seconds), TOLERANCE)
        assertEquals(0.5f, fades.opacityOf(id = 1, target = 0f, now = 1.1.seconds), TOLERANCE)
        assertEquals(1f, fades.opacityOf(id = 2, target = 1f, now = 1.1.seconds))
        assertEquals(0f, fades.opacityOf(id = 1, target = 0f, now = 2.seconds))
        assertEquals(0.5f, fades.opacityOf(id = 1, target = 1f, now = 2.1.seconds), TOLERANCE)
        assertEquals(1f, fades.opacityOf(id = 1, target = 1f, now = 3.seconds))
    }

    /** 清除後重新從不透明開始。 */
    @Test
    fun `clearing makes everyone opaque`() {
        fades.opacityOf(id = 1, target = 0f, now = 1.seconds)
        fades.opacityOf(id = 1, target = 0f, now = 2.seconds)

        fades.clear()

        assertEquals(1f, fades.opacityOf(id = 1, target = 0f, now = 3.seconds))
    }

    private companion object {
        /** 不透明度允許的誤差。 */
        const val TOLERANCE = 1e-4f
    }
}
