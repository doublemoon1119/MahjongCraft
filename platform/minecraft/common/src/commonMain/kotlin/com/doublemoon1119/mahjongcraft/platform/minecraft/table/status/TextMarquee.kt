package com.doublemoon1119.mahjongcraft.platform.minecraft.table.status

/** 放不下的文字逐字捲動時，從第幾個字開始顯示。 */
object TextMarquee {
    /** 每捲一個字的毫秒數。 */
    private const val STEP_MILLIS: Long = 300

    /** 在開頭與結尾停留的步數。 */
    private const val HOLD_STEPS: Int = 4

    /**
     * 目前從第幾個字開始顯示。從頭捲到尾後停一下，再從頭開始。
     *
     * @param lastStart 顯示到最後一個字時的起點。整段放得下時為 0。
     * @param millis 目前時間，以毫秒為單位。
     * @return 0 到 [lastStart] 的起點。
     */
    fun startAt(lastStart: Int, millis: Long): Int {
        if (lastStart <= 0) return 0
        val step = (millis / STEP_MILLIS).mod(lastStart + HOLD_STEPS * 2)
        return (step - HOLD_STEPS).coerceIn(0, lastStart)
    }
}
