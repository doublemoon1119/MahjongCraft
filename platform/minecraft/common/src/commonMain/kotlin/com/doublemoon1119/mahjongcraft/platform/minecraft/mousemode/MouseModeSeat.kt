package com.doublemoon1119.mahjongcraft.platform.minecraft.mousemode

import com.doublemoon1119.mahjongcraft.platform.minecraft.dice.DiceAnimationVector
import kotlin.math.PI
import kotlin.math.abs
import kotlin.math.cos
import kotlin.math.max
import kotlin.math.sin
import kotlin.math.sqrt
import kotlin.uuid.Uuid

/**
 * 滑鼠模式使用的牌桌與座位。
 *
 * @property tableId 牌桌識別碼。
 * @property seatIndex 座位索引。
 * @property centerX 桌子中心的世界 X 座標。
 * @property tabletopY 桌面的世界 Y 座標。
 * @property centerZ 桌子中心的世界 Z 座標。
 * @property yaw 從座位面向桌子中心的 Minecraft 角度。
 */
data class MouseModeSeat(
    val tableId: Uuid,
    val seatIndex: Int,
    val centerX: Double,
    val tabletopY: Double,
    val centerZ: Double,
    val yaw: Double,
) {
    /** 手牌中間的世界 X 與 Z 座標。 */
    val handCenter: Pair<Double, Double>
        get() = (yaw * PI / 180).let { angle -> centerX + sin(angle) * HAND_DISTANCE to centerZ - cos(angle) * HAND_DISTANCE }

    /** 手牌移到鏡頭前面時下緣要對齊的地方：桌面上緊鄰內側桌緣的一點，牌與桌框之間露出一小條桌面。 */
    val handBaseline: DiceAnimationVector
        get() = (yaw * PI / 180).let { angle ->
            DiceAnimationVector(centerX + sin(angle) * BASELINE_DISTANCE, tabletopY, centerZ - cos(angle) * BASELINE_DISTANCE)
        }

    /**
     * 立牌整排的中間離 [handCenter] 多遠。桌上的手牌會讓開自己的副露，所以不一定在正中間。
     *
     * @param tiles 整排立牌的世界 X 與 Z 座標，不含剛摸到的牌。
     * @return 往座位右手邊的距離，負值往左手邊。沒有牌，或有任何一張還沒排到手牌的位置時為 null。
     */
    fun handShift(tiles: List<Pair<Double, Double>>): Double? {
        val angle = yaw * PI / 180
        val (handX, handZ) = handCenter
        val rows = tiles.map { (x, z) -> (x - handX) * sin(angle) - (z - handZ) * cos(angle) }
        if (rows.isEmpty() || rows.any { abs(it) > HAND_ROW_TOLERANCE }) return null
        return tiles.map { (x, z) -> (handX - x) * cos(angle) + (handZ - z) * sin(angle) }.let { (it.min() + it.max()) / 2 }
    }

    /**
     * 整排手牌的中間在世界的哪裡。
     *
     * @param shift 離 [handCenter] 多遠，往座位右手邊為正。
     * @return 世界 X 與 Z 座標。
     */
    fun handCenterAt(shift: Double): Pair<Double, Double> = (yaw * PI / 180).let { angle ->
        handCenter.first - cos(angle) * shift to handCenter.second - sin(angle) * shift
    }

    /**
     * 從眼睛到這個座位手牌最遠一端的距離。
     *
     * @param eyeX 眼睛的世界 X 座標。
     * @param eyeY 眼睛的世界 Y 座標。
     * @param eyeZ 眼睛的世界 Z 座標。
     * @return 距離，單位是格。
     */
    fun farthestHandDistance(eyeX: Double, eyeY: Double, eyeZ: Double): Double {
        val angle = yaw * PI / 180
        val (handX, handZ) = handCenter
        return listOf(-HAND_HALF_WIDTH, HAND_HALF_WIDTH).fold(0.0) { farthest, side ->
            val dx = handX - cos(angle) * side - eyeX
            val dy = tabletopY - eyeY
            val dz = handZ - sin(angle) * side - eyeZ
            max(farthest, sqrt(dx * dx + dy * dy + dz * dz))
        }
    }

    /**
     * 站在一個位置的人會不會擋住鏡頭。鏡頭在這個座位的後上方，坐在這裡、站在後面看或站到桌面上的人都會擋住，左右與對面的人不會。
     *
     * @param x 站的位置的世界 X 座標。
     * @param z 站的位置的世界 Z 座標。
     * @return 會擋住時為 true。
     */
    fun blocksView(x: Double, z: Double): Boolean {
        val angle = yaw * PI / 180
        val behind = (x - centerX) * sin(angle) - (z - centerZ) * cos(angle)
        val aside = (x - centerX) * cos(angle) + (z - centerZ) * sin(angle)
        val onTable = max(abs(behind), abs(aside)) < TABLE_EDGE_DISTANCE
        return onTable || behind >= TABLE_EDGE_DISTANCE && abs(aside) <= behind
    }

    private companion object {
        /** 桌子外緣離中心的距離。 */
        const val TABLE_EDGE_DISTANCE: Double = 1.5

        /**
         * [handBaseline] 離桌子中心的距離。
         *
         * 桌框的內側離中心 1.4375 格、比桌面高 0.0625 格，從座位這一側看會遮住桌面到大約 1.37 格處。
         */
        const val BASELINE_DISTANCE: Double = 1.34

        /** 手牌離桌子中心的距離。 */
        const val HAND_DISTANCE: Double = 1.25

        /** 手牌從中間到兩端的距離，以張數最多的玩法計算。 */
        const val HAND_HALF_WIDTH: Double = 1.1

        /** 牌離手牌那一排多遠以內算是已經排好。 */
        const val HAND_ROW_TOLERANCE: Double = 0.12
    }
}
