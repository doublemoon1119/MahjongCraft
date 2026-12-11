package com.doublemoon1119.mahjongcraft.platform.minecraft.mod.server.concurrency

import com.doublemoon1119.mahjongcraft.platform.minecraft.mod.logging.mahjongCraftLogger
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineDispatcher
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.launch
import kotlin.time.Duration
import kotlin.time.Duration.Companion.seconds

/**
 * 在伺服器主執行緒依序執行關服收尾，等待期間持續處理排給主執行緒的協程工作。
 *
 * - 收尾以主執行緒協程執行。暫停等待時不佔住主執行緒，在途協程與被取消的協程都能回到主執行緒繼續並釋放持有的鎖。
 * - 步驟丟出取消以外的 [Exception]，或收尾本身仍有效時步驟自己丟出取消，只記錄錯誤，其餘步驟照常執行。
 * - 一般步驟共用等待時限。逾時時記錄停在哪一步並要求取消剩下的收尾，再以 [cancellationGrace] 為時限等它收尾，讓關服繼續。
 *   這些時限只限制等待：在主執行緒上同步執行的工作會超過它們，被取消但不配合取消的工作也可能在之後繼續。
 * - 接著逐一嘗試最後的收尾步驟，每一步有自己的時限，前一組不保證已經結束。
 *   放在這裡的是下一次啟動前必須完成的重設，例如解除存檔接線與清除 session 狀態，同一程序之後開啟的世界才能正常使用。
 * - 等待本身拋出例外時，取消那一段的工作並在取消寬限內嘗試等它收尾，尚未執行的一般步驟不再前進；之後仍逐一嘗試每一個最後步驟。
 *   全部嘗試完才拋出第一個例外，其餘依發生順序為它的 suppressed。原本的工作不保證已經結束。
 *
 * @property mainDispatcher 伺服器主執行緒排程器。
 * @property drain 在主執行緒直接處理排入工作的入口。
 * @property cancellationGrace 一組步驟逾時或等待失敗而被取消之後，等它收尾的上限。
 */
