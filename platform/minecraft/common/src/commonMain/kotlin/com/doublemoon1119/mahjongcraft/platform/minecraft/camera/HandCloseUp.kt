package com.doublemoon1119.mahjongcraft.platform.minecraft.camera

import com.doublemoon1119.mahjongcraft.platform.minecraft.dice.DiceAnimationVector
import com.doublemoon1119.mahjongcraft.platform.minecraft.tile.placement.restingCenterHeight
import kotlin.math.PI
import kotlin.math.cos
import kotlin.math.max
import kotlin.math.min
import kotlin.math.sin
import kotlin.math.sqrt
import kotlin.math.tan

/**
 * 把自己的手牌整排移到鏡頭前面，看起來比留在桌上大，下緣對齊靠近自己的內側桌緣。
 *
 * - 手牌只移動，不改變大小與牌距。在畫面上的大小與牌桌的放大倍率無關，放大牌桌時手牌不會超出畫面。
 * - 手牌在畫面左右的中間。會蓋住自己的副露時往左讓開，剛好不蓋住為止。
 *
 * @property offset 整排手牌要移動多少。
 * @property right 整排立牌的中間在畫面的哪裡，以畫面中心為 0、左邊緣為 -1。
 * @property bottom 手牌的下緣在畫面的哪裡，以畫面中心為 0、上緣為 1、下緣為 -1。
 * @property top 手牌的上緣在畫面的哪裡。
 * @property standingRight 最右邊那張立牌的右側在畫面的哪裡，以畫面中心為 0、右邊緣為 1。
 * @property drawnLeft 摸牌位置的左側在畫面的哪裡，不論目前有沒有摸到的牌。
 */
