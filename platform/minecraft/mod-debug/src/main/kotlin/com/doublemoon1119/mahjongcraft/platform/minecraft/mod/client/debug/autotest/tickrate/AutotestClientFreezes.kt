package com.doublemoon1119.mahjongcraft.platform.minecraft.mod.client.debug.autotest.tickrate

/**
 * 用戶端處理到伺服器「世界凍結」通知的次數，供觀察暫停確認用戶端已套用某一次凍結。
 *
 * - 只在用戶端世界從未凍結改為凍結時加一；刻速改變等其他狀態通知不算。
 * - 伺服器在凍結那一刻之前送出的狀態都排在這個通知之前，所以次數增加時，用戶端已處理完凍結之前的狀態。
 * - 沒有凍結的版本不會呼叫 [onTickingState]，次數一直是 0。
 */
object AutotestClientFreezes {
    /** 次數。只在用戶端執行緒寫入。 */
    @Volatile
    private var count = 0L

    /**
     * 用戶端套用伺服器的凍結狀態之前（用戶端執行緒）。
     *
     * @param wasFrozen 套用之前是否凍結。
     * @param frozen 要套用的狀態。
     */
    @JvmStatic
    fun onTickingState(wasFrozen: Boolean, frozen: Boolean) {
        if (!wasFrozen && frozen) count++
    }

    /** @return 目前的次數。 */
    fun count(): Long = count
}
