package com.doublemoon1119.mahjongcraft.platform.minecraft.camera

import kotlin.math.PI
import kotlin.math.tan
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertTrue

/** 驗證看演出的鏡頭看得到整個範圍，而且維持水平。 */
class PresentationCameraFramingTest {
    /** 寬一公尺半、高兩公尺的範圍。 */
    private val area = PresentationArea(halfWidth = 1.5, bottom = 1.0, top = 3.0, front = 0.5)

    /** 一般視窗與很窄的視窗都看得到整個範圍。 */
    @Test
    fun `the whole area is visible in wide and narrow windows`() {
        listOf(16.0 / 9, 0.6).forEach { aspect ->
            val framing = PresentationCameraFraming.of(area, aspect)
            val halfHeight = framing.distance * tan(TableCameraFraming.FOV * PI / 360)

            assertTrue(halfHeight >= 1.0, "The height fits at aspect $aspect")
            assertTrue(halfHeight * aspect >= 1.5, "The width fits at aspect $aspect")
        }
    }

    /** 鏡頭在座位這一側、範圍的正中間，水平看過去。 */
    @Test
    fun `the camera looks level from the seat side`() {
        val framing = PresentationCameraFraming.of(area, aspect = 16.0 / 9)

        val shot = framing.shot(centerX = 10.0, tabletopY = 64.0, centerZ = 20.0, seatYaw = 180.0)

        assertEquals(0.0, shot.pose.pitch)
        assertEquals(180.0, shot.pose.yaw)
        assertEquals(10.0, shot.pose.x, absoluteTolerance = 1.0e-9)
        assertEquals(66.0, shot.pose.y)
        assertEquals(20.5 + framing.distance, shot.pose.z, absoluteTolerance = 1.0e-9)
        assertEquals(TableCameraFraming.FOV, shot.fovDegrees, absoluteTolerance = 1.0e-9)
    }

    /** 後方有牆時靠近並放寬視野，看到的範圍不變。 */
    @Test
    fun `a wall behind widens the view`() {
        val framing = PresentationCameraFraming.of(area, aspect = 16.0 / 9)
        val available = framing.distance * 0.7

        val shot = framing.shot(centerX = 0.0, tabletopY = 0.0, centerZ = 0.0, seatYaw = 180.0, availableDistance = available)

        assertEquals(0.5 + available, shot.pose.z, absoluteTolerance = 1.0e-9)
        val visible = available * tan(shot.fovDegrees * PI / 360)
        assertEquals(framing.distance * tan(TableCameraFraming.FOV * PI / 360), visible, absoluteTolerance = 1.0e-9)
    }
}
