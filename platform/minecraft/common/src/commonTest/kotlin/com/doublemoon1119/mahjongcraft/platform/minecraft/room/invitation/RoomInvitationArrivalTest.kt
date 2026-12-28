package com.doublemoon1119.mahjongcraft.platform.minecraft.room.invitation

import kotlin.math.abs
import kotlin.math.max
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertTrue

/** 驗證傳送到牌桌旁的候選位置。 */
class RoomInvitationArrivalTest {
    /** 候選位置都在桌子 3×3 範圍之外，而且離桌子不遠。 */
    @Test
    fun `every spot is beside the table and never on it`() {
        spots.forEach { spot ->
            val ring = max(abs(spot.x - 10.5), abs(spot.z + 4.5))
            assertTrue(ring in 2.0..3.0, "spot=$spot")
            assertTrue(abs(spot.y - 64.0) <= 1.0, "spot=$spot")
        }
        assertEquals(spots.size, spots.distinct().size)
    }

    /** 先嘗試與桌子同高、桌邊中間的四個位置，而且都面向桌子。 */
    @Test
    fun `the middle of each side comes first and faces the table`() {
        val facing = spots.take(4).associate { (it.x - 10.5 to it.z + 4.5) to it.yaw }

        assertTrue(spots.take(4).all { it.y == 64.0 })
        assertEquals(setOf(2.0 to 0.0, -2.0 to 0.0, 0.0 to 2.0, 0.0 to -2.0), facing.keys)
        // 朝向 0 度是南（+Z），90 度是西（-X）。
        assertEquals(90f, facing.getValue(2.0 to 0.0), absoluteTolerance = 0.01f)
        assertEquals(-90f, facing.getValue(-2.0 to 0.0), absoluteTolerance = 0.01f)
        assertEquals(180f, abs(facing.getValue(0.0 to 2.0)), absoluteTolerance = 0.01f)
        assertEquals(0f, facing.getValue(0.0 to -2.0), absoluteTolerance = 0.01f)
    }

    /** 四周鋪半磚時，腳底在半格高度的位置也會嘗試。 */
    @Test
    fun `half block heights are tried after the height of the table`() {
        assertEquals(listOf(64.0, 64.5, 63.5, 65.0, 63.0), spots.map { it.y }.distinct())
    }

    /** 緊鄰桌子的位置全部試過才會往外。 */
    @Test
    fun `spots next to the table come before the outer ring`() {
        val rings = spots.map { max(abs(it.x - 10.5), abs(it.z + 4.5)) }

        assertEquals(rings.sorted(), rings)
    }

    /** 桌子控制方塊在 (10, 64, -5) 的候選位置。 */
    private val spots = RoomInvitationArrival.around(10, 64, -5)
}
