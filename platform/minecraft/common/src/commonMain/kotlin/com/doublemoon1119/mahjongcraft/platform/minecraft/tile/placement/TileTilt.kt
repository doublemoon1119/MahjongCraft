package com.doublemoon1119.mahjongcraft.platform.minecraft.tile.placement

import com.doublemoon1119.mahjongcraft.platform.minecraft.api.tile.v0.MahjongTileSize
import com.doublemoon1119.mahjongcraft.platform.minecraft.dice.DiceAnimationVector
import kotlin.math.PI
import kotlin.math.abs
import kotlin.math.cos
import kotlin.math.sin

/** 牌完全躺平時的翻轉角。 */
private const val FLAT_DEGREES: Float = 90.0f

/**
 * 讓立著的牌往後傾斜，牌面朝上一些。
 *
 * - 直立的牌剛好傾斜 [degrees]，越接近躺平傾斜得越少，躺平的牌不變。立起或放倒的途中因此保持連續，不會跳一下。
 * - 移動途中往前進方向的傾斜改在牌面上轉，不會讓牌的一角離開牌面。
 *
 * @param degrees 直立的牌要傾斜的角度，0 為不傾斜。
 * @return 傾斜後的位置與姿態。
 */
fun TileDisplayTransform.tilted(degrees: Float): TileDisplayTransform {
    val upright = (1.0f - abs(poseDegrees) / FLAT_DEGREES).coerceAtLeast(0.0f)
    return if (degrees == 0.0f || upright == 0.0f) {
        this
    } else {
        copy(poseDegrees = poseDegrees + degrees * upright, lean = lean.tilted(yawDegrees = yawDegrees, degrees = degrees * upright))
    }
}

/**
 * 讓牌在原地翻轉到牌面朝上平放。
 *
 * @param weight 翻轉多少，0 為不變，1 為完全平放。
 * @return 翻轉後的姿態，位置不變。
 */
fun TileDisplayTransform.laidFaceUp(weight: Double): TileDisplayTransform = copy(
    poseDegrees = (poseDegrees + (FLAT_DEGREES - poseDegrees) * weight).toFloat(),
    lean = lean.copy(degrees = (lean.degrees * (1 - weight)).toFloat()),
)

/**
 * 讓傾斜的旋轉軸跟著牌面往後傾斜。
 *
 * @param yawDegrees 牌的朝向。
 * @param degrees 牌面往後傾斜的角度。
 * @return 旋轉軸傾斜後的角度，倒的程度不變。
 */
private fun TileLean.tilted(yawDegrees: Float, degrees: Float): TileLean {
    if (this.degrees == 0.0f) return this
    val tilt = degrees * PI / 180
    val yaw = yawDegrees * PI / 180
    // 牌的背後方向。軸在這個方向上的部分隨牌面轉動，沿著牌寬的部分不變。
    val backwardX = sin(yaw)
    val backwardZ = -cos(yaw)
    val backward = axisX * backwardX + axisZ * backwardZ
    return copy(
        axisX = axisX + backwardX * backward * (cos(tilt) - 1),
        axisY = -backward * sin(tilt),
        axisZ = axisZ + backwardZ * backward * (cos(tilt) - 1),
    )
}

/**
 * 把垂直抬起的高度改成沿著往後傾斜的牌面移動，離手牌多遠不變。
 *
 * @param restingY 手牌停好時的高度。
 * @param degrees 牌面往後傾斜的角度。
 * @param weight 改變多少，0 為維持垂直，1 為完全沿著牌面。
 * @return 改變後的位置，姿態不變。沒有抬起時不變。
 */
fun TileDisplayTransform.liftedAlongFace(restingY: Double, degrees: Double, weight: Double): TileDisplayTransform {
    val lift = (position.y - restingY) * weight
    return if (lift <= 0.0) this else copy(position = position.copy(y = position.y - lift)).raisedAlongFace(degrees, lift)
}

/**
 * 沿著往後傾斜的牌面往上移動，移動時不會穿過排在旁邊、傾斜角度相同的牌。
 *
 * @param degrees 牌面往後傾斜的角度。
 * @param distance 移動的距離。
 * @return 移動後的位置，姿態不變。
 */
