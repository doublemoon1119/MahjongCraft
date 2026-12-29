package com.doublemoon1119.mahjongcraft.platform.minecraft.tile.motion

import com.doublemoon1119.mahjongcraft.platform.minecraft.dice.DiceAnimationVector
import com.doublemoon1119.mahjongcraft.platform.minecraft.tile.placement.TileDisplayTransform
import com.doublemoon1119.mahjongcraft.platform.minecraft.tile.placement.TileLean

/**
 * renderer 在指定時間需要套用的視覺位移與姿態旋轉角。
 *
 * @property offset 相對 entity 最終位置的視覺位移。
 * @property poseRotationDegrees 內插後的姿態旋轉角，取代靜態的 `tilePose.rotationDegrees`。
 * @property yawOffsetDegrees 畫面目前相對 entity 真實終點 yaw 的角差。
 * @property progress 限制在 `0～1` 的動畫進度。
 * @property completed 動畫是否已完成。
 * @property lean 往前進方向的傾斜。沒有傾斜時為 [TileLean.NONE]。
 */
data class TileMotionAnimationFrame(
    val offset: DiceAnimationVector,
    val poseRotationDegrees: Float,
    val yawOffsetDegrees: Float,
    val progress: Double,
    val completed: Boolean,
    val lean: TileLean = TileLean.NONE,
) {
    /**
     * 套用在終點上，得到這一刻的位置與姿態。
     *
     * @param target 動畫的終點。
     * @return 這一刻的位置與姿態。
     */
    fun appliedTo(target: TileDisplayTransform): TileDisplayTransform = TileDisplayTransform(
        position = DiceAnimationVector(
            x = target.position.x + offset.x,
            y = target.position.y + offset.y,
            z = target.position.z + offset.z,
        ),
        yawDegrees = target.yawDegrees + yawOffsetDegrees,
        poseDegrees = poseRotationDegrees,
        lean = lean,
    )
}
