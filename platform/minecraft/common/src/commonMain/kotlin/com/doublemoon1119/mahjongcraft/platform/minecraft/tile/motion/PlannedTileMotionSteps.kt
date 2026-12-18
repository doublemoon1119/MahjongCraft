package com.doublemoon1119.mahjongcraft.platform.minecraft.tile.motion

import com.doublemoon1119.mahjongcraft.logic.table.TilePose
import com.doublemoon1119.mahjongcraft.logic.tile.component.TileRegion
import com.doublemoon1119.mahjongcraft.platform.minecraft.animation.AnimationStep
import com.doublemoon1119.mahjongcraft.platform.minecraft.animation.MahjongAnimationSounds
import com.doublemoon1119.mahjongcraft.platform.minecraft.api.tile.v0.MahjongTileSize
import com.doublemoon1119.mahjongcraft.platform.minecraft.tile.path.animationSteps
import com.doublemoon1119.mahjongcraft.platform.minecraft.tile.placement.MahjongTileWallPlacement
import kotlin.uuid.Uuid

/**
 * 把一個規劃好的牌動作展開成依序播放的動畫步驟。對局中的牌實體與牌譜回放的場景播放同一份步驟。
 *
 * - 摸牌：抬起後隱形移到新位置再落下。從手牌放到自己的走道上也一樣，落下時背面朝上。
 * - 拋物線與弧線：一段連續可見的飛行。
 * - 從走道放回手牌：以拋物線移到手牌的位置，再原地翻開。
 * - 交給其他玩家：從走道上升起，在空中以牌牆的滑行方式沿走道繞過桌角，到對方的走道上落下，見 [PassingLanePath]。
 * - 平移：沒有弧線。
 * - 翻面：只轉姿態。
 * - 落地聲依動作與目的區域：
 *   - 牌河為捨牌聲，副露與移出區為副露聲。
 *   - 從牌牆摸進手牌、放到自己的走道上，以及從走道落回手牌為摸牌聲。從走道放回手牌翻開時再加上翻牌聲。
 *   - 交給其他玩家、落到對方走道上為副露聲。
 * - 起點使用規劃的位置與姿態，不讀牌目前的位置。前面還有動畫在排隊時，也會從那些動畫結束的位置接著動。
 */
object PlannedTileMotionSteps {
    /**
     * 展開同一步的所有動作：先離開、再讓位、最後從牌牆摸進來，後一段等前一段完成。以同一種動作一起落到同一排的牌只播一次聲音。
     *
     * @param motions 同一步規劃好的動作。
     * @param startGameTime 這一步開始的絕對遊戲 tick。
     * @param size 桌上的牌大小，決定抬起與越過其他牌的高度。
     * @return 每張牌依序播放的步驟。
     */
    fun forStep(motions: List<PlannedTileMotion>, startGameTime: Long, size: MahjongTileSize): Map<Uuid, List<AnimationStep<TilePose>>> {
        val soundTileIds = motions.groupBy { it.kind to it.toRow }.values.mapTo(mutableSetOf()) { group -> group.first().tileId }
        val phaseStarts = TableStepMotionPlanner.phaseStartTicks(motions)
        return motions.associate { motion ->
            val motionStart = startGameTime + phaseStarts.getValue(TableStepMotionPlanner.phaseOf(motion.kind))
            motion.tileId to steps(motion, motionStart, size, playLandingSound = motion.tileId in soundTileIds)
        }
    }

