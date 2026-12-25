package com.doublemoon1119.mahjongcraft.platform.minecraft.table.status

/** 各家「輪到誰」提示的淡入淡出。換人時舊的淡出、新的同時淡入。 */
class TurnMarkerFade {
    /** 上一個 tick 各家的不透明度。 */
    private val previous = FloatArray(MAX_SEATS)

    /** 目前各家的不透明度。 */
    private val current = FloatArray(MAX_SEATS)

    /**
     * 推進一個 tick。
     *
     * @param turnSeat 目前輪到的座位。沒有時全部淡出。
     */
    fun tick(turnSeat: Int?) {
        current.copyInto(previous)
        current.indices.forEach { seat ->
            val step = if (seat == turnSeat) STEP else -STEP
            current[seat] = (current[seat] + step).coerceIn(0f, 1f)
        }
    }

    /**
     * 一家提示的不透明度。
     *
     * @param seat 座位。
     * @param tickDelta 本幀部分 tick。
     * @return 0 到 1 的不透明度。
     */
    fun opacityOf(seat: Int, tickDelta: Float): Float = previous[seat] + (current[seat] - previous[seat]) * tickDelta

    private companion object {
        /** 一張桌子最多的座位數。 */
        const val MAX_SEATS: Int = 4

        /** 每個 tick 改變的不透明度，約半秒完成。 */
        const val STEP: Float = 0.1f
    }
}
