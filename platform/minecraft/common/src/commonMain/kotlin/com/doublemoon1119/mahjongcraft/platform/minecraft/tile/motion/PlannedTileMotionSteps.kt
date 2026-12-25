package com.doublemoon1119.mahjongcraft.platform.minecraft.tile.motion

import com.doublemoon1119.mahjongcraft.logic.table.TilePose
import com.doublemoon1119.mahjongcraft.logic.tile.component.TileRegion
import com.doublemoon1119.mahjongcraft.platform.minecraft.animation.AnimationStep
import com.doublemoon1119.mahjongcraft.platform.minecraft.animation.MahjongAnimationSounds
import com.doublemoon1119.mahjongcraft.platform.minecraft.api.tile.v0.MahjongTileSize
import com.doublemoon1119.mahjongcraft.platform.minecraft.tile.path.animationSteps
import kotlin.uuid.Uuid

/**
 * 把一個規劃好的牌動作展開成依序播放的動畫步驟。對局中的牌實體與牌譜回放的場景播放同一份步驟。
 *
 * - 摸牌：抬起後隱形移到新位置再落下。
 * - 拋物線與弧線：一段連續可見的飛行。
 * - 手牌與自己的走道之間：抬高後從牌牆上方越過的一段連續飛行，途中翻面，放到走道上時背面朝上，放回手牌時直立。
 * - 交給其他玩家：貼著桌面以牌牆的滑行方式沿走道繞過桌角，見 [PassingLanePath]。
 * - 平移：沒有弧線。
 * - 翻面：只轉姿態。
 * - 落地聲依動作與目的區域：
 *   - 牌河為捨牌聲，副露與移出區為副露聲。
 *   - 從牌牆摸進手牌，以及在手牌與自己的走道之間移動為摸牌聲。
 *   - 交給其他玩家、停在對方走道上為副露聲。
 * - 起點使用規劃的位置與姿態，不讀牌目前的位置。前面還有動畫在排隊時，也會從那些動畫結束的位置接著動。
 */
object PlannedTileMotionSteps {
    /**
     * 展開同一步的所有動作：依 [TableStepMotionPlanner.phaseStartTicks] 先離開、再讓位、最後從牌牆摸進來。以同一種動作一起落到同一排的牌只播一次聲音。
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
            TileMotionKind.DRAW -> {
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
                // 從目的地上方固定的高度落下，不沿用起點的高度：同時從牌牆上下兩層拿的牌才會從同一個高度落下。
                steps += dropMotion(liftHeight, toPose)
            }
            TileMotionKind.PASS -> {
                steps += AnimationStep.Custom(toPose)
                steps += PassingLanePath.segment(checkNotNull(from), to, checkNotNull(motion.passingLane)).animationSteps(toPose.rotationDegrees)
            }
            TileMotionKind.INTO_LANE, TileMotionKind.OUT_OF_LANE -> steps += visibleMove(motion, startGameTime, size, delay = 0)
            TileMotionKind.ARC -> steps += if (motion.rowTopCrossingLayer > 0) {
                layeredCrossing(motion, startGameTime, size)
            } else {
                visibleMove(motion, startGameTime, size, delay = 0)
            }
            // 同一排有好幾張牌分層越過時，讓位的牌等它們都升起後才平移，在它們落下前讓出格位。
            TileMotionKind.FLIGHT, TileMotionKind.SLIDE -> steps += visibleMove(
                motion = motion,
                startGameTime = startGameTime,
                size = size,
                delay = if (motion.rowTopCrossingLayer > 0) MahjongTileMotionTimings.rowCrossingCarryStartTick(motion.rowTopCrossingLayer) else 0,
            )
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
        if (playLandingSound) steps += landingSounds(motion, endGameTime)
        return steps
    }

    /**
     * 一段連續可見的移動：拋物線、平移、在手牌與自己的走道之間飛行，或只有一張牌越過其他牌時的弧線。
     *
     * @param motion 規劃好的動作。
     * @param startGameTime 動作開始的絕對遊戲 tick。
     * @param size 桌上的牌大小。
     * @param delay 晚開始的 tick 數，這段時間牌停在原位。
     * @return 依序播放的步驟。
     */
    private fun visibleMove(motion: PlannedTileMotion, startGameTime: Long, size: MahjongTileSize, delay: Int): List<AnimationStep<TilePose>> {
        val to = motion.to
        val toPose = motion.toPose
        val origin = checkNotNull(motion.from)
        val fromPose = motion.fromPose ?: toPose
        val arc = motion.kind == TileMotionKind.ARC
        val laneFlight = motion.kind == TileMotionKind.INTO_LANE || motion.kind == TileMotionKind.OUT_OF_LANE
        return buildList {
            if (delay > 0) add(AnimationStep.WaitUntil(startGameTime + delay))
            add(AnimationStep.Teleport(to.x, to.y, to.z, to.yaw))
            add(AnimationStep.Custom(toPose))
            add(
                element = AnimationStep.PlayMotion(
                    durationTicks = TableStepMotionPlanner.durationTicks(motion) - delay,
                    arcHeight = when (motion.kind) {
                        TileMotionKind.FLIGHT -> MahjongTileMotionTimings.DISCARD_ARC_HEIGHT
                        TileMotionKind.ARC -> MahjongTileMotionTimings.rowArcHeight(size)
                        TileMotionKind.INTO_LANE, TileMotionKind.OUT_OF_LANE -> MahjongTileMotionTimings.laneFlightArcHeight(size)
                        else -> 0.0
                    },
                    startOffsetX = origin.x - to.x,
                    startOffsetY = origin.y - to.y,
                    startOffsetZ = origin.z - to.z,
                    startPoseRotationDegrees = fromPose.rotationDegrees,
                    endPoseRotationDegrees = toPose.rotationDegrees,
                    liftCarryLower = arc || laneFlight,
                    leanDegrees = if (arc && toPose == TilePose.UPRIGHT) MahjongTileMotionTimings.ROW_ARC_LEAN_DEGREES else 0.0f,
                    startYawOffsetDegrees = if (arc || laneFlight) yawDelta(origin.yaw, to.yaw) else 0.0f,
                ),
            )
        }
    }

