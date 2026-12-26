package com.doublemoon1119.mahjongcraft.platform.minecraft.camera

import kotlin.math.abs
import kotlin.math.hypot
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertTrue
import kotlin.time.Duration
import kotlin.time.Duration.Companion.milliseconds
import kotlin.time.Duration.Companion.seconds

/** 驗證鏡頭在玩家視角與牌桌之間平順移動。 */
class TableCameraMotionTest {
    /** 玩家的視角。 */
    private val player = CameraPose(x = 0.0, y = 1.0, z = 2.0, yaw = 170.0, pitch = 10.0)

    /** 牌桌的鏡頭，與玩家的視角跨過正北方。 */
    private val table = CameraShot(CameraPose(x = 0.0, y = 3.0, z = 3.0, yaw = -170.0, pitch = 45.0), fovDegrees = 40.0)

    /** 還沒進入時就是玩家的視角。 */
    @Test
    fun `an idle camera is the player's view`() {
        val motion = TableCameraMotion()

        motion.advance(target = null, elapsed = 1.seconds)

        assertFalse(motion.isActive)
        assertEquals(player, motion.blend(player))
        assertEquals(70.0, motion.blendFov(70.0))
    }

    /** 進入時從玩家的視角開始，走較短的方向轉到牌桌的鏡頭。 */
    @Test
    fun `entering moves from the player's view to the table`() {
        val motion = TableCameraMotion()
        motion.advance(table, Duration.ZERO)
        assertEquals(player, motion.blend(player))

        val yaws = motion.play(table, 2.seconds) { it.yaw }

        assertTrue(yaws.zipWithNext().all { (before, after) -> after >= before - 1e-9 && after - before < 2 }, "$yaws")
        assertEquals(190.0, yaws.last(), 0.01)
        assertEquals(3.0, motion.blend(player).y, 0.001)
        assertEquals(40.0, motion.blendFov(70.0), 0.01)
    }

    /** 離開時回到玩家的視角並交還鏡頭，最後一步看不出跳動。 */
    @Test
    fun `leaving returns to the player's view without a visible jump`() {
        val motion = TableCameraMotion()
        motion.advance(table, Duration.ZERO)
        motion.play(table, 2.seconds) { it.y }

        val heights = motion.play(null, 2.seconds) { it.y }

        assertFalse(motion.isActive)
        assertEquals(player, motion.blend(player))
        assertSmooth(heights)
    }

    /** 進入到一半就離開時，從當下的位置與速度往回走。 */
    @Test
    fun `leaving halfway continues from the current position`() {
        val motion = TableCameraMotion()
        motion.advance(table, Duration.ZERO)

        val heights = motion.play(table, 200.milliseconds) { it.y } + motion.play(null, 2.seconds) { it.y }

        assertTrue(heights.max() < 3.0, "The camera reached the table")
        assertSmooth(heights)
        assertFalse(motion.isActive)
    }

    /** 離開途中又進入時，不從頭開始。 */
    @Test
    fun `entering again while leaving continues from the current position`() {
        val motion = TableCameraMotion()
        motion.advance(table, Duration.ZERO)
        motion.play(table, 2.seconds) { it.y }

        val heights = motion.play(null, 200.milliseconds) { it.y } + motion.play(table, 2.seconds) { it.y }

        assertTrue(heights.min() > player.y, "The camera returned to the player")
        assertSmooth(heights)
        assertEquals(3.0, heights.last(), 0.001)
    }

    /** 目標改變時平順地移過去。 */
    @Test
    fun `a new target is reached smoothly`() {
        val motion = TableCameraMotion()
        motion.advance(table, Duration.ZERO)
        motion.play(table, 2.seconds) { it.y }
        val closer = table.copy(pose = table.pose.copy(y = 2.0), fovDegrees = 50.0)

        val heights = motion.play(closer, 2.seconds) { it.y }

        assertSmooth(heights)
        assertEquals(2.0, heights.last(), 0.001)
        assertEquals(50.0, motion.blendFov(70.0), 0.01)
    }

