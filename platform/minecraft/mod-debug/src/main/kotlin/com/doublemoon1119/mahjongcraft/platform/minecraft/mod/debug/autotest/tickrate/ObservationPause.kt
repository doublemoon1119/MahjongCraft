package com.doublemoon1119.mahjongcraft.platform.minecraft.mod.debug.autotest.tickrate

import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.Deferred

/**
 * 一個伺服器的觀察暫停狀態，見 [AutotestObservationPauses]。不依賴 Minecraft，凍結的讀寫由建構參數提供。
 *
 * - 只在伺服器主執行緒上呼叫，[changing] 除外。
 * - [hold] 在世界已經凍結或已在暫停時不開始；[release] 在世界已不是凍結時不解除。
 * - [holdWhen] 登記的條件在每次 [onTickEnd] 檢查，正在暫停時不檢查；成立時開始暫停並以開始與否完成，條件丟出例外時以那個例外完成。
 *   新登記的條件取代舊的，舊的以 false 完成。
 *
 * @property frozen 世界目前是否凍結；版本沒有凍結時為 null。
 * @property setFrozen 改變世界的凍結。
 */
internal class ObservationPause(private val frozen: () -> Boolean?, private val setFrozen: (Boolean) -> Unit) {
    /**
     * 一個登記中的暫停條件。
     *
     * @property condition 刻結束時成立就暫停。
     * @property reached 暫停開始與否。
     */
    private class Target(val condition: () -> Boolean, val reached: CompletableDeferred<Boolean>)

    /** 是否正由這裡暫停。 */
    var holding: Boolean = false
        private set

    /** 是否正在發出自己的凍結或解除。其他執行緒讀取。 */
    @Volatile
    var changing: Boolean = false
        private set

    /** 登記中的暫停條件。 */
    private var target: Target? = null

    /** 是否有登記中的暫停條件。 */
    val pending: Boolean
        get() = target != null

    /**
     * 當場開始暫停。
     *
     * @return 開始時為 true；版本沒有凍結、世界已經凍結或已在暫停中時為 false。
     */
    fun hold(): Boolean {
        if (holding || frozen() != false) return false
        change(frozen = true)
        holding = true
        return true
    }

    /**
     * 結束這裡開始的暫停。
     *
     * @return 解除了凍結時為 true；沒有在暫停，或世界已被別人解除凍結時為 false。
     */
    fun release(): Boolean {
        if (!holding) return false
        holding = false
        if (frozen() != true) return false
        change(frozen = false)
        return true
    }

    /**
     * 登記在 [condition] 成立的那一刻結束時開始暫停，取代之前登記的條件。
     *
     * @param condition 條件。
     * @return 暫停開始時以 true 完成；不能開始、被取代或 [cancel] 時以 false 完成；條件丟出例外時以那個例外完成。
     */
    fun holdWhen(condition: () -> Boolean): Deferred<Boolean> {
        val reached = CompletableDeferred<Boolean>()
        target?.reached?.complete(false)
        target = Target(condition, reached)
        return reached
    }

    /** 取消登記中的暫停條件，以 false 完成。 */
    fun cancel() {
        target?.reached?.complete(false)
        target = null
    }

    /** 刻結束：登記的條件成立時開始暫停。 */
    fun onTickEnd() {
        val current = target ?: return
        if (holding) return
        val met = try {
            current.condition()
        } catch (e: RuntimeException) {
            target = null
            current.reached.completeExceptionally(e)
            return
        }
        if (!met) return
        target = null
        current.reached.complete(hold())
    }

    /**
     * 發出自己的凍結或解除。
     *
     * @param frozen 是否凍結。
     */
    private fun change(frozen: Boolean) {
        changing = true
        try {
            setFrozen(frozen)
        } finally {
            changing = false
        }
    }
}
