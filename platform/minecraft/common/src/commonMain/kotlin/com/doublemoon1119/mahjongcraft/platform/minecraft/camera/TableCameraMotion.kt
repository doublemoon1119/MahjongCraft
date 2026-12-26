package com.doublemoon1119.mahjongcraft.platform.minecraft.camera

import kotlin.math.PI
import kotlin.math.cos
import kotlin.math.floor
import kotlin.math.sin
import kotlin.time.Duration

/**
 * 讓鏡頭在玩家的視角與牌桌的鏡頭之間平順移動。
 *
 * - 有目標時從玩家的視角移到目標，沒有目標時移回玩家的視角。中途改變方向時從當下的位置與速度繼續。
 * - 目標改變時平順地移到新的目標，例如放大或換到另一個鏡頭。期間繞著所看的東西移動，不會從桌子上方直接穿過去。
 * - 停在牌桌的鏡頭期間繞了幾圈都不算，離開時走較短的方向。
 * - 移回玩家的視角時跟著玩家轉頭或走動，最後剛好停在玩家的視角。
 */
class TableCameraMotion {
    /** 牌桌鏡頭佔多少，0 為完全是玩家的視角，1 為完全是牌桌的鏡頭。 */
    private val weight = SmoothedValue(WEIGHT_RATE)

    /** 牌桌鏡頭所看的點的 X 座標。 */
    private val x = SmoothedValue(SHOT_RATE)

    /** 牌桌鏡頭所看的點的 Y 座標。 */
    private val y = SmoothedValue(SHOT_RATE)

    /** 牌桌鏡頭所看的點的 Z 座標。 */
    private val z = SmoothedValue(SHOT_RATE)

    /** 牌桌鏡頭離所看的點多遠。 */
    private val distance = SmoothedValue(SHOT_RATE)

    /** 牌桌鏡頭的水平角度，可以超過一圈。 */
    private val yaw = SmoothedValue(SHOT_RATE)

    /** 牌桌鏡頭的垂直角度。 */
    private val pitch = SmoothedValue(SHOT_RATE)

    /** 牌桌鏡頭的視野角度。 */
    private val fov = SmoothedValue(SHOT_RATE)

    /** 上一次玩家的視角轉到牌桌鏡頭要轉幾度，讓玩家轉頭超過半圈時不會突然改從另一邊轉。 */
    private var turn: Double? = null

    /** 鏡頭是否不在玩家的視角。 */
    var isActive: Boolean = false
        private set

    /** 離開玩家的視角多少，0 為完全是玩家的視角，1 為完全是牌桌的鏡頭。 */
    val progress: Double get() = if (isActive) weight.value.coerceIn(0.0, 1.0) else 0.0

    /**
     * 往目標前進一段時間。
     *
     * @param target 要停在哪裡。null 表示回到玩家的視角。
     * @param elapsed 離上一次多久。
     */
    fun advance(target: CameraShot?, elapsed: Duration) {
        if (target != null && !isActive) {
            start(target)
            return
        }
        if (!isActive) return
        weight.advance(if (target == null) 0.0 else 1.0, elapsed)
        if (target == null) {
            if (weight.value < FINISHED_WEIGHT) cut()
            return
        }
        val focus = pointAhead(target.pose, target.focusDistance)
        x.advance(focus.x, elapsed)
        y.advance(focus.y, elapsed)
        z.advance(focus.z, elapsed)
        distance.advance(target.focusDistance, elapsed)
        yaw.advance(yaw.value + shortestTurn(target.pose.yaw - yaw.value), elapsed)
        pitch.advance(target.pose.pitch, elapsed)
        fov.advance(target.fovDegrees, elapsed)
        // 完全停在牌桌的鏡頭時，玩家的視角不影響畫面，這時去掉繞過的整圈不會跳動。
        if (weight.value > SETTLED_WEIGHT) turn = turn?.let(::shortestTurn)
    }

    /** 立刻回到玩家的視角。 */
    fun cut() {
        isActive = false
        weight.snapTo(0.0)
        turn = null
    }

    /**
     * 這一刻的鏡頭。
     *
     * @param player 玩家的視角。
     * @return 鏡頭的位置與方向。不在移動也不在牌桌的鏡頭時就是玩家的視角。
     */
    fun blend(player: CameraPose): CameraPose {
        if (!isActive) return player
        val previous = turn
        val direct = yaw.value - player.yaw
        val difference = if (previous == null) shortestTurn(direct) else previous + shortestTurn(direct - previous)
        turn = difference
        val shot = pointAhead(CameraPose(x = x.value, y = y.value, z = z.value, yaw = yaw.value, pitch = pitch.value), -distance.value)
        return CameraPose(
            x = between(player.x, shot.x),
            y = between(player.y, shot.y),
            z = between(player.z, shot.z),
            yaw = player.yaw + difference * weight.value,
            pitch = between(player.pitch, pitch.value),
        )
    }

    /**
     * 這一刻的視野角度。
     *
     * @param player 玩家視角的視野角度。
     * @return 視野角度。
     */
    fun blendFov(player: Double): Double = if (isActive) between(player, fov.value) else player

    /** 從玩家的視角開始移到 [target]。 */
    private fun start(target: CameraShot) {
        isActive = true
        weight.snapTo(0.0)
        turn = null
        val focus = pointAhead(target.pose, target.focusDistance)
        x.snapTo(focus.x)
        y.snapTo(focus.y)
        z.snapTo(focus.z)
        distance.snapTo(target.focusDistance)
        yaw.snapTo(target.pose.yaw)
        pitch.snapTo(target.pose.pitch)
        fov.snapTo(target.fovDegrees)
    }

    /** [player] 與 [shot] 之間、依 [weight] 決定的數值。 */
    private fun between(player: Double, shot: Double): Double = player + (shot - player) * weight.value

    private companion object {
        /** 在玩家的視角與牌桌的鏡頭之間移動的快慢。 */
        const val WEIGHT_RATE: Double = 8.0

        /** 牌桌的鏡頭移到新目標的快慢。 */
        const val SHOT_RATE: Double = 9.0

        /** 牌桌鏡頭剩下不到這個比例時，和玩家的視角已經看不出差別。 */
        const val FINISHED_WEIGHT: Double = 0.0005

        /** 牌桌鏡頭佔到這個比例時，和玩家的視角已經沒有關係。 */
        const val SETTLED_WEIGHT: Double = 0.9999

        /** 轉一圈的角度。 */
        const val FULL_TURN: Double = 360.0

        /**
         * 往正前方移動，方向不變。
         *
         * @param pose 起點與方向。
         * @param distance 往前多遠，負數為往後。
         * @return 移動後的位置，方向與 [pose] 相同。
         */
        fun pointAhead(pose: CameraPose, distance: Double): CameraPose {
            val yaw = pose.yaw * PI / 180
            val pitch = pose.pitch * PI / 180
            return pose.copy(
                x = pose.x - sin(yaw) * cos(pitch) * distance,
                y = pose.y - sin(pitch) * distance,
                z = pose.z + cos(yaw) * cos(pitch) * distance,
            )
        }

        /**
         * 把轉的角度換成方向相同、不超過半圈的角度。
         *
         * @param degrees 角度。
         * @return 介於 -180 與 180 之間的角度。
         */
        fun shortestTurn(degrees: Double): Double = degrees - FULL_TURN * floor(degrees / FULL_TURN + 0.5)
    }
}
