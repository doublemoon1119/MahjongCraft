package com.doublemoon1119.mahjongcraft.platform.minecraft.camera

import kotlin.math.PI
import kotlin.math.atan
import kotlin.math.cos
import kotlin.math.max
import kotlin.math.sin
import kotlin.math.tan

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
        val used = availableDistance.coerceIn(MIN_DISTANCE, max(distance, MIN_DISTANCE))
        val yaw = seatYaw * PI / 180
        val back = area.front + used
        val halfFov = atan(HALF_FOV_TANGENT * distance / used).coerceAtMost(MAX_FOV * PI / 360)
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
        /** 被擋住而靠近時，視野最多放寬到多少度。 */
        private const val MAX_FOV: Double = 90.0

        /** 鏡頭離演出至少多遠。 */
        private const val MIN_DISTANCE: Double = 0.5

        /** 演出的邊緣佔畫面一半的比例，其餘留白。 */
        private const val COVERAGE: Double = 0.94

        /** 沒有東西擋住時視野一半的正切。 */
        private val HALF_FOV_TANGENT: Double = tan(TableCameraFraming.FOV * PI / 360)

        /**
         * 找出剛好看得到整個範圍的鏡頭。
         *
         * @param area 要完整看到的範圍。
         * @param aspect 畫面寬度除以高度。
         * @return 鏡頭離這個範圍多遠。
         */
        fun of(area: PresentationArea, aspect: Double): PresentationCameraFraming {
            val vertical = (area.top - area.bottom) / 2 / (HALF_FOV_TANGENT * COVERAGE)
            val horizontal = area.halfWidth / (HALF_FOV_TANGENT * COVERAGE * aspect)
            return PresentationCameraFraming(area = area, distance = max(vertical, horizontal))
        }
    }
}
