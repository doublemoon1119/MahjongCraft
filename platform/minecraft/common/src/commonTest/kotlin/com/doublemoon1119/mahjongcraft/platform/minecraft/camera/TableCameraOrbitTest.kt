package com.doublemoon1119.mahjongcraft.platform.minecraft.camera

import kotlin.math.abs
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNotNull
import kotlin.test.assertTrue

/** 驗證自己轉動的鏡頭。 */
class TableCameraOrbitTest {
    /** 往右拖曳時，靠近鏡頭的桌面跟著往右；往下拖曳時從更高的地方看。 */
    @Test
    fun `the table follows the drag`() {
        val start = TableCameraOrbit(yawDegrees = 0.0, pitchDegrees = 45.0)
        val near = assertNotNull(shotOf(start.dragged(right = 20.0, down = 0.0)).screenPosition(0.0, 0.0, -1.0, ASPECT))

        assertTrue(near.first > 0.0, "The near side moves right: $near")
        assertTrue(start.dragged(right = 0.0, down = 10.0).pitchDegrees > 45.0)
    }

    /** 垂直方向停在範圍內，水平方向可以轉好幾圈。 */
    @Test
    fun `the pitch stays in range while the yaw keeps turning`() {
        val start = TableCameraOrbit(yawDegrees = 90.0, pitchDegrees = 45.0)

        assertEquals(TableCameraOrbit.PITCH_RANGE.start, start.dragged(right = 0.0, down = -1000.0).pitchDegrees)
        assertEquals(TableCameraOrbit.PITCH_RANGE.endInclusive, start.tilted(500.0).pitchDegrees)
        assertTrue(start.dragged(right = 2000.0, down = 0.0).yawDegrees > 720.0)
    }

    /** 轉到哪個方向，整張牌桌與四家立著的手牌都看得到，而且桌子佔滿畫面的高度或寬度。 */
    @Test
    fun `the whole table is visible from every angle`() {
        listOf(0.0, 30.0, 45.0, 135.0, 400.0).forEach { yaw ->
            listOf(10.0, 45.0, 85.0).forEach { pitch ->
                val shot = shotOf(TableCameraOrbit(yaw, pitch))
                val places = listOf(-1.5, 1.5).flatMap { x -> listOf(-1.5, 1.5).flatMap { z -> listOf(Triple(x, 0.0, z), Triple(x / 1.5 * 1.2, 0.2, z / 1.5 * 1.4), Triple(x / 1.5 * 1.4, 0.2, z / 1.5 * 1.2)) } }
                val positions = places.map { (x, y, z) -> assertNotNull(shot.screenPosition(x, y, z, ASPECT)) }
                val farthest = positions.maxOf { (right, up) -> maxOf(abs(right), abs(up)) }

                assertTrue(farthest in 0.9..0.95, "yaw $yaw pitch $pitch: $farthest")
            }
        }
    }

    /** 從正對著一家的位置開始轉動時，鏡頭不會跳動。 */
    @Test
    fun `turning starts from the view of the seat`() {
        val view = TableCameraView(aspect = ASPECT)
        val seat = TableCameraFraming.of(view)
        val turned = TableCameraFraming.of(view, TableCameraOrbit(yawDegrees = 90.0, pitchDegrees = view.pitchDegrees))

        assertEquals(seat.distance, turned.distance, 1e-6)
        assertEquals(seat.focusOffset, turned.focusOffset, 1e-6)
    }

    /** 最接近正對著的一家，轉超過一圈也一樣。 */
    @Test
    fun `the nearest seat follows the yaw`() {
        val yaws = listOf(0.0, 90.0, 180.0, 270.0)

        assertEquals(0, TableCameraOrbit(350.0, 45.0).nearestSeat(yaws))
        assertEquals(1, TableCameraOrbit(360.0 * 2 + 100.0, 45.0).nearestSeat(yaws))
        assertEquals(3, TableCameraOrbit(-80.0, 45.0).nearestSeat(yaws))
        assertEquals(null, TableCameraOrbit(0.0, 45.0).nearestSeat(emptyList()))
    }

    /** 看著位於原點、桌面高度為 0 的牌桌。 */
    private fun shotOf(orbit: TableCameraOrbit): CameraShot = TableCameraFraming.of(TableCameraView(aspect = ASPECT), orbit).shot(centerX = 0.0, tabletopY = 0.0, centerZ = 0.0, seatYaw = orbit.yawDegrees)

    private companion object {
        /** 畫面比例。 */
        const val ASPECT: Double = 16.0 / 9
    }
}