fun TileDisplayTransform.raisedAlongFace(degrees: Double, distance: Double): TileDisplayTransform {
    val tilt = degrees * PI / 180
    val yaw = yawDegrees * PI / 180
    val backward = sin(tilt) * distance
    return copy(
        position = DiceAnimationVector(
            x = position.x + sin(yaw) * backward,
            y = position.y + cos(tilt) * distance,
            z = position.z - cos(yaw) * backward,
        ),
    )
}

/**
 * 往牌面朝著的方向移動，從同一排的牌之間移出來。
 *
 * @param distance 移動的距離。
 * @return 移動後的位置，姿態不變。
 */
fun TileDisplayTransform.pulledOut(distance: Double): TileDisplayTransform {
    val tilt = poseDegrees * PI / 180
    val yaw = yawDegrees * PI / 180
    return copy(
        position = DiceAnimationVector(
            x = position.x - sin(yaw) * cos(tilt) * distance,
            y = position.y + sin(tilt) * distance,
            z = position.z + cos(yaw) * cos(tilt) * distance,
        ),
    )
}

/**
 * 牌翻轉到任意角度、最低處剛好碰到桌面時，牌的中心離桌面多高。
 *
 * @param poseDegrees 牌的翻轉角，0 為直立。
 * @param height 牌的高度。
 * @param depth 牌的厚度。
 * @return 中心的高度。
 */
fun restingCenterHeight(poseDegrees: Float, height: Double, depth: Double): Double {
    val angle = poseDegrees * PI / 180
    return abs(cos(angle)) * height / 2 + abs(sin(angle)) * depth / 2
}

/**
 * 一條線從 [start] 到 [end] 最先在哪裡碰到這張牌。範圍貼著牌的六個面，相鄰而傾斜的牌不會重疊。
 *
 * @param size 牌的大小。
 * @param start 線的起點，世界座標。
 * @param end 線的終點，世界座標。
 * @return 碰到的位置，0 為起點、1 為終點。沒有碰到時為 null。
 */
fun TileDisplayTransform.hitProgress(size: MahjongTileSize, start: DiceAnimationVector, end: DiceAnimationVector): Double? {
    val center = DiceAnimationVector(position.x, position.y + restingCenterHeight(poseDegrees, size.height, size.depth), position.z)
    val from = toTileAxes(start.x - center.x, start.y - center.y, start.z - center.z)
    val along = toTileAxes(end.x - start.x, end.y - start.y, end.z - start.z)
    val halves = listOf(size.width / 2, size.height / 2, size.depth / 2)
    var entering = 0.0
    var leaving = 1.0
    listOf(from.x to along.x, from.y to along.y, from.z to along.z).zip(halves).forEach { (axis, half) ->
        val (origin, direction) = axis
        if (abs(direction) < PARALLEL_LIMIT) {
            if (abs(origin) > half) return null
        } else {
            val first = (-half - origin) / direction
            val second = (half - origin) / direction
            entering = maxOf(entering, minOf(first, second))
            leaving = minOf(leaving, maxOf(first, second))
        }
    }
    return entering.takeIf { it <= leaving }
}

/**
 * 把世界中的方向換成以牌為準的方向：X 為牌寬、Y 為牌高、Z 為牌厚。
 *
 * @param x 世界 X 分量。
 * @param y 世界 Y 分量。
 * @param z 世界 Z 分量。
 * @return 以牌為準的方向。
 */
private fun TileDisplayTransform.toTileAxes(x: Double, y: Double, z: Double): DiceAnimationVector {
    // 牌的模型轉半圈後才朝向 yawDegrees，與繪製時相同。
    val turn = (180.0 - yawDegrees) * PI / 180
    val sideways = x * cos(turn) - z * sin(turn)
    val outward = x * sin(turn) + z * cos(turn)
    val pose = poseDegrees * PI / 180
    return DiceAnimationVector(
        x = sideways,
        y = y * cos(pose) + outward * sin(pose),
        z = -y * sin(pose) + outward * cos(pose),
    )
}

/** 線在某個方向上幾乎不移動時，視為與那兩個面平行。 */
private const val PARALLEL_LIMIT: Double = 1e-12