    /**
     * 同一排有好幾張牌一起越過其他牌時，其中一張的動作，順序見 [MahjongTileMotionTimings.ROW_ARC_STAGGER_TICKS]：
     * 依層數起飛、原地升到這一層的高度，等全部升起後橫移到新格位上方，讓位完成後落下。
     *
     * @param motion 規劃好的 [TileMotionKind.ARC] 動作。
     * @param startGameTime 這一排動作開始的絕對遊戲 tick。
     * @param size 桌上的牌大小。
     * @return 依序播放的步驟。
     */
    private fun layeredCrossing(motion: PlannedTileMotion, startGameTime: Long, size: MahjongTileSize): List<AnimationStep<TilePose>> {
        val to = motion.to
        val toPose = motion.toPose
        val origin = checkNotNull(motion.from)
        val pose = toPose.rotationDegrees
        val height = MahjongTileMotionTimings.rowArcHeight(size, motion.crossingLayer)
        val topLayer = motion.rowTopCrossingLayer
        return listOf(
            AnimationStep.WaitUntil(startGameTime + MahjongTileMotionTimings.rowCrossingTakeOffTick(motion.crossingLayer)),
            AnimationStep.Teleport(origin.x, origin.y + height, origin.z, origin.yaw),
            AnimationStep.Custom(toPose),
            AnimationStep.PlayMotion(
                durationTicks = MahjongTileMotionTimings.ROW_CROSSING_LIFT_TICKS,
                arcHeight = 0.0,
                startOffsetX = 0.0,
                startOffsetY = -height,
                startOffsetZ = 0.0,
                startPoseRotationDegrees = pose,
                endPoseRotationDegrees = pose,
            ),
            AnimationStep.WaitUntil(startGameTime + MahjongTileMotionTimings.rowCrossingCarryStartTick(topLayer)),
            AnimationStep.Teleport(to.x, to.y + height, to.z, to.yaw),
            AnimationStep.PlayMotion(
                durationTicks = MahjongTileMotionTimings.ROW_CROSSING_CARRY_TICKS,
                arcHeight = 0.0,
                startOffsetX = origin.x - to.x,
                startOffsetY = origin.y - to.y,
                startOffsetZ = origin.z - to.z,
                startPoseRotationDegrees = pose,
                endPoseRotationDegrees = pose,
                liftCarryLower = true,
                leanDegrees = if (toPose == TilePose.UPRIGHT) MahjongTileMotionTimings.ROW_ARC_LEAN_DEGREES else 0.0f,
                startYawOffsetDegrees = yawDelta(origin.yaw, to.yaw),
            ),
            AnimationStep.WaitUntil(startGameTime + MahjongTileMotionTimings.rowCrossingLowerStartTick(topLayer)),
            AnimationStep.Teleport(to.x, to.y, to.z, to.yaw),
            AnimationStep.PlayMotion(
                durationTicks = MahjongTileMotionTimings.ROW_CROSSING_LOWER_TICKS,
                arcHeight = 0.0,
                startOffsetX = 0.0,
                startOffsetY = height,
                startOffsetZ = 0.0,
                startPoseRotationDegrees = pose,
                endPoseRotationDegrees = pose,
            ),
        )
    }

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
     * @param endGameTime 動作結束的絕對遊戲 tick。
     * @return 依播放時間排列的聲音。不需要時為空清單。
     */
    private fun landingSounds(motion: PlannedTileMotion, endGameTime: Long): List<AnimationStep.PlaySound> = when (motion.kind) {
        TileMotionKind.DRAW, TileMotionKind.DROP, TileMotionKind.INTO_LANE, TileMotionKind.OUT_OF_LANE -> listOf(drawLandSound(endGameTime))
        TileMotionKind.FLIGHT -> if (motion.toRow.region == TileRegion.DISCARD) {
            listOf(sound(MahjongAnimationSounds.TILE_DISCARD_LAND, DISCARD_LAND_VOLUME, 1.0f, endGameTime))
        } else {
            listOf(sound(MahjongAnimationSounds.TILE_MELD_LAND, MELD_LAND_VOLUME, 1.0f, endGameTime))
        }
        TileMotionKind.PASS -> listOf(sound(MahjongAnimationSounds.TILE_MELD_LAND, MELD_LAND_VOLUME, 1.0f, endGameTime))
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
