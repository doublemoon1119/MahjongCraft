package com.doublemoon1119.mahjongcraft.platform.minecraft.mod.server.event.state

import com.doublemoon1119.mahjongcraft.platform.minecraft.mod.logging.mahjongCraftLogger
import com.doublemoon1119.mahjongcraft.platform.minecraft.mod.server.event.ownership.TablePresentationOwnership
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CompletableDeferred

/**
 * 一次同步准入的一批呈現項目，追蹤每一步是否有項目被接受，以及被接受的項目各自如何結算。只追蹤，不改變項目的行為。
 *
 * - 以 [admit] 建立。每一步以 [step] 提交；提交期間同一執行緒經 [TablePresentationOwnership] 被接受的項目都登記為這一步的成員。
 * - 一步沒有被接受的項目時，佇列已關閉記為 [PresentationBatchResult.REJECTED]，其他記為 [PresentationBatchResult.ADMISSION_FAILED]；
 *   在 [admit] 返回前就已記下。
 * - [admit] 返回（包括丟出例外）時封閉；封閉且所有成員都結算後以 [PresentationBatchResult] 的順序選定一次結果。
 * - 成員在佇列的提交回呼內登記，在不需要世界的結算動作內回報，所以佇列很快結算也不會在登記之前回報。
 */
class PresentationBatch private constructor() {
    /** 保護下列欄位。不在鎖內呼叫任何外部程式。 */
    private val lock = Any()

    /** 已封閉，不再有新成員。 */
    private var sealed = false

    /** 尚未結算的成員數。 */
    private var unsettled = 0

    /** 目前這一步被接受的成員數。 */
    private var acceptedInStep = 0

    /** 目前這一步有提交被佇列以「已關閉」拒絕。 */
    private var closedInStep = false

    /** 目前為止各種結果，依 [PresentationBatchResult] 的順序取最前面的。 */
    private var worst = PresentationBatchResult.COMPLETED

    /** 選定的結果。 */
    private val result = CompletableDeferred<PresentationBatchResult>()

    /** 封閉時依登記順序執行的動作，見 [onSealed]。只在提交的執行緒讀寫。 */
    private val sealActions = mutableListOf<() -> Unit>()

    /**
     * 登記封閉時執行的動作，例如牌牆檢查之後的步驟有沒有接手它的資源。在提交期間呼叫；動作在封閉時、提交的執行緒上執行，
     * 那時這一批已不在提交中。
     *
     * @param action 動作。丟出的例外記錄後忽略，不影響其他動作與結果。
     */
    internal fun onSealed(action: () -> Unit) {
        synchronized(lock) { check(!sealed) { "The presentation batch is sealed" } }
        sealActions += action
    }

    /**
     * 等這一批的結果。
     *
     * @return 封閉且所有成員都結算後選定的結果。
     */
    suspend fun await(): PresentationBatchResult = result.await()

    /**
     * 提交一步。提交期間同一執行緒被接受的項目登記為成員；沒有任何被接受的項目時記為准入失敗或被拒。
     *
     * @param submit 同步提交這一步的項目，例如呼叫發布器的一個方法。
     */
    fun step(submit: () -> Unit) {
        synchronized(lock) {
            check(!sealed) { "The presentation batch is sealed" }
            acceptedInStep = 0
            closedInStep = false
        }
        val previous = submitting.get()
        submitting.set(this)
        try {
            submit()
        } catch (thrown: Throwable) {
            record(PresentationBatchResult.ADMISSION_FAILED)
            throw thrown
        } finally {
            submitting.set(previous)
        }
        val missing = synchronized(lock) {
            when {
                acceptedInStep > 0 -> null
                closedInStep -> PresentationBatchResult.REJECTED
                else -> PresentationBatchResult.ADMISSION_FAILED
            }
        }
        missing?.let(::record)
    }

    /** 佇列以「已關閉」拒絕這一步的一次提交。 */
    internal fun noteClosed() {
        synchronized(lock) { closedInStep = true }
    }

    /**
     * 登記一個被接受的成員。在佇列的提交回呼內、項目可被認領之前呼叫。
     *
     * @return 成員，結算時回報。
     */
    internal fun register(): Member {
        synchronized(lock) {
            check(!sealed) { "The presentation batch is sealed" }
            acceptedInStep++
            unsettled++
        }
        return Member()
    }

