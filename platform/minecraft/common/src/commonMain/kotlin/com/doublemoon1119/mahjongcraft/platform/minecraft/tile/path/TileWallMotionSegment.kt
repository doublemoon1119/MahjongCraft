package com.doublemoon1119.mahjongcraft.platform.minecraft.tile.path

import com.doublemoon1119.mahjongcraft.platform.minecraft.animation.AnimationStep
import com.doublemoon1119.mahjongcraft.platform.minecraft.animation.MotionSlide
import com.doublemoon1119.mahjongcraft.platform.minecraft.animation.MotionSlideCorner
import com.doublemoon1119.mahjongcraft.platform.minecraft.tile.placement.MahjongTileWallPlacement
import com.doublemoon1119.mahjongcraft.platform.minecraft.tile.placement.shortestYawDeltaDegrees
import kotlin.math.ceil
import kotlin.math.sqrt

/**
 * 一段由絕對起點移至絕對終點的確定性運動。水平移動時走 [MotionSlide]，途中的轉折點走圓角；原地升降時直上直下。
 *
 * @property start 本段畫面起點。
 * @property end 本段真實終點。
 * @property durationTicks 本段播放時間。
 * @property corners 途中依序經過的轉折點，朝向是轉過該角一半時的朝向。直線移動時為空清單。
 * @property cornerRadius 轉折點的圓角半徑，見 [MotionSlide.cornerRadius]。
 */
data class TileWallMotionSegment(
    val start: MahjongTileWallPlacement,
    val end: MahjongTileWallPlacement,
    val durationTicks: Int,
    val corners: List<MahjongTileWallPlacement> = emptyList(),
    val cornerRadius: Double = MotionSlide.DEFAULT_CORNER_RADIUS,
) {
    init {
        require(durationTicks > 0) { "Wall motion segment duration must be positive" }
    }

    companion object {
        /** 非零路徑段的最短播放時間，確保短距離整理仍能看清移動過程。 */
        private const val MIN_DURATION_TICKS = 3

        /** 換算時長時忽略的誤差，讓距離相同的牌不會因為浮點數誤差多出一個 tick。 */
        private const val DURATION_EPSILON = 1e-6

        /**
         * 建立一段按距離換算時長的路徑。距離沿著還沒改成圓角的折線計算，一起移動相同墩數的牌不論離轉角多遠，時長都相同。
         *
         * @param vertices 起點、各轉折點與終點，至少兩點。
         * @param ticksPerBlock 每移動一個世界方塊所需的 tick 數。
         * @param cornerRadius 轉折點的圓角半徑。
         * @return 含換算播放時長的路徑段。
         */
        fun along(
            vertices: List<MahjongTileWallPlacement>,
            ticksPerBlock: Double,
            cornerRadius: Double = MotionSlide.DEFAULT_CORNER_RADIUS,
        ): TileWallMotionSegment {
            val distance = vertices.zipWithNext { from, to ->
                val dx = to.x - from.x
                val dy = to.y - from.y
                val dz = to.z - from.z
                sqrt(dx * dx + dy * dy + dz * dz)
            }.sum()
            return TileWallMotionSegment(
                start = vertices.first(),
                end = vertices.last(),
                durationTicks = ceil(distance * ticksPerBlock - DURATION_EPSILON).toInt().coerceAtLeast(MIN_DURATION_TICKS),
                corners = vertices.subList(1, vertices.lastIndex),
                cornerRadius = cornerRadius,
            )
        }
    }
}

/**
 * 轉成「先定位到終點，再從起點的位移播放」的動畫步驟。朝向從起點轉到終點。
 *
 * @param poseRotationDegrees 這段路徑維持的姿態旋轉角。
 * @return 先定位終點再由起點位移播放的步驟。
 */
fun TileWallMotionSegment.animationSteps(poseRotationDegrees: Float): List<AnimationStep<Nothing>> {
    val vertical = corners.isEmpty() && start.x == end.x && start.z == end.z
    return listOf(
        AnimationStep.Teleport(end.x, end.y, end.z, end.yaw),
        AnimationStep.PlayMotion(
            durationTicks = durationTicks,
            arcHeight = 0.0,
            startOffsetX = start.x - end.x,
            startOffsetY = start.y - end.y,
            startOffsetZ = start.z - end.z,
            startPoseRotationDegrees = poseRotationDegrees,
            endPoseRotationDegrees = poseRotationDegrees,
            startYawOffsetDegrees = shortestYawDeltaDegrees(end.yaw, start.yaw),
            slide = if (vertical) {
                null
            } else {
                MotionSlide(
                    corners = corners.map { MotionSlideCorner(it.x - end.x, it.z - end.z, shortestYawDeltaDegrees(end.yaw, it.yaw)) },
                    cornerRadius = cornerRadius,
                )
            },
        ),
    )
}
