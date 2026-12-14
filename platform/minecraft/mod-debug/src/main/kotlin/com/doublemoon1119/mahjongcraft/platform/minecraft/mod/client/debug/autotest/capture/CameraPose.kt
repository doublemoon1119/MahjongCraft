package com.doublemoon1119.mahjongcraft.platform.minecraft.mod.client.debug.autotest.capture

import kotlin.math.abs
import kotlin.math.max

/**
 * 鏡頭的位置與朝向。
 *
 * @property x 位置。
 * @property y 位置。
 * @property z 位置。
 * @property yaw 水平角度（度）。
 * @property pitch 俯仰角度（度）。
 */
internal data class CameraPose(val x: Double, val y: Double, val z: Double, val yaw: Float, val pitch: Float) {
    /**
     * @param other 另一個姿勢。
     * @return 位置各軸差都在 [POSITION_TOLERANCE] 格內、角度的環狀差都在 [ANGLE_TOLERANCE] 度內時為 true。
     */
    fun matches(other: CameraPose): Boolean = max(abs(x - other.x), max(abs(y - other.y), abs(z - other.z))) <= POSITION_TOLERANCE &&
        angleDistance(yaw, other.yaw) <= ANGLE_TOLERANCE &&
        angleDistance(pitch, other.pitch) <= ANGLE_TOLERANCE

    companion object {
        /** 位置的容許差（格）。 */
        const val POSITION_TOLERANCE = 1.0e-4

        /** 角度的容許差（度）。 */
        const val ANGLE_TOLERANCE = 1.0e-3f

        /** 一圈的角度。 */
        private const val FULL_TURN = 360f

        /**
         * @param a 角度（度）。
         * @param b 角度（度）。
         * @return 兩個角度在圓上的距離，0 到 180 度。
         */
        fun angleDistance(a: Float, b: Float): Float {
            val difference = ((a - b) % FULL_TURN + FULL_TURN) % FULL_TURN
            return minOf(difference, FULL_TURN - difference)
        }
    }
}
