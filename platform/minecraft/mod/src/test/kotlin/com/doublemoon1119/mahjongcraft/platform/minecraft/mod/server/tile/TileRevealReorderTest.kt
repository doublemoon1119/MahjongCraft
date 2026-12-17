package com.doublemoon1119.mahjongcraft.platform.minecraft.mod.server.tile

import com.doublemoon1119.mahjongcraft.platform.minecraft.animation.AnimationMotionEvent
import com.doublemoon1119.mahjongcraft.platform.minecraft.animation.AnimationQueueDriver
import com.doublemoon1119.mahjongcraft.platform.minecraft.animation.AnimationQueueTickResult
import com.doublemoon1119.mahjongcraft.platform.minecraft.animation.AnimationStep
import com.doublemoon1119.mahjongcraft.platform.minecraft.mod.entity.tile.MahjongTilePose
import com.doublemoon1119.mahjongcraft.platform.minecraft.tile.placement.MahjongTileWallPlacement
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNull
import kotlin.test.assertTrue

/** 驗證攤牌排序僅在指定時刻定位，不插入滑動或提早改變牌姿態。 */
class TileRevealReorderTest {
    /** 已平放或既有佇列將平放的牌，不再增加倒牌與音效。 */
    @Test
    fun `already face up or queued face up tiles do not lay down twice`() {
        assertTrue(TileAnimationSteps.laydownSteps(MahjongTilePose.FACE_UP, 100L, true).isEmpty())
        val queue = listOf(
            AnimationStep.WaitUntil(90L),
            AnimationStep.Custom(MahjongTilePose.FACE_UP),
        )
        val planned = AnimationQueueDriver.finalCustomState(queue, MahjongTilePose.STANDING)
        assertTrue(TileAnimationSteps.laydownSteps(planned, 100L, true).isEmpty())
        assertEquals(2, queue.size)
    }

    /** 正常立牌仍由原本角度倒下。其他姿態也以實際排定的角度為起點。 */
    @Test
    fun `laydown starts from the actual planned pose and keeps its timing`() {
        listOf(MahjongTilePose.STANDING, MahjongTilePose.FACE_DOWN).forEach { pose ->
            val steps = TileAnimationSteps.laydownSteps(pose, 100L, false)
            val waiting = AnimationQueueDriver.tick(steps, null, 99L)
            assertTrue(waiting.appliedInstantSteps.isEmpty())
            val due = AnimationQueueDriver.tick(waiting.remainingQueue, waiting.activeStepEndGameTime, 100L)
            assertEquals(listOf(AnimationStep.Custom(MahjongTilePose.FACE_UP)), due.appliedInstantSteps)
            assertEquals(pose.rotationDegrees, due.startedMotion?.startPoseRotationDegrees)
            assertEquals(MahjongTilePose.FACE_UP.rotationDegrees, due.startedMotion?.endPoseRotationDegrees)
        }
    }

    /** 排序步驟不依賴原生世界，可直接檢查共用的動畫佇列。 */
    @Test
    fun `reveal reorder waits and teleports without motion or pose changes`() {
        val placement = MahjongTileWallPlacement(x = 1.0, y = 2.0, z = 3.0, yaw = 90.0f)
        val steps = TileAnimationSteps.instantReorderSteps(placement, startGameTime = 100L)

        assertEquals(
            expected = listOf(AnimationStep.WaitUntil(100L), AnimationStep.Teleport(1.0, 2.0, 3.0, 90.0f)),
            actual = steps,
        )
        val waiting = AnimationQueueDriver.tick(steps, null, 99L)
        assertTrue(waiting.appliedInstantSteps.isEmpty())

        val due = AnimationQueueDriver.tick(waiting.remainingQueue, waiting.activeStepEndGameTime, 100L)
        assertEquals(listOf(AnimationStep.Teleport(1.0, 2.0, 3.0, 90.0f)), due.appliedInstantSteps)
        assertNull(due.startedMotion)
        assertTrue(due.remainingQueue.isEmpty())
    }

    /** 瞬間排序後，倒牌或蓋牌步驟會等待指定的展示時間。 */
    @Test
    fun `instant reorder preserves the following pose animation barrier`() {
        val placement = MahjongTileWallPlacement(x = 1.0, y = 2.0, z = 3.0, yaw = 90.0f)
        listOf(MahjongTilePose.FACE_UP, MahjongTilePose.FACE_DOWN).forEach { pose ->
            val poseMotion = AnimationStep.PlayMotion(
                durationTicks = 4,
                arcHeight = 0.0,
                startOffsetX = 0.0,
                startOffsetY = 0.0,
                startOffsetZ = 0.0,
                startPoseRotationDegrees = MahjongTilePose.STANDING.rotationDegrees,
                endPoseRotationDegrees = pose.rotationDegrees,
            )
            val steps = TileAnimationSteps.instantReorderSteps(placement, startGameTime = 100L) + listOf(
                AnimationStep.WaitUntil(130L),
                AnimationStep.Custom(pose),
                poseMotion,
            )
            val reordered = AnimationQueueDriver.tick(steps, null, 100L)
            assertNull(reordered.startedMotion)
            val laidDown = AnimationQueueDriver.tick(reordered.remainingQueue, reordered.activeStepEndGameTime, 130L)
            assertEquals(listOf(AnimationStep.Custom(pose)), laidDown.appliedInstantSteps)
            assertEquals(poseMotion, laidDown.startedMotion)
        }
    }

    /** 整組翻牌聲由真的要倒下的牌中位於中間的那張播放，已平放的牌不參與。全部已平放時不播放。 */
    @Test
    fun `group laydown sound comes from a tile that actually turns`() {
        val up = MahjongTilePose.FACE_UP
        val standing = MahjongTilePose.STANDING

        assertEquals(3, TileAnimationSteps.groupLaydownSoundIndex(listOf(standing, up, up, standing, standing)))
        assertEquals(1, TileAnimationSteps.groupLaydownSoundIndex(listOf(standing, standing, standing)))
        assertNull(TileAnimationSteps.groupLaydownSoundIndex(listOf(up, up)))
    }

    /** 這次 tick 開始播放的動作。沒有開始時為 null。 */
    private val AnimationQueueTickResult<*>.startedMotion: AnimationStep.PlayMotion?
        get() = motionEvents.filterIsInstance<AnimationMotionEvent.Started>().lastOrNull()?.step
}
