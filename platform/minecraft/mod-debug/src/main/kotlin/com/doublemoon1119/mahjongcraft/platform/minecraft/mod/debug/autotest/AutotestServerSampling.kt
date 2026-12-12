package com.doublemoon1119.mahjongcraft.platform.minecraft.mod.debug.autotest

import java.util.concurrent.CompletableFuture
import java.util.concurrent.CompletionException
import java.util.concurrent.Executor
import java.util.concurrent.RejectedExecutionException

/**
 * 等待時在另一個執行緒（例如伺服器）讀取，在等待的執行緒判斷讀到的內容。
 *
 * - 每次 [poll] 最多排入一次讀取：前一次還沒讀完時回報還在等，讀完才判斷並在下一次 [poll] 排入新的讀取。
 * - 判斷在呼叫 [poll] 的執行緒執行，可以記錄檢查。
 * - 只在同一個協程中使用。
 *
 * @param S 讀到的內容。
 * @property executor 執行讀取的執行緒。
 * @property sample 讀取一次。
 */
internal class AutotestServerSampling<S>(private val executor: Executor, private val sample: () -> S) {
    /** 排入、還沒判斷的讀取。 */
    private var pending: CompletableFuture<S>? = null

    /**
     * 檢查一次。
     *
     * @param T 等到的值。
     * @param evaluate 判斷讀到的內容。
     * @return 讀取還沒完成時為還在等；[executor] 不接受讀取或讀取丟出例外時為失敗；否則為 [evaluate] 的結果。
     */
    fun <T> poll(evaluate: (S) -> AutotestWaitOutcome<T>): AutotestWaitOutcome<T> {
        val current = pending ?: try {
            CompletableFuture.supplyAsync(sample, executor).also { pending = it }
        } catch (rejected: RejectedExecutionException) {
            return AutotestWaitOutcome.Failed("The read could not be scheduled: $rejected")
        }
        if (!current.isDone) return AutotestWaitOutcome.Pending("Waiting for a read")
        pending = null
        val read = try {
            current.join()
        } catch (failure: CompletionException) {
            return AutotestWaitOutcome.Failed("The read failed: ${failure.cause ?: failure}")
        }
        return evaluate(read)
    }
}
