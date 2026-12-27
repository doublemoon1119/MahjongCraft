package com.doublemoon1119.mahjongcraft.platform.minecraft.camera

import kotlin.math.abs
import kotlin.math.floor

/**
 * 不正對任何一家、繞著牌桌自由轉動的鏡頭。
 *
 * @property yawDegrees 鏡頭朝向的 Minecraft 水平角度，可以超過一圈。
 * @property pitchDegrees 往下看的角度。
 */
data class TableCameraOrbit(val yawDegrees: Double, val pitchDegrees: Double) {
    /**
     * 像抓著牌桌一樣拖曳：往右拖時牌桌往右轉，往下拖時從更高的地方往下看。
     *
     * @param right 往右拖曳的 GUI 像素。
     * @param down 往下拖曳的 GUI 像素。
     * @return 轉動後的鏡頭。
     */
    fun dragged(right: Double, down: Double): TableCameraOrbit = TableCameraOrbit(
        yawDegrees = yawDegrees + right * DEGREES_PER_PIXEL,
        pitchDegrees = (pitchDegrees + down * DEGREES_PER_PIXEL).coerceIn(PITCH_RANGE),
    )

    /**
     * 往下看的角度改變幾度，水平方向不變。
     *
     * @param degrees 改變的角度，正數為從更高的地方往下看。
     * @return 改變後的鏡頭。
     */
    fun tilted(degrees: Double): TableCameraOrbit = copy(pitchDegrees = (pitchDegrees + degrees).coerceIn(PITCH_RANGE))

    /**
     * 最接近正對著的一家。
     *
     * @param seatYaws 各家面向桌子中心的角度，依座位索引排列。
     * @return 座位索引。沒有座位時為 null。
     */
    fun nearestSeat(seatYaws: List<Double>): Int? = seatYaws.indices.minByOrNull { index ->
        val turn = seatYaws[index] - yawDegrees
        abs(turn - FULL_TURN * floor(turn / FULL_TURN + 0.5))
    }

    /** 可以使用的範圍。 */
    companion object {
        /** 往下看的角度範圍，從接近平視到接近正上方。 */
        val PITCH_RANGE: ClosedFloatingPointRange<Double> = 10.0..85.0

        /** 拖曳一個 GUI 像素轉動的角度。 */
        private const val DEGREES_PER_PIXEL: Double = 0.5

        /** 轉一圈的角度。 */
        private const val FULL_TURN: Double = 360.0
    }
}
