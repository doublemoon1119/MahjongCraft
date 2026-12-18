package com.doublemoon1119.mahjongcraft.platform.minecraft.tile.path

import com.doublemoon1119.mahjongcraft.platform.minecraft.tile.placement.MahjongTileWallPlacement
import com.doublemoon1119.mahjongcraft.platform.minecraft.tile.placement.shortestYawDeltaDegrees
import kotlin.math.ceil
import kotlin.math.hypot
import kotlin.math.sqrt

/**
 * 沿折線移動、轉折點改成外圓角的路徑，牌牆滑過桌角與其他沿桌緣滑行的牌共用。
 *
 * - 每個轉折點前後各取最多 [CORNER_RADIUS] 的距離作為圓角的入口與出口，中間以二次曲線近似。
 *   兩個轉折點之間的直線不足兩個半徑時，兩邊各取一半，圓角不重疊。
 * - 直線段維持固定朝向，轉向只在圓角內完成：第一段沿用起點朝向，最後一段沿用終點朝向，
 *   中間的直線段取兩端轉折點朝向的中間值。
 * - 每一段的時長依距離換算，不短於 [MIN_SEGMENT_TICKS]。
 */
internal object RoundedCornerPath {
    /**
     * 沿 [vertices] 連成的折線建立路徑，每個中間轉折點都改成外圓角。
     *
     * @param vertices 起點、各轉折點與終點。轉折點的朝向是轉過該角一半時的朝向。
     * @param ticksPerBlock 每移動一個世界方塊所需的 tick 數。
     * @return 依序連接直線段與圓角近似點的路徑段。
     */
    fun segments(vertices: List<MahjongTileWallPlacement>, ticksPerBlock: Double): List<TileWallMotionSegment> {
        val start = vertices.first()
        val end = vertices.last()
        val legYaws = vertices.indices.toList().dropLast(1).map { leg ->
            when (leg) {
                0 -> start.yaw
                vertices.lastIndex - 1 -> end.yaw
                else -> vertices[leg].yaw + shortestYawDeltaDegrees(vertices[leg].yaw, vertices[leg + 1].yaw) / 2.0f
            }
        }
        val points = buildList {
            add(start)
            for (index in 1 until vertices.lastIndex) {
                val corner = HorizontalPoint(vertices[index].x, vertices[index].z)
                val entry = pointToward(corner, vertices[index - 1].horizontal(), cornerRadius(vertices, leg = index - 1))
                val exit = pointToward(corner, vertices[index + 1].horizontal(), cornerRadius(vertices, leg = index))
                val yawIn = legYaws[index - 1]
                val yawOut = legYaws[index]
                if (hypot(entry.x - last().x, entry.z - last().z) > POSITION_EPSILON) add(start.withHorizontal(entry, yawIn))
                for (step in 1..CORNER_SUBDIVISIONS) {
                    val progress = step.toDouble() / CORNER_SUBDIVISIONS
                    val yaw = yawIn + shortestYawDeltaDegrees(yawIn, yawOut) * progress.toFloat()
                    add(start.withHorizontal(quadraticBezier(entry, corner, exit, progress), yaw))
                }
            }
            if (horizontalDistance(last(), end) > POSITION_EPSILON || last().yaw != end.yaw) add(end)
        }
        return points.zipWithNext { from, to -> segment(from, to, ticksPerBlock) }
    }

    /**
     * 建立一段按世界距離換算時長的直線路徑。
     *
     * @param start 路徑段起點。
     * @param end 路徑段終點。
     * @param ticksPerBlock 每移動一個世界方塊所需的 tick 數。
     * @return 含換算播放時長的路徑段。
     */
    fun segment(start: MahjongTileWallPlacement, end: MahjongTileWallPlacement, ticksPerBlock: Double): TileWallMotionSegment {
        val dx = end.x - start.x
        val dy = end.y - start.y
        val dz = end.z - start.z
        val distance = sqrt(dx * dx + dy * dy + dz * dz)
        val duration = ceil(distance * ticksPerBlock).toInt().coerceAtLeast(MIN_SEGMENT_TICKS)
        return TileWallMotionSegment(start, end, duration)
    }

