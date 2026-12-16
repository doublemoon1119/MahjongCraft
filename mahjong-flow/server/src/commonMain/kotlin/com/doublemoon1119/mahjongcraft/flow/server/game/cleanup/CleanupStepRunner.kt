package com.doublemoon1119.mahjongcraft.flow.server.game.cleanup

import com.doublemoon1119.mahjongcraft.flow.common.error.platform.ExtensionFailurePolicy
import com.doublemoon1119.mahjongcraft.flow.common.error.platform.isIsolatableInSynchronousCall
import com.doublemoon1119.mahjongcraft.flow.server.game.abort.GameFailureDiagnosticsReporter
import com.doublemoon1119.mahjongcraft.flow.server.state.CommitFailureDeferral
import com.doublemoon1119.mahjongcraft.flow.server.state.attachSuppressedOnce
import com.doublemoon1119.mahjongcraft.flow.server.state.deferringCommitFailures
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Job
import kotlinx.coroutines.NonCancellable
import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.withContext
import kotlin.uuid.Uuid

/**
 * [CleanupSteps] 的實作。一個實例只服務一次提交後的收尾，用完呼叫 [finish]。
 *
 * - 呼叫端的取消以建立時的 [callerJob] 判斷。步驟改在不可取消的情境中執行後，情境中的 Job 已不是呼叫端的 Job。
 * - 步驟或回報器丟出的取消，只在 [callerJob] 已被取消時算收尾取消；記下的取消一律是 [callerJob] 的取消。
 * - 不可隔離的錯誤有 [deferral] 時記在其中，由呼叫端的 [deferringCommitFailures] 在收尾後丟出。沒有時由 [finish] 丟出。
 * - 步驟依序執行，狀態不需要同步。
 *
 * @property venueId 收尾所屬的場地。
 * @property reporter 接收可隔離的步驟失敗。
 * @property failurePolicy 判斷失敗能否隔離。
 * @property callerJob 呼叫端的 Job。沒有時不檢查呼叫端取消。
 * @property deferral 呼叫端的提交後錯誤容器。
 */
