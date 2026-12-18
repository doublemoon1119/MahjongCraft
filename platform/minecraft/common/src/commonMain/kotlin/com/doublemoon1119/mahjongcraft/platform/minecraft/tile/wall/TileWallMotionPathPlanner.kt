package com.doublemoon1119.mahjongcraft.platform.minecraft.tile.wall

import com.doublemoon1119.mahjongcraft.logic.table.layout.TileWallPlacement
import com.doublemoon1119.mahjongcraft.platform.minecraft.tile.layout.MahjongTileWallProjectionContext
import com.doublemoon1119.mahjongcraft.platform.minecraft.tile.layout.TileWallPerimeterPath
import com.doublemoon1119.mahjongcraft.platform.minecraft.tile.layout.TileWallSideStacks
import com.doublemoon1119.mahjongcraft.platform.minecraft.tile.path.RoundedCornerPath
import com.doublemoon1119.mahjongcraft.platform.minecraft.tile.path.RoundedCornerPath.atHorizontal
import com.doublemoon1119.mahjongcraft.platform.minecraft.tile.path.TileWallMotionSegment
import com.doublemoon1119.mahjongcraft.platform.minecraft.tile.placement.MahjongTileWallPlacement
import com.doublemoon1119.mahjongcraft.platform.minecraft.tile.placement.shortestYawDeltaDegrees
import kotlin.math.abs
import kotlin.math.floor
import kotlin.math.hypot

/**
 * 把兩個規則 placement 之間的移動規劃為不穿越桌面的版本無關路徑。
 *
 * 此類別只處理幾何，不讀桌況、不安排絕對時間，也不建立 entity 動畫佇列。
 */
object TileWallMotionPathPlanner {
    /**
     * 依 [context] 規劃由 [start] 移至 [end] 的路徑。
     *
     * @param context 此桌的幾何投影資料。
     * @param start 路徑起點。
     * @param end 路徑終點。
     * @return 安全路徑，或拒絕規劃的原因。
     */
    fun plan(
        context: MahjongTileWallProjectionContext,
        start: TileWallPlacement,
        end: TileWallPlacement,
    ): TileWallMotionPathDecision {
        val startWorld = context.project(start)
        val endWorld = context.project(end)
        val horizontalDistance = hypot(endWorld.x - startWorld.x, endWorld.z - startWorld.z)
        val verticalDistance = abs(endWorld.y - startWorld.y)
        if (horizontalDistance > POSITION_EPSILON && verticalDistance > POSITION_EPSILON) {
            return TileWallMotionPathDecision.Rejected(TileWallMotionPathRejection.MIXED_HORIZONTAL_AND_VERTICAL)
        }
        if (horizontalDistance <= POSITION_EPSILON) {
            return TileWallMotionPathDecision.Completed(listOf(RoundedCornerPath.segment(startWorld, endWorld, TICKS_PER_BLOCK)))
        }

        val startCoordinate = circularCoordinate(start, context.sideStacks)
        val endCoordinate = unwrapNear(startCoordinate, circularCoordinate(end, context.sideStacks), context.sideStacks.total)
        val traversedCornerCells = traversedCornerCells(startCoordinate, endCoordinate, context.sideStacks)
        if (traversedCornerCells.isEmpty()) {
            return TileWallMotionPathDecision.Completed(listOf(RoundedCornerPath.segment(startWorld, endWorld, TICKS_PER_BLOCK)))
        }
        if (traversedCornerCells.size != 1) {
            return TileWallMotionPathDecision.Rejected(TileWallMotionPathRejection.NON_ADJACENT_SIDES)
        }
        if (start.orientation == end.orientation &&
            abs(shortestYawDeltaDegrees(startWorld.yaw, endWorld.yaw)) in (HALF_TURN - YAW_EPSILON)..(HALF_TURN + YAW_EPSILON)
        ) {
            val perimeterPath = TileWallPerimeterPath.oppositeSidePath(
                start = startWorld,
                end = endWorld,
                centerX = context.controllerX + BLOCK_CENTER,
                centerZ = context.controllerZ + BLOCK_CENTER,
            )
            return TileWallMotionPathDecision.Completed(RoundedCornerPath.segments(perimeterPath, TICKS_PER_BLOCK))
        }
        return TileWallMotionPathDecision.Completed(roundedCornerSegments(context, startWorld, endWorld))
    }

