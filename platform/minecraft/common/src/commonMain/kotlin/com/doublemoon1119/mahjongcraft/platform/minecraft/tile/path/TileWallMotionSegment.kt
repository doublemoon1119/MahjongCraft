package com.doublemoon1119.mahjongcraft.platform.minecraft.tile.path

import com.doublemoon1119.mahjongcraft.platform.minecraft.animation.AnimationStep
import com.doublemoon1119.mahjongcraft.platform.minecraft.tile.placement.MahjongTileWallPlacement
import com.doublemoon1119.mahjongcraft.platform.minecraft.tile.placement.shortestYawDeltaDegrees

/**
 * 一段由絕對起點移至絕對終點的確定性線性運動。
 *
 * @property start 本段畫面起點。
 * @property end 本段真實終點。
 * @property durationTicks 本段播放時間。
 */
data class TileWallMotionSegment(
    val start: MahjongTileWallPlacement,
    val end: MahjongTileWallPlacement,
    val durationTicks: Int,
) {
    init {
        require(durationTicks > 0) { "Wall motion segment duration must be positive" }
    }
}

/**
 * 轉成「先定位到終點，再從起點的位移播放」的動畫步驟。朝向從起點轉到終點。
 *
 * @param poseRotationDegrees 這段路徑維持的姿態旋轉角。
 * @return 先定位終點再由起點位移播放的步驟。
 */
fun TileWallMotionSegment.animationSteps(poseRotationDegrees: Float): List<AnimationStep<Nothing>> = listOf(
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
    ),
)
