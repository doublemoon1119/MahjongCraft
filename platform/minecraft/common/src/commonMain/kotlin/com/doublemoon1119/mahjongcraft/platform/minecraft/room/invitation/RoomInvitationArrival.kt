package com.doublemoon1119.mahjongcraft.platform.minecraft.room.invitation

import kotlin.math.PI
import kotlin.math.abs
import kotlin.math.atan2
import kotlin.math.max

/**
 * 傳送到牌桌旁時可以嘗試的一個站立位置。
 *
 * @property x 世界 X 座標。
 * @property y 腳底高度。
 * @property z 世界 Z 座標。
 * @property yaw 面向桌子中心的朝向。
 */
data class RoomInvitationArrival(val x: Double, val y: Double, val z: Double, val yaw: Float) {
    /** 列出候選位置。 */
    companion object {
        /** 桌子佔用的 3×3 範圍外一格，緊鄰桌子。 */
        private const val NEAREST_RING: Int = 2

        /** 緊鄰桌子的位置都不能站時嘗試的外圈。 */
        private const val OUTER_RING: Int = 3

        /** 依序嘗試的高度差：與桌子同高、相差半格（四周鋪半磚時）、相差一格。 */
        private val HEIGHT_OFFSETS = listOf(0.0, 0.5, -0.5, 1.0, -1.0)

        /** 方塊中心相對方塊座標的偏移。 */
        private const val BLOCK_CENTER: Double = 0.5

        /** 半圈的角度。 */
        private const val HALF_TURN_DEGREES: Double = 180.0

        /**
         * 列出桌子四周的候選位置，由近到遠：先緊鄰桌子的一圈，再外圈；同一圈先試與桌子同高、桌邊中間的位置。
         *
         * 只計算座標，能不能安全站立由呼叫端檢查。
         *
         * @param tableX 桌子控制方塊的 X 座標，位於桌子正中央。
         * @param tableY 桌子控制方塊的 Y 座標。
         * @param tableZ 桌子控制方塊的 Z 座標。
         * @return 依嘗試順序排列的位置。
         */
        fun around(tableX: Int, tableY: Int, tableZ: Int): List<RoomInvitationArrival> = listOf(NEAREST_RING, OUTER_RING).flatMap { ring ->
            val columns = (-ring..ring).flatMap { dx -> (-ring..ring).map { dz -> dx to dz } }
                .filter { (dx, dz) -> max(abs(dx), abs(dz)) == ring }
                .sortedBy { (dx, dz) -> dx * dx + dz * dz }
            HEIGHT_OFFSETS.flatMap { dy ->
                columns.map { (dx, dz) ->
                    RoomInvitationArrival(
                        x = tableX + dx + BLOCK_CENTER,
                        y = tableY + dy,
                        z = tableZ + dz + BLOCK_CENTER,
                        yaw = (atan2(dx.toDouble(), -dz.toDouble()) * HALF_TURN_DEGREES / PI).toFloat(),
                    )
                }
            }
        }
    }
}
