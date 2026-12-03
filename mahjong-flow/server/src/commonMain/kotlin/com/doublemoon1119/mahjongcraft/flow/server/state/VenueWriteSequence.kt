package com.doublemoon1119.mahjongcraft.flow.server.state

import com.doublemoon1119.mahjongcraft.flow.common.error.internal.ExtensionFailurePolicy
import com.doublemoon1119.mahjongcraft.flow.server.game.service.GameFailureDiagnosticsReporter
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.CoroutineDispatcher
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.CoroutineStart
import kotlinx.coroutines.DelicateCoroutinesApi
import kotlinx.coroutines.Job
import kotlinx.coroutines.NonCancellable
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.withContext
import kotlinx.coroutines.withTimeoutOrNull
import kotlin.concurrent.atomics.AtomicLong
import kotlin.concurrent.atomics.AtomicReference
import kotlin.concurrent.atomics.ExperimentalAtomicApi
import kotlin.concurrent.atomics.fetchAndIncrement
import kotlin.coroutines.AbstractCoroutineContextElement
import kotlin.coroutines.CoroutineContext
import kotlin.time.Duration
import kotlin.uuid.Uuid

/**
 * 每個場地一條的等待式寫入序列。同一個執行階段只有一個實例，下一個執行階段使用新的實例。
 *
 * 寫入：
 *
 * - 同一場地的 [write] 依取得序列的順序一次一個執行；排隊者依進入等待的先後取得。不同場地互不等待。
 * - 區塊只做短提交。等待 AI、動畫、網路或其他外部回呼都在序列外，回來後另發一次寫入並核對身分。
 * - 持有序列的協程、它的子協程與交接步驟都不能再呼叫 [write]，呼叫會立即失敗而不是等待自己。
 *
 * 交接：
 *
 * - 區塊中以 [VenueWriteScope.handOff] 登記的步驟，在這次寫入解鎖之後於序列自己的作用域執行，與呼叫端是否被取消無關。
 * - 同一場地依取得序列的順序一批一批執行：前一批結算完成，下一批才開始，即使中間的批次被取消。不同場地之間沒有順序。
 * - 可隔離的步驟失敗交給 [reporter] 後繼續執行同一批的後續步驟。不可隔離的錯誤，以及回報器、[failurePolicy]、放棄回呼本身的失敗，
 *   在該批結算時一次交給 [failureSink]。
 *
 * 關閉：
 *
 * - [close] 之後不再接受新的寫入。仍在排隊的寫入取得序列時被拒絕；已在執行的寫入照常完成，並可繼續登記交接。
 * - [abort] 另外取消所有交接：尚未開始的步驟都放棄，計入 [abandonedSteps] 並呼叫其放棄回呼；已開始的步驟依協程取消自行收尾。
 *   被取消或派送被拒絕的單一批次同樣放棄它尚未開始的步驟。
 * - [awaitDrained] 等到沒有排隊、持有中或未結算的交接。
 *
 * 回報器、失敗分類、放棄回呼與 [failureSink] 都在交接的協程中同步呼叫：須快、不可阻塞、能跨執行緒使用，
 * 不得等待同一個序列或它衍生的工作。
 *
 * @param dispatcher 執行交接的調度器。必須執行每個收到的工作，包括首次派送與恢復：不得在派送時直接丟錯或丟棄工作。
 *   派送時要排入佇列稍後執行；若在派送的呼叫中執行，必須像協程的事件迴圈一樣，把執行期間再收到的派送排到目前的工作之後，
 *   以免同一場地大量排隊的交接逐一巢狀恢復而耗盡呼叫堆疊。暫時無法接受工作時，只能由會取消該工作並改派到其他執行者的轉接器處理，
 *   例如 `Executor.asCoroutineDispatcher()`；被取消的批次放棄尚未開始的步驟。違反時交接可能永遠不結算，[awaitDrained] 會逾時。
 * @property reporter 接收可隔離的交接步驟失敗。
 * @property failurePolicy 判斷交接步驟的失敗能否隔離。
 * @property failureSink 接收一批交接中無法隔離的錯誤。
 */
