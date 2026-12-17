package com.doublemoon1119.mahjongcraft.flow.server.state.venue

import com.doublemoon1119.mahjongcraft.flow.server.state.AuthoritativeStateStore
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.Job
import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.withContext
import kotlinx.coroutines.withTimeoutOrNull
import kotlin.concurrent.atomics.AtomicReference
import kotlin.concurrent.atomics.ExperimentalAtomicApi
import kotlin.coroutines.AbstractCoroutineContextElement
import kotlin.coroutines.CoroutineContext
import kotlin.time.Duration
import kotlin.uuid.Uuid

/**
 * 取得場地寫入的入口，每個 [AuthoritativeStateStore] 一個（[AuthoritativeStateStore.venueWrites]）。倉庫與直接寫入權威狀態的流程經它取得
 * [VenueWriteProof]，再把證明交給 store。
 *
 * 排隊：
 *
 * - 同一場地的寫入依登記的先後一次一個執行；不同場地互不等待。
 * - 持有任何場地的協程（包括它的子協程）不能再取得場地，呼叫會立即失敗而不是等待；已持有時改用倉庫的已持有入口，見 [requireNoHeldVenueWrite]。
 * - 不等待的取得（[tryWrite]）不會越過已登記但尚未取得的寫入者。
 *
 * 階段：
 *
 * - [VenueWritePhase.INITIALIZING]：只有 [initialize] 區塊內的協程能取得；其他寫入照常登記排隊，[open] 之後依登記順序取得。
 * - [VenueWritePhase.OPEN]：一般寫入。
 * - [VenueWritePhase.CLOSED] 與 [VenueWritePhase.ABORTED]：不再接受新的寫入。排隊中的寫入，以及已輪到但還沒開始執行區塊的寫入，
 *   以 [VenueWriteSequenceClosedException] 失敗；已開始的寫入照常完成。[awaitDrained] 只等已開始的寫入結束。
 *
 * 輪到與開始分開：寫入在輪到之後，以一次原子更新同時確認階段並宣告開始，才執行區塊。不等待的取得在保留場地的同一次更新中宣告開始。
 *
 * @property lease 取得的證明綁定的租約，與 store 的租約相同。
 * @param initialPhase 建立時的階段，只能是 [VenueWritePhase.INITIALIZING] 或 [VenueWritePhase.OPEN]。
 */
