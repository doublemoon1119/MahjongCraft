package com.doublemoon1119.mahjongcraft.platform.minecraft.mod.debug.autotest.breaking

import net.minecraft.core.BlockPos

/** 伺服器主執行緒交出、測試在用戶端執行緒讀的破壞結果。先交出的結果會留著，等待晚開始也讀得到。 */
internal class BreakRequestMailbox {
    private val results = mutableListOf<BreakRequestResult>()

    /**
     * 交出一個結果。
     *
     * @param result 結果。
     */
    @Synchronized
    fun publish(result: BreakRequestResult) {
        results += result
    }

    /**
     * 找一次要求的結果。
     *
     * @param listener 伺服器端連線處理者。
     * @param sequence 預測序號。
     * @param pos 位置。
     * @return 這次要求交出的所有結果，依交出順序；正常只有一個。
     */
    @Synchronized
    fun results(listener: Any, sequence: Int, pos: BlockPos): List<BreakRequestResult> = results.filter { it.listener === listener && it.sequence == sequence && it.pos == pos }
}
