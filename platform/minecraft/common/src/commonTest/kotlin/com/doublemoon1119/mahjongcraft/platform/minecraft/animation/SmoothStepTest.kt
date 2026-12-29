package com.doublemoon1119.mahjongcraft.platform.minecraft.animation

import kotlin.test.Test
import kotlin.test.assertEquals

/** 驗證 [smoothStep] 的端點、中點與超出範圍時的結果。 */
class SmoothStepTest {
    /** 兩端與中點對稱，超出範圍時固定在兩端。 */
    @Test
    fun `the curve is symmetric and stays at its ends`() {
        assertEquals(listOf(0.0, 0.0, 0.5, 1.0, 1.0), listOf(-0.5, 0.0, 0.5, 1.0, 1.5).map(::smoothStep))
        assertEquals(1.0, smoothStep(0.2) + smoothStep(0.8), absoluteTolerance = 1e-12)
    }
}