class ServerStopRunner(
    private val mainDispatcher: CoroutineDispatcher,
    private val drain: MainThreadDrain,
    private val cancellationGrace: Duration = CANCELLATION_GRACE,
) {
    /** 記錄逾時與收尾失敗。 */
    private val logger = mahjongCraftLogger(ServerStopRunner::class)

    /**
     * 關服收尾的一個步驟。
     *
     * @property name 失敗或逾時時寫入記錄的步驟名稱。
     * @property action 步驟內容。
     */
    class StopStep(
        val name: String,
        val action: suspend () -> Unit,
    )

    /**
     * 依序執行關服收尾，等待至時限；逾時或等待失敗時要求取消並在寬限內嘗試等它收尾，再逐一嘗試 [finalSteps]。只能在伺服器主執行緒呼叫。
     *
     * @param steps 依序執行的收尾步驟。
     * @param finalSteps 一般步驟結束、逾時或等待失敗之後，依序嘗試的收尾步驟。每一步各自計時，前一步逾時也照樣嘗試下一步。
     * @param timeout 等待一般步驟的上限。
     * @param finalTimeout 等待每一個最後收尾步驟的上限。
     * @return 失敗或未在時限內完成的步驟名稱，依步驟順序排列。全部完成時為空清單。
     * @throws Throwable 等待拋出例外時，在全部最後步驟嘗試完之後拋出第一個。
     */
    fun run(
        steps: List<StopStep>,
        finalSteps: List<StopStep> = emptyList(),
        timeout: Duration = STOP_TIMEOUT,
        finalTimeout: Duration = FINAL_STEP_TIMEOUT,
    ): List<String> {
        val drainFailures = mutableListOf<Throwable>()
        val unfinished = runReporting(steps, finalSteps, timeout, finalTimeout) { drainFailures += it }
        drainFailures.firstOrNull()?.let { first ->
            drainFailures.drop(1).forEach { other -> if (other !== first) first.addSuppressed(other) }
            throw first
        }
        return unfinished
    }

    /**
     * 與 [run] 相同，但等待拋出的例外不合併、不拋出，依發生順序交給 [onWaitFailure]，讓呼叫端與自己的失敗一起合併。
     *
     * @param steps 依序執行的收尾步驟。
     * @param finalSteps 一般步驟結束、逾時或等待失敗之後，依序嘗試的收尾步驟。
     * @param timeout 等待一般步驟的上限。
     * @param finalTimeout 等待每一個最後收尾步驟的上限。
     * @param onWaitFailure 收到等待拋出的每一個例外。
     * @return 失敗或未在時限內完成的步驟名稱，依步驟順序排列。
     */
    fun runReporting(
        steps: List<StopStep>,
        finalSteps: List<StopStep> = emptyList(),
        timeout: Duration = STOP_TIMEOUT,
        finalTimeout: Duration = FINAL_STEP_TIMEOUT,
        onWaitFailure: (Throwable) -> Unit,
    ): List<String> {
        val drainFailures = mutableListOf<Throwable>()
        val unfinished = runSequence(steps = steps, timeout = timeout, label = "Server stop cleanup", drainFailures = drainFailures) +
            finalSteps.flatMap { step ->
                runSequence(steps = listOf(step), timeout = finalTimeout, label = "Final server stop cleanup", drainFailures = drainFailures)
            }
        drainFailures.forEach(onWaitFailure)
        return unfinished
    }

    /**
     * 在主執行緒協程依序執行一組步驟，超過時限時取消剩下的步驟。
     *
     * @param steps 依序執行的步驟。
     * @param timeout 等待全部步驟的上限。
     * @param label 寫入記錄的這組步驟名稱。
     * @param drainFailures 等待拋出的例外，依發生順序加在這裡。
     * @return 失敗或未在時限內完成的步驟名稱。
     */
    private fun runSequence(
        steps: List<StopStep>,
        timeout: Duration,
        label: String,
        drainFailures: MutableList<Throwable>,
    ): List<String> {
        if (steps.isEmpty()) return emptyList()
        val unfinished = mutableListOf<String>()
        var nextIndex = 0

        // 步驟自己丟出的取消只記錄；收尾本身被取消時由 ensureActive 往外丟，取消沒有被吞掉。
        @Suppress("SuspendFunSwallowedCancellation")
        val job = CoroutineScope(SupervisorJob()).launch(mainDispatcher) {
            while (nextIndex < steps.size) {
                ensureActive()
                val step = steps[nextIndex]
                try {
                    step.action()
                } catch (cancellation: CancellationException) {
                    ensureActive()
                    logger.error("{} step '{}' was cancelled", label, step.name, cancellation)
                    unfinished += step.name
                } catch (exception: Exception) {
                    logger.error("{} step '{}' failed", label, step.name, exception)
                    unfinished += step.name
                }
                nextIndex++
            }
        }
        var waitFailed = false
        val finished = try {
            drain.drainUntil(isDone = { job.isCompleted }, timeout = timeout)
        } catch (failure: Throwable) {
            logger.error("{} failed while waiting at step '{}'; cancelling it and continuing shutdown", label, steps.getOrNull(nextIndex)?.name, failure)
            drainFailures += failure
            waitFailed = true
            false
        }
        if (!finished) {
            val remaining = steps.drop(nextIndex).map(StopStep::name)
            if (!waitFailed) {
                logger.error(
                    "{} did not finish within {} at step '{}'; skipped {} and continuing shutdown",
                    label,
                    timeout,
                    remaining.firstOrNull(),
                    remaining.drop(1),
                )
            }
            job.cancel()
            try {
                drain.drainUntil(isDone = { job.isCompleted }, timeout = cancellationGrace)
            } catch (failure: Throwable) {
                logger.error("{} failed while waiting for the cancelled cleanup to finish", label, failure)
                drainFailures += failure
            }
            unfinished += remaining
        }
        return unfinished
    }

    /** 關服收尾時限所在的伴生物件。 */
    companion object {
        /** 等待一般收尾步驟的預設上限。 */
        val STOP_TIMEOUT: Duration = 10.seconds

        /** 等待每一個最後收尾步驟的預設上限。這些步驟只做重設，正常很快結束。 */
        val FINAL_STEP_TIMEOUT: Duration = 5.seconds

        /** 逾時取消後，讓被取消的收尾回到主執行緒結束的預設時間。 */
        val CANCELLATION_GRACE: Duration = 1.seconds
    }
}