internal class CleanupStepRunner private constructor(
    private val venueId: Uuid,
    private val reporter: GameFailureDiagnosticsReporter,
    private val failurePolicy: ExtensionFailurePolicy,
    private val callerJob: Job?,
    private val deferral: CommitFailureDeferral?,
) : CleanupSteps {
    /** 呼叫端的取消。記下之後的步驟都在不可取消的情境中執行。 */
    private var cancellation: CancellationException? = null

    /** 沒有 [deferral] 時依發生順序保留的不可隔離錯誤。 */
    private val fatalFailures = mutableListOf<Throwable>()

    // 取消記下後由 finish 原樣丟出，讓其餘收尾先在不可取消的情境中完成，取消沒有被吞掉。
    @Suppress("SuspendFunSwallowedCancellation")
    override suspend fun step(name: String, recipientId: Uuid?, block: suspend () -> Unit): Boolean {
        noteCallerCancellation()
        return try {
            if (cancellation == null) block() else withContext(NonCancellable) { block() }
            true
        } catch (cancelled: CancellationException) {
            onStepCancelled(name, recipientId, cancelled)
            false
        } catch (failure: Throwable) {
            if (failurePolicy.isIsolatable(failure)) report(name, recipientId, failure) else recordFatal(failure)
            false
        }
    }

    override fun runSynchronously(name: String, recipientId: Uuid?, block: () -> Unit): Boolean {
        noteCallerCancellation()
        return try {
            block()
            true
        } catch (cancelled: CancellationException) {
            onStepCancelled(name, recipientId, cancelled)
            false
        } catch (failure: Throwable) {
            if (failurePolicy.isIsolatableInSynchronousCall(failure)) report(name, recipientId, failure) else recordFatal(failure)
            false
        }
    }

    /**
     * 呼叫回報器。回報器丟出的失敗不再回報給回報器：
     *
     * - 取消：呼叫端已被取消時記下呼叫端的取消，之後的步驟在不可取消的情境中執行，結束收尾時丟出；呼叫端仍在進行或沒有 Job 時略過。
     * - 其他可隔離的失敗略過。
     * - 不可隔離的錯誤與步驟的嚴重錯誤一起保留。
     *
     * @param report 呼叫回報器的同步動作。
     */
    fun runReporter(report: () -> Unit) {
        try {
            report()
        } catch (_: CancellationException) {
            noteCallerCancellation()
        } catch (failure: Throwable) {
            if (!failurePolicy.isIsolatable(failure)) recordFatal(failure)
        }
    }

    /**
     * 結束這次收尾，把保留的取消或錯誤往外丟。沒有時直接返回。
     *
     * - 結束前再確認一次呼叫端：之前只有錯誤、之後才被取消時，同樣丟出呼叫端的取消。
     * - 有取消時丟出呼叫端的取消，未交給 [deferral] 的錯誤依序附在其 suppressed 中；交給 [deferral] 的由呼叫端附上。
     * - 沒有取消時丟出第一個未交給 [deferral] 的錯誤，其餘附在其 suppressed 中。
     */
    fun finish() {
        noteCallerCancellation()
        val failures = fatalFailures.toList()
        cancellation?.let { cancelled ->
            cancelled.attachSuppressedOnce(failures)
            throw cancelled
        }
        val first = failures.firstOrNull() ?: return
        first.attachSuppressedOnce(failures.drop(1))
        throw first
    }

    /**
     * 步驟丟出取消時：呼叫端已被取消時記下呼叫端的取消（不回報）；呼叫端仍在進行或沒有 Job 時，當成這個步驟可隔離的失敗回報。
     *
     * @param name 步驟名稱。
     * @param recipientId 步驟針對的玩家。
     * @param cancelled 步驟丟出的取消。
     */
    private fun onStepCancelled(name: String, recipientId: Uuid?, cancelled: CancellationException) {
        noteCallerCancellation()
        if (cancellation == null) report(name, recipientId, cancelled)
    }

    /** 呼叫端已被取消且還沒有記下取消時，記下呼叫端的取消。 */
    private fun noteCallerCancellation() {
        val job = callerJob ?: return
        if (cancellation != null || !job.isCancelled) return
        try {
            job.ensureActive()
        } catch (cancelled: CancellationException) {
            cancellation = cancelled
        }
    }

    /**
     * 回報一個可隔離的步驟失敗。
     *
     * @param name 步驟名稱。
     * @param recipientId 步驟針對的玩家。
     * @param failure 步驟丟出的失敗。
     */
    private fun report(name: String, recipientId: Uuid?, failure: Throwable) {
        runReporter { reporter.onCleanupStepFailed(venueId, name, recipientId, failure) }
    }

    /**
     * 保留一個不可隔離的錯誤。
     *
     * @param failure 不可隔離的錯誤。
     */
    private fun recordFatal(failure: Throwable) {
        if (deferral != null) deferral.record(failure) else fatalFailures += failure
    }

    /** [create] 所在的伴生物件。 */
    companion object {
        /**
         * 以目前協程的 Job 與提交後錯誤容器建立收尾。
         *
         * @param venueId 收尾所屬的場地。
         * @param reporter 接收可隔離的步驟失敗。
         * @param failurePolicy 判斷失敗能否隔離。
         * @return 尚未執行任何步驟的收尾。
         */
        suspend fun create(
            venueId: Uuid,
            reporter: GameFailureDiagnosticsReporter,
            failurePolicy: ExtensionFailurePolicy,
        ): CleanupStepRunner {
            val context = currentCoroutineContext()
            return CleanupStepRunner(venueId, reporter, failurePolicy, context[Job], context[CommitFailureDeferral])
        }
    }
}