@OptIn(ExperimentalAtomicApi::class)
internal class VenueWriteAccess(
    private val lease: VenueWriteLease,
    initialPhase: VenueWritePhase = VenueWritePhase.OPEN,
) {
    init {
        require(initialPhase == VenueWritePhase.INITIALIZING || initialPhase == VenueWritePhase.OPEN) { "Venue writes must start initializing or open" }
    }

    /** 階段與各場地的持有者及排隊者。 */
    private val state = AtomicReference(AccessState(initialPhase, emptyMap()))

    /** 關閉後所有場地都已釋放。 */
    private val drained = CompletableDeferred<Unit>()

    /** 目前的階段。 */
    internal val phase: VenueWritePhase
        get() = state.load().phase

    /** 已關閉或中止，而且沒有任何持有中或排隊中的寫入。 */
    internal val isClosedAndDrained: Boolean
        get() = state.load().let { current -> current.phase == VenueWritePhase.CLOSED && current.venues.isEmpty() }

    /** 有持有中或排隊中寫入的場地數。 */
    internal val registeredVenueCount: Int
        get() = state.load().venues.size

    /**
     * 取得 [venueId] 的寫入後執行 [block]。
     *
     * - 等待中被取消時照常丟出取消，不執行 [block]。
     * - 取得時同時確認呼叫端未被取消、階段仍允許這次寫入；取消優先。
     *
     * @param T [block] 的結果型別。
     * @param venueId 要寫入的場地。
     * @param block 持有寫入期間的提交。收到這次寫入的證明。
     * @return [block] 的結果。
     * @throws VenueWriteSequenceClosedException 已關閉或中止，或排隊期間被關閉。
     * @throws IllegalStateException 目前的協程已持有任何場地。
     */
    internal suspend fun <T> write(venueId: Uuid, block: suspend (VenueWriteProof) -> T): T = writeQueued(venueId, block)

    /**
     * 持有 [venueId] 的寫入執行 [block]：[held] 不為 null 時確認它可用並沿用（倉庫的已持有入口），否則取得 [venueId] 的寫入。
     *
     * @param T [block] 的結果型別。
     * @param venueId 要寫入的場地。
     * @param held 呼叫端已持有的證明。
     * @param block 持有中的提交。
     * @return [block] 的結果。
     * @throws VenueWriteSequenceClosedException 需要取得時已關閉。
     * @throws IllegalStateException [held] 屬於其他執行階段、不可用或不涵蓋 [venueId]，或沒有交出證明卻已持有場地。
     */
    internal suspend fun <T> write(venueId: Uuid, held: VenueWriteProof?, block: suspend (VenueWriteProof) -> T): T {
        if (held == null) return write(venueId, block)
        check(held.lease === lease) { "Venue write proof belongs to another runtime" }
        held.checkUsable(venueId)
        return block(held)
    }

    /**
     * 不等待地取得 [venueId] 的寫入後執行 [block]。場地被持有、有登記等待的寫入、仍在初始化或已關閉時立即回報，不執行 [block]。
     *
     * @param T [block] 的結果型別。
     * @param venueId 要寫入的場地。
     * @param block 持有寫入期間的提交。
     * @return 取得結果。
     * @throws IllegalStateException 目前的協程已持有任何場地。
     */
    internal suspend fun <T> tryWrite(venueId: Uuid, block: suspend (VenueWriteProof) -> T): ImmediateVenueWrite<T> {
        rejectHeld()
        currentCoroutineContext().ensureActive()
        val initializing = isInitializing()
        val ticket = Ticket(initializing)
        while (true) {
            val current = state.load()
            if (current.phase.isClosed) return ImmediateVenueWrite.Closed
            if (current.phase == VenueWritePhase.INITIALIZING && !initializing) return ImmediateVenueWrite.Contended
            if (venueId in current.venues) return ImmediateVenueWrite.Contended
            val next = current.copy(venues = current.venues + (venueId to VenueQueue(holder = ticket, started = true, waiting = emptyList())))
            if (state.compareAndSet(current, next)) break
        }
        try {
            return ImmediateVenueWrite.Acquired(hold(venueId, block))
        } finally {
            release(venueId, ticket)
        }
    }

    /**
     * 以初始化憑證執行 [block]：區塊內（包括子協程）在 [VenueWritePhase.INITIALIZING] 階段也能取得場地，例如載入後的狀態還原。
     *
     * @param T [block] 的結果型別。
     * @param block 初始化工作。
     * @return [block] 的結果。
     * @throws IllegalStateException 不在初始化階段。
     */
    internal suspend fun <T> initialize(block: suspend () -> T): T {
        check(phase == VenueWritePhase.INITIALIZING) { "Venue writes are not initializing" }
        return withContext(InitializationCredential(this)) { block() }
    }

    /**
     * 結束初始化，開始接受一般寫入。初始化期間排隊的寫入依登記順序取得。
     *
     * @throws IllegalStateException 不在初始化階段。
     */
    internal fun open() {
        while (true) {
            val current = state.load()
            check(current.phase == VenueWritePhase.INITIALIZING) { "Venue writes are not initializing" }
            val granted = mutableListOf<Ticket>()
            val venues = current.venues.mapValues { (_, queue) ->
                if (queue.holder != null || queue.waiting.isEmpty()) {
                    queue
                } else {
                    granted += queue.waiting.first()
                    VenueQueue(holder = queue.waiting.first(), started = false, waiting = queue.waiting.drop(1))
                }
            }
            if (state.compareAndSet(current, AccessState(VenueWritePhase.OPEN, venues))) {
                granted.forEach { ticket -> ticket.granted.complete(Unit) }
                return
            }
        }
    }

    /** 停止接受新的寫入，排隊中的寫入以 [VenueWriteSequenceClosedException] 失敗。可重複呼叫；已中止時維持中止。 */
    internal fun close() {
        transition(VenueWritePhase.CLOSED)
    }

    /** 同 [close]，並標記這個執行階段放棄等待持有中的寫入：之後不再允許原地清除。可重複呼叫。 */
    internal fun abort() {
        transition(VenueWritePhase.ABORTED)
    }

    /**
     * 等待關閉後所有持有中的寫入結束。
     *
     * @param timeout 最長等待時間。
     * @return 所有場地都已釋放時為 true。逾時為 false，可以再等。
     * @throws IllegalStateException 仍在初始化或開放中，或目前的協程持有場地寫入。
     */
    internal suspend fun awaitDrained(timeout: Duration): Boolean {
        rejectHeld()
        check(phase.isClosed) { "Venue writes are still open" }
        currentCoroutineContext().ensureActive()
        val done = drained.isCompleted || withTimeoutOrNull(timeout) { drained.await() } != null
        currentCoroutineContext().ensureActive()
        return done
    }

    /**
     * 登記、排隊、持有並執行區塊。
     *
     * @param T 區塊的結果型別。
     * @param venueId 寫入的場地。
     * @param block 持有期間的區塊。
     * @return 區塊的結果。
     */
    private suspend fun <T> writeQueued(venueId: Uuid, block: suspend (VenueWriteProof) -> T): T {
        rejectHeld()
        val caller = currentCoroutineContext()
        caller.ensureActive()
        val ticket = register(venueId, Ticket(isInitializing()))
        var started = false
        try {
            ticket.granted.await()
            caller.ensureActive()
            if (!claimStart(venueId, ticket)) throw VenueWriteSequenceClosedException()
            started = true
        } finally {
            if (!started) withdraw(venueId, ticket)
        }
        try {
            return hold(venueId, block)
        } finally {
            release(venueId, ticket)
        }
    }

    /**
     * 把 [ticket] 登記到 [venueId]：沒有持有者而且階段允許時立即成為持有者，否則排到最後。
     *
     * @param venueId 場地。
     * @param ticket 這次寫入的登記。
     * @return [ticket]。
     * @throws VenueWriteSequenceClosedException 已關閉或中止。
     */
    private fun register(venueId: Uuid, ticket: Ticket): Ticket {
        while (true) {
            val current = state.load()
            if (current.phase.isClosed) throw VenueWriteSequenceClosedException()
            val queue = current.venues[venueId] ?: VenueQueue(holder = null, started = false, waiting = emptyList())
            val grantsNow = queue.holder == null && admits(current.phase, ticket) && (ticket.initializing || queue.waiting.isEmpty())
            val next = if (grantsNow) queue.copy(holder = ticket) else queue.copy(waiting = queue.waiting + ticket)
            if (state.compareAndSet(current, current.copy(venues = current.venues + (venueId to next)))) {
                if (grantsNow) ticket.granted.complete(Unit)
                return ticket
            }
        }
    }

    /**
     * 已輪到的 [ticket] 宣告開始執行區塊：同一次原子更新中確認它仍是持有者、還沒開始，而且階段允許它。
     *
     * @param venueId 場地。
     * @param ticket 已輪到的登記。
     * @return 已宣告開始時為 true；已被關閉撤銷或階段不允許時為 false。
     */
    private fun claimStart(venueId: Uuid, ticket: Ticket): Boolean {
        while (true) {
            val current = state.load()
            val queue = current.venues[venueId]?.takeIf { it.holder === ticket && !it.started } ?: return false
            if (!admits(current.phase, ticket)) return false
            if (state.compareAndSet(current, current.withVenue(venueId, queue.copy(started = true)))) return true
        }
    }

    /**
     * 取得失敗或被取消時撤回登記：還在排隊時離開佇列；已輪到但還沒開始時交給下一個階段允許的排隊者；已被關閉撤銷時不做事。
     *
     * @param venueId 場地。
     * @param ticket 要撤回的登記。
     */
    private fun withdraw(venueId: Uuid, ticket: Ticket) {
        while (true) {
            val current = state.load()
            val queue = current.venues[venueId] ?: return
            var successor: Ticket? = null
            val next = when {
                queue.holder === ticket -> {
                    check(!queue.started) { "A started venue write cannot be withdrawn" }
                    successor = queue.waiting.firstOrNull { waiting -> admits(current.phase, waiting) }
                    VenueQueue(holder = successor, started = false, waiting = queue.waiting - listOfNotNull(successor).toSet())
                }
                ticket in queue.waiting -> queue.copy(waiting = queue.waiting - ticket)
                else -> return
            }
            val updated = current.withVenue(venueId, next)
            if (state.compareAndSet(current, updated)) {
                successor?.granted?.complete(Unit)
                onStateChanged(updated)
                return
            }
        }
    }

    /**
     * 釋放 [ticket] 持有或已輪到的場地，交給下一個階段允許的排隊者。
     *
     * @param venueId 場地。
     * @param ticket 持有者的登記。
     */
    private fun release(venueId: Uuid, ticket: Ticket) {
        while (true) {
            val current = state.load()
            val queue = checkNotNull(current.venues[venueId]?.takeIf { it.holder === ticket }) { "Venue write holder is missing" }
            val successor = queue.waiting.firstOrNull { waiting -> admits(current.phase, waiting) }
            val next = VenueQueue(holder = successor, started = false, waiting = if (successor == null) queue.waiting else queue.waiting - successor)
            val updated = current.withVenue(venueId, next)
            if (state.compareAndSet(current, updated)) {
                successor?.granted?.complete(Unit)
                onStateChanged(updated)
                return
            }
        }
    }

    /**
     * 把階段推進到 [target]，已中止時維持中止，並讓所有排隊者與已輪到但還沒開始的寫入失敗。
     *
     * @param target 要推進到的階段。
     */
    private fun transition(target: VenueWritePhase) {
        while (true) {
            val current = state.load()
            val phase = if (current.phase == VenueWritePhase.ABORTED) VenueWritePhase.ABORTED else target
            val venues = current.venues.mapNotNull { (venueId, queue) ->
                queue.holder?.takeIf { queue.started }?.let { holder -> venueId to VenueQueue(holder = holder, started = true, waiting = emptyList()) }
            }.toMap()
            val rejected = current.venues.values.flatMap { queue -> queue.waiting }
            val next = AccessState(phase, venues)
            if (state.compareAndSet(current, next)) {
                rejected.forEach { ticket -> ticket.granted.completeExceptionally(VenueWriteSequenceClosedException()) }
                onStateChanged(next)
                return
            }
        }
    }

    /**
     * 關閉後沒有任何場地登記時標記排空。
     *
     * @param observed 剛寫入的狀態。
     */
    private fun onStateChanged(observed: AccessState) {
        if (observed.phase.isClosed && observed.venues.isEmpty()) drained.complete(Unit)
    }

    /**
     * [phase] 是否允許 [ticket] 取得場地。
     *
     * @param phase 目前的階段。
     * @param ticket 要取得的登記。
     * @return 允許時為 true。
     */
    private fun admits(phase: VenueWritePhase, ticket: Ticket): Boolean = when (phase) {
        VenueWritePhase.INITIALIZING -> ticket.initializing
        VenueWritePhase.OPEN -> true
        VenueWritePhase.CLOSED, VenueWritePhase.ABORTED -> false
    }

    /** 目前的協程是否帶這個入口的初始化憑證。 */
    private suspend fun isInitializing(): Boolean = currentCoroutineContext()[InitializationCredential]?.access === this

    /**
     * 持有寫入執行區塊，結束時讓證明失效。
     *
     * 區塊已正常完成時回傳它的結果，即使呼叫端在區塊執行期間被取消：區塊中的提交已經生效，呼叫端需要它的結果完成收尾，
     * 取消在呼叫端之後的暫停點照常生效。區塊沒有完成時照常丟出取消。
     *
     * @param T 區塊的結果型別。
     * @param venueId 寫入的場地。
     * @param block 持有期間的區塊。
     * @return 區塊的結果。
     */
    @Suppress("SuspendFunSwallowedCancellation") // 只在區塊已完成時吞下取消，見上方說明。
    private suspend fun <T> hold(venueId: Uuid, block: suspend (VenueWriteProof) -> T): T {
        val proof = VenueWriteProof(lease, venueId)
        var completed: Completed<T>? = null
        try {
            return withContext(HeldVenueWrites(setOf(venueId))) {
                proof.bind(coroutineContext[Job])
                block(proof).also { completed = Completed(it) }
            }
        } catch (cancelled: CancellationException) {
            val done = completed ?: throw cancelled
            return done.value
        } finally {
            proof.end()
        }
    }

    /** 目前的協程已持有任何場地時失敗。 */
    private suspend fun rejectHeld() {
        check(currentCoroutineContext()[HeldVenueWrites]?.venueIds.isNullOrEmpty()) { "Venue write is already held by this coroutine" }
    }
}

