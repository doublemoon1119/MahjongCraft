package com.doublemoon1119.mahjongcraft.platform.minecraft.tile.motion

import com.doublemoon1119.mahjongcraft.logic.table.TilePose
import com.doublemoon1119.mahjongcraft.logic.tile.component.TileRegion
import com.doublemoon1119.mahjongcraft.platform.minecraft.animation.AnimationStep
import com.doublemoon1119.mahjongcraft.platform.minecraft.animation.MahjongAnimationSounds
import com.doublemoon1119.mahjongcraft.platform.minecraft.api.tile.v0.MahjongTileSize
import com.doublemoon1119.mahjongcraft.platform.minecraft.tile.placement.MahjongTileWallPlacement
import kotlin.math.PI
import kotlin.math.abs
import kotlin.math.cos
import kotlin.math.hypot
import kotlin.math.roundToInt
import kotlin.math.sin
import kotlin.uuid.Uuid

/**
 * 把一個規劃好的牌動作展開成依序播放的動畫步驟。對局中的牌實體與牌譜回放的場景播放同一份步驟。
 *
 * - 摸牌：抬起後隱形移到新位置再落下。
 * - 拋物線與弧線：一段連續可見的飛行。
 * - 交給其他玩家：相鄰兩家沿走道以固定速度滑到桌角，轉向後沿對方的走道滑到定位；對家從桌子中央上方以拋物線越過。
 * - 平移：沒有弧線。
 * - 翻面：只轉姿態。
 * - 落地聲依目的區域：牌河為捨牌聲，副露與移出區為副露聲，從牌牆摸到立牌或摸牌位為摸牌聲。
 * - 起點使用規劃的位置與姿態，不讀牌目前的位置。前面還有動畫在排隊時，也會從那些動畫結束的位置接著動。
 */
object PlannedTileMotionSteps {
    /**
     * 展開同一步的所有動作：先離開、再讓位、最後從牌牆摸進來，後一段等前一段完成。一起落到同一排的牌只播一次落地聲。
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
        val endGameTime = startGameTime + TableStepMotionPlanner.durationTicks(motion.kind)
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
                steps += dropMotion(peakY - to.y, toPose)
            }
            TileMotionKind.PASS -> {
                steps += AnimationStep.Custom(toPose)
                steps += passSteps(checkNotNull(from), to, fromPose, toPose, size)
            }
            TileMotionKind.FLIGHT, TileMotionKind.SLIDE, TileMotionKind.ARC -> {
                val origin = checkNotNull(from)
                steps += AnimationStep.Teleport(to.x, to.y, to.z, to.yaw)
                steps += AnimationStep.Custom(toPose)
                steps += AnimationStep.PlayMotion(
                    durationTicks = TableStepMotionPlanner.durationTicks(motion.kind),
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
                    durationTicks = TableStepMotionPlanner.durationTicks(motion.kind),
                    arcHeight = 0.0,
                    startOffsetX = 0.0,
                    startOffsetY = 0.0,
                    startOffsetZ = 0.0,
                    startPoseRotationDegrees = fromPose.rotationDegrees,
                    endPoseRotationDegrees = toPose.rotationDegrees,
                )
            }
        }
        if (playLandingSound) landingSound(motion, endGameTime)?.let(steps::add)
        return steps
    }

    /**
     * 交給其他玩家的路線。相鄰兩家的走道相交在桌角：先沿自己的走道滑到桌角，再轉向沿對方的走道滑到定位，兩段以同一個速度前進，
     * 同一組牌排成一列依序轉過桌角。兩條走道平行（對家）時從桌子中央上方以拋物線越過，橫放的牌轉半圈外觀相同，不另外轉向。
     *
     * @param origin 起點。
     * @param to 終點。
     * @param fromPose 起點姿態。
     * @param toPose 終點姿態。
     * @param size 桌上的牌大小，決定越過桌子中央的高度。
     * @return 依序播放的步驟。
     */
    private fun passSteps(
        origin: MahjongTileWallPlacement,
        to: MahjongTileWallPlacement,
        fromPose: TilePose,
        toPose: TilePose,
        size: MahjongTileSize,
    ): List<AnimationStep<TilePose>> {
        val duration = MahjongTileMotionTimings.PASS_DURATION_TICKS
        val corner = laneCorner(origin, to) ?: return listOf(
            AnimationStep.Teleport(to.x, to.y, to.z, to.yaw),
            AnimationStep.PlayMotion(
                durationTicks = duration,
                arcHeight = MahjongTileMotionTimings.scaledHeight(MahjongTileMotionTimings.PASS_OVER_TABLE_HEIGHT, size),
                startOffsetX = origin.x - to.x,
                startOffsetY = origin.y - to.y,
                startOffsetZ = origin.z - to.z,
                startPoseRotationDegrees = fromPose.rotationDegrees,
                endPoseRotationDegrees = toPose.rotationDegrees,
            ),
        )
        val toCorner = hypot(corner.first - origin.x, corner.second - origin.z)
        val fromCorner = hypot(to.x - corner.first, to.z - corner.second)
        val firstTicks = (duration * toCorner / (toCorner + fromCorner)).roundToInt().coerceIn(1, duration - 1)
        return listOf(
            AnimationStep.Teleport(corner.first, origin.y, corner.second, origin.yaw),
            AnimationStep.PlayMotion(
                durationTicks = firstTicks,
                arcHeight = 0.0,
                startOffsetX = origin.x - corner.first,
                startOffsetY = 0.0,
                startOffsetZ = origin.z - corner.second,
                startPoseRotationDegrees = fromPose.rotationDegrees,
                endPoseRotationDegrees = toPose.rotationDegrees,
                constantSpeed = true,
            ),
            AnimationStep.Teleport(to.x, to.y, to.z, to.yaw),
            AnimationStep.PlayMotion(
                durationTicks = duration - firstTicks,
                arcHeight = 0.0,
                startOffsetX = corner.first - to.x,
                startOffsetY = origin.y - to.y,
                startOffsetZ = corner.second - to.z,
                startPoseRotationDegrees = toPose.rotationDegrees,
                endPoseRotationDegrees = toPose.rotationDegrees,
                startYawOffsetDegrees = yawDelta(origin.yaw, to.yaw),
                constantSpeed = true,
            ),
        )
    }

