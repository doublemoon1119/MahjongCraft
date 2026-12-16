package com.doublemoon1119.mahjongcraft.flow.server.state.venue

import com.doublemoon1119.mahjongcraft.flow.server.state.AuthoritativeStateStore
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.withTimeoutOrNull
import kotlin.concurrent.atomics.AtomicReference
import kotlin.concurrent.atomics.ExperimentalAtomicApi
import kotlin.time.Duration

/**
 * 一個執行階段的場地寫入租約。每個 [AuthoritativeStateStore] 實例一個，下一個執行階段的 store 帶新的租約。
 *
 * - 寫入證明綁定取得它時的租約，store 只接受屬於自己租約的證明，見 [VenueWriteProof]。
 * - 存檔發布與權威狀態的私有指派在租約的發布許可內進行；對外的狀態發出在許可結束之後。撤銷之後不再發出新的許可，
 *   撤銷可以有上限地等待進行中的許可結束。
 */
@OptIn(ExperimentalAtomicApi::class)
internal class VenueWriteLease {
    /**
     * 租約狀態。
     *
     * @property revoked 是否已撤銷。
     * @property inFlight 進行中的發布許可數。
     */
    private class State(val revoked: Boolean, val inFlight: Int)

    /** 目前狀態。每次變更換新實例，以參照比較決定先後。 */
    private val state = AtomicReference(State(revoked = false, inFlight = 0))

    /** 撤銷之後、進行中的許可全部結束時完成。 */
    private val drained = CompletableDeferred<Unit>()

    /** 是否有進行中的發布許可。 */
    val isPublishing: Boolean
        get() = state.load().inFlight > 0

    /** 是否已撤銷。 */
    val isRevoked: Boolean
        get() = state.load().revoked

    /**
     * 領取一個發布許可。
     *
     * @return 領到時為 true，之後必須呼叫一次 [endPublish]；租約已撤銷時為 false。
     */
    fun tryBeginPublish(): Boolean {
        while (true) {
            val current = state.load()
            if (current.revoked) return false
            if (state.compareAndSet(current, State(revoked = false, inFlight = current.inFlight + 1))) return true
        }
    }

    /** 結束 [tryBeginPublish] 領到的許可。撤銷之後最後一個許可結束時通知 [revoke] 的等待。 */
    fun endPublish() {
        while (true) {
            val current = state.load()
            check(current.inFlight > 0) { "No publish permit is in flight" }
            val next = State(revoked = current.revoked, inFlight = current.inFlight - 1)
            if (state.compareAndSet(current, next)) {
                if (next.revoked && next.inFlight == 0) drained.complete(Unit)
                return
            }
        }
    }

    /** 撤銷租約，不等待：之後 [tryBeginPublish] 一律失敗。可重複呼叫。 */
    fun beginRevoke() {
        while (true) {
            val current = state.load()
            if (current.revoked) return
            val next = State(revoked = true, inFlight = current.inFlight)
            if (state.compareAndSet(current, next)) {
                if (next.inFlight == 0) drained.complete(Unit)
                return
            }
        }
    }

    /**
     * 撤銷租約，並等待進行中的許可結束。可重複呼叫。
     *
     * @param timeout 最長等待時間，以呼叫端協程情境的時間計算。
     * @return 進行中的許可都已結束時為 true，逾時為 false。
     */
    suspend fun revoke(timeout: Duration): Boolean {
        beginRevoke()
        return withTimeoutOrNull(timeout) { drained.await() } != null
    }
}
