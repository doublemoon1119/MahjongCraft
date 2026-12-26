package com.doublemoon1119.mahjongcraft.platform.minecraft.camera

import kotlin.math.PI
import kotlin.math.abs
import kotlin.math.cos
import kotlin.math.sin
import kotlin.math.tan
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFailsWith
import kotlin.test.assertTrue

/** 驗證牌桌鏡頭看得到整張桌子、放大與被擋住時的行為。 */
class TableCameraFramingTest {
    /** 各種角度與畫面比例都看得到桌子的四個角。 */
    @Test
    fun `every corner of the table is visible from every allowed angle`() {
        listOf(4.0 / 3, 16.0 / 9, 21.0 / 9, 0.7).forEach { aspect ->
            listOf(40.0, 45.0, 65.0).forEach { pitch ->
                listOf(-20.0, 0.0, 20.0).forEach { side ->
                    val shot = shotOf(TableCameraView(aspect = aspect, pitchDegrees = pitch, sideDegrees = side))
                    corners().forEach { (x, z) ->
                        val (right, up) = project(shot, x, 0.0, z, aspect)
                        assertTrue(abs(right) <= 0.95 && abs(up) <= 0.95, "Corner $x,$z is at $right,$up for $aspect/$pitch/$side")
                    }
                }
            }
        }
    }

    /** 桌子上下置中並盡量填滿畫面：很寬的畫面填滿高度，較窄的畫面填滿寬度。 */
    @Test
    fun `the table is centred and fills the window`() {
        listOf(21.0 / 9 to true, WIDE to false).forEach { (aspect, fillsHeight) ->
            val shot = shotOf(TableCameraView(aspect = aspect))

            val (right, near) = project(shot, 1.5, 0.0, 1.5, aspect)
            val far = project(shot, 0.0, 0.2, -1.4, aspect).second

            assertEquals(0.0, near + far, 0.001, "The table is not centred for $aspect")
            assertEquals(0.94, if (fillsHeight) far else right, 0.001, "The table does not fill the window for $aspect")
        }
    }

    /** 鏡頭在座位後上方，面向桌子中心。四個方向的座位都一樣。 */
    @Test
    fun `the camera stands behind and above the seat`() {
        val framing = TableCameraFraming.of(TableCameraView(aspect = WIDE))
        // 角度 0 朝南，坐在北側；90 朝西，坐在東側。
        val expected = mapOf(0.0 to (0 to -1), 90.0 to (1 to 0), 180.0 to (0 to 1), 270.0 to (-1 to 0))

        expected.forEach { (yaw, side) ->
            val pose = framing.shot(centerX = 10.0, tabletopY = 64.0, centerZ = 20.0, seatYaw = yaw).pose
            val back = framing.focusOffset + framing.distance * cos(PI / 4)
            assertEquals(10.0 + side.first * back, pose.x, 1e-9)
            assertEquals(20.0 + side.second * back, pose.z, 1e-9)
            assertEquals(64.0 + framing.distance * sin(PI / 4), pose.y, 1e-9)
            assertEquals(yaw, pose.yaw)
            assertEquals(45.0, pose.pitch)
        }
    }

    /** 往右偏時鏡頭移到座位的右手邊，仍朝向桌子。 */
    @Test
    fun `a positive side angle moves the camera to the right of the seat`() {
        // 角度 180 朝北，坐在南側，右手邊是東。
        val pose = shotOf(TableCameraView(aspect = WIDE, sideDegrees = 20.0)).pose

        assertTrue(pose.x > 0.5, "The camera is at ${pose.x}")
        assertEquals(160.0, pose.yaw)
    }

