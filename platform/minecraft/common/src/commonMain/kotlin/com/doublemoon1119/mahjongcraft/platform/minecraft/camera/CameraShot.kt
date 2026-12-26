package com.doublemoon1119.mahjongcraft.platform.minecraft.camera

import kotlin.math.PI
import kotlin.math.cos
import kotlin.math.sin
import kotlin.math.sqrt
import kotlin.math.tan

/**
 * 鏡頭要停在哪裡、看到多大的範圍。
 *
 * @property pose 鏡頭的位置與方向。
 * @property fovDegrees 垂直方向的視野角度。
 * @property focusDistance 鏡頭正前方多遠是要看的東西。換到另一個鏡頭時繞著它移動，畫面中央一直對著牌桌。0 為直接移動鏡頭。
 */
data class CameraShot(val pose: CameraPose, val fovDegrees: Double, val focusDistance: Double = 0.0) {
    /**
     * 從鏡頭穿過畫面上某一點的方向，用來判斷游標指著什麼。
     *
     * @param right 畫面上的水平位置，左邊緣為 -1、右邊緣為 1。
     * @param up 畫面上的垂直位置，下邊緣為 -1、上邊緣為 1。
     * @param aspect 畫面寬度除以高度。
     * @return 世界中的方向。
     */
    fun directionThrough(right: Double, up: Double, aspect: Double): CameraDirection {
        val yaw = pose.yaw * PI / 180
        val pitch = pose.pitch * PI / 180
        val scale = tan(fovDegrees * PI / 360)
        val sideways = right * scale * aspect
        val upward = up * scale
        val ahead = cos(pitch) + upward * sin(pitch)
        val x = -sin(yaw) * ahead - cos(yaw) * sideways
        val y = -sin(pitch) + upward * cos(pitch)
        val z = cos(yaw) * ahead - sin(yaw) * sideways
        val length = sqrt(x * x + y * y + z * z)
        return CameraDirection(x / length, y / length, z / length)
    }

    /**
     * 世界中的一點在畫面上的位置，與 [directionThrough] 相反。
     *
     * @param x 世界 X 座標。
     * @param y 世界 Y 座標。
     * @param z 世界 Z 座標。
     * @param aspect 畫面寬度除以高度。
     * @return 水平與垂直位置，以畫面中心為 0、右與上的邊緣為 1，可以超出畫面。在鏡頭後方時為 null。
     */
    fun screenPosition(x: Double, y: Double, z: Double, aspect: Double): Pair<Double, Double>? {
        val yaw = pose.yaw * PI / 180
        val pitch = pose.pitch * PI / 180
        val dx = x - pose.x
        val dy = y - pose.y
        val dz = z - pose.z
        val ahead = -sin(yaw) * dx + cos(yaw) * dz
        val depth = depthOf(x, y, z)
        if (depth <= 0.0) return null
        val scale = depth * tan(fovDegrees * PI / 360)
        return (-cos(yaw) * dx - sin(yaw) * dz) / (scale * aspect) to (ahead * sin(pitch) + dy * cos(pitch)) / scale
    }

    /**
     * 世界中的一點在鏡頭前方多遠，只計算鏡頭朝向的方向。
     *
     * @param x 世界 X 座標。
     * @param y 世界 Y 座標。
     * @param z 世界 Z 座標。
     * @return 距離，在鏡頭後方時為負數。
     */
    fun depthOf(x: Double, y: Double, z: Double): Double {
        val yaw = pose.yaw * PI / 180
        val pitch = pose.pitch * PI / 180
        val ahead = -sin(yaw) * (x - pose.x) + cos(yaw) * (z - pose.z)
        return ahead * cos(pitch) - (y - pose.y) * sin(pitch)
    }
}
