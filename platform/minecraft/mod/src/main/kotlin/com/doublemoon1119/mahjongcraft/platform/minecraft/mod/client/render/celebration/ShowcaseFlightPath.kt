package com.doublemoon1119.mahjongcraft.platform.minecraft.mod.client.render.celebration

import com.doublemoon1119.mahjongcraft.platform.minecraft.mod.client.render.celebration.ShowcaseTimelineCurves.easeOut
import com.doublemoon1119.mahjongcraft.platform.minecraft.mod.client.render.celebration.ShowcaseTimelineCurves.lerp
import com.doublemoon1119.mahjongcraft.platform.minecraft.mod.client.render.celebration.ShowcaseTimelineCurves.smoothStep
import com.doublemoon1119.mahjongcraft.platform.minecraft.mod.client.render.celebration.ShowcaseTimings.EXPLOSION_IMPACT_FRACTION
import com.doublemoon1119.mahjongcraft.platform.minecraft.mod.client.render.celebration.ShowcaseTimings.FLIGHT_START_TICK
import com.doublemoon1119.mahjongcraft.platform.minecraft.mod.client.render.celebration.ShowcaseTimings.FUSE_TICK
import com.doublemoon1119.mahjongcraft.platform.minecraft.mod.client.render.celebration.ShowcaseTimings.LIFT_HEIGHT
import com.doublemoon1119.mahjongcraft.platform.minecraft.mod.client.render.celebration.ShowcaseTimings.RETURN_DURATION_TICKS
import com.doublemoon1119.mahjongcraft.platform.minecraft.mod.client.render.celebration.ShowcaseTimings.SHOWCASE_HEIGHT
import com.doublemoon1119.mahjongcraft.platform.minecraft.mod.client.render.celebration.ShowcaseTimings.TNT_APPROACH_TICK
import com.doublemoon1119.mahjongcraft.platform.minecraft.mod.client.render.celebration.ShowcaseTimings.TNT_PLACEMENT_TICK
import com.doublemoon1119.mahjongcraft.platform.minecraft.mod.client.render.celebration.ShowcaseTimings.WINNING_PLACEMENT_FORWARD
import com.doublemoon1119.mahjongcraft.platform.minecraft.mod.client.render.celebration.ShowcaseTimings.WINNING_PLACEMENT_SIDE_OFFSET
import com.doublemoon1119.mahjongcraft.platform.minecraft.mod.client.render.celebration.ShowcaseTimings.WINNING_REJOIN_START_TICK
import com.doublemoon1119.mahjongcraft.platform.minecraft.mod.client.render.celebration.ShowcaseTimings.WINNING_RETREAT_END_TICK
import com.doublemoon1119.mahjongcraft.platform.minecraft.mod.client.render.celebration.ShowcaseTimings.WINNING_TILE_HEIGHT_OFFSET
import com.doublemoon1119.mahjongcraft.platform.minecraft.mod.entity.celebration.ShowcaseCardSnapshot
import com.doublemoon1119.mahjongcraft.platform.minecraft.mod.entity.celebration.WinCelebrationShowcaseEntity
import org.joml.Quaternionf
import org.joml.Vector3f
import kotlin.math.PI
import kotlin.math.cos
import kotlin.math.sin

/**
 * 展示牌飛行的路徑：起飛加速、繞行展示翼、放置 TNT 後退開，以及爆炸後彈開再回到展示位置。
 *
 * 所有位置都以展示實體為原點，並依 billboard 朝向換算到桌面水平方向。
 */
