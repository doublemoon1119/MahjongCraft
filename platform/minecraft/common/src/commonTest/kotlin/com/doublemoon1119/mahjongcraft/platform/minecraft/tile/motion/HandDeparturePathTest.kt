package com.doublemoon1119.mahjongcraft.platform.minecraft.tile.motion

import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertTrue

/** 驗證鳴出的牌離開手牌時不碰到留在手上的牌。 */
class HandDeparturePathTest {
    /** 升到手牌上方之前幾乎不往旁邊移動，移動到一半時還沒有落下。 */
    @Test
    fun `a tile rises above the hand before it moves aside`() {
        val ticks = List(81) { it / 10.0 }

        ticks.filter { it < 4.0 && HandDeparturePath.lift(it) * HandDeparturePath.LIFT_RATIO < 1.0 }.forEach {
            assertTrue(HandDeparturePath.travel(it) < 0.02, "The tile moves aside at tick $it")
        }
        ticks.filter { HandDeparturePath.travel(it) in 0.02..0.7 }.forEach {
            assertTrue(HandDeparturePath.lift(it) * HandDeparturePath.LIFT_RATIO >= 1.0, "The tile is too low at tick $it")
        }
    }

    /** 從原本的位置出發，最後剛好落在共用的路徑上。 */
    @Test
    fun `the path starts and ends on the shared motion`() {
        assertEquals(0.0, HandDeparturePath.lift(0.0))
        assertEquals(0.0, HandDeparturePath.travel(0.0))
        assertEquals(0.0, HandDeparturePath.lift(HandDeparturePath.DURATION_TICKS), 1e-9)
        assertEquals(1.0, HandDeparturePath.travel(HandDeparturePath.DURATION_TICKS), 1e-9)
    }
}
