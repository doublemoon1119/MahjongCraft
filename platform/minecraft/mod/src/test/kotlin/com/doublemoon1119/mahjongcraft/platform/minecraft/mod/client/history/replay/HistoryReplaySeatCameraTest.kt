package com.doublemoon1119.mahjongcraft.platform.minecraft.mod.client.history.replay

import com.doublemoon1119.mahjongcraft.platform.minecraft.api.tile.v0.MahjongTileSize
import com.doublemoon1119.mahjongcraft.platform.minecraft.camera.CameraShot
import com.doublemoon1119.mahjongcraft.platform.minecraft.mod.client.config.MouseModeConfig
import com.doublemoon1119.mahjongcraft.platform.minecraft.mod.client.tile.ClientHandTileLayoutController.HandSize
import com.doublemoon1119.mahjongcraft.platform.minecraft.mousemode.MouseModeSeat
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertNotNull
import kotlin.test.assertNull
import kotlin.test.assertTrue
import kotlin.time.Duration
import kotlin.time.Duration.Companion.seconds
import kotlin.uuid.Uuid

/** 驗證牌譜回放選某一家的視角時使用的鏡頭。 */
class HistoryReplaySeatCameraTest {
    /** 一開始就在那一家的鏡頭，角度使用玩家的滑鼠模式設定。 */
    @Test
    fun `the camera starts at the seat with the player's settings`() {
        val camera = HistoryReplaySeatCamera { MouseModeConfig(pitchDegrees = 55) }

        val shot = camera.advance(SEAT, ASPECT, HAND, Duration.ZERO)

        assertEquals(SEAT.yaw, shot.pose.yaw, TOLERANCE)
        assertEquals(55.0, shot.pose.pitch, TOLERANCE)
        assertTrue(camera.settled)
    }

    /** 拖曳轉動鏡頭，回到正對那一家時恢復原本的角度。 */
    @Test
    fun `dragging turns the camera until it is straightened`() {
        val camera = HistoryReplaySeatCamera { MouseModeConfig() }
        val straight = camera.settle()

        camera.turnBy(seatYaw = SEAT.yaw, right = 60.0, down = 20.0)
        val turned = camera.settle()
        assertNotNull(camera.orbit)
        assertEquals(SEAT.yaw + 30.0, turned.pose.yaw, TOLERANCE)
        assertEquals(straight.pose.pitch + 10.0, turned.pose.pitch, TOLERANCE)

        camera.straighten()
        assertNull(camera.orbit)
        assertEquals(straight.pose.yaw, camera.settle().pose.yaw, TOLERANCE)
        assertEquals(straight.pose.pitch, camera.settle().pose.pitch, TOLERANCE)
    }

    /** 滾輪放大時鏡頭靠近，縮小時遠離，縮到最小後不再改變。 */
    @Test
    fun `the wheel moves the camera closer and farther`() {
        val camera = HistoryReplaySeatCamera { MouseModeConfig() }
        val normal = camera.settle().focusDistance

        camera.zoomBy(-1.0)
        val farther = camera.settle().focusDistance
        assertTrue(farther > normal)

        camera.zoomBy(-100.0)
        val farthest = camera.settle().focusDistance
        camera.zoomBy(-1.0)
        assertEquals(farthest, camera.settle().focusDistance, TOLERANCE)

        camera.zoomBy(1.0)
        assertTrue(camera.settle().focusDistance < farthest)
    }

    /** 往下看的角度一次改變一度，不超過可以使用的範圍。 */
    @Test
    fun `tilting stays within the allowed range`() {
        val camera = HistoryReplaySeatCamera { MouseModeConfig(pitchDegrees = 45) }
        camera.tiltBy(1.0)
        assertEquals(46.0, camera.settle().pose.pitch, TOLERANCE)
        camera.tiltBy(100.0)
        assertEquals(MouseModeConfig.PITCH_DEGREES_RANGE.last.toDouble(), camera.settle().pose.pitch, TOLERANCE)
    }

    /** 手牌移到鏡頭前面時離鏡頭比在桌上近，看起來比較大。 */
    @Test
    fun `the hand comes closer to the camera`() {
        val camera = HistoryReplaySeatCamera { MouseModeConfig() }
        val shot = camera.settle()

        val offset = assertNotNull(camera.handOffset(SEAT, ASPECT, HAND, shift = 0.0, laidTiles = emptyList()))

        val (x, z) = SEAT.handCenter
        val resting = shot.depthOf(x, SEAT.tabletopY, z)
        assertTrue(shot.depthOf(x + offset.x, SEAT.tabletopY + offset.y, z + offset.z) < resting)
    }

    /** 手牌的範圍在畫面內，包含右邊預留的摸牌位置，下一幀沒有移動手牌時清除。 */
    @Test
    fun `the hand area covers the row and the drawn tile`() {
        val camera = HistoryReplaySeatCamera { MouseModeConfig() }
        camera.settle()
        assertNull(camera.handArea)

        camera.handOffset(SEAT, ASPECT, HAND, shift = 0.0, laidTiles = emptyList())

        val area = assertNotNull(camera.handArea)
        assertTrue(area.left > -1.0 && area.right < 1.0 && area.bottom > -1.0 && area.top > area.bottom, "$area")
        assertTrue(area.right > -area.left, "$area")
        camera.settle()
        assertNull(camera.handArea)
    }

    /** 改看另一家之後，要等到決定那一家的鏡頭並停下，才算停下。 */
    @Test
    fun `straightening is not settled until the camera is decided again`() {
        val camera = HistoryReplaySeatCamera { MouseModeConfig() }
        camera.settle()
        assertTrue(camera.settled)

        camera.straighten()
        assertFalse(camera.settled)

        camera.settle()
        assertTrue(camera.settled)
    }

    /** 前進到鏡頭停下。 */
    private fun HistoryReplaySeatCamera.settle(): CameraShot = (1..SETTLING_FRAMES).map { advance(SEAT, ASPECT, HAND, 1.seconds) }.last()

    private companion object {
        /** 足以讓鏡頭停下的幀數。 */
        const val SETTLING_FRAMES: Int = 10

        /** 場景範圍的寬度除以高度。 */
        const val ASPECT: Double = 16.0 / 9.0

        /** 計算誤差。 */
        const val TOLERANCE: Double = 1e-3

        /** 正在看的座位。 */
        val SEAT: MouseModeSeat = MouseModeSeat(
            tableId = Uuid.NIL,
            seatIndex = 0,
            centerX = 0.5,
            tabletopY = 1.0,
            centerZ = 0.5,
            yaw = 90.0,
        )

        /** 十三張手牌。 */
        val HAND: HandSize = HandSize.of(standing = 13, melds = 0, size = MahjongTileSize.BASE)
    }
}