internal object ShowcaseFlightPath {
    /**
     * 由絕對時間與 seed 重建飛行位置，讓重載後的亂序飛行與拖尾仍保持一致。
     *
     * @param entity 提供演出 seed 的 showcase entity。
     * @param card 牌張的起始快照。
     * @param wingIndex 所屬翼索引。
     * @param startX 起始 X 座標。
     * @param startY 起始 Y 座標。
     * @param startZ 起始 Z 座標。
     * @param localTargetX 最終編隊目標 X 座標。
     * @param returnStart 開始歸位的 tick。
     * @param elapsed 要取樣的位置時間。
     * @param billboardRotation 面板朝向觀看者的旋轉。
     * @param winningTile 此牌是否為和牌張。
     * @return 該時間點的位置及飛行切線方向。
     */
    fun flightPose(
        entity: WinCelebrationShowcaseEntity,
        card: ShowcaseCardSnapshot,
        wingIndex: Int,
        startX: Double,
        startY: Double,
        startZ: Double,
        localTargetX: Double,
        returnStart: Double,
        elapsed: Double,
        billboardRotation: Quaternionf,
        winningTile: Boolean,
    ): FlightPose {
        val now = flightPosition(entity, card, wingIndex, startX, startY, startZ, localTargetX, returnStart, elapsed, billboardRotation, winningTile)
        val next = flightPosition(entity, card, wingIndex, startX, startY, startZ, localTargetX, returnStart, elapsed + 0.2, billboardRotation, winningTile)
        val velocity = Vector3f(next).sub(now)
        if (velocity.lengthSquared() < 0.000001f) velocity.set(0.0f, 0.0f, 1.0f)
        return FlightPose(now, velocity.normalize())
    }