/**
 * 在持有任何場地寫入的協程（包括它的子協程）中呼叫時立即失敗。
 *
 * 在序列外層的鎖（可用性場地鎖、計時鎖、離線暫停鎖、恢復鎖）取得之前呼叫，防止持有序列時反向取得外層的鎖。
 * 鎖順序：恢復鎖、計時鎖、序列、store；可用性場地鎖、離線暫停鎖、序列、store；可用性場地鎖、計時鎖。
 *
 * @throws IllegalStateException 目前的協程持有場地寫入。
 */
internal suspend fun requireNoHeldVenueWrite() {
    check(currentCoroutineContext()[HeldVenueWrites]?.venueIds.isNullOrEmpty()) { "Outer lock acquired while holding a venue write" }
}

/** 場地寫入入口的階段，依關閉程度排序。 */
internal enum class VenueWritePhase {
    /** 只接受初始化憑證的寫入。 */
    INITIALIZING,

    /** 接受一般寫入。 */
    OPEN,

    /** 不接受新的寫入，持有中的寫入照常完成。 */
    CLOSED,

    /** 同 [CLOSED]，並放棄等待持有中的寫入。 */
    ABORTED,
    ;

    /** 是否已不接受新的寫入。 */
    val isClosed: Boolean
        get() = this == CLOSED || this == ABORTED
}

