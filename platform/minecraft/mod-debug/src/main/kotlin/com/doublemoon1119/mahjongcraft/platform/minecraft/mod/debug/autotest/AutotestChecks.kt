package com.doublemoon1119.mahjongcraft.platform.minecraft.mod.debug.autotest

import kotlinx.coroutines.Job

/** 自動測試步驟記錄檢查與等待的共用部分，用戶端與伺服器的步驟都使用。 */
internal interface AutotestChecks {
    /**
     * 記錄一項檢查。
     *
     * @param name 檢查內容。
     * @param passed 是否通過。
     * @param detail 補充說明，例如失敗時的實際狀態。
     * @return [passed]。
     */
    fun check(name: String, passed: Boolean, detail: String? = null): Boolean

    /**
     * 等到 [poll] 回報等到或不可能等到，沒有時限，見 [awaitWaitOutcome]。
     *
     * @param operation 在等什麼，寫進等待紀錄與失敗原因。
     * @param poll 每次檢查，可以暫停（例如讀取權威資料）。
     * @return 等到的值或失敗原因。
     */
    suspend fun <T> awaitOutcome(operation: String, poll: suspend () -> AutotestWaitOutcome<T>): AutotestWaitResult<T>

    /**
     * 等待並把結果記為一項檢查，見 [awaitOutcome]。
     *
     * @param name 檢查內容。
     * @param operation 在等什麼。
     * @param poll 每次檢查。
     * @return 等到的值。沒有等到時為 null，失敗原因已記在檢查中。
     */
    suspend fun <T : Any> awaitCheck(name: String, operation: String, poll: suspend () -> AutotestWaitOutcome<T>): T? = when (val result = awaitOutcome(operation, poll)) {
        is AutotestWaitResult.Ready -> result.value.also { check(name, passed = true) }
        is AutotestWaitResult.Failed -> null.also { check(name, passed = false, detail = result.reason) }
    }

    /**
     * 等一個排入的工作結束，沒有時限，見 [awaitOutcome]。只在沒有等到時記一項失敗的檢查；工作的結果由呼叫端再讀一次確認。
     *
     * @param name 檢查的名稱。
     * @param job 排入的工作。null 表示操作沒有排入。
     * @return 工作正常結束時為 true。
     */
    suspend fun awaitJob(name: String, job: Job?): Boolean {
        if (job == null) return check(name, passed = false, detail = "The operation was not queued")
        val result = awaitOutcome("the queued operation for: $name") {
            when {
                !job.isCompleted -> AutotestWaitOutcome.Pending("The operation is running")
                job.isCancelled -> AutotestWaitOutcome.Failed("The operation was cancelled or failed")
                else -> AutotestWaitOutcome.Ready(Unit)
            }
        }
        return result is AutotestWaitResult.Ready || check(name, passed = false, detail = (result as AutotestWaitResult.Failed).reason)
    }
}