    /**
     * 由演出 seed 與時間重建牌張在起飛、環繞、爆炸及歸位階段的位置。
     *
     * @param entity 提供演出 seed 的 showcase entity。
     * @param card 牌張的起始快照。
     * @param wingIndex 所屬翼索引。
     * @param startX 起始 X 座標。
     * @param startY 起始 Y 座標。
     * @param startZ 起始 Z 座標。
     * @param localTargetX 最終編隊目標 X 座標。
     * @param returnStart 開始歸位的 tick。
     * @param elapsed 要取樣的位置時間。
     * @param billboardRotation 面板朝向觀看者的旋轉。
     * @param winningTile 此牌是否為和牌張。
     * @return 指定時間的世界座標位置。
     */
    fun flightPosition(
        entity: WinCelebrationShowcaseEntity,
        card: ShowcaseCardSnapshot,
        wingIndex: Int,
        startX: Double,
        startY: Double,
        startZ: Double,
        localTargetX: Double,
        returnStart: Double,
        elapsed: Double,
        billboardRotation: Quaternionf,
        winningTile: Boolean,
    ): Vector3f {
        val target = horizontalRelative(localTargetX, SHOWCASE_HEIGHT + if (winningTile) WINNING_TILE_HEIGHT_OFFSET else 0.0, 0.0, billboardRotation)
        val seedA = seededUnit(entity.animationSeed, wingIndex * 211 + card.order * 71)
        val seedB = seededUnit(entity.animationSeed, wingIndex * 263 + card.order * 89)
        val start = Vector3f(startX.toFloat(), (startY + LIFT_HEIGHT).toFloat(), startZ.toFloat())
        val orbit = orbitPosition(entity, wingIndex, card.order, elapsed, billboardRotation, winningTile)
        val departure = initialDepartureDirection(startX, startZ, card.standYaw)
        if (elapsed < BOOST_END_TICK) {
            val progress = ((elapsed - FLIGHT_START_TICK) / (BOOST_END_TICK - FLIGHT_START_TICK)).coerceIn(0.0, 1.0)
            val fastStart = progress * (2.0 - BOOST_DECELERATION * progress) / (2.0 - BOOST_DECELERATION)
            return Vector3f(start)
                .add(Vector3f(departure).mul((fastStart * BOOST_DISTANCE).toFloat()))
                .add(0.0f, (fastStart * BOOST_RISE).toFloat(), 0.0f)
        }
        if (elapsed < ORBIT_ENTRY_END_TICK) {
            val progress = ((elapsed - BOOST_END_TICK) / (ORBIT_ENTRY_END_TICK - BOOST_END_TICK)).coerceIn(0.0, 1.0)
            val duration = ORBIT_ENTRY_END_TICK - BOOST_END_TICK
            val boostEnd = Vector3f(start).add(Vector3f(departure).mul(BOOST_DISTANCE.toFloat())).add(0.0f, BOOST_RISE.toFloat(), 0.0f)
            val orbitEntry = orbitPosition(entity, wingIndex, card.order, ORBIT_ENTRY_END_TICK, billboardRotation, winningTile)
            val orbitNext = orbitPosition(entity, wingIndex, card.order, ORBIT_ENTRY_END_TICK + 0.2, billboardRotation, winningTile)
            val startTangent = Vector3f(departure).mul((BOOST_END_FORWARD_VELOCITY * duration).toFloat())
                .add(0.0f, (BOOST_END_RISE_VELOCITY * duration).toFloat(), 0.0f)
            val endTangent = Vector3f(orbitNext).sub(orbitEntry).mul((duration / 0.2).toFloat())
            val curved = hermite(boostEnd, orbitEntry, startTangent, endTangent, progress)
            val envelope = sin(progress * PI)
            val right = horizontalRelative(1.0, 0.0, 0.0, billboardRotation)
            val forward = horizontalRelative(0.0, 0.0, 1.0, billboardRotation)
            val turningEnvelope = smoothStep((progress * 1.35).coerceIn(0.0, 1.0)) * envelope * envelope
            return curved.add(right.mul((sin(progress * PI * (1.2 + seedA * 0.5) + seedB * PI) * turningEnvelope * (0.20 + seedA * 0.22)).toFloat()))
                .add(forward.mul((cos(progress * PI * (1.1 + seedB * 0.35)) * turningEnvelope * 0.18).toFloat()))
                .add(0.0f, (turningEnvelope * (0.16 + seedB * 0.18)).toFloat(), 0.0f)
        }
        if (winningTile && elapsed in TNT_APPROACH_TICK..<WINNING_RETREAT_END_TICK) {
            val placementPose = horizontalRelative(-WINNING_PLACEMENT_SIDE_OFFSET, WINNING_PLACEMENT_HEIGHT, WINNING_PLACEMENT_FORWARD, billboardRotation)
            if (elapsed < TNT_PLACEMENT_TICK) {
                val approach = smoothStep(((elapsed - TNT_APPROACH_TICK) / (TNT_PLACEMENT_TICK - TNT_APPROACH_TICK)).coerceIn(0.0, 1.0))
                val approachOrigin = orbitPosition(entity, wingIndex, card.order, TNT_APPROACH_TICK, billboardRotation, true)
                return Vector3f(approachOrigin).lerp(placementPose, approach.toFloat()).add(0.0f, (sin(approach * PI) * 0.12).toFloat(), 0.0f)
            }
            if (elapsed < FUSE_TICK) return Vector3f(placementPose).add(0.0f, (sin(elapsed * 0.35) * 0.008).toFloat(), 0.0f)
            val recoilPose = horizontalRelative(-WINNING_PLACEMENT_SIDE_OFFSET, WINNING_PLACEMENT_HEIGHT + WINNING_RECOIL_RISE, WINNING_PLACEMENT_FORWARD + WINNING_RECOIL_DISTANCE, billboardRotation)
            if (elapsed < WINNING_REJOIN_START_TICK) {
                val recoil = easeOut(((elapsed - FUSE_TICK) / (WINNING_REJOIN_START_TICK - FUSE_TICK)).coerceIn(0.0, 1.0))
                return Vector3f(placementPose).lerp(recoilPose, recoil.toFloat())
            }
            val rejoin = ((elapsed - WINNING_REJOIN_START_TICK) / (WINNING_RETREAT_END_TICK - WINNING_REJOIN_START_TICK)).coerceIn(0.0, 1.0)
            val duration = WINNING_RETREAT_END_TICK - WINNING_REJOIN_START_TICK
            val orbitEntry = orbitPosition(entity, wingIndex, card.order, WINNING_RETREAT_END_TICK, billboardRotation, true)
            val orbitNext = orbitPosition(entity, wingIndex, card.order, WINNING_RETREAT_END_TICK + 0.2, billboardRotation, true)
            val endTangent = Vector3f(orbitNext).sub(orbitEntry).mul((duration / 0.2).toFloat())
            val curved = hermite(recoilPose, orbitEntry, Vector3f(), endTangent, rejoin)
            return curved.add(0.0f, (sin(rejoin * PI) * sin(rejoin * PI) * WINNING_REJOIN_ARC).toFloat(), 0.0f)
        }
        if (elapsed < returnStart) return orbit
        val returnProgress = smoothStep(((elapsed - returnStart) / RETURN_DURATION_TICKS).coerceIn(0.0, 1.0))
        val returnOrigin = orbitPosition(entity, wingIndex, card.order, returnStart, billboardRotation, winningTile)
        val radial = Vector3f(returnOrigin.x, 0.0f, returnOrigin.z)
        if (radial.lengthSquared() < 0.000001f) radial.set((seedA - 0.5).toFloat(), 0.0f, (seedB - 0.5).toFloat())
        radial.normalize()
        val blastDistance = EXPLOSION_CARD_PUSH_MIN + seedB * EXPLOSION_CARD_PUSH_VARIANCE
        val blastPoint = Vector3f(returnOrigin).add(Vector3f(radial).mul(blastDistance.toFloat())).add(0.0f, ((seedA - 0.35) * EXPLOSION_IMPACT_HEIGHT_VARIANCE).toFloat(), 0.0f)
        if (returnProgress < EXPLOSION_IMPACT_FRACTION) {
            val impact = easeOut(returnProgress / EXPLOSION_IMPACT_FRACTION)
            return Vector3f(returnOrigin).lerp(blastPoint, impact.toFloat())
        }
        val travel = smoothStep(((returnProgress - EXPLOSION_IMPACT_FRACTION) / (1.0 - EXPLOSION_IMPACT_FRACTION)).coerceIn(0.0, 1.0))
        val result = Vector3f(blastPoint).lerp(target, travel.toFloat())
        val arc = sin(travel * PI) * (EXPLOSION_CARD_ARC_MIN + seedA * EXPLOSION_CARD_ARC_VARIANCE)
        return result.add(0.0f, arc.toFloat(), 0.0f)
    }

