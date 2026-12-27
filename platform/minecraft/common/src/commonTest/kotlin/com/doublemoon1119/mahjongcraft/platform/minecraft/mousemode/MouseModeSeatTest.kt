package com.doublemoon1119.mahjongcraft.platform.minecraft.mousemode

import kotlin.math.PI
import kotlin.math.cos
import kotlin.math.sin
import kotlin.math.sqrt
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertNotNull
import kotlin.test.assertNull
import kotlin.test.assertTrue
import kotlin.uuid.Uuid

/** 驗證座位與自己手牌之間的距離。 */
class MouseModeSeatTest {
    /** 坐在桌子南側、面向北方的座位。 */
    private val south = MouseModeSeat(tableId = Uuid.random(), seatIndex = 0, centerX = 0.5, tabletopY = 65.0, centerZ = 0.5, yaw = 180.0)

    /** 手牌對齊的地方在內側桌緣以內的桌面上，跟著座位的方向改變。 */
    @Test
    fun `the hand baseline is on the table inside the near rim`() {
        assertEquals(1.84, south.handBaseline.z, 1e-9)
        assertEquals(0.5, south.handBaseline.x, 1e-9)
        assertEquals(65.0, south.handBaseline.y, 1e-9)
        assertEquals(1.84, south.copy(yaw = 90.0).handBaseline.x, 1e-9)
    }

    /** 正對手牌時，離兩端一樣遠。 */
    @Test
    fun `the distance reaches the far end of the own hand`() {
        assertEquals(1.1, south.farthestHandDistance(0.5, 65.0, 1.75), 1e-9)
        assertEquals(sqrt(2.2 * 2.2 + 1.0), south.farthestHandDistance(1.6, 66.0, 1.75), 1e-9)
    }

    /** 站在自己的座位摸得到，站在對面座位摸不到自己的手牌。 */
    @Test
    fun `the opposite side of the table is farther than the own side`() {
        assertTrue(south.farthestHandDistance(0.5, 65.6, 2.5) < 3.0)
        assertTrue(south.farthestHandDistance(0.5, 65.6, -1.5) > 3.0)
    }

    /** 轉到其他方向時跟著改變。 */
    @Test
    fun `the hand follows the seat around the table`() {
        // 面向西方的座位在東側。
        val east = south.copy(yaw = 90.0)

        assertEquals(1.1, east.farthestHandDistance(1.75, 65.0, 0.5), 1e-9)
    }

    /** 手牌讓開副露時，量得出整排往哪一邊偏了多少，不論坐在哪個方向。 */
    @Test
    fun `the shift of the hand is measured at every seat`() {
        listOf(0.0, 90.0, 180.0, 270.0).forEach { yaw ->
            val seat = south.copy(yaw = yaw)
            val tiles = listOf(-0.5, -0.3, -0.1).map(seat::handCenterAt)

            assertEquals(-0.3, assertNotNull(seat.handShift(tiles), "The hand at $yaw should be measured"), 1e-9)
        }
        val (rightX, _) = south.handCenterAt(0.3)
        assertEquals(0.8, rightX, 1e-9)
    }

    /** 還有牌在牌牆或飛行途中時不量，避免手牌跟著晃動。 */
    @Test
    fun `a hand that is still being dealt is not measured`() {
        assertNull(south.handShift(emptyList()))
        assertNull(south.handShift(listOf(south.handCenterAt(0.0), 0.5 to 0.5)))
    }

    /** 坐在這個座位、站在後面或站到桌面上的人擋住鏡頭，左右、對面與坐在隔壁的人不會。 */
    @Test
    fun `only people on the side of the camera block the view`() {
        listOf(0.0, 90.0, 180.0, 270.0).forEach { yaw ->
            val seat = south.copy(yaw = yaw)
            fun blocks(behind: Double, right: Double): Boolean {
                val angle = yaw * PI / 180
                return seat.blocksView(x = 0.5 + sin(angle) * behind - cos(angle) * right, z = 0.5 - cos(angle) * behind - sin(angle) * right)
            }

            assertTrue(blocks(behind = 2.0, right = 0.0), "The own seat at $yaw")
            assertTrue(blocks(behind = 3.5, right = 1.0), "Someone behind the seat at $yaw")
            assertTrue(blocks(behind = 1.0, right = 0.5), "Someone on the near side of the table at $yaw")
            assertTrue(blocks(behind = -1.0, right = 0.0), "Someone on the far side of the table at $yaw")
            assertFalse(blocks(behind = 0.0, right = 2.0), "The seat on the right at $yaw")
            assertFalse(blocks(behind = 0.0, right = -2.0), "The seat on the left at $yaw")
            assertFalse(blocks(behind = -2.0, right = 0.0), "The opposite seat at $yaw")
        }
    }
}