    /**
     * 展開一個動作。
     *
     * @param motion 規劃好的動作。
     * @param startGameTime 動作開始的絕對遊戲 tick。
     * @param size 桌上的牌大小，決定抬起與越過其他牌的高度。
     * @param playLandingSound 是否播放落地聲。同一組一起落地的牌只需要其中一張播放。
     * @return 依序播放的步驟。自訂步驟是牌的姿態。
     */
    fun steps(
        motion: PlannedTileMotion,
        startGameTime: Long,
        size: MahjongTileSize,
        playLandingSound: Boolean = true,
    ): List<AnimationStep<TilePose>> {
        val to = motion.to
        val toPose = motion.toPose
        val from = motion.from
        val fromPose = motion.fromPose ?: toPose
        val liftHeight = MahjongTileMotionTimings.scaledHeight(MahjongTileMotionTimings.DRAW_LIFT_HEIGHT, size)
        val steps = mutableListOf<AnimationStep<TilePose>>(AnimationStep.WaitUntil(startGameTime))
        val endGameTime = startGameTime + TableStepMotionPlanner.durationTicks(motion)
        when (motion.kind) {
            TileMotionKind.PLACE, TileMotionKind.DROP -> {
                steps += AnimationStep.Teleport(to.x, to.y, to.z, to.yaw)
                steps += AnimationStep.Custom(toPose)
                if (motion.kind == TileMotionKind.DROP) {
                    steps += AnimationStep.SetInvisible(false)
                    steps += dropMotion(liftHeight, toPose)
                }
            }
            TileMotionKind.DRAW, TileMotionKind.INTO_LANE -> {
                val origin = checkNotNull(from)
                val peakY = origin.y + liftHeight
                steps += AnimationStep.Teleport(origin.x, peakY, origin.z, origin.yaw)
                steps += AnimationStep.Custom(fromPose)
                steps += AnimationStep.PlayMotion(
                    durationTicks = MahjongTileMotionTimings.DRAW_LIFT_DURATION_TICKS,
                    arcHeight = 0.0,
                    startOffsetX = 0.0,
                    startOffsetY = origin.y - peakY,
                    startOffsetZ = 0.0,
                    startPoseRotationDegrees = fromPose.rotationDegrees,
                    endPoseRotationDegrees = fromPose.rotationDegrees,
                )
                steps += AnimationStep.SetInvisible(true)
                steps += AnimationStep.Teleport(to.x, to.y, to.z, to.yaw)
                steps += AnimationStep.Custom(toPose)
                steps += AnimationStep.WaitUntil(
                    gameTime = startGameTime + MahjongTileMotionTimings.DRAW_LIFT_DURATION_TICKS + MahjongTileMotionTimings.DRAW_SNAP_GAP_TICKS,
                )
                steps += AnimationStep.SetInvisible(false)
                steps += dropMotion(peakY - to.y, toPose)
            }
            TileMotionKind.OUT_OF_LANE -> {
                val origin = checkNotNull(from)
                steps += laneArc(origin, to, fromPose, size)
                steps += turnInPlace(to, fromPose, toPose)
            }
            TileMotionKind.PASS -> {
                val liftHeight = MahjongTileMotionTimings.scaledHeight(MahjongTileMotionTimings.PASS_LIFT_HEIGHT, size)
                steps += AnimationStep.Custom(toPose)
                PassingLanePath.segments(checkNotNull(from), to, checkNotNull(motion.passingLane), liftHeight).forEach { segment ->
                    steps += segment.animationSteps(toPose.rotationDegrees)
                }
            }
            TileMotionKind.FLIGHT, TileMotionKind.SLIDE, TileMotionKind.ARC -> {
                val origin = checkNotNull(from)
                steps += AnimationStep.Teleport(to.x, to.y, to.z, to.yaw)
                steps += AnimationStep.Custom(toPose)
                steps += AnimationStep.PlayMotion(
                    durationTicks = TableStepMotionPlanner.durationTicks(motion),
                    arcHeight = when (motion.kind) {
                        TileMotionKind.FLIGHT -> MahjongTileMotionTimings.DISCARD_ARC_HEIGHT
                        TileMotionKind.ARC -> MahjongTileMotionTimings.rowArcHeight(size)
                        else -> 0.0
                    },
                    startOffsetX = origin.x - to.x,
                    startOffsetY = origin.y - to.y,
                    startOffsetZ = origin.z - to.z,
                    startPoseRotationDegrees = fromPose.rotationDegrees,
                    endPoseRotationDegrees = toPose.rotationDegrees,
                    liftCarryLower = motion.kind == TileMotionKind.ARC,
                    leanDegrees = if (motion.kind == TileMotionKind.ARC && toPose == TilePose.UPRIGHT) {
                        MahjongTileMotionTimings.ROW_ARC_LEAN_DEGREES
                    } else {
                        0.0f
                    },
                    startYawOffsetDegrees = if (motion.kind == TileMotionKind.ARC) yawDelta(origin.yaw, to.yaw) else 0.0f,
                )
            }
            TileMotionKind.TURN -> {
                steps += AnimationStep.Custom(toPose)
                steps += AnimationStep.PlayMotion(
                    durationTicks = TableStepMotionPlanner.durationTicks(motion),
                    arcHeight = 0.0,
                    startOffsetX = 0.0,
                    startOffsetY = 0.0,
                    startOffsetZ = 0.0,
                    startPoseRotationDegrees = fromPose.rotationDegrees,
                    endPoseRotationDegrees = toPose.rotationDegrees,
                )
            }
        }
        if (playLandingSound) steps += landingSounds(motion, startGameTime, endGameTime)
        return steps
    }