    /**
     * 為指定牌張計算由 seed 決定的環繞軌道位置。
     *
     * @param entity 提供演出 seed 的 showcase entity。
     * @param wingIndex 所屬翼索引。
     * @param order 牌張在翼中的順序。
     * @param elapsed 演出已經過的 tick。
     * @param billboardRotation 面板朝向觀看者的旋轉。
     * @param winningTile 此牌是否為和牌張。
     * @return 該時間點的世界座標位置。
     */
    private fun orbitPosition(entity: WinCelebrationShowcaseEntity, wingIndex: Int, order: Int, elapsed: Double, billboardRotation: Quaternionf, winningTile: Boolean): Vector3f {
        val salt = wingIndex * 67 + order * 19 + if (winningTile) 701 else 0
        val wingCount = entity.wings.size.coerceAtLeast(1)
        val directionOffset = (seededUnit(entity.animationSeed, wingIndex * 137 + 29) * 3.0).toInt()
        val counterClockwise = if (winningTile) {
            (wingIndex + directionOffset) % 2 == 0
        } else {
            (order + wingIndex + directionOffset) % 3 == 0
        }
        val direction = if (counterClockwise) -1.0 else 1.0
        val phase = elapsed * ORBIT_SPEED * direction + seededUnit(entity.animationSeed, salt) * PI * 2.0 + wingIndex * PI * 2.0 / wingCount
        val directionLane = if (counterClockwise) 1.0 else 0.0
        val radius = 0.88 + wingIndex * 0.16 + directionLane * 0.13 + seededUnit(entity.animationSeed, salt + 11) * 0.22
        val heightLane = (order + wingIndex) % 3
        val height = 1.26 + wingIndex * 0.12 + directionLane * 0.09 + heightLane * 0.055 + sin(phase * 1.7) * 0.13
        val flattening = if (counterClockwise) 0.68 else 0.60
        return horizontalRelative(cos(phase) * radius, height, sin(phase) * radius * flattening, billboardRotation)
    }