    /**
     * 記下一種結果，保留順序較前的。
     *
     * @param outcome 結果。
     */
    private fun record(outcome: PresentationBatchResult) {
        synchronized(lock) { if (outcome < worst) worst = outcome }
    }

    /** 封閉這一批並執行 [onSealed] 登記的動作；所有成員都已結算時選定結果。 */
    @Suppress("TooGenericExceptionCaught")
    private fun seal() {
        synchronized(lock) { sealed = true }
        sealActions.forEach { action ->
            try {
                action()
            } catch (failure: Exception) {
                logger.error("A presentation batch seal action failed", failure)
            }
        }
        val chosen = synchronized(lock) {
            sealed = true
            worst.takeIf { unsettled == 0 }
        }
        chosen?.let(result::complete)
    }

    /**
     * 一個成員結算。
     *
     * @param outcome 這個成員的結果。
     */
    private fun settle(outcome: PresentationBatchResult) {
        val chosen = synchronized(lock) {
            if (outcome < worst) worst = outcome
            unsettled--
            worst.takeIf { sealed && unsettled == 0 }
        }
        chosen?.let(result::complete)
    }

    /** 被接受的一個項目。本體記錄開始與失敗，結算時回報一次。 */
    internal inner class Member {
        /** 本體已開始。 */
        @Volatile
        private var started = false

        /** 本體已正常返回。 */
        @Volatile
        private var returned = false

        /** 本體丟出的例外。 */
        @Volatile
        private var failure: Throwable? = null

        /** 已回報。 */
        private var settled = false

        /**
         * 執行本體並記錄開始與丟出的例外，例外照原樣往外丟。
         *
         * @param body 項目原本的本體。
         */
        @Suppress("SuspendFunSwallowedCancellation")
        suspend fun run(body: suspend () -> Unit) {
            started = true
            // 記下本體丟出的例外（含取消）給結算回報，再把同一個例外往外丟，取消沒有被吞掉。
            try {
                body()
                returned = true
            } catch (thrown: Throwable) {
                failure = thrown
                throw thrown
            }
        }

        /** 結算時回報結果，只回報一次。 */
        fun settle() {
            synchronized(lock) {
                if (settled) return
                settled = true
            }
            val outcome = when {
                !started -> PresentationBatchResult.NOT_STARTED
                failure is CancellationException -> PresentationBatchResult.CANCELLED
                failure != null -> PresentationBatchResult.FAILED
                // 佇列強制退休時先結算、不等被取消的本體收尾，這時本體還沒返回也還沒記下取消。
                !returned -> PresentationBatchResult.CANCELLED
                else -> PresentationBatchResult.COMPLETED
            }
            this@PresentationBatch.settle(outcome)
        }
    }

    /** 建立批次與目前提交中的批次。 */
    companion object {
        /** 記錄准入時丟出的例外。 */
        private val logger = mahjongCraftLogger(PresentationBatch::class)

        /** 目前執行緒正在提交的批次。 */
        private val submitting = ThreadLocal<PresentationBatch?>()

        /**
         * 目前執行緒正在 [step] 中提交的批次。
         *
         * @return 批次。不在提交中時為 null。
         */
        internal fun current(): PresentationBatch? = submitting.get()

        /**
         * 建立一批並以 [steps] 同步提交，返回時（包括丟出例外）封閉。
         *
         * - [steps] 丟出 [Exception] 時記為准入失敗，不再提交之後的步驟，照常回傳批次。
         * - 丟出其他 [Throwable]（例如 [Error]）時記為准入失敗、封閉後照原樣往外丟。
         *
         * @param steps 以 [step] 提交每一步。
         * @return 已封閉的批次。
         */
        @Suppress("TooGenericExceptionCaught")
        fun admit(steps: (PresentationBatch) -> Unit): PresentationBatch {
            val batch = PresentationBatch()
            try {
                steps(batch)
            } catch (failure: Exception) {
                logger.error("Admitting a presentation batch failed", failure)
                batch.record(PresentationBatchResult.ADMISSION_FAILED)
            } catch (fatal: Throwable) {
                batch.record(PresentationBatchResult.ADMISSION_FAILED)
                throw fatal
            } finally {
                batch.seal()
            }
            return batch
        }
    }
}
