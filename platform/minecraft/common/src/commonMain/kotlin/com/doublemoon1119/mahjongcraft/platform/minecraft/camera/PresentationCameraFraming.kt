package com.doublemoon1119.mahjongcraft.platform.minecraft.camera

import kotlin.math.PI
import kotlin.math.atan
import kotlin.math.cos
import kotlin.math.max
import kotlin.math.sin

/**
 * 從座位這一側水平看著牌桌上方演出的鏡頭，停住不動。
 *
 * @property area 要完整看到的範圍。
 * @property distance 鏡頭離這個範圍多遠。
 */
class PresentationCameraFraming private constructor(val area: PresentationArea, val distance: Double) {
    /**
     * 換算成世界中的鏡頭。
     *
     * 後方有牆等東西擋住時以 [availableDistance] 指定能退多遠。鏡頭靠近的同時放寬視野，盡量看到同樣大的範圍。
     *
     * @param centerX 桌子中心的世界 X 座標。
     * @param tabletopY 桌面的世界 Y 座標。
     * @param centerZ 桌子中心的世界 Z 座標。
     * @param seatYaw 從座位面向桌子中心的 Minecraft 角度。
     * @param availableDistance 最多能離這個範圍多遠。
     * @return 鏡頭的位置、方向與視野。
     */
    fun shot(
        centerX: Double,
        tabletopY: Double,
        centerZ: Double,
        seatYaw: Double,
        availableDistance: Double = distance,
    ): CameraShot {
        val used = availableDistance.coerceIn(TableCameraFraming.MIN_DISTANCE, max(distance, TableCameraFraming.MIN_DISTANCE))
        val yaw = seatYaw * PI / 180
        val back = area.front + used
        val halfFov = atan(TableCameraFraming.HALF_FOV_TANGENT * distance / used).coerceAtMost(TableCameraFraming.MAX_FOV * PI / 360)
        return CameraShot(
            pose = CameraPose(
                x = centerX + sin(yaw) * back,
                y = tabletopY + (area.bottom + area.top) / 2,
                z = centerZ - cos(yaw) * back,
                yaw = seatYaw,
                pitch = 0.0,
            ),
            fovDegrees = halfFov * 2 * 180 / PI,
            focusDistance = used,
        )
    }

    /** 計算鏡頭的入口。 */
    companion object {
        /**
         * 找出剛好看得到整個範圍的鏡頭。
         *
         * @param area 要完整看到的範圍。
         * @param aspect 畫面寬度除以高度。
         * @return 鏡頭離這個範圍多遠。
         */
        fun of(area: PresentationArea, aspect: Double): PresentationCameraFraming {
            val vertical = (area.top - area.bottom) / 2 / (TableCameraFraming.HALF_FOV_TANGENT * TableCameraFraming.COVERAGE)
            val horizontal = area.halfWidth / (TableCameraFraming.HALF_FOV_TANGENT * TableCameraFraming.COVERAGE * aspect)
            return PresentationCameraFraming(area = area, distance = max(vertical, horizontal))
        }
    }
}