    /**
     * 將面板局部水平座標依 camera billboard 的水平朝向轉成世界方向，保留指定高度且不受抬頭傾斜影響。
     *
     * @param localX 面板局部右方位移。
     * @param y 世界垂直座標。
     * @param localZ 面板局部前方位移。
     * @param billboardRotation 面板朝向觀看者的旋轉。
     * @return 對應的世界座標向量。
     */
    fun horizontalRelative(localX: Double, y: Double, localZ: Double, billboardRotation: Quaternionf): Vector3f {
        val right = Vector3f(1.0f, 0.0f, 0.0f).rotate(billboardRotation).setComponent(1, 0.0f)
        val forward = Vector3f(0.0f, 0.0f, 1.0f).rotate(billboardRotation).setComponent(1, 0.0f)
        if (right.lengthSquared() < 0.000001f) right.set(1.0f, 0.0f, 0.0f) else right.normalize()
        if (forward.lengthSquared() < 0.000001f) forward.set(0.0f, 0.0f, 1.0f) else forward.normalize()
        return right.mul(localX.toFloat()).add(forward.mul(localZ.toFloat())).add(0.0f, y.toFloat(), 0.0f)
    }

    /**
     * 計算牌張離開桌心的起始方向。通常沿桌心至自身的放射方向，位置退化時以原始 yaw 備援。
     *
     * @param startX 牌張起始 X 座標。
     * @param startZ 牌張起始 Z 座標。
     * @param startYaw 牌張起始 yaw 角度。
     * @return 正規化的水平離桌方向。
     */
    private fun initialDepartureDirection(startX: Double, startZ: Double, startYaw: Float): Vector3f {
        val direction = Vector3f(startX.toFloat(), 0.0f, startZ.toFloat())
        if (direction.lengthSquared() < 0.000001f) {
            val yaw = Math.toRadians(startYaw.toDouble())
            direction.set(-sin(yaw).toFloat(), 0.0f, cos(yaw).toFloat())
        }
        return direction.normalize()
    }

    /**
     * 飛行路徑在單一時刻的位置與前進方向。
     *
     * @property position 世界座標中的位置。
     * @property velocity 正規化後的飛行方向。
     */
    data class FlightPose(val position: Vector3f, val velocity: Vector3f)

    /**
     * 以端點與切線計算三次 Hermite 曲線位置。
     *
     * @param start 曲線起點。
     * @param end 曲線終點。
     * @param startTangent 起點切線向量。
     * @param endTangent 終點切線向量。
     * @param progress 曲線進度。
     * @return 曲線上的插值位置。
     */
    private fun hermite(start: Vector3f, end: Vector3f, startTangent: Vector3f, endTangent: Vector3f, progress: Double): Vector3f {
        val t = progress.toFloat()
        val t2 = t * t
        val t3 = t2 * t
        return Vector3f(start).mul(2f * t3 - 3f * t2 + 1f)
            .add(Vector3f(startTangent).mul(t3 - 2f * t2 + t))
            .add(Vector3f(end).mul(-2f * t3 + 3f * t2))
            .add(Vector3f(endTangent).mul(t3 - t2))
    }

    /**
     * 將 seed 與 salt 穩定映射到 0..1 的偽隨機數。
     *
     * @param seed 演出持久化 seed。
     * @param salt 該次取樣的整數偏移。
     * @return 介於 0 與 1 之間的穩定值。
     */
    fun seededUnit(seed: Long, salt: Int): Double = (((seed xor (salt.toLong() * -7046029254386353131L)) ushr 11) and 0xFFFF).toDouble() / 65535.0

    private const val BOOST_END_TICK = 66.0
    private const val BOOST_DISTANCE = 0.18
    private const val BOOST_RISE = 0.54
    private const val BOOST_DECELERATION = 0.8
    private const val BOOST_END_FORWARD_VELOCITY = 0.004285714285714286
    private const val BOOST_END_RISE_VELOCITY = 0.012857142857142857
    private const val ORBIT_ENTRY_END_TICK = 124.0
    private const val WINNING_RECOIL_DISTANCE = 0.18
    private const val WINNING_RECOIL_RISE = 0.06
    private const val WINNING_REJOIN_ARC = 0.14
    private const val WINNING_PLACEMENT_HEIGHT = 0.34
    private const val EXPLOSION_CARD_PUSH_MIN = 0.42
    private const val EXPLOSION_CARD_PUSH_VARIANCE = 0.48
    private const val EXPLOSION_CARD_ARC_MIN = 0.30
    private const val EXPLOSION_CARD_ARC_VARIANCE = 0.35
    private const val EXPLOSION_IMPACT_HEIGHT_VARIANCE = 0.25
    private const val ORBIT_SPEED = 0.065
}
