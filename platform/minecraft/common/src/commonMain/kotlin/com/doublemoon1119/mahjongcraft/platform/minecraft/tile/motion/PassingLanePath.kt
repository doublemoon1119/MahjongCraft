package com.doublemoon1119.mahjongcraft.platform.minecraft.tile.motion

import com.doublemoon1119.mahjongcraft.platform.minecraft.tile.path.RoundedCornerPath
import com.doublemoon1119.mahjongcraft.platform.minecraft.tile.path.RoundedCornerPath.atHorizontal
import com.doublemoon1119.mahjongcraft.platform.minecraft.tile.path.TileWallMotionSegment
import com.doublemoon1119.mahjongcraft.platform.minecraft.tile.placement.MahjongTileWallPlacement
import com.doublemoon1119.mahjongcraft.platform.minecraft.tile.placement.PassingLane
import kotlin.math.PI
import kotlin.math.cos
import kotlin.math.sin

/**
 * 牌從一位玩家面前的走道交給另一位玩家的路線：
 *
 * - 從走道上原地升起。
 * - 在空中以牌牆的滑行方式沿走道前進，轉過桌角時走圓角，朝向只在圓角內轉動。
 * - 到對方的走道上原地落下。
 *
 * 各家的走道繞著桌心圍成一圈。交給相鄰的玩家時從比較近的那一側繞過一個桌角；交給對家時繞過兩個桌角，
 * 一律往同一個方向繞，兩組互換的牌不會迎面相撞。同一位玩家的牌以相同順序擺在對方走道上，
 * 每張牌的路線長度相同，一起出發、一起抵達。
 */
internal object PassingLanePath {
    /**
     * 整段路線。
     *
     * @param from 起點，在交出牌的玩家的走道上。
     * @param to 終點，在收到牌的玩家的走道上。
     * @param lane 兩條走道所圍的桌心。
     * @param liftHeight 升起的高度。
     * @return 依序播放的路徑段：升起、沿走道滑行、落下。
     */
    fun segments(
        from: MahjongTileWallPlacement,
        to: MahjongTileWallPlacement,
        lane: PassingLane,
        liftHeight: Double,
    ): List<TileWallMotionSegment> {
        val airY = maxOf(from.y, to.y) + liftHeight
        val liftedFrom = from.copy(y = airY)
        val liftedTo = to.copy(y = airY)
        return buildList {
            add(TileWallMotionSegment(from, liftedFrom, MahjongTileMotionTimings.PASS_LIFT_DURATION_TICKS))
            addAll(RoundedCornerPath.segments(vertices(liftedFrom, liftedTo, lane), MahjongTileMotionTimings.PASS_TICKS_PER_BLOCK))
            add(TileWallMotionSegment(liftedTo, to, MahjongTileMotionTimings.PASS_LIFT_DURATION_TICKS))
        }
    }

    /**
     * 整段路線的時長。升起與落下的時長固定，與牌的大小無關。
     *
     * @param from 起點。
     * @param to 終點。
     * @param lane 兩條走道所圍的桌心。
     * @return 時長（tick）。
     */
    fun durationTicks(from: MahjongTileWallPlacement, to: MahjongTileWallPlacement, lane: PassingLane): Int = segments(from, to, lane, liftHeight = 0.0).sumOf { it.durationTicks }

    /**
     * 沿走道滑行的起點、桌角與終點。
     *
     * 走道上的牌以短邊順著走道，走道方向是 `(cos yaw, sin yaw)`。牌中心離桌心的位移扣掉順著走道的分量，
     * 就是桌心到走道的垂直位移；兩條互相垂直的走道相交在桌心加上兩段垂直位移的位置。
     *
     * @param from 升起後的起點。
     * @param to 落下前的終點。
     * @param lane 兩條走道所圍的桌心。
     * @return 起點、各桌角與終點。桌角的朝向是轉過該角一半時的朝向。
     */
    private fun vertices(from: MahjongTileWallPlacement, to: MahjongTileWallPlacement, lane: PassingLane): List<MahjongTileWallPlacement> {
        val fromOffset = laneOffset(from, lane)
        val toOffset = laneOffset(to, lane)
        val counterclockwise = rotateQuarter(fromOffset, sense = 1)
        val clockwise = rotateQuarter(fromOffset, sense = -1)
        val (sense, corners) = when {
            dot(toOffset, counterclockwise) > SAME_LANE_RATIO * dot(fromOffset, fromOffset) -> 1 to listOf(fromOffset.plus(toOffset))
            dot(toOffset, clockwise) > SAME_LANE_RATIO * dot(fromOffset, fromOffset) -> -1 to listOf(fromOffset.plus(toOffset))
            dot(toOffset, fromOffset) < 0.0 -> 1 to listOf(fromOffset.plus(counterclockwise), counterclockwise.plus(toOffset))
            else -> return listOf(from, to)
        }
        return buildList {
            add(from)
            corners.forEachIndexed { index, corner ->
                val yaw = from.yaw + sense * QUARTER_TURN_DEGREES * (index + HALF_CORNER)
                add(from.atHorizontal(lane.centerX + corner.x, lane.centerZ + corner.z, yaw))
            }
            add(to)
        }
    }

    /**
     * 桌心到牌所在走道的垂直位移。
     *
     * @param placement 走道上的牌。
     * @param lane 走道所圍的桌心。
     * @return 水平位移。
     */
    private fun laneOffset(placement: MahjongTileWallPlacement, lane: PassingLane): Offset {
        val radians = placement.yaw * PI / HALF_TURN_DEGREES
        val alongX = cos(radians)
        val alongZ = sin(radians)
        val dx = placement.x - lane.centerX
        val dz = placement.z - lane.centerZ
        val along = dx * alongX + dz * alongZ
        return Offset(dx - along * alongX, dz - along * alongZ)
    }

    /**
     * 把位移轉四分之一圈。正方向與 yaw 增加的方向相同。
     *
     * @param offset 位移。
     * @param sense `1` 為 yaw 增加的方向，`-1` 為反方向。
     * @return 轉過的位移。
     */
    private fun rotateQuarter(offset: Offset, sense: Int): Offset = Offset(-sense * offset.z, sense * offset.x)

    /**
     * 兩個位移的內積。
     *
     * @param first 第一個位移。
     * @param second 第二個位移。
     * @return 內積。
     */
    private fun dot(first: Offset, second: Offset): Double = first.x * second.x + first.z * second.z

    /**
     * 水平位移。
     *
     * @property x 世界 X 分量。
     * @property z 世界 Z 分量。
     */
    private data class Offset(val x: Double, val z: Double) {
        /**
         * 兩個位移相加。
         *
         * @param other 另一個位移。
         * @return 和。
         */
        fun plus(other: Offset): Offset = Offset(x + other.x, z + other.z)
    }

    /** 判斷兩個位移指向同一條走道的比例：內積超過位移長度平方的一半。 */
    private const val SAME_LANE_RATIO = 0.5

    /** 桌角的朝向取轉過該角一半時的朝向。 */
    private const val HALF_CORNER = 0.5f

    /** 四分之一圈的角度。 */
    private const val QUARTER_TURN_DEGREES = 90.0f

    /** 半圈的角度。 */
    private const val HALF_TURN_DEGREES = 180.0
}
