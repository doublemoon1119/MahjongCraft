package com.doublemoon1119.mahjongcraft.platform.minecraft.camera

import kotlin.math.PI
import kotlin.math.abs
import kotlin.math.atan
import kotlin.math.cos
import kotlin.math.max
import kotlin.math.sin
import kotlin.math.tan

/**
 * 看得到整張牌桌的鏡頭。
 *
 * 鏡頭對著桌面上的一點，從那一點往座位後上方退開一段距離。
 *
 * @property distance 鏡頭離所看的點多遠。
 * @property focusOffset 所看的點從桌子中心往鏡頭這一側移多少。
 * @property view 使用的角度與畫面比例。
 * @property pitchDegrees 往下看的角度。自己轉動過鏡頭時與 [view] 的不同。
 */
class TableCameraFraming private constructor(
    val distance: Double,
    val focusOffset: Double,
    val view: TableCameraView,
    private val pitchDegrees: Double,
) {
    /**
     * 換算成世界中的鏡頭。
     *
     * 後方有牆等東西擋住時以 [availableDistance] 指定能退多遠。鏡頭靠近的同時放寬視野，盡量看到同樣大的桌面。
     *
     * @param centerX 桌子中心的世界 X 座標。
     * @param tabletopY 桌面的世界 Y 座標。
     * @param centerZ 桌子中心的世界 Z 座標。
     * @param seatYaw 從座位面向桌子中心的 Minecraft 角度。
     * @param availableDistance 最多能離所看的點多遠。
     * @return 鏡頭的位置、方向與視野。
     */
    fun shot(
        centerX: Double,
        tabletopY: Double,
        centerZ: Double,
        seatYaw: Double,
        availableDistance: Double = distance,
    ): CameraShot {
        val used = availableDistance.coerceIn(MIN_DISTANCE, distance)
        val pitch = pitchDegrees.radians
        val back = focusOffset + used * cos(pitch)
        val halfFov = atan(HALF_FOV_TANGENT * distance / used).coerceAtMost(MAX_FOV.radians / 2)
        return CameraShot(
            pose = CameraPose(
                x = centerX + sin(seatYaw.radians) * back,
                y = tabletopY + used * sin(pitch),
                z = centerZ - cos(seatYaw.radians) * back,
                yaw = seatYaw,
                pitch = pitchDegrees,
            ),
            fovDegrees = halfFov * 2 * 180 / PI,
            focusDistance = used,
        )
    }

    /** 計算鏡頭的入口。 */
    companion object {
        /** 沒有東西擋住時的視野角度。比平常的第一人稱窄，桌子的遠近變形較小。 */
        const val FOV: Double = 40.0

        /** 被擋住而靠近時，視野最多放寬到多少度。 */
        internal const val MAX_FOV: Double = 90.0

        /** 鏡頭離所看的點至少多遠。 */
        internal const val MIN_DISTANCE: Double = 0.5

        /** 找距離時的最遠距離，足夠很窄的視窗也看得到整張桌子。 */
        private const val MAX_DISTANCE: Double = 40.0

        /** 桌子的邊緣佔畫面一半的比例，其餘留白。 */
        internal const val COVERAGE: Double = 0.94

        /** 桌子中心到桌邊的距離。 */
        private const val TABLE_HALF_SIZE: Double = 1.5

        /** 對面玩家立著的手牌所在的距離與高度，也要看得到。 */
        private const val FAR_HAND_DISTANCE: Double = 1.4

        /** 立著的手牌從中間到兩端的長度，張數多的規則也包含在內。 */
        private const val HAND_HALF_LENGTH: Double = 1.2

        /** 立著的手牌的高度。 */
        private const val HAND_HEIGHT: Double = 0.2

        /** 逐步逼近答案的次數，足以精確到肉眼看不出差別。 */
        private const val SEARCH_STEPS: Int = 40

        /** [FOV] 一半的正切。 */
        internal val HALF_FOV_TANGENT: Double = tan(FOV.radians / 2)

        /** 角度換算成弧度。 */
        private val Double.radians: Double get() = this * PI / 180

        /** 畫面要包含的點，以桌子中心為原點，z 往座位方向。 */
        private val POINTS: List<Point> = listOf(-TABLE_HALF_SIZE, TABLE_HALF_SIZE).flatMap { x ->
            listOf(
                Point(x, 0.0, TABLE_HALF_SIZE),
                Point(x, 0.0, -TABLE_HALF_SIZE),
                Point(x, HAND_HEIGHT, -FAR_HAND_DISTANCE),
            )
        }

        /**
         * 從轉動後的方向看時要包含的點：桌子的四個角，以及四家立著的手牌的兩端。
         *
         * @param yawDegrees 鏡頭朝向的水平角度。
         * @return 以桌子中心為原點，z 往鏡頭方向。
         */
        private fun turnedPoints(yawDegrees: Double): List<Point> {
            val turn = yawDegrees.radians
            val corners = listOf(-TABLE_HALF_SIZE, TABLE_HALF_SIZE).flatMap { x -> listOf(x to -TABLE_HALF_SIZE, x to TABLE_HALF_SIZE) }
            val hands = listOf(-FAR_HAND_DISTANCE, FAR_HAND_DISTANCE).flatMap { side ->
                listOf(-HAND_HALF_LENGTH, HAND_HALF_LENGTH).flatMap { along -> listOf(side to along, along to side) }
            }
            return (corners.map { it to 0.0 } + hands.map { it to HAND_HEIGHT }).map { (place, height) ->
                val (x, z) = place
                Point(x = x * cos(turn) - z * sin(turn), y = height, z = x * sin(turn) + z * cos(turn))
            }
        }

        /**
         * 找出看得到整張桌子的鏡頭，再依放大倍率靠近。
         *
         * 放大時自己這一側的桌邊留在畫面下方原來的位置，往外看不到的是桌子另一側。
         *
         * @param view 角度、放大倍率與畫面比例。
         * @param orbit 自己轉動過的鏡頭，代替 [view] 的角度。正對著一家時為 null。
         * @return 鏡頭離桌子多遠、看著哪裡。
         */
        fun of(view: TableCameraView, orbit: TableCameraOrbit? = null): TableCameraFraming {
            val pitch = orbit?.pitchDegrees ?: view.pitchDegrees
            val sight = Sight(aspect = view.aspect, pitch = pitch.radians, points = orbit?.let { turnedPoints(it.yawDegrees) } ?: POINTS)
            val fitted = search(MIN_DISTANCE * 4, MAX_DISTANCE) { distance -> extent(sight, distance, centered(sight, distance)).fits }
            val centered = centered(sight, fitted)
            if (view.zoom <= 1.0) {
                val distance = fitted / view.zoom
                return TableCameraFraming(distance = distance, focusOffset = centered(sight, distance), view = view, pitchDegrees = pitch)
            }
            val nearEdge = extent(sight, fitted, centered).bottom
            val distance = fitted / view.zoom
            val focus = search(-TABLE_HALF_SIZE, TABLE_HALF_SIZE) { offset -> extent(sight, distance, offset).bottom >= nearEdge }
            return TableCameraFraming(distance = distance, focusOffset = focus, view = view, pitchDegrees = pitch)
        }

        /**
         * 讓桌子在畫面中上下置中時，鏡頭該看的點。
         *
         * @param sight 角度、畫面比例與要看到的點。
         * @param distance 鏡頭離所看的點多遠。
         * @return 所看的點往鏡頭這一側移多少。
         */
        private fun centered(sight: Sight, distance: Double): Double = search(-TABLE_HALF_SIZE, TABLE_HALF_SIZE) { offset ->
            extent(sight, distance, offset).let { it.bottom + it.top >= 0 }
        }

        /**
         * 找出讓條件成立的最小數值。數值夠大之後條件必須一直成立。
         *
         * @param from 範圍的下限。
         * @param to 範圍的上限。
         * @param reached 數值是否已經夠大。
         * @return 條件剛好成立的數值。
         */
        private inline fun search(from: Double, to: Double, reached: (Double) -> Boolean): Double {
            var low = from
            var high = to
            repeat(SEARCH_STEPS) {
                val middle = (low + high) / 2
                if (reached(middle)) high = middle else low = middle
            }
            return high
        }

        /**
         * 桌子在畫面中佔的範圍。
         *
         * @param sight 角度、畫面比例與要看到的點。
         * @param distance 鏡頭離所看的點多遠。
         * @param focusOffset 所看的點往鏡頭這一側移多少。
         * @return 範圍，以畫面中心為 0、邊緣為 1。
         */
        private fun extent(sight: Sight, distance: Double, focusOffset: Double): Extent {
            val pitch = sight.pitch
            var bottom = Double.POSITIVE_INFINITY
            var top = Double.NEGATIVE_INFINITY
            var horizontal = 0.0
            sight.points.forEach { point ->
                val toward = point.z - focusOffset
                val depth = max(distance - toward * cos(pitch) - point.y * sin(pitch), MIN_DEPTH)
                val vertical = (point.y * cos(pitch) - toward * sin(pitch)) / (depth * HALF_FOV_TANGENT)
                bottom = minOf(bottom, vertical)
                top = maxOf(top, vertical)
                horizontal = max(horizontal, abs(point.x) / (depth * HALF_FOV_TANGENT * sight.aspect))
            }
            return Extent(bottom = bottom, top = top, horizontal = horizontal)
        }

        /** 計算時離鏡頭最近的深度，避免除以零。 */
        private const val MIN_DEPTH: Double = 0.01

        /**
         * 從哪裡看牌桌、要看到什麼。
         *
         * @property aspect 畫面寬度除以高度。
         * @property pitch 往下看的弧度。
         * @property points 要包含的點，以桌子中心為原點，z 往鏡頭方向。
         */
        private class Sight(val aspect: Double, val pitch: Double, val points: List<Point>)

        /**
         * 以桌子中心為原點的位置。
         *
         * @property x 往座位右手邊的距離。
         * @property y 高度。
         * @property z 往座位方向的距離。
         */
        private data class Point(val x: Double, val y: Double, val z: Double)

        /**
         * 桌子在畫面中佔的範圍，以畫面中心為 0、邊緣為 1。
         *
         * @property bottom 最下方。
         * @property top 最上方。
         * @property horizontal 離畫面中央最遠的水平距離。
         */
        private data class Extent(val bottom: Double, val top: Double, val horizontal: Double) {
            /** 桌子是否完整在畫面中，並留有邊距。 */
            val fits: Boolean get() = bottom >= -COVERAGE && top <= COVERAGE && horizontal <= COVERAGE
        }
    }
}
