package com.doublemoon1119.mahjongcraft.platform.minecraft.mod.development

import java.util.concurrent.CopyOnWriteArrayList
import kotlin.uuid.Uuid

/** 登記的 [RemovedMatchClearListener]，依登記順序通知。沒有登記時什麼都不做。 */
class RemovedMatchClearListeners : RemovedMatchClearListener {
    /** 依登記順序通知的監聽。 */
    private val listeners = CopyOnWriteArrayList<RemovedMatchClearListener>()

    /**
     * 登記一個監聽。
     *
     * @param listener 要登記的監聽。
     */
    fun register(listener: RemovedMatchClearListener) {
        listeners += listener
    }

    override fun cleared(venueId: Uuid, matchId: Uuid) = listeners.forEach { it.cleared(venueId, matchId) }
}
