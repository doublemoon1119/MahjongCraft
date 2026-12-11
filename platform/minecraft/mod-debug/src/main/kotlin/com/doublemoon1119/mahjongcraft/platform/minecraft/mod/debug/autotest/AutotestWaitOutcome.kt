package com.doublemoon1119.mahjongcraft.platform.minecraft.mod.debug.autotest

/**
 * 等待中一次檢查的結果。
 *
 * @param T 等到時得到的值的型別。
 */
internal sealed interface AutotestWaitOutcome<out T> {
    /**
     * 還沒等到，繼續等。
     *
     * @property observation 這次看到的情況，寫進等待紀錄。
     */
    data class Pending(val observation: String) : AutotestWaitOutcome<Nothing>

    /**
     * 等到了。
     *
     * @property value 得到的值。
     */
    data class Ready<T>(val value: T) : AutotestWaitOutcome<T>

    /**
     * 已經不可能等到，停止等待。
     *
     * @property reason 原因。
     */
    data class Failed(val reason: String) : AutotestWaitOutcome<Nothing>
}

/**
 * 一項等待結束的結果。
 *
 * @param T 等到時得到的值的型別。
 */
internal sealed interface AutotestWaitResult<out T> {
    /**
     * 等到了。
     *
     * @property value 得到的值。
     */
    data class Ready<T>(val value: T) : AutotestWaitResult<T>

    /**
     * 沒有等到就結束。
     *
     * @property reason 原因。
     */
    data class Failed(val reason: String) : AutotestWaitResult<Nothing>
}