    /** 離開途中玩家轉頭超過半圈時，鏡頭不會突然改從另一邊轉。 */
    @Test
    fun `turning around while leaving does not flip the camera`() {
        val motion = TableCameraMotion()
        motion.advance(table, Duration.ZERO)
        motion.play(table, 2.seconds) { it.yaw }

        val yaws = (0..200).map { step ->
            motion.advance(target = null, elapsed = FRAME)
            motion.blend(player.copy(yaw = player.yaw - step * 3.0)).yaw
        }

        assertTrue(yaws.zipWithNext().all { (before, after) -> abs(after - before) < 10 }, "$yaws")
    }

    /** 換到對面的座位時繞著桌子轉過去，一直看著桌子中央，不會從桌子上方穿過去。 */
    @Test
    fun `moving to the opposite seat circles the table`() {
        val motion = TableCameraMotion()
        val view = TableCameraFraming.of(TableCameraView(aspect = 16.0 / 9))
        val near = view.shot(centerX = 0.0, tabletopY = 1.0, centerZ = 0.0, seatYaw = 0.0)
        val opposite = view.shot(centerX = 0.0, tabletopY = 1.0, centerZ = 0.0, seatYaw = 180.0)
        motion.advance(near, Duration.ZERO)
        motion.play(near, 2.seconds) { it.y }
        val radius = hypot(near.pose.x, near.pose.z)

        val poses = List(120) {
            motion.advance(opposite, FRAME)
            motion.blend(player)
        }

        assertTrue(poses.all { hypot(it.x, it.z) > radius * 0.6 }, "The camera crossed the table: $poses")
        assertTrue(poses.all { abs(it.y - near.pose.y) < 0.05 }, "The camera changed height: $poses")
        assertEquals(opposite.pose.z, poses.last().z, 0.01)
    }

    /** 旁觀時依序換過每一家、繞了一整圈之後離開，鏡頭走較短的方向，不會再繞回去。 */
    @Test
    fun `leaving after circling the table takes the short way`() {
        val motion = TableCameraMotion()
        val view = TableCameraFraming.of(TableCameraView(aspect = 16.0 / 9))
        val seats = listOf(180.0, 270.0, 0.0, 90.0, 180.0).map { view.shot(centerX = 0.0, tabletopY = 1.0, centerZ = 0.0, seatYaw = it) }
        motion.advance(seats.first(), Duration.ZERO)
        seats.forEach { seat -> motion.play(seat, 2.seconds) { it.yaw } }

        val yaws = motion.play(null, 2.seconds) { it.yaw }

        val travelled = yaws.zipWithNext { before, after -> abs(after - before) }.sum()
        assertTrue(travelled < 15, "The camera turned $travelled degrees on the way back")
        assertFalse(motion.isActive)
    }

    /** 立刻切回時不再移動。 */
    @Test
    fun `cutting returns to the player's view at once`() {
        val motion = TableCameraMotion()
        motion.advance(table, Duration.ZERO)
        motion.play(table, 1.seconds) { it.y }

        motion.cut()

        assertFalse(motion.isActive)
        assertEquals(player, motion.blend(player))
    }

    /** 幀率不同時走的路線相同。 */
    @Test
    fun `the path does not depend on the frame rate`() {
        val slow = TableCameraMotion().apply { advance(table, Duration.ZERO) }
        val fast = TableCameraMotion().apply { advance(table, Duration.ZERO) }

        repeat(5) { slow.advance(table, 60.milliseconds) }
        repeat(60) { fast.advance(table, 5.milliseconds) }

        assertEquals(slow.blend(player).y, fast.blend(player).y, 1e-9)
    }

    /** 以固定的幀率前進 [length]，收集每一幀的 [read]。 */
    private fun TableCameraMotion.play(target: CameraShot?, length: Duration, read: (CameraPose) -> Double): List<Double> = List((length / FRAME).toInt()) {
        advance(target, FRAME)
        read(blend(player))
    }

    /** 相鄰兩幀的位移一直很小，位移本身也只會慢慢改變。 */
    private fun assertSmooth(values: List<Double>) {
        val steps = values.zipWithNext { before, after -> after - before }
        assertTrue(steps.all { abs(it) < 0.12 }, "The camera jumped: $steps")
        assertTrue(steps.zipWithNext().all { (before, after) -> abs(after - before) < 0.06 }, "The camera changed speed abruptly: $steps")
    }

    private companion object {
        /** 每秒 60 幀。 */
        val FRAME = 1.seconds / 60
    }
}
