package com.doublemoon1119.mahjongcraft.platform.minecraft.mousemode

import com.doublemoon1119.mahjongcraft.platform.minecraft.dice.DiceAnimationVector
import kotlin.math.max
import kotlin.math.min

/**
 * 判斷站在牌桌旁邊的人是否擋住鏡頭看牌桌。
 *
 * 把身體高於桌面的部分從鏡頭投影到桌面的高度，投影碰到桌上放牌的範圍才算擋住。
 *
 * @property centerX 桌子中心的世界 X 座標。
 * @property tabletopY 桌面的世界 Y 座標。
 * @property centerZ 桌子中心的世界 Z 座標。
 */
class TableSightline(private val centerX: Double, private val tabletopY: Double, private val centerZ: Double) {
    /**
     * 一個人的身體佔的範圍，水平方向是正方形。
     *
     * @property x 中心的世界 X 座標。
     * @property z 中心的世界 Z 座標。
     * @property halfWidth 寬度的一半。
     * @property bottomY 腳底的世界 Y 座標。
     * @property topY 頭頂的世界 Y 座標。
     */
    data class Body(val x: Double, val z: Double, val halfWidth: Double, val bottomY: Double, val topY: Double)

    /**
     * 這個人是否擋住牌桌。
     *
     * @param eye 鏡頭的世界座標。
     * @param body 身體的範圍。
     * @return 擋住時為 true。在鏡頭後面、旁邊或牌桌另一側的人不會擋住。
     */
    fun isBlockedBy(eye: DiceAnimationVector, body: Body): Boolean {
        val bottom = max(body.bottomY, tabletopY)
        // 和鏡頭一樣高的地方投影到無限遠，只算到鏡頭下方。
        val top = min(body.topY, eye.y - EYE_MARGIN)
        if (bottom >= top) return false
        val lower = shadow(eye, body, bottom)
        val upper = shadow(eye, body, top)
        val shadows = lower + upper
        // 兩個正方形的邊都與座標軸平行，連起來的外框只會再多出對應角落的連線。
        val axes = listOf(1.0 to 0.0, 0.0 to 1.0) + lower.zip(upper) { from, to -> to.second - from.second to from.first - to.first }
        return axes.all { (axisX, axisZ) ->
            val shadow = shadows.map { (x, z) -> x * axisX + z * axisZ }
            val table = TABLE_CORNERS.map { (x, z) -> (centerX + x) * axisX + (centerZ + z) * axisZ }
            shadow.max() >= table.min() && table.max() >= shadow.min()
        }
    }

    /**
     * 身體在一個高度的四個角落投影到桌面的位置。
     *
     * @param eye 鏡頭的世界座標。
     * @param body 身體的範圍。
     * @param y 身體的高度。
     * @return 桌面高度上的 X 與 Z 座標。
     */
    private fun shadow(eye: DiceAnimationVector, body: Body, y: Double): List<Pair<Double, Double>> {
        val reach = (eye.y - tabletopY) / (eye.y - y)
        return CORNERS.map { (x, z) ->
            eye.x + (body.x + x * body.halfWidth - eye.x) * reach to eye.z + (body.z + z * body.halfWidth - eye.z) * reach
        }
    }

    private companion object {
        /** 身體最高算到鏡頭下方多遠。 */
        const val EYE_MARGIN = 0.05

        /** 桌上放牌的範圍離桌子中心的距離，到手牌為止。 */
        const val TILES_DISTANCE = 1.3

        /** 正方形的四個角落。 */
        val CORNERS: List<Pair<Double, Double>> = listOf(-1.0 to -1.0, -1.0 to 1.0, 1.0 to -1.0, 1.0 to 1.0)

        /** 桌上放牌的範圍的四個角落，以桌子中心為原點。 */
        val TABLE_CORNERS: List<Pair<Double, Double>> = CORNERS.map { (x, z) -> x * TILES_DISTANCE to z * TILES_DISTANCE }
    }
}