data class HandCloseUp(
    val offset: DiceAnimationVector,
    val right: Double,
    val bottom: Double,
    val top: Double,
    val standingRight: Double,
    val drawnLeft: Double,
) {
    /**
     * 手牌不能蓋住的東西在畫面上的範圍。
     *
     * @property left 左緣，以畫面中心為 0、右邊緣為 1。
     * @property bottom 下緣，以畫面中心為 0、下邊緣為 -1。
     */
    data class Obstacle(val left: Double, val bottom: Double)

    /** 計算手牌位置的入口。 */
    companion object {
        /** 手牌看起來比留在桌上大多少倍。 */
        const val ENLARGEMENT: Double = 1.3

        /** 手牌佔畫面一半寬度的比例上限。張數多時放大得少一些，兩側留給其他資訊。 */
        const val MAXIMUM_HALF_WIDTH: Double = 0.68

        /** 手牌下緣在畫面最低的位置。內側桌緣更低或看不到時停在這裡。 */
        const val LOWEST_BOTTOM: Double = -0.9

        /** 手牌與副露之間在畫面上留多少空隙。 */
        const val OBSTACLE_GAP: Double = 0.015

        /** 手牌離鏡頭至少多遠，避免太靠近而被裁掉。 */
        private const val MINIMUM_DEPTH: Double = 0.4

        /**
         * 計算手牌要移到哪裡。
         *
         * @param shot 鏡頭要停的位置。
         * @param normalShot 沒有放大、也沒有被擋住時的鏡頭，決定手牌原本看起來多大。
         * @param row 整排手牌。
         * @param baseline 內側桌緣旁的桌面，手牌的下緣與它在畫面上同高。
         * @param obstacles 自己的副露等不能蓋住的牌。下緣高過手牌一半的排在前方，往旁邊讓也沒有用，不影響手牌。
         * @param aspect 畫面寬度除以高度。
         * @return 手牌的位置。
         */
        fun of(
            shot: CameraShot,
            normalShot: CameraShot,
            row: HandCloseUpRow,
            baseline: DiceAnimationVector,
            obstacles: List<Obstacle>,
            aspect: Double,
        ): HandCloseUp {
            val center = row.foot.copy(y = row.foot.y + restingCenterHeight(row.tiltDegrees.toFloat(), row.tileSize.height, row.tileSize.depth))
            val normal = 1 / (max(normalShot.depthOf(center.x, center.y, center.z), MINIMUM_DEPTH) * normalShot.halfHeightPerDepth)
            val fitting = MAXIMUM_HALF_WIDTH * aspect * 2 / row.width
            // 一格長的東西佔畫面一半高度的幾倍。
            val wanted = max(normal, min(normal * ENLARGEMENT, fitting))
            val depth = max(1 / (wanted * shot.halfHeightPerDepth), MINIMUM_DEPTH)
            val scale = 1 / (depth * shot.halfHeightPerDepth)

            val bottom = max(shot.screenPosition(baseline.x, baseline.y, baseline.z, aspect)?.second ?: LOWEST_BOTTOM, LOWEST_BOTTOM)
            val frontBottom = shot.relativeTo(center, row.corner(center, upward = -1, forward = 1))
            val up = bottom * (depth + frontBottom.depth) / depth - frontBottom.up * scale
            val top = listOf(-1, 1).maxOf { forward ->
                val corner = shot.relativeTo(center, row.corner(center, upward = 1, forward = forward))
                (up * depth + corner.up * scale * depth) / (depth + corner.depth)
            }

            val limit = obstacles.filter { it.bottom < (bottom + top) / 2 }.minOfOrNull { it.left - OBSTACLE_GAP } ?: 1.0
            val right = (limit - row.rightReach * scale / aspect).coerceIn(-MAXIMUM_HALF_WIDTH, 0.0)
            val direction = shot.directionThrough(right = right, up = up, aspect = aspect)
            val sideSlope = right * aspect * shot.halfHeightPerDepth
            val upSlope = up * shot.halfHeightPerDepth
            val distance = depth * sqrt(1 + sideSlope * sideSlope + upSlope * upSlope)
            val offset = DiceAnimationVector(
                x = shot.pose.x + direction.x * distance - center.x,
                y = shot.pose.y + direction.y * distance - center.y,
                z = shot.pose.z + direction.z * distance - center.z,
            )
            val upperEdge = row.corner(center, upward = 1, forward = 1)

            /** 牌面上緣離中間這麼遠的地方，在畫面的哪裡。 */
            fun screenRight(reach: Double): Double {
                val yaw = row.seatYaw * PI / 180
                val point = shot.screenPosition(
                    x = upperEdge.x + offset.x - cos(yaw) * reach,
                    y = upperEdge.y + offset.y,
                    z = upperEdge.z + offset.z - sin(yaw) * reach,
                    aspect = aspect,
                )
                return point?.first ?: right
            }
            return HandCloseUp(
                offset = offset,
                right = right,
                bottom = bottom,
                top = top,
                standingRight = screenRight(row.standingReach),
                drawnLeft = screenRight(row.drawnReach),
            )
        }

        /** 離鏡頭一格遠的地方，畫面一半的高度是幾格。 */
        private val CameraShot.halfHeightPerDepth: Double get() = tan(fovDegrees * PI / 360)

        /**
         * 整排中間那張牌傾斜後的一條邊。
         *
         * @receiver 整排手牌。
         * @param center 牌的中心。
         * @param upward 1 為上緣，-1 為下緣。
         * @param forward 1 為牌面這一側，-1 為牌背那一側。
         * @return 這條邊的中間。
         */
        private fun HandCloseUpRow.corner(center: DiceAnimationVector, upward: Int, forward: Int): DiceAnimationVector {
            val tilt = tiltDegrees * PI / 180
            val yaw = seatYaw * PI / 180
            val height = upward * tileSize.height / 2
            val depth = forward * tileSize.depth / 2
            val towardSeat = depth * cos(tilt) - height * sin(tilt)
            return DiceAnimationVector(
                x = center.x + sin(yaw) * towardSeat,
                y = center.y + height * cos(tilt) + depth * sin(tilt),
                z = center.z - cos(yaw) * towardSeat,
            )
        }

        /**
         * 從鏡頭看，一點比另一點高多少、遠多少。
         *
         * @receiver 鏡頭。
         * @param origin 比較的基準。
         * @param point 要比較的點。
         * @return 高度與深度的差。
         */
        private fun CameraShot.relativeTo(origin: DiceAnimationVector, point: DiceAnimationVector): Relative {
            val yaw = pose.yaw * PI / 180
            val pitch = pose.pitch * PI / 180
            val ahead = -sin(yaw) * (point.x - origin.x) + cos(yaw) * (point.z - origin.z)
            return Relative(
                up = ahead * sin(pitch) + (point.y - origin.y) * cos(pitch),
                depth = depthOf(point.x, point.y, point.z) - depthOf(origin.x, origin.y, origin.z),
            )
        }

        /**
         * 從鏡頭看的相對位置。
         *
         * @property up 往畫面上方的距離。
         * @property depth 往遠處的距離。
         */
        private data class Relative(val up: Double, val depth: Double)
    }
}
