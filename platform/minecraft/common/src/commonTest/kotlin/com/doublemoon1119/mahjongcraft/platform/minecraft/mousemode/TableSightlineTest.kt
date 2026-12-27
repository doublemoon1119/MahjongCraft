package com.doublemoon1119.mahjongcraft.platform.minecraft.mousemode

import com.doublemoon1119.mahjongcraft.platform.minecraft.dice.DiceAnimationVector
import kotlin.math.PI
import kotlin.math.cos
import kotlin.math.sin
import kotlin.test.Test
import kotlin.test.assertEquals

/** 驗證哪些人擋住鏡頭看牌桌。 */
class TableSightlineTest {
    /** 桌子中心在原點、桌面高度為 1 的牌桌。 */
    private val sightline = TableSightline(centerX = 0.0, tabletopY = 1.0, centerZ = 0.0)

    /** 鏡頭放低時，只有鏡頭與牌桌之間的那一家擋住。 */
    @Test
    fun `a low camera is blocked by the near seat only`() {
        assertEquals(setOf("south"), blocked(yaw = 0.0, pitch = 15.0))
    }

    /** 轉到兩家中間時，從兩人之間看得到牌桌的一部分，放低時兩家都擋住。遠的兩家不會。 */
    @Test
    fun `only the two near seats can block a camera between them`() {
        assertEquals(setOf("south", "east"), blocked(yaw = 45.0, pitch = 15.0))
    }

    /** 從高處往下看時，視線越過每個人的頭頂。 */
    @Test
    fun `a high camera looks over everyone`() {
        listOf(0.0, 20.0, 45.0, 90.0).forEach { yaw -> assertEquals(emptySet(), blocked(yaw = yaw, pitch = 75.0), "yaw $yaw") }
    }

    /** 在鏡頭後面、遠處旁邊與桌面下方的人不會擋住。 */
    @Test
    fun `people away from the sightline do not block`() {
        val eye = eye(yaw = 0.0, pitch = 15.0)

        assertEquals(false, sightline.isBlockedBy(eye, body(x = 0.0, z = eye.z + 1.0)), "Behind the camera")
        assertEquals(false, sightline.isBlockedBy(eye, body(x = 4.0, z = 2.0)), "Far to the side")
        assertEquals(false, sightline.isBlockedBy(eye, body(x = 0.0, z = 2.0).copy(topY = 0.9)), "Below the table")
    }

    /** 站在桌面上的人從任何角度都擋住。 */
    @Test
    fun `someone on the table always blocks`() {
        val standing = body(x = 0.5, z = -0.5).copy(bottomY = 1.0, topY = 2.8)

        listOf(15.0, 45.0, 85.0).forEach { pitch -> assertEquals(true, sightline.isBlockedBy(eye(yaw = 0.0, pitch = pitch), standing), "pitch $pitch") }
    }

    /**
     * 擋住鏡頭的座位。
     *
     * @param yaw 鏡頭繞桌子的角度，0 在南方，90 在東方。
     * @param pitch 往下看的角度。
     * @return 座位的名稱。
     */
    private fun blocked(yaw: Double, pitch: Double): Set<String> = SEATS.filterValues { (x, z) -> sightline.isBlockedBy(eye(yaw, pitch), body(x, z)) }.keys

    /**
     * 看著桌子中心的鏡頭位置。
     *
     * @param yaw 鏡頭繞桌子的角度。
     * @param pitch 往下看的角度。
     * @return 世界座標。
     */
    private fun eye(yaw: Double, pitch: Double): DiceAnimationVector {
        val around = yaw * PI / 180
        val down = pitch * PI / 180
        return DiceAnimationVector(sin(around) * cos(down) * DISTANCE, 1.0 + sin(down) * DISTANCE, cos(around) * cos(down) * DISTANCE)
    }

    /**
     * 坐在一個位置的人。
     *
     * @param x 世界 X 座標。
     * @param z 世界 Z 座標。
     * @return 身體的範圍。
     */
    private fun body(x: Double, z: Double): TableSightline.Body = TableSightline.Body(x = x, z = z, halfWidth = 0.3, bottomY = 0.0, topY = 1.8)

    private companion object {
        /** 鏡頭離桌子中心的距離。 */
        const val DISTANCE = 6.0

        /** 四個座位的 X 與 Z 座標。 */
        val SEATS: Map<String, Pair<Double, Double>> = mapOf("south" to (0.0 to 2.0), "east" to (2.0 to 0.0), "north" to (0.0 to -2.0), "west" to (-2.0 to 0.0))
    }
}
