package com.doublemoon1119.mahjongcraft.platform.minecraft.camera

import com.doublemoon1119.mahjongcraft.platform.minecraft.dice.DiceAnimationVector
import kotlin.math.PI
import kotlin.math.cos
import kotlin.math.min
import kotlin.math.sin
import kotlin.math.tan

/**
 * 把面板固定在畫面正中央：放在鏡頭正前方很近的地方、與畫面平行，大小只與視窗有關。
 *
 * @property origin 面板原點的世界座標。
 * @property scale 面板一個座標單位的世界長度。
 */
data class ScreenPanelFraming(val origin: DiceAnimationVector, val scale: Double) {
    /** 計算面板位置的入口。 */
    companion object {
        /** 面板離鏡頭多遠。很近才不會被牌桌旁的東西擋住。 */
        private const val DEPTH: Double = 0.5

        /** 面板寬與高最多佔畫面的比例，四周留給牌桌。 */
        const val COVERAGE: Double = 0.85

        /** 畫面高度至少容納幾個座標單位。內容少的面板維持這個大小，不會放得太大。 */
        const val MINIMUM_SCREEN_HEIGHT: Double = 240.0

        /**
         * 面板所在的距離，整個畫面有多高。
         *
         * @param shot 目前的鏡頭。
         * @return 世界中的高度。
         */
        fun screenHeight(shot: CameraShot): Double = 2 * DEPTH * tan(shot.fovDegrees * PI / 360)

        /**
         * 計算面板的位置與大小。
         *
         * @param shot 目前的鏡頭。
         * @param aspect 畫面寬度除以高度。
         * @param halfWidth 面板從原點到左右兩側的距離，以面板座標表示。
         * @param top 面板上緣，往下為正。
         * @param bottom 面板下緣，往下為正。
         * @return 面板的位置與大小。
         */
        fun of(shot: CameraShot, aspect: Double, halfWidth: Double, top: Double, bottom: Double): ScreenPanelFraming {
            val screenHeight = screenHeight(shot)
            val fitting = min(screenHeight / (bottom - top), screenHeight * aspect / (halfWidth * 2)) * COVERAGE
            val scale = min(fitting, screenHeight / MINIMUM_SCREEN_HEIGHT)
            val yaw = shot.pose.yaw * PI / 180
            val pitch = shot.pose.pitch * PI / 180
            val raised = (top + bottom) / 2 * scale
            return ScreenPanelFraming(
                origin = DiceAnimationVector(
                    x = shot.pose.x - sin(yaw) * (cos(pitch) * DEPTH + sin(pitch) * raised),
                    y = shot.pose.y - sin(pitch) * DEPTH + cos(pitch) * raised,
                    z = shot.pose.z + cos(yaw) * (cos(pitch) * DEPTH + sin(pitch) * raised),
                ),
                scale = scale,
            )
        }
    }
}