    /** 放大時靠近桌子，自己這一側的桌邊留在原來的高度。 */
    @Test
    fun `zooming in keeps the near edge in place`() {
        val normal = shotOf(TableCameraView(aspect = WIDE))
        val zoomed = shotOf(TableCameraView(aspect = WIDE, zoom = 1.5))

        assertTrue(zoomed.pose.y < normal.pose.y, "${zoomed.pose.y} is not below ${normal.pose.y}")
        assertEquals(project(normal, 0.0, 0.0, 1.5, WIDE).second, project(zoomed, 0.0, 0.0, 1.5, WIDE).second, 0.001)
    }

    /** 被擋住時靠近桌子，放寬視野讓桌面看起來一樣大。 */
    @Test
    fun `a blocked camera moves closer and widens its view`() {
        val framing = TableCameraFraming.of(TableCameraView(aspect = WIDE))
        val free = framing.shot(0.0, 0.0, 0.0, 180.0)

        val blocked = framing.shot(0.0, 0.0, 0.0, 180.0, availableDistance = 2.0)

        assertEquals(TableCameraFraming.FOV, free.fovDegrees, 1e-9)
        assertEquals(2.0 * sin(PI / 4), blocked.pose.y, 1e-9)
        assertEquals(framing.distance * tan(free.fovDegrees * PI / 360), 2.0 * tan(blocked.fovDegrees * PI / 360), 1e-9)
    }

    /** 能退得比需要更遠時不會退得更遠，太近時視野也有上限。 */
    @Test
    fun `the available distance is limited on both ends`() {
        val framing = TableCameraFraming.of(TableCameraView(aspect = WIDE))

        assertEquals(framing.shot(0.0, 0.0, 0.0, 180.0), framing.shot(0.0, 0.0, 0.0, 180.0, availableDistance = 100.0))
        assertEquals(90.0, framing.shot(0.0, 0.0, 0.0, 180.0, availableDistance = 0.0).fovDegrees, 1e-9)
    }

    /** 超出範圍的角度與倍率會被拒絕。 */
    @Test
    fun `values outside the allowed ranges are rejected`() {
        assertFailsWith<IllegalArgumentException> { TableCameraView(aspect = 0.0) }
        assertFailsWith<IllegalArgumentException> { TableCameraView(aspect = WIDE, pitchDegrees = 30.0) }
        assertFailsWith<IllegalArgumentException> { TableCameraView(aspect = WIDE, sideDegrees = 21.0) }
        assertFailsWith<IllegalArgumentException> { TableCameraView(aspect = WIDE, zoom = 2.0) }
    }

    /** 坐在南側、桌子中心在原點時的鏡頭。 */
    private fun shotOf(view: TableCameraView): CameraShot = TableCameraFraming.of(view).shot(centerX = 0.0, tabletopY = 0.0, centerZ = 0.0, seatYaw = 180.0)

    /** 桌子的四個角。 */
    private fun corners(): List<Pair<Double, Double>> = listOf(-1.5, 1.5).flatMap { x -> listOf(x to -1.5, x to 1.5) }

    /**
     * 以鏡頭的位置與方向，直接算出世界中的一點在畫面上的位置。
     *
     * @return 水平與垂直位置，以畫面中心為 0、右與上的邊緣為 1。
     */
    private fun project(shot: CameraShot, x: Double, y: Double, z: Double, aspect: Double): Pair<Double, Double> {
        val yaw = shot.pose.yaw * PI / 180
        val pitch = shot.pose.pitch * PI / 180
        val dx = x - shot.pose.x
        val dy = y - shot.pose.y
        val dz = z - shot.pose.z
        val ahead = -sin(yaw) * dx + cos(yaw) * dz
        val depth = ahead * cos(pitch) - dy * sin(pitch)
        val up = ahead * sin(pitch) + dy * cos(pitch)
        val right = -cos(yaw) * dx - sin(yaw) * dz
        val scale = depth * tan(shot.fovDegrees * PI / 360)
        return right / (scale * aspect) to up / scale
    }

    private companion object {
        /** 常見的寬螢幕比例。 */
        const val WIDE = 16.0 / 9
    }
}
