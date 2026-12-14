package com.doublemoon1119.mahjongcraft.platform.minecraft.mod.client.debug.autotest.tickrate

/**
 * 伺服器自己的刻數與擁有者收到的刻結束回執的對照：第一次觀察為起點，之後刻數比回執多前進 [limit] 刻時，判定刻結束的 hook 沒有
 * 觸發。兩個值要在伺服器主執行緒同一次讀出。
 *
 * @property limit 判定前允許的差距。
 */
internal class TickEndProgress(private val limit: Int) {
    private var start: Pair<Int, Long>? = null

    /**
     * 觀察一次。
     *
     * @param ticks 伺服器的刻數。
     * @param tickEnds 擁有者收到的刻結束回執數。
     * @return 判定 hook 沒有觸發時是原因；否則為 null。
     */
    fun observe(ticks: Int, tickEnds: Long): String? {
        val (startTicks, startEnds) = start ?: (ticks to tickEnds).also { start = it }
        val advanced = ticks - startTicks
        val receipts = tickEnds - startEnds
        return if (advanced - receipts >= limit) "The server advanced $advanced tick(s) with $receipts tick-end receipt(s): the tick end hook did not fire" else null
    }
}
