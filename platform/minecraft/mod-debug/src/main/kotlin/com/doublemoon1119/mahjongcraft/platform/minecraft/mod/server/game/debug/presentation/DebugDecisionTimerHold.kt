package com.doublemoon1119.mahjongcraft.platform.minecraft.mod.server.game.debug.presentation

import com.doublemoon1119.mahjongcraft.flow.server.game.decision.DecisionTimerHold
import kotlin.uuid.Uuid

/**
 * 讓自動測試停住指定場地的決策計時，見 [DecisionTimerHold]。
 *
 * - 每次 [open] 交出一個持有，場地有任一個沒關的持有時停住。
 * - 關掉一個持有不影響同一個場地的其他持有，所以較早案例晚關的持有不會放開之後案例的持有。
 * - 可在任何執行緒呼叫，狀態以這個物件同步。
 */
internal class DebugDecisionTimerHold : DecisionTimerHold {
    /** 各場地沒關的持有。 */
    private val open = mutableMapOf<Uuid, MutableSet<Handle>>()

    /**
     * 停住場地的決策計時，直到交出的持有關掉。
     *
     * @param venueId 場地。
     * @return 持有。
     */
    @Synchronized
    fun open(venueId: Uuid): AutoCloseable = Handle(venueId).also { open.getOrPut(venueId) { mutableSetOf() } += it }

    @Synchronized
    override fun holds(venueId: Uuid): Boolean = open[venueId]?.isNotEmpty() == true

    /**
     * 關掉一個持有。已關時什麼都不做。
     *
     * @param handle 持有。
     */
    @Synchronized
    private fun close(handle: Handle) {
        val handles = open[handle.venueId] ?: return
        handles -= handle
        if (handles.isEmpty()) open -= handle.venueId
    }

    /**
     * 一個持有。以物件本身區分。
     *
     * @property venueId 場地。
     */
    private inner class Handle(val venueId: Uuid) : AutoCloseable {
        override fun close() = close(this)
    }
}