    /**
     * 兩條走道在桌角的交點。走道上的牌橫放，長邊順著走道。
     *
     * @param origin 起點走道上的牌。
     * @param to 終點走道上的牌。
     * @return 交點的世界 X 與 Z。兩條走道平行時為 null。
     */
    internal fun laneCorner(origin: MahjongTileWallPlacement, to: MahjongTileWallPlacement): Pair<Double, Double>? {
        val (originX, originZ) = laneDirection(origin.yaw)
        val (toX, toZ) = laneDirection(to.yaw)
        val cross = originX * toZ - originZ * toX
        if (abs(cross) < PARALLEL_EPSILON) return null
        val t = ((to.x - origin.x) * toZ - (to.z - origin.z) * toX) / cross
        return (origin.x + t * originX) to (origin.z + t * originZ)
    }

    /**
     * 走道的方向。牌的寬度方向是 (cos yaw, sin yaw)，走道順著與它垂直的長邊。
     *
     * @param yaw 走道上的牌的朝向。
     * @return 水平方向向量的 X 與 Z。
     */
    private fun laneDirection(yaw: Float): Pair<Double, Double> {
        val radians = yaw * PI / HALF_TURN_DEGREES
        return -sin(radians) to cos(radians)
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
     * 依動作與目的區域選擇落地聲。同一排內的平移、弧線、翻面與直接擺放沒有落地聲。
     *
     * @param motion 規劃好的動作。
     * @param gameTime 落地的絕對遊戲 tick。
     * @return 落地聲。不需要時為 null。
     */
    private fun landingSound(motion: PlannedTileMotion, gameTime: Long): AnimationStep.PlaySound? = when (motion.kind) {
        TileMotionKind.DRAW, TileMotionKind.DROP -> sound(MahjongAnimationSounds.DRAW_TILE_LAND, DRAW_LAND_VOLUME, DRAW_LAND_PITCH, gameTime)
        TileMotionKind.FLIGHT -> if (motion.toRow.region == TileRegion.DISCARD) {
            sound(MahjongAnimationSounds.TILE_DISCARD_LAND, DISCARD_LAND_VOLUME, 1.0f, gameTime)
        } else {
            sound(MahjongAnimationSounds.TILE_MELD_LAND, MELD_LAND_VOLUME, 1.0f, gameTime)
        }
        TileMotionKind.PLACE, TileMotionKind.SLIDE, TileMotionKind.ARC, TileMotionKind.TURN, TileMotionKind.PASS -> null
    }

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

    /** 判斷兩條走道平行的誤差。 */
    private const val PARALLEL_EPSILON = 1e-6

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
