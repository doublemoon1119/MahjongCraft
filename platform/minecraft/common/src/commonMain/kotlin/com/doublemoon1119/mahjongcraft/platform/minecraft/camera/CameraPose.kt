package com.doublemoon1119.mahjongcraft.platform.minecraft.camera

/**
 * 鏡頭在世界中的位置與方向。
 *
 * @property x 世界 X 座標。
 * @property y 世界 Y 座標。
 * @property z 世界 Z 座標。
 * @property yaw 水平方向的角度，0 度朝南、90 度朝西，與 Minecraft 相同。
 * @property pitch 垂直方向的角度，往下看為正。
 */
data class CameraPose(
    val x: Double,
    val y: Double,
    val z: Double,
    val yaw: Double,
    val pitch: Double,
)
