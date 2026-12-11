package com.doublemoon1119.mahjongcraft.platform.minecraft.mod.server.game.debug.presentation

import com.doublemoon1119.mahjongcraft.platform.minecraft.mod.development.TablePresentationHold
import kotlinx.coroutines.CompletableDeferred
import kotlin.uuid.Uuid

/**
 * 開發工具用的呈現等待點：關上一個場地後，那裡的呈現工作在確認所屬場次之前停下，等測試放行。
 *
 * - [close] 之後到達的工作停下，[held] 列出停下的工作。可以只停下指定名稱的工作，其他工作照常進行；再次 [close] 改用新的
 *   範圍，已停下的工作繼續停著。
 * - [release] 放行一場的工作，包含之後才到達的。其他場次的工作繼續停著。
 * - [open] 放行場地上所有工作，之後的工作不再停下。
 * - 沒有關上的場地不受影響。
 * - 放行時在 monitor 內只選出並移除要放行的工作，離開 monitor 之後才送出放行訊號：被放行的工作可能在同一執行緒上
 *   直接接續，不能在 monitor 內執行。
 */
internal class DebugTablePresentationGate : TablePresentationHold {
    /** 各個關上的場地。 */
    private val gates = mutableMapOf<Uuid, Gate>()

    /**
     * 關上場地，之後到達的呈現工作停下。場地已關上時改用新的範圍。
     *
     * @param venueId 場地。
     * @param operations 只停下這些名稱的工作；null 時停下所有工作。
     */
    @Synchronized
    fun close(venueId: Uuid, operations: Set<String>? = null) {
        gates.getOrPut(venueId) { Gate() }.operations = operations
    }

    /**
     * 場地上停下的工作，依到達順序。
     *
     * @param venueId 場地。
     * @return 停下的工作。場地沒有關上時為空。
     */
    @Synchronized
    fun held(venueId: Uuid): List<HeldPresentation> = gates[venueId]?.waiting?.map { it.presentation }.orEmpty()

    /**
     * 場地是否關著。放行部分場次之後，到 [open] 之前仍算關著。
     *
     * @param venueId 場地。
     * @return [close] 之後、[open] 之前為 true。
     */
    @Synchronized
    fun isClosed(venueId: Uuid): Boolean = venueId in gates

    /**
     * 放行場地上屬於 [matchId] 的工作，之後到達的同場工作也不再停下。
     *
     * @param venueId 場地。
     * @param matchId 要放行的場次。
     */
    fun release(venueId: Uuid, matchId: Uuid) {
        val released = synchronized(this) {
            val gate = gates[venueId] ?: return
            gate.released += matchId
            gate.waiting.filter { it.presentation.matchId == matchId }.also { gate.waiting -= it.toSet() }
        }
        released.forEach { it.signal.complete(Unit) }
    }

    /**
     * 打開場地，放行所有停下的工作。
     *
     * @param venueId 場地。
     */
    fun open(venueId: Uuid) {
        val released = synchronized(this) { gates.remove(venueId)?.waiting?.toList().orEmpty() }
        released.forEach { it.signal.complete(Unit) }
    }

    override suspend fun await(venueId: Uuid, matchId: Uuid, operation: String) {
        val waiter = enter(venueId, HeldPresentation(matchId, operation)) ?: return
        try {
            waiter.signal.await()
        } finally {
            leave(venueId, waiter)
        }
    }

    /**
     * 場地關上且這一場尚未放行時登記停下的工作。
     *
     * @param venueId 場地。
     * @param presentation 到達的工作。
     * @return 要等待的登記。不需要停下時為 null。
     */
    @Synchronized
    private fun enter(venueId: Uuid, presentation: HeldPresentation): Waiter? {
        val gate = gates[venueId] ?: return null
        if (presentation.matchId in gate.released) return null
        if (gate.operations?.contains(presentation.operation) == false) return null
        return Waiter(presentation, CompletableDeferred<Unit>()).also { gate.waiting += it }
    }

    /**
     * 移除等待結束或被取消的工作。
     *
     * @param venueId 場地。
     * @param waiter 結束等待的登記。
     */
    @Synchronized
    private fun leave(venueId: Uuid, waiter: Waiter) {
        gates[venueId]?.waiting?.remove(waiter)
    }

    /**
     * 一個停下的呈現工作。
     *
     * @property matchId 工作所屬場次。
     * @property operation 工作名稱。
     */
    data class HeldPresentation(val matchId: Uuid, val operation: String)

    /**
     * 一個關上的場地。
     *
     * @property waiting 依到達順序停下的工作。
     * @property released 已放行的場次。
     * @property operations 只停下這些名稱的工作；null 時停下所有工作。
     */
    private class Gate(
        val waiting: MutableList<Waiter> = mutableListOf(),
        val released: MutableSet<Uuid> = mutableSetOf(),
        var operations: Set<String>? = null,
    )

    /**
     * 一份停下的工作與放行它的訊號。
     *
     * @property presentation 停下的工作。
     * @property signal 放行時完成。
     */
    private class Waiter(val presentation: HeldPresentation, val signal: CompletableDeferred<Unit>)
}