    /**
     * 只替換 placement 的水平位置與 yaw。
     *
     * @param x 新的世界 X 座標。
     * @param z 新的世界 Z 座標。
     * @param targetYaw 新的 yaw 角度。
     * @return 保留高度並套用新水平位置與標準化 yaw 的 placement。
     */
    fun MahjongTileWallPlacement.atHorizontal(x: Double, z: Double, targetYaw: Float): MahjongTileWallPlacement = withHorizontal(HorizontalPoint(x, z), targetYaw)

    /**
     * 一段直線上圓角可用的半徑。兩端都是轉折點時最多用到一半長度，避免前後兩個圓角重疊。
     *
     * @param vertices 起點、各轉折點與終點。
     * @param leg 直線段的序號，從 `vertices[leg]` 到 `vertices[leg + 1]`。
     * @return 這段直線上每個圓角可用的半徑。
     */
    private fun cornerRadius(vertices: List<MahjongTileWallPlacement>, leg: Int): Double {
        val betweenCorners = leg > 0 && leg + 1 < vertices.lastIndex
        return if (betweenCorners) minOf(CORNER_RADIUS, horizontalDistance(vertices[leg], vertices[leg + 1]) / 2.0) else CORNER_RADIUS
    }

    /**
     * placement 的水平座標。
     *
     * @return 忽略高度與朝向的水平座標。
     */
    private fun MahjongTileWallPlacement.horizontal(): HorizontalPoint = HorizontalPoint(x, z)

    /**
     * 回傳 [from] 朝 [toward] 前進最多 [distance] 的點。
     *
     * @param from 移動起點。
     * @param toward 移動方向上的目標點。
     * @param distance 沿方向前進的最大距離。
     * @return 未超過目標點的水平座標。
     */
    private fun pointToward(from: HorizontalPoint, toward: HorizontalPoint, distance: Double): HorizontalPoint {
        val dx = toward.x - from.x
        val dz = toward.z - from.z
        val length = hypot(dx, dz)
        if (length <= distance) return toward
        return HorizontalPoint(from.x + dx / length * distance, from.z + dz / length * distance)
    }

    /**
     * 計算二次貝茲曲線上的一點。
     *
     * @param start 曲線起點。
     * @param control 曲線控制點。
     * @param end 曲線終點。
     * @param progress 沿曲線的位置比例。
     * @return 指定比例上的水平座標。
     */
    private fun quadraticBezier(
        start: HorizontalPoint,
        control: HorizontalPoint,
        end: HorizontalPoint,
        progress: Double,
    ): HorizontalPoint {
        val remaining = 1.0 - progress
        return HorizontalPoint(
            x = remaining * remaining * start.x + 2.0 * remaining * progress * control.x + progress * progress * end.x,
            z = remaining * remaining * start.z + 2.0 * remaining * progress * control.z + progress * progress * end.z,
        )
    }

    /**
     * 只替換 placement 的水平位置與 yaw。
     *
     * @param point 新的水平座標。
     * @param targetYaw 新的 yaw 角度。
     * @return 保留高度並套用新水平位置與標準化 yaw 的 placement。
     */
    private fun MahjongTileWallPlacement.withHorizontal(point: HorizontalPoint, targetYaw: Float): MahjongTileWallPlacement = copy(
        x = point.x,
        z = point.z,
        yaw = targetYaw.mod(FULL_TURN_DEGREES),
    )

    /**
     * 兩個世界 placement 的水平距離。
     *
     * @param first 第一個世界座標。
     * @param second 第二個世界座標。
     * @return 忽略高度後的直線距離。
     */
    private fun horizontalDistance(first: MahjongTileWallPlacement, second: MahjongTileWallPlacement): Double = hypot(
        x = second.x - first.x,
        y = second.z - first.z,
    )

    /** 圓角入口及出口距離轉折點的世界距離。 */
    private const val CORNER_RADIUS = 0.35

    /** 二次曲線使用的固定折線細分數。 */
    private const val CORNER_SUBDIVISIONS = 3

    /** 非零路徑段的最短播放時間，確保短距離整理仍能看清移動過程。 */
    private const val MIN_SEGMENT_TICKS = 3

    /** 判斷世界位置相同時使用的容差。 */
    private const val POSITION_EPSILON = 1e-9

    /** 一整圈的角度。 */
    private const val FULL_TURN_DEGREES = 360.0f
}

/**
 * 路徑規劃內部使用的水平座標。
 *
 * @property x 世界 X 座標。
 * @property z 世界 Z 座標。
 */
private data class HorizontalPoint(val x: Double, val z: Double)