    /**
     * 在 [placement] 原地從 [fromPose] 轉成 [toPose]。
     *
     * @param placement 原地的位置。
     * @param fromPose 開始的姿態。
     * @param toPose 結束的姿態。
     * @return 依序播放的步驟。
     */
    private fun turnInPlace(placement: MahjongTileWallPlacement, fromPose: TilePose, toPose: TilePose): List<AnimationStep<TilePose>> = listOf(
        AnimationStep.Teleport(placement.x, placement.y, placement.z, placement.yaw),
        AnimationStep.Custom(toPose),
        AnimationStep.PlayMotion(
            durationTicks = MahjongTileMotionTimings.LANE_TURN_DURATION_TICKS,
            arcHeight = 0.0,
            startOffsetX = 0.0,
            startOffsetY = 0.0,
            startOffsetZ = 0.0,
            startPoseRotationDegrees = fromPose.rotationDegrees,
            endPoseRotationDegrees = toPose.rotationDegrees,
        ),
    )

    /**
     * 在手牌與走道之間以拋物線移動，姿態不變。
     *
     * @param origin 起點。
     * @param to 終點。
     * @param pose 移動時的姿態。
     * @param size 桌上的牌大小，決定拋物線的高度。
     * @return 依序播放的步驟。
     */
    private fun laneArc(
        origin: MahjongTileWallPlacement,
        to: MahjongTileWallPlacement,
        pose: TilePose,
        size: MahjongTileSize,
    ): List<AnimationStep<TilePose>> = listOf(
        AnimationStep.Teleport(to.x, to.y, to.z, to.yaw),
        AnimationStep.Custom(pose),
        AnimationStep.PlayMotion(
            durationTicks = MahjongTileMotionTimings.LANE_ARC_DURATION_TICKS,
            arcHeight = MahjongTileMotionTimings.rowArcHeight(size),
            startOffsetX = origin.x - to.x,
            startOffsetY = origin.y - to.y,
            startOffsetZ = origin.z - to.z,
            startPoseRotationDegrees = pose.rotationDegrees,
            endPoseRotationDegrees = pose.rotationDegrees,
            startYawOffsetDegrees = yawDelta(origin.yaw, to.yaw),
        ),
    )

    /**
     * 起點朝向相對終點朝向的最短角差，供動畫從起點朝向轉到終點朝向。
     *
     * @param from 起點朝向。
     * @param to 終點朝向。
     * @return -180 到 180 度之間的角差。
     */
    private fun yawDelta(from: Float, to: Float): Float = ((from - to) % FULL_TURN_DEGREES + FULL_TURN_DEGREES + HALF_TURN_DEGREES.toFloat()) %
        FULL_TURN_DEGREES - HALF_TURN_DEGREES.toFloat()