@OptIn(ExperimentalAtomicApi::class)
internal class VenueWriteSequence(
    dispatcher: CoroutineDispatcher,
    private val reporter: GameFailureDiagnosticsReporter,
    private val failurePolicy: ExtensionFailurePolicy,
    private val failureSink: VenueHandoffFailureSink,
) {
    /** 交接協程的父 Job。沒有外部父 Job，正常關閉並排空後結束，中止時取消。 */
    private val job = SupervisorJob()

    /** 執行交接的作用域。 */
    private val handoffs = CoroutineScope(job + dispatcher)

    /** 接受狀態與各場地的登記。 */
    private val state = AtomicReference(SequenceState(Lifecycle.OPEN, emptyMap()))

    /** 關閉後所有登記都已釋放。 */
    private val drained = CompletableDeferred<Unit>()

    /** 從未開始就放棄的交接步驟數。 */
    private val abandoned = AtomicLong(0L)

    /** 交接協程的父 Job。正常關閉並排空後完成，中止時取消。 */
    internal val handoffJob: Job
        get() = job

    /** 目前有登記的場地數。最後一個登記釋放後，場地的登記即移除。 */
    internal val registeredVenueCount: Int
        get() = state.load().entries.size

    /** 從未開始就放棄的交接步驟總數，只增不減。 */
    val abandonedSteps: Long
        get() = abandoned.load()

    /**
     * 取得 [venueId] 的序列後執行 [block]。
     *
     * - 等待中被取消時照常丟出取消，不執行 [block]。
     * - 取得序列後登記這次的交接批次時，同時確認呼叫端未被取消、序列未關閉；取消優先。兩者都通過才執行 [block]，
     *   之後關閉序列也不影響這次寫入。
     * - [block] 丟出的錯誤照常往外傳。已登記的交接交由序列處理，不受呼叫端取消或 [block] 失敗影響；
     *   序列中止或交接被取消、派送被拒絕時，尚未開始的步驟放棄。
     *
     * @param T [block] 的結果型別。
     * @param venueId 要寫入的場地。
     * @param block 持有序列期間的短提交。
     * @return [block] 的結果。
     * @throws VenueWriteSequenceClosedException 序列已關閉。
     * @throws IllegalStateException 在持有序列或執行交接的協程中呼叫。
     */
    suspend fun <T> write(venueId: Uuid, block: suspend VenueWriteScope.() -> T): T {
        rejectInsideSequence()
        val slot = retain(venueId)
        try {
            slot.mutex.lock()
            var holding = false
            try {
                // 交接批次的登記先於接上鏈尾，失敗時鏈尾不會指向永遠不結算的批次。
                retainBatch(venueId, slot, currentCoroutineContext())
                val batch = VenueHandoffBatch(previous = slot.tail)
                slot.tail = batch.ready
                holding = true
                return hold(venueId, slot, batch, block)
            } finally {
                if (!holding) slot.mutex.unlock()
            }
        } finally {
            release(venueId, slot)
        }
    }

    /** 停止接受新的寫入。可重複呼叫。 */
    fun close() {
        transition(Lifecycle.CLOSED)
    }

    /** 停止接受新的寫入並取消所有交接。可重複呼叫，每次都會要求取消。 */
    fun abort() {
        transition(Lifecycle.ABORTED)
        job.cancel()
    }

    /**
     * 等待關閉後的所有寫入與交接結束。
     *
     * 回傳 true 時所有寫入與交接都已結算，[handoffJob] 可能稍後才完成；需要確認協程本身結束時另外等它。
     *
     * @param timeout 最長等待時間。
     * @return 所有登記都已釋放時為 true。逾時為 false，可以再等。
     * @throws IllegalStateException 序列仍開放，或在持有序列或執行交接的協程中呼叫。
     */
    suspend fun awaitDrained(timeout: Duration): Boolean {
        rejectInsideSequence()
        check(state.load().lifecycle != Lifecycle.OPEN) { "Venue write sequence is still open" }
        currentCoroutineContext().ensureActive()
        val done = drained.isCompleted || withTimeoutOrNull(timeout) { drained.await() } != null
        currentCoroutineContext().ensureActive()
        return done
    }

    /**
     * 持有序列執行區塊，結束時解鎖並啟動這次的交接。
     *
     * @param T 區塊的結果型別。
     * @param venueId 寫入的場地。
     * @param slot 場地的登記。
     * @param batch 已登記並接上鏈尾的交接批次。
     * @param block 持有期間的區塊。
     * @return 區塊的結果。
     */
    private suspend fun <T> hold(venueId: Uuid, slot: VenueSlot, batch: VenueHandoffBatch, block: suspend VenueWriteScope.() -> T): T {
        val scope = VenueWriteScope(venueId, batch)
        try {
            return withContext(marker()) {
                scope.bind(coroutineContext[Job])
                scope.block()
            }
        } finally {
            scope.end()
            slot.mutex.unlock()
            startHandoff(venueId, slot, batch)
        }
    }

    /**
     * 解鎖後啟動一批交接。以不可取消的方式開始，作用域已取消時也會執行到結算。
     *
     * @param venueId 交接所屬的場地。
     * @param slot 場地的登記。
     * @param batch 要執行的批次。
     */
    @OptIn(DelicateCoroutinesApi::class)
    private fun startHandoff(venueId: Uuid, slot: VenueSlot, batch: VenueHandoffBatch) {
        handoffs.launch(SequenceMarker(setOf(this)), start = CoroutineStart.ATOMIC) {
            try {
                withContext(NonCancellable) { batch.previous?.await() }
                runSteps(venueId, batch)
            } finally {
                try {
                    withContext(NonCancellable) { settle(venueId, batch) }
                } finally {
                    try {
                        batch.ready.complete(Unit)
                    } finally {
                        release(venueId, slot)
                    }
                }
            }
        }
    }

    /**
     * 依序執行一批的步驟。序列中止或交接被取消後，剩下的步驟都不開始。
     *
     * @param venueId 交接所屬的場地。
     * @param batch 要執行的批次。
     */
    @Suppress("SuspendFunSwallowedCancellation") // 步驟自己的取消照失敗隔離；交接被取消時停止，取消狀態仍留在協程上。
    private suspend fun runSteps(venueId: Uuid, batch: VenueHandoffBatch) {
        for (step in batch.steps) {
            try {
                coroutineScope {
                    if (state.load().lifecycle == Lifecycle.ABORTED) return@coroutineScope
                    ensureActive()
                    step.started = true
                    step.action()
                }
            } catch (cancelled: CancellationException) {
                // 交接本身仍有效時，取消來自步驟自己，與其他失敗一樣隔離。
                if (!currentCoroutineContext().isActive) return
                if (step.started) classify(venueId, step.name, cancelled, batch) else return
            } catch (failure: Throwable) {
                classify(venueId, step.name, failure, batch)
            }
            if (!step.started) return
        }
    }

    /**
     * 回報可隔離的失敗，其餘留到結算時交給 [failureSink]。
     *
     * @param venueId 交接所屬的場地。
     * @param name 步驟名稱。
     * @param failure 步驟丟出的失敗。
     * @param batch 失敗所屬的批次。
     */
    private fun classify(venueId: Uuid, name: String, failure: Throwable, batch: VenueHandoffBatch) {
        val isolatable = try {
            failure is CancellationException || failurePolicy.isIsolatable(failure)
        } catch (policyFailure: Throwable) {
            batch.failures += failure
            batch.failures += policyFailure
            return
        }
        if (!isolatable) {
            batch.failures += failure
            return
        }
        try {
            reporter.onCleanupStepFailed(venueId, name, null, failure)
        } catch (reporterFailure: Throwable) {
            batch.failures += reporterFailure
        }
    }

    /**
     * 結算一批：未開始的步驟計入放棄並呼叫放棄回呼，再把本批的錯誤交給 [failureSink]。
     *
     * @param venueId 交接所屬的場地。
     * @param batch 要結算的批次。
     */
    private fun settle(venueId: Uuid, batch: VenueHandoffBatch) {
        batch.steps.filterNot { it.started }.forEach { step ->
            abandoned.fetchAndIncrement()
            try {
                step.onAbandoned?.invoke()
            } catch (abandonFailure: Throwable) {
                batch.failures += abandonFailure
            }
        }
        if (batch.failures.isEmpty()) return
        try {
            failureSink.onHandoffFailed(venueId, batch.failures.toList())
        } catch (@Suppress("SwallowedException") ignored: Throwable) {
            // 接收點不得丟錯；丟出的錯誤沒有其他去處，略過以免影響後續批次。
        }
    }

    /** 在持有序列或執行交接的協程中呼叫時失敗，包括目前協程情境中保留的外層序列，例如持有者再進入另一個序列的寫入。 */
    private suspend fun rejectInsideSequence() {
        check(currentCoroutineContext()[SequenceMarker]?.contains(this) != true) { "Venue write sequence is already held by this coroutine" }
    }

    /** 加上這個序列後的標記，保留外層已持有的序列。 */
    private suspend fun marker(): SequenceMarker {
        val outer = currentCoroutineContext()[SequenceMarker]?.sequences.orEmpty()
        return SequenceMarker(outer + this)
    }

    /**
     * 登記一個寫入，必要時建立場地的登記。
     *
     * @param venueId 要寫入的場地。
     * @return 場地的登記。
     * @throws VenueWriteSequenceClosedException 序列已關閉。
     */
    private fun retain(venueId: Uuid): VenueSlot {
        while (true) {
            val current = state.load()
            if (current.lifecycle != Lifecycle.OPEN) throw VenueWriteSequenceClosedException()
            val entry = current.entries[venueId] ?: VenueEntry(VenueSlot(), 0)
            val next = current.copy(entries = current.entries + (venueId to entry.copy(refs = entry.refs + 1)))
            if (state.compareAndSet(current, next)) return entry.slot
        }
    }

    /**
     * 替剛取得序列的寫入登記交接批次，這次登記決定寫入是否被接納。持有者的登記仍在，因此場地登記一定存在。
     *
     * @param venueId 場地。
     * @param slot 持有者取得的場地登記。
     * @param caller 寫入呼叫端的協程情境。
     * @throws CancellationException 呼叫端已被取消。
     * @throws VenueWriteSequenceClosedException 序列已關閉。
     */
    private fun retainBatch(venueId: Uuid, slot: VenueSlot, caller: CoroutineContext) {
        while (true) {
            caller.ensureActive()
            val current = state.load()
            if (current.lifecycle != Lifecycle.OPEN) throw VenueWriteSequenceClosedException()
            val entry = checkNotNull(current.entries[venueId]?.takeIf { it.slot === slot }) { "Venue registration is missing" }
            val next = current.copy(entries = current.entries + (venueId to entry.copy(refs = entry.refs + 1)))
            if (state.compareAndSet(current, next)) return
        }
    }

    /**
     * 釋放一個登記。最後一個登記釋放時移除場地的登記；關閉後全部釋放時標記排空。
     *
     * @param venueId 場地。
     * @param slot 取得時的場地登記。
     */
    private fun release(venueId: Uuid, slot: VenueSlot) {
        while (true) {
            val current = state.load()
            val entry = checkNotNull(current.entries[venueId]?.takeIf { it.slot === slot }) { "Venue registration is missing" }
            val entries = if (entry.refs == 1) current.entries - venueId else current.entries + (venueId to entry.copy(refs = entry.refs - 1))
            val next = current.copy(entries = entries)
            if (state.compareAndSet(current, next)) {
                onStateChanged(next)
                return
            }
        }
    }

    /**
     * 把接受狀態推進到 [target]，已中止時維持中止。
     *
     * @param target 要推進到的狀態。
     */
    private fun transition(target: Lifecycle) {
        while (true) {
            val current = state.load()
            if (current.lifecycle >= target) {
                onStateChanged(current)
                return
            }
            val next = current.copy(lifecycle = target)
            if (state.compareAndSet(current, next)) {
                onStateChanged(next)
                return
            }
        }
    }

    /**
     * 關閉後沒有任何登記時標記排空；正常關閉時一併結束交接的父 Job。
     *
     * @param observed 剛寫入或讀到的狀態。
     */
    private fun onStateChanged(observed: SequenceState) {
        if (observed.lifecycle == Lifecycle.OPEN || observed.entries.isNotEmpty()) return
        drained.complete(Unit)
        if (observed.lifecycle == Lifecycle.CLOSED) job.complete()
    }

    /**
     * 標記協程正在持有序列或執行交接。
     *
     * @property sequences 協程所在的序列，包括外層的序列。
     */
    private class SequenceMarker(val sequences: Set<VenueWriteSequence>) : AbstractCoroutineContextElement(SequenceMarker) {
        /**
         * 協程是否在 [sequence] 之中。
         *
         * @param sequence 要確認的序列。
         * @return 在其中時為 true。
         */
        fun contains(sequence: VenueWriteSequence): Boolean = sequence in sequences

        /** 在協程情境中找出標記的鍵。 */
        companion object Key : CoroutineContext.Key<SequenceMarker>
    }
}

/** 序列的接受狀態，依關閉程度排序。 */
private enum class Lifecycle {
    /** 接受新的寫入。 */
    OPEN,

    /** 不接受新的寫入，交接照常執行。 */
    CLOSED,

    /** 不接受新的寫入，交接被取消。 */
    ABORTED,
}

/** 一個場地的鎖與交接尾端。 */
private class VenueSlot {
    /** 場地的寫入鎖。 */
    val mutex = Mutex()

    /** 最後一批交接的完成訊號。只在持有 [mutex] 時讀寫。 */
    var tail: CompletableDeferred<Unit>? = null
}

/**
 * 一個場地的登記。
 *
 * @property slot 場地的鎖與交接尾端。
 * @property refs 排隊中、持有中與未結算交接的數量。
 */
private data class VenueEntry(val slot: VenueSlot, val refs: Int)

/**
 * 序列的狀態。
 *
 * @property lifecycle 接受狀態。
 * @property entries 各場地的登記。
 */
private data class SequenceState(val lifecycle: Lifecycle, val entries: Map<Uuid, VenueEntry>)
