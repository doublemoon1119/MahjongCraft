package com.doublemoon1119.mahjongcraft.platform.minecraft.tile.path

import com.doublemoon1119.mahjongcraft.platform.minecraft.tile.placement.shortestYawDeltaDegrees
import kotlin.math.hypot

/**
 * 沿折線移動、轉折點改成外圓角的路線，牌牆滑過桌角與其他沿桌緣滑行的牌共用。
 *
 * - 每個轉折點前後各取最多 `cornerRadius` 的距離作為圓角的入口與出口，中間以二次曲線近似。
 *   兩個轉折點之間的直線不足兩個半徑時，兩邊各取一半，圓角不重疊。
 * - 直線段維持固定朝向，轉向只在圓角內完成：第一段沿用起點朝向，最後一段沿用終點朝向，
 *   中間的直線段取兩端轉折點朝向的中間值。沒有轉折點時，朝向沿整段路線從起點轉到終點。
 *
 * @param vertices 起點、各轉折點與終點，至少兩點。轉折點的朝向是轉過該角一半時的朝向。
 * @param cornerRadius 圓角入口及出口距離轉折點的世界距離。
 */
internal class RoundedCornerPath(vertices: List<SlidePoint>, cornerRadius: Double) {
    /** 依序連成整段路線的點，圓角以短直線近似。 */
    private val points: List<SlidePoint> = roundedPoints(vertices, cornerRadius)

    /** 從起點走到各點的路程。 */
    private val distances: List<Double> = points.zipWithNext(::distance).runningFold(0.0, Double::plus)

    /**
     * 走完整段路程的 [share] 時所在的位置。
     *
     * @param share 走完的路程比例，0 為起點，1 為終點。
     * @return 這時的位置與朝向。
     */
    fun at(share: Double): SlidePoint {
        val travelled = share.coerceIn(0.0, 1.0) * distances.last()
        val next = distances.indexOfFirst { it >= travelled }
        if (next <= 0) return points.first()
        val from = points[next - 1]
        val to = points[next]
        val fraction = (travelled - distances[next - 1]) / (distances[next] - distances[next - 1])
        return SlidePoint(
            x = from.x + (to.x - from.x) * fraction,
            z = from.z + (to.z - from.z) * fraction,
            yaw = from.yaw + shortestYawDeltaDegrees(from.yaw, to.yaw) * fraction.toFloat(),
        )
    }

    private companion object {
        /** 二次曲線使用的固定折線細分數。 */
        const val CORNER_SUBDIVISIONS = 8

        /**
         * 把折線的轉折點改成圓角。
         *
         * @param vertices 起點、各轉折點與終點。
         * @param cornerRadius 圓角入口及出口距離轉折點的世界距離。
         * @return 依序連成路線的點。
         */
        fun roundedPoints(vertices: List<SlidePoint>, cornerRadius: Double): List<SlidePoint> {
            require(vertices.size >= 2) { "A slide needs a start and an end" }
            if (vertices.size == 2) return vertices
            val legYaws = legYaws(vertices)
            return buildList {
                add(vertices.first())
                for (index in 1 until vertices.lastIndex) {
                    val corner = vertices[index]
                    val entry = pointToward(corner, vertices[index - 1], availableRadius(vertices, leg = index - 1, cornerRadius))
                    val exit = pointToward(corner, vertices[index + 1], availableRadius(vertices, leg = index, cornerRadius))
                    val yawIn = legYaws[index - 1]
                    val turn = shortestYawDeltaDegrees(yawIn, legYaws[index])
                    for (step in 0..CORNER_SUBDIVISIONS) {
                        val progress = step.toDouble() / CORNER_SUBDIVISIONS
                        add(quadraticBezier(entry, corner, exit, progress).copy(yaw = yawIn + turn * progress.toFloat()))
                    }
                }
                add(vertices.last())
            }
        }

        /**
         * 每一段直線的朝向。
         *
         * @param vertices 起點、各轉折點與終點。
         * @return 依序排列的各段朝向，比頂點少一個。
         */
        fun legYaws(vertices: List<SlidePoint>): List<Float> = List(vertices.lastIndex) { leg ->
            when (leg) {
                0 -> vertices.first().yaw
                vertices.lastIndex - 1 -> vertices.last().yaw
                else -> vertices[leg].yaw + shortestYawDeltaDegrees(vertices[leg].yaw, vertices[leg + 1].yaw) / 2.0f
            }
        }

        /**
         * 一段直線上圓角可用的半徑。兩端都是轉折點時最多用到一半長度，避免前後兩個圓角重疊。
         *
         * @param vertices 起點、各轉折點與終點。
         * @param leg 直線段的序號，從 `vertices[leg]` 到 `vertices[leg + 1]`。
         * @param cornerRadius 圓角入口及出口距離轉折點的世界距離。
         * @return 這段直線上每個圓角可用的半徑。
         */
        fun availableRadius(vertices: List<SlidePoint>, leg: Int, cornerRadius: Double): Double {
            val betweenCorners = leg > 0 && leg + 1 < vertices.lastIndex
            return if (betweenCorners) minOf(cornerRadius, distance(vertices[leg], vertices[leg + 1]) / 2.0) else cornerRadius
        }

        /**
         * 回傳 [from] 朝 [toward] 前進最多 [reach] 的點。
         *
         * @param from 移動起點。
         * @param toward 移動方向上的目標點。
         * @param reach 沿方向前進的最大距離。
         * @return 未超過目標點的位置。
         */
        fun pointToward(from: SlidePoint, toward: SlidePoint, reach: Double): SlidePoint {
            val length = distance(from, toward)
            if (length <= reach) return toward
            return from.copy(x = from.x + (toward.x - from.x) / length * reach, z = from.z + (toward.z - from.z) / length * reach)
        }

        /**
         * 計算二次貝茲曲線上的一點。
         *
         * @param start 曲線起點。
         * @param control 曲線控制點。
         * @param end 曲線終點。
         * @param progress 沿曲線的位置比例。
         * @return 指定比例上的位置，朝向沿用 [control]。
         */
        fun quadraticBezier(start: SlidePoint, control: SlidePoint, end: SlidePoint, progress: Double): SlidePoint {
            val remaining = 1.0 - progress
            return control.copy(
                x = remaining * remaining * start.x + 2.0 * remaining * progress * control.x + progress * progress * end.x,
                z = remaining * remaining * start.z + 2.0 * remaining * progress * control.z + progress * progress * end.z,
            )
        }

        /**
         * 兩點的水平距離。
         *
         * @param first 第一點。
         * @param second 第二點。
         * @return 直線距離。
         */
        fun distance(first: SlidePoint, second: SlidePoint): Double = hypot(second.x - first.x, second.z - first.z)
    }
}
