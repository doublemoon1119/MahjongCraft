package com.doublemoon1119.mahjongcraft.platform.minecraft.tile.placement

import com.doublemoon1119.mahjongcraft.platform.minecraft.api.tile.v0.MahjongTileSize
import com.doublemoon1119.mahjongcraft.platform.minecraft.dice.DiceAnimationVector
import kotlin.math.PI
import kotlin.math.abs
import kotlin.math.cos
import kotlin.math.sin

/**
 * 平放在桌面上的牌面圖案，大小與牌面相同。
 *
 * @property center 圖案中心的世界座標，高度為桌面。
 * @property yawDegrees 牌的朝向。圖案的上緣朝著牌背的方向，與這一家的捨牌相同。
 * @property opacity 不透明度，0 為看不到，1 為完全顯示。
 */
data class TileFaceProjection(val center: DiceAnimationVector, val yawDegrees: Float, val opacity: Float)

/**
 * 立著的手牌投影在桌面上的牌面，位於牌背前方緊鄰的位置。
 *
 * 牌離桌面越高或越接近平放，投影越淡。抬起一個牌高或完全平放時看不到。
 *
 * @param size 牌的大小。
 * @param tableY 桌面的高度。
 * @return 投影的位置與濃淡。
 */
fun TileDisplayTransform.projectedFace(size: MahjongTileSize, tableY: Double): TileFaceProjection {
    val yaw = yawDegrees * PI / 180
    val distance = size.depth / 2 + size.padding + size.height / 2
    val upright = 1.0 - abs(poseDegrees) / FLAT_DEGREES
    val lowered = 1.0 - (position.y - tableY) / size.height
    return TileFaceProjection(
        center = DiceAnimationVector(x = position.x + sin(yaw) * distance, y = tableY, z = position.z - cos(yaw) * distance),
        yawDegrees = yawDegrees,
        opacity = (upright.coerceIn(0.0, 1.0) * lowered.coerceIn(0.0, 1.0)).toFloat(),
    )
}

/** 牌完全平放時的翻轉角。 */
private const val FLAT_DEGREES: Double = 90.0