/**
 * 一次寫入的登記。
 *
 * @property initializing 是否帶初始化憑證。
 */
private class Ticket(val initializing: Boolean) {
    /** 成為持有者時完成；排隊中被關閉時以 [VenueWriteSequenceClosedException] 失敗。 */
    val granted = CompletableDeferred<Unit>()
}

/**
 * 一個場地的持有者與排隊者。
 *
 * @property holder 已輪到的寫入。初始化期間可能沒有持有者但有排隊者。
 * @property started [holder] 是否已宣告開始執行區塊。關閉時只保留已開始的持有者。
 * @property waiting 依登記先後排隊的寫入。
 */
private data class VenueQueue(val holder: Ticket?, val started: Boolean, val waiting: List<Ticket>)

/**
 * 入口的狀態。
 *
 * @property phase 目前的階段。
 * @property venues 有持有者或排隊者的場地。
 */
private data class AccessState(val phase: VenueWritePhase, val venues: Map<Uuid, VenueQueue>) {
    /**
     * 換上 [venueId] 的新佇列；沒有持有者也沒有排隊者時移除場地。
     *
     * @param venueId 場地。
     * @param queue 新的佇列。
     * @return 新的狀態。
     */
    fun withVenue(venueId: Uuid, queue: VenueQueue): AccessState = copy(
        venues = if (queue.holder == null && queue.waiting.isEmpty()) venues - venueId else venues + (venueId to queue),
    )
}

/**
 * 已正常完成的區塊結果。
 *
 * @param T 結果型別。
 * @property value 區塊的結果。
 */
private class Completed<T>(val value: T)

/**
 * 標記協程正在持有場地寫入。子協程繼承這個標記。
 *
 * @property venueIds 持有中的場地。
 */
private class HeldVenueWrites(val venueIds: Set<Uuid>) : AbstractCoroutineContextElement(HeldVenueWrites) {
    /** 在協程情境中找出標記的鍵。 */
    companion object Key : CoroutineContext.Key<HeldVenueWrites>
}

/**
 * 初始化憑證。子協程繼承。
 *
 * @property access 發出憑證的入口。
 */
private class InitializationCredential(val access: VenueWriteAccess) : AbstractCoroutineContextElement(InitializationCredential) {
    /** 在協程情境中找出憑證的鍵。 */
    companion object Key : CoroutineContext.Key<InitializationCredential>
}
