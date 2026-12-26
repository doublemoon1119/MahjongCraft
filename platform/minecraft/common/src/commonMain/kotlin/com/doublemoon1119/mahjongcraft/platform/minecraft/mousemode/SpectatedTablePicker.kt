package com.doublemoon1119.mahjongcraft.platform.minecraft.mousemode

import kotlin.math.PI
import kotlin.math.cos
import kotlin.math.sin
import kotlin.math.sqrt
import kotlin.uuid.Uuid

/** 決定旁觀時看哪張牌桌、從哪一家的方向看。 */
object SpectatedTablePicker {
    /** 最遠可以旁觀多遠的牌桌，從眼睛到桌面中央，單位是格。 */
    const val MAXIMUM_DISTANCE: Double = 16.0

    /**
     * 可以旁觀的牌桌。
     *
     * @property tableId 牌桌識別碼。
     * @property centerX 桌子中心的世界 X 座標。
     * @property tabletopY 桌面的世界 Y 座標。
     * @property centerZ 桌子中心的世界 Z 座標。
     */
    data class Table(val tableId: Uuid, val centerX: Double, val tabletopY: Double, val centerZ: Double)

    /**
     * 玩家的眼睛與看的方向。
     *
     * @property x 眼睛的世界 X 座標。
     * @property y 眼睛的世界 Y 座標。
     * @property z 眼睛的世界 Z 座標。
     * @property directionX 看的方向的 X 分量，三個分量合起來是單位長度。
     * @property directionY 看的方向的 Y 分量。
     * @property directionZ 看的方向的 Z 分量。
     */
    data class Viewer(val x: Double, val y: Double, val z: Double, val directionX: Double, val directionY: Double, val directionZ: Double)

    /**
     * 選擇牌桌：準星對著的優先，沒有對著時選最近的。
     *
     * @param viewer 玩家的眼睛與看的方向。
     * @param visibleDistance 準星在多遠的地方碰到方塊。比它遠的牌桌被擋住，不算對著。
     * @param tables 可以旁觀的牌桌。
     * @return 選中的牌桌。範圍內沒有時為 null。
     */
    fun pick(viewer: Viewer, visibleDistance: Double, tables: List<Table>): Table? {
        val near = tables.filter { distance(viewer, it) <= MAXIMUM_DISTANCE }
        val pointed = near.mapNotNull { table -> hitDistance(viewer, table)?.let { table to it } }
            .filter { it.second <= visibleDistance }
            .minByOrNull { it.second }
        return pointed?.first ?: near.minByOrNull { distance(viewer, it) }
    }

    /**
     * 離玩家最近的一家。
     *
     * @param viewer 玩家的眼睛與看的方向。
     * @param table 要旁觀的牌桌。
     * @param seatYaws 各家面向桌子中心的 Minecraft 角度，依座位索引排列。
     * @return 座位索引。
     */
    fun nearestSeat(viewer: Viewer, table: Table, seatYaws: List<Double>): Int = seatYaws.indices.maxBy { index ->
        val yaw = seatYaws[index] * PI / 180
        // 座位在桌子中心的反方向。
        (viewer.x - table.centerX) * sin(yaw) - (viewer.z - table.centerZ) * cos(yaw)
    }

    /**
     * 眼睛到桌面中央的距離。
     *
     * @param viewer 玩家的眼睛與看的方向。
     * @param table 牌桌。
     * @return 距離。
     */
    fun distance(viewer: Viewer, table: Table): Double {
        val dx = table.centerX - viewer.x
        val dy = table.tabletopY - viewer.y
        val dz = table.centerZ - viewer.z
        return sqrt(dx * dx + dy * dy + dz * dz)
    }

    /**
     * 準星在多遠的地方碰到牌桌與桌上的牌所佔的範圍。
     *
     * @param viewer 玩家的眼睛與看的方向。
     * @param table 牌桌。
     * @return 距離。沒有對著時為 null。
     */
    private fun hitDistance(viewer: Viewer, table: Table): Double? {
        val spans = listOf(
            span(viewer.x, viewer.directionX, table.centerX - HALF_WIDTH, table.centerX + HALF_WIDTH),
            span(viewer.y, viewer.directionY, table.tabletopY - DEPTH_BELOW, table.tabletopY + HEIGHT_ABOVE),
            span(viewer.z, viewer.directionZ, table.centerZ - HALF_WIDTH, table.centerZ + HALF_WIDTH),
        )
        val enter = spans.maxOf { it.first }.coerceAtLeast(0.0)
        return enter.takeIf { it <= spans.minOf { span -> span.second } }
    }

    /**
     * 沿著一個座標軸，什麼時候在範圍內。
     *
     * @param start 起點。
     * @param direction 每前進一格的變化量。
     * @param minimum 範圍的下限。
     * @param maximum 範圍的上限。
     * @return 進入與離開時的距離。一直在範圍外時，進入晚於離開。
     */
    private fun span(start: Double, direction: Double, minimum: Double, maximum: Double): Pair<Double, Double> {
        if (direction == 0.0) {
            return if (start in minimum..maximum) Double.NEGATIVE_INFINITY to Double.POSITIVE_INFINITY else Double.POSITIVE_INFINITY to Double.NEGATIVE_INFINITY
        }
        val first = (minimum - start) / direction
        val second = (maximum - start) / direction
        return minOf(first, second) to maxOf(first, second)
    }

    /** 桌子從中心到邊緣的距離。 */
    private const val HALF_WIDTH: Double = 1.5

    /** 桌子在桌面以下的高度。 */
    private const val DEPTH_BELOW: Double = 1.0

    /** 桌上的牌在桌面以上的高度。 */
    private const val HEIGHT_ABOVE: Double = 0.4
}
