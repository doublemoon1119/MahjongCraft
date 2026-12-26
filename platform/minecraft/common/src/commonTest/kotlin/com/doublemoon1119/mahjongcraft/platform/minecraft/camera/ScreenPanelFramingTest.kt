package com.doublemoon1119.mahjongcraft.platform.minecraft.camera

import kotlin.math.PI
import kotlin.math.cos
import kotlin.math.sin
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertTrue

/** 驗證固定在畫面上的面板在正中央，而且不超出視窗。 */
class ScreenPanelFramingTest {
    /** 往下斜看的鏡頭。 */
    private val shot = CameraShot(pose = CameraPose(x = 3.0, y = 65.0, z = -2.0, yaw = 30.0, pitch = 45.0), fovDegrees = 40.0)

    /** 上下不對稱的面板也剛好置中。 */
    @Test
    fun `the panel is centred on the screen`() {
        val (_, top) = screenPosition(aspect = 16.0 / 9, halfWidth = 120.0, top = -60.0, bottom = 100.0, x = 0.0, y = -60.0)
        val (x, bottom) = screenPosition(aspect = 16.0 / 9, halfWidth = 120.0, top = -60.0, bottom = 100.0, x = 0.0, y = 100.0)

        assertEquals(0.0, x, 1e-9)
        assertEquals(top, -bottom, 1e-9)
        assertEquals(160.0 / ScreenPanelFraming.MINIMUM_SCREEN_HEIGHT, top, 1e-9)
    }

    /** 很窄的視窗與很高的面板都縮小到放得下。 */
    @Test
    fun `large panels shrink to fit the window`() {
        val (right, _) = screenPosition(aspect = 0.8, halfWidth = 160.0, top = -60.0, bottom = 60.0, x = 160.0, y = 0.0)
        val (_, top) = screenPosition(aspect = 16.0 / 9, halfWidth = 100.0, top = -200.0, bottom = 200.0, x = 0.0, y = -200.0)

        assertEquals(ScreenPanelFraming.COVERAGE, right, 1e-9)
        assertEquals(ScreenPanelFraming.COVERAGE, top, 1e-9)
    }

    /** 牌桌的放大倍率不影響面板在畫面上的大小。 */
    @Test
    fun `the distance to the table does not matter`() {
        val near = ScreenPanelFraming.of(shot, 16.0 / 9, 100.0, -50.0, 50.0)
        val far = ScreenPanelFraming.of(shot.copy(pose = shot.pose.copy(y = 70.0)), 16.0 / 9, 100.0, -50.0, 50.0)

        assertEquals(near.scale, far.scale)
        assertTrue(near.scale > 0)
    }

    /** 面板上的一點在畫面上的位置。 */
    private fun screenPosition(aspect: Double, halfWidth: Double, top: Double, bottom: Double, x: Double, y: Double): Pair<Double, Double> {
        val framing = ScreenPanelFraming.of(shot, aspect, halfWidth, top, bottom)
        val yaw = shot.pose.yaw * PI / 180
        val pitch = shot.pose.pitch * PI / 180
        val up = -y * framing.scale
        val right = x * framing.scale
        return checkNotNull(
            shot.screenPosition(
                x = framing.origin.x - cos(yaw) * right - sin(yaw) * sin(pitch) * up,
                y = framing.origin.y + cos(pitch) * up,
                z = framing.origin.z - sin(yaw) * right + cos(yaw) * sin(pitch) * up,
                aspect = aspect,
            ),
        )
    }
}
