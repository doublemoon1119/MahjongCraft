package com.doublemoon1119.mahjongcraft.platform.minecraft.camera

import kotlin.math.sqrt
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNull

/** 驗證畫面上的位置對應到世界中的哪個方向。 */
class CameraShotTest {
    /** 畫面中央就是鏡頭朝向的方向。 */
    @Test
    fun `the center of the screen points straight ahead`() {
        assertDirection(0.0, 0.0, 1.0, shot(yaw = 0.0, pitch = 0.0).directionThrough(0.0, 0.0, 1.0))
        assertDirection(-1.0, 0.0, 0.0, shot(yaw = 90.0, pitch = 0.0).directionThrough(0.0, 0.0, 1.0))
        assertDirection(0.0, -1.0, 0.0, shot(yaw = 0.0, pitch = 90.0).directionThrough(0.0, 0.0, 1.0))
    }

    /** 視野 90 度時，邊緣與中央相差 45 度。面向南方時右手邊是西方。 */
    @Test
    fun `the edges of the screen follow the field of view`() {
        val half = sqrt(0.5)
        val south = shot(yaw = 0.0, pitch = 0.0)

        assertDirection(-half, 0.0, half, south.directionThrough(1.0, 0.0, 1.0))
        assertDirection(0.0, half, half, south.directionThrough(0.0, 1.0, 1.0))
        assertDirection(-half, 0.0, half, south.directionThrough(0.5, 0.0, 2.0))
    }

    /** 往下看時，畫面上方指向較遠的地方。 */
    @Test
    fun `the top of a tilted view points toward the horizon`() {
        assertDirection(0.0, 0.0, 1.0, shot(yaw = 0.0, pitch = 45.0).directionThrough(0.0, 1.0, 1.0))
    }

    /** 沿著畫面上某一點的方向走，走多遠都還在畫面上的同一點。 */
    @Test
    fun `a point along a direction is shown where the direction passes the screen`() {
        val shot = shot(yaw = 130.0, pitch = 35.0)
        val direction = shot.directionThrough(right = 0.3, up = -0.6, aspect = 1.6)

        val (right, up) = checkNotNull(shot.screenPosition(direction.x * 4, direction.y * 4, direction.z * 4, aspect = 1.6))

        assertEquals(0.3, right, 1e-9)
        assertEquals(-0.6, up, 1e-9)
        assertNull(shot.screenPosition(-direction.x, -direction.y, -direction.z, aspect = 1.6))
    }

    /** 視野 90 度、位於原點的鏡頭。 */
    private fun shot(yaw: Double, pitch: Double): CameraShot = CameraShot(CameraPose(x = 0.0, y = 0.0, z = 0.0, yaw = yaw, pitch = pitch), fovDegrees = 90.0)

    /** 方向與預期相同。 */
    private fun assertDirection(x: Double, y: Double, z: Double, actual: CameraDirection) {
        assertEquals(x, actual.x, 1e-9, "$actual")
        assertEquals(y, actual.y, 1e-9, "$actual")
        assertEquals(z, actual.z, 1e-9, "$actual")
    }
}
