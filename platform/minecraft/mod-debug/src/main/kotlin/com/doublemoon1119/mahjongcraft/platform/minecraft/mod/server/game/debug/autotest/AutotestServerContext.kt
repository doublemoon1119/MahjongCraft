package com.doublemoon1119.mahjongcraft.platform.minecraft.mod.server.game.debug.autotest

import com.doublemoon1119.mahjongcraft.platform.minecraft.mod.debug.autotest.AutotestCheck
import com.doublemoon1119.mahjongcraft.platform.minecraft.mod.debug.autotest.AutotestPendingWaits
import com.doublemoon1119.mahjongcraft.platform.minecraft.mod.debug.autotest.AutotestReplayFingerprint
import com.doublemoon1119.mahjongcraft.platform.minecraft.mod.debug.autotest.AutotestTiming
import com.doublemoon1119.mahjongcraft.platform.minecraft.mod.debug.autotest.AutotestWaitOutcome
import com.doublemoon1119.mahjongcraft.platform.minecraft.mod.debug.autotest.AutotestWaitResult
import com.doublemoon1119.mahjongcraft.platform.minecraft.mod.debug.autotest.autotestPollPause
import com.doublemoon1119.mahjongcraft.platform.minecraft.mod.debug.autotest.awaitWaitOutcome
import kotlinx.coroutines.Job

/**
 * 伺服器自動測試一個步驟的檢查紀錄與等待條件的操作。全部操作都在伺服器主執行緒上執行。
 *
 * @property stepId 步驟識別碼，寫進等待紀錄。
 * @property pendingWaits 這一段的等待紀錄。
 * @property lifetime 等待已不可能結束的原因，例如伺服器停止或測試存檔換掉。還可以等時為 null。
 * @property gameTime 目前的伺服器遊戲刻數，寫進等待紀錄。
 */
internal class AutotestServerContext(
    private val stepId: String,
    private val pendingWaits: AutotestPendingWaits,
    private val lifetime: () -> String?,
    private val gameTime: () -> Long?,
) {
    /** 這個步驟記錄的檢查，依發生順序。 */
    val checks = mutableListOf<AutotestCheck>()

    /** 這個步驟量到的耗時分布，依加入順序。 */
    val timings = mutableListOf<AutotestTiming>()

    /** 這個步驟封存的牌譜指紋，依加入順序。 */
    val replays = mutableListOf<AutotestReplayFingerprint>()

    /**
     * 記錄一項檢查。
     *
     * @param name 檢查內容。
     * @param passed 是否通過。
     * @param detail 補充說明，例如失敗時的實際狀態。
     * @return [passed]。
     */
    fun check(name: String, passed: Boolean, detail: String? = null): Boolean {
        checks += AutotestCheck(name, passed, detail)
        return passed
    }

    /**
     * 等到 [poll] 回報等到或不可能等到，沒有時限，見 [awaitWaitOutcome]。
     *
     * - [lifetime] 回報原因時以失敗結束。
     * - 兩次檢查之間以 [autotestPollPause] 暫停，檢查幾次不影響結果。
     * - 等待期間登記在這一段的等待紀錄。
     *
     * @param operation 在等什麼，寫進等待紀錄與失敗原因。
     * @param poll 每次檢查，可以暫停（例如讀取權威資料）。
     * @return 等到的值或失敗原因。
     */
    suspend fun <T> awaitOutcome(operation: String, poll: suspend () -> AutotestWaitOutcome<T>): AutotestWaitResult<T> = awaitWaitOutcome(
        registration = pendingWaits.register(owner = OWNER, step = stepId, operation = operation, gameTime = gameTime()),
        lifetime = lifetime,
        gameTime = gameTime,
        pause = ::autotestPollPause,
        poll = poll,
    )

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
     * 等一個排入的伺服器工作結束，例如房間操作。沒有排入（資料無法使用）、工作被取消或失敗時記為失敗。
     *
     * @param name 檢查內容。
     * @param job 排入的工作。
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

    private companion object {
        /** 等待紀錄中的等待者。 */
        const val OWNER = "server"
    }
}