    /**
     * 以直線入口、四分之一圓近似及直線出口建立相鄰牆面的貼桌路徑。
     *
     * @param context 桌面幾何投影資料。
     * @param start 路徑起點的世界座標與朝向。
     * @param end 路徑終點的世界座標與朝向。
     * @return 依序連接入口、圓角近似點及出口的路徑段。
     */
    private fun roundedCornerSegments(
        context: MahjongTileWallProjectionContext,
        start: MahjongTileWallPlacement,
        end: MahjongTileWallPlacement,
    ): List<TileWallMotionSegment> {
        val (cornerX, cornerZ) = TileWallPerimeterPath.adjacentSideCorner(
            start = start,
            end = end,
            centerX = context.controllerX + BLOCK_CENTER,
            centerZ = context.controllerZ + BLOCK_CENTER,
        )
        return RoundedCornerPath.segments(listOf(start, start.atHorizontal(cornerX, cornerZ, start.yaw), end), TICKS_PER_BLOCK)
    }

    /**
     * 將 placement 轉成包含小數沿牆位移的環狀墩座標。
     *
     * @param placement 要換算的牌牆位置。
     * @param sideStacks 每一面的墩數。
     * @return 沿牌牆一圈累計的墩座標。
     */
    private fun circularCoordinate(placement: TileWallPlacement, sideStacks: TileWallSideStacks): Double = sideStacks.circularIndex(placement.position.side, placement.position.stack) + placement.offset.alongWallStacks

    /**
     * 將 [coordinate] 展開到最接近 [reference] 的同一圈表示。[stackCount] 是整圈牌牆的墩數。
     *
     * @param reference 用來選擇同圈表示的參考座標。
     * @param coordinate 原始環狀座標。
     * @param stackCount 整圈牌牆的墩數。
     * @return 與參考座標距離最近的等價座標。
     */
    private fun unwrapNear(reference: Double, coordinate: Double, stackCount: Int): Double {
        val circumference = stackCount.toDouble()
        var result = coordinate
        while (result - reference > circumference / 2.0) result -= circumference
        while (result - reference < -circumference / 2.0) result += circumference
        return result
    }

    /**
     * 列出起訖座標經過的牆角格。每一面最後一墩到下一面第一墩之間的完整單位區間視為牆角。
     *
     * @param start 起始環狀座標。
     * @param end 結束環狀座標。
     * @param sideStacks 每一面的墩數。
     * @return 起訖範圍內代表牆角的格子索引。
     */
    private fun traversedCornerCells(start: Double, end: Double, sideStacks: TileWallSideStacks): Set<Int> {
        val lower = floor(minOf(start, end)).toInt()
        val upper = floor(maxOf(start, end) - POSITION_EPSILON).toInt()
        if (upper < lower) return emptySet()
        return (lower..upper).filterTo(mutableSetOf()) { coordinate ->
            sideStacks.isLastStackOfSide(coordinate)
        }
    }

    /** 控制方塊中心的座標偏移。 */
    private const val BLOCK_CENTER = 0.5

    /** 牌牆滑行每移動一個世界方塊所需的 tick 數。 */
    internal const val TICKS_PER_BLOCK = 16.0

    /** 判斷世界位置相同時使用的容差。 */
    private const val POSITION_EPSILON = 1e-9

    /** yaw 相反時的理論角度差。 */
    private const val HALF_TURN = 180.0f

    /** 判斷起訖 yaw 是否足以視為相差 180 度的容許誤差。 */
    private const val YAW_EPSILON = 0.001f
}
