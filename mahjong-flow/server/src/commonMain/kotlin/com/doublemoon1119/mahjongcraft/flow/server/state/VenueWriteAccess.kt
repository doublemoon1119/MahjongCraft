package com.doublemoon1119.mahjongcraft.flow.server.state

import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Job
import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.withContext
import kotlin.concurrent.Volatile
import kotlin.coroutines.AbstractCoroutineContextElement
import kotlin.coroutines.CoroutineContext
import kotlin.uuid.Uuid

/**
 * 取得場地寫入的入口，每個 [AuthoritativeStateStore] 一個（[AuthoritativeStateStore.venueWrites]）。倉庫與直接寫入權威狀態的流程經它取得
 * [VenueWriteProof]，再把證明交給 store。
 *
 * - 同一個協程已持有某個場地時，再取得同一個場地會失敗，而不是等待自己；已持有時改用倉庫的已持有入口。
 * - 持有中的協程與它的子協程都算在持有中，見 [requireNoHeldVenueWrite]。
 * - 目前每次取得都直接執行，不排隊；同一場地的寫入順序由 store 的交易鎖決定。
 *
 * @property lease 取得的證明綁定的租約，與 store 的租約相同。
 */
internal class VenueWriteAccess(
    private val lease: VenueWriteLease,
) {
    /** 是否已關閉。關閉後不再接受新的寫入。 */
    @Volatile
    private var closed = false

    /**
     * 取得 [venueId] 的寫入後執行 [block]。
     *
     * @param T [block] 的結果型別。
     * @param venueId 要寫入的場地。
     * @param block 持有寫入期間的提交。收到這次寫入的證明。
     * @return [block] 的結果。
     * @throws VenueWriteSequenceClosedException 已關閉。
     * @throws IllegalStateException 目前的協程已持有 [venueId]。
     */
    internal suspend fun <T> write(venueId: Uuid, block: suspend (VenueWriteProof) -> T): T {
        rejectHeld(venueId)
        if (closed) throw VenueWriteSequenceClosedException()
        return hold(venueId, block)
    }

    /**
     * 持有 [venueId] 的寫入執行 [block]：[held] 不為 null 時確認它可用並沿用（倉庫的已持有入口），否則取得 [venueId] 的寫入。
     *
     * @param T [block] 的結果型別。
     * @param venueId 要寫入的場地。
     * @param held 呼叫端已持有的證明。
     * @param block 持有中的提交。
     * @return [block] 的結果。
     * @throws VenueWriteSequenceClosedException 需要取得時已關閉。
     * @throws IllegalStateException [held] 屬於其他執行階段、不可用或不涵蓋 [venueId]，或沒有交出證明卻已持有 [venueId]。
     */
    internal suspend fun <T> write(venueId: Uuid, held: VenueWriteProof?, block: suspend (VenueWriteProof) -> T): T {
        if (held == null) return write(venueId, block)
        check(held.lease === lease) { "Venue write proof belongs to another runtime" }
        held.checkUsable(venueId)
        return block(held)
    }

    /**
     * 不等待地取得 [venueId] 的寫入後執行 [block]。場地被持有、有登記等待的寫入或已關閉時立即回報，不執行 [block]。
     *
     * @param T [block] 的結果型別。
     * @param venueId 要寫入的場地。
     * @param block 持有寫入期間的提交。
     * @return 取得結果。
     * @throws IllegalStateException 目前的協程已持有 [venueId]。
     */
    internal suspend fun <T> tryWrite(venueId: Uuid, block: suspend (VenueWriteProof) -> T): ImmediateVenueWrite<T> {
        rejectHeld(venueId)
        if (closed) return ImmediateVenueWrite.Closed
        return ImmediateVenueWrite.Acquired(hold(venueId, block))
    }

    /** 停止接受新的寫入。可重複呼叫。 */
    internal fun close() {
        closed = true
    }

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
        val outer = currentCoroutineContext()[HeldVenueWrites]?.venueIds.orEmpty()
        var completed: Completed<T>? = null
        try {
            return withContext(HeldVenueWrites(outer + venueId)) {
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

    /**
     * 目前的協程已持有 [venueId] 時失敗。
     *
     * @param venueId 要取得的場地。
     */
    private suspend fun rejectHeld(venueId: Uuid) {
        check(currentCoroutineContext()[HeldVenueWrites]?.venueIds?.contains(venueId) != true) { "Venue write is already held by this coroutine" }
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
 * @property venueIds 持有中的場地，包括外層持有的場地。
 */
private class HeldVenueWrites(val venueIds: Set<Uuid>) : AbstractCoroutineContextElement(HeldVenueWrites) {
    /** 在協程情境中找出標記的鍵。 */
    companion object Key : CoroutineContext.Key<HeldVenueWrites>
}