    /**
     * 依動作與目的區域選擇落地聲，見 [PlannedTileMotionSteps]。同一排內的平移、弧線、翻面與直接擺放沒有聲音。
     *
     * @param motion 規劃好的動作。
     * @param startGameTime 動作開始的絕對遊戲 tick。
     * @param endGameTime 動作結束的絕對遊戲 tick。
     * @return 依播放時間排列的聲音。不需要時為空清單。
     */
    private fun landingSounds(motion: PlannedTileMotion, startGameTime: Long, endGameTime: Long): List<AnimationStep.PlaySound> = when (motion.kind) {
        TileMotionKind.DRAW, TileMotionKind.DROP, TileMotionKind.INTO_LANE -> listOf(drawLandSound(endGameTime))
        TileMotionKind.FLIGHT -> if (motion.toRow.region == TileRegion.DISCARD) {
            listOf(sound(MahjongAnimationSounds.TILE_DISCARD_LAND, DISCARD_LAND_VOLUME, 1.0f, endGameTime))
        } else {
            listOf(sound(MahjongAnimationSounds.TILE_MELD_LAND, MELD_LAND_VOLUME, 1.0f, endGameTime))
        }
        TileMotionKind.PASS -> listOf(sound(MahjongAnimationSounds.TILE_MELD_LAND, MELD_LAND_VOLUME, 1.0f, endGameTime))
        TileMotionKind.OUT_OF_LANE -> listOf(
            drawLandSound(startGameTime + MahjongTileMotionTimings.LANE_ARC_DURATION_TICKS),
            sound(MahjongAnimationSounds.TILE_HAND_TURN, LANE_TURN_VOLUME, 1.0f, endGameTime),
        )
        TileMotionKind.PLACE, TileMotionKind.SLIDE, TileMotionKind.ARC, TileMotionKind.TURN -> emptyList()
    }

    /**
     * 牌落到手邊或自己走道上的摸牌聲。
     *
     * @param gameTime 落地的絕對遊戲 tick。
     * @return 聲音步驟。
     */
    private fun drawLandSound(gameTime: Long): AnimationStep.PlaySound = sound(MahjongAnimationSounds.DRAW_TILE_LAND, DRAW_LAND_VOLUME, DRAW_LAND_PITCH, gameTime)

    /**
     * 建立只在預定時刻附近有效的聲音步驟。
     *
     * @param soundId 聲音 ID。
     * @param volume 音量。
     * @param pitch 音高。
     * @param gameTime 預定播放的絕對遊戲 tick。
     * @return 聲音步驟。
     */
    private fun sound(soundId: String, volume: Float, pitch: Float, gameTime: Long): AnimationStep.PlaySound = AnimationStep.PlaySound(
        soundId = soundId,
        volume = volume,
        pitch = pitch,
        playAtGameTime = gameTime,
        expiresAtGameTime = gameTime + MahjongAnimationSounds.EVENT_GRACE_TICKS,
    )

    /**
     * 從目的地正上方落下，在既定桌面格位結束。
     *
     * @param height 落下的高度。
     * @param pose 落下時的姿態。
     * @return 落下的動作步驟。
     */
    private fun dropMotion(height: Double, pose: TilePose): AnimationStep.PlayMotion = AnimationStep.PlayMotion(
        durationTicks = MahjongTileMotionTimings.DRAW_DROP_DURATION_TICKS,
        arcHeight = 0.0,
        startOffsetX = 0.0,
        startOffsetY = height,
        startOffsetZ = 0.0,
        startPoseRotationDegrees = pose.rotationDegrees,
        endPoseRotationDegrees = pose.rotationDegrees,
    )

    /** 摸牌落到摸牌位的音量。 */
    private const val DRAW_LAND_VOLUME = 0.35f

    /** 摸牌落到摸牌位的音高。 */
    private const val DRAW_LAND_PITCH = 1.1f

    /** 牌落到牌河的音量。 */
    private const val DISCARD_LAND_VOLUME = 1.05f

    /** 牌落到副露區或移出區的音量。 */
    private const val MELD_LAND_VOLUME = 1.1f

    /** 從走道收回手牌的牌翻開時的音量，與攤牌翻起手牌相同。 */
    private const val LANE_TURN_VOLUME = 1.2f

    /** 半圈的角度。 */
    private const val HALF_TURN_DEGREES = 180.0

    /** 一圈的角度。 */
    private const val FULL_TURN_DEGREES = 360.0f
}

/**
 * 姿態在牌模型局部 X 軸上的旋轉角度：直立為 0、牌面朝上為 90、牌面朝下為 -90。
 */
val TilePose.rotationDegrees: Float
    get() = when (this) {
        TilePose.UPRIGHT -> 0.0f
        TilePose.FACE_UP -> 90.0f
        TilePose.FACE_DOWN -> -90.0f
    }
