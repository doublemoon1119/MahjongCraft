package com.doublemoon1119.mahjongcraft.platform.minecraft.mod.development

import java.util.concurrent.CopyOnWriteArrayList
import kotlin.uuid.Uuid

/** 登記的 [TablePresentationSettlementListener]，依登記順序通知。沒有登記時什麼都不做。 */
class TablePresentationSettlementListeners {
    /** 依登記順序通知的接收者。 */
    private val listeners = CopyOnWriteArrayList<TablePresentationSettlementListener>()

    /**
     * 登記一個接收者。
     *
     * @param listener 要登記的接收者。
     */
    fun register(listener: TablePresentationSettlementListener) {
        listeners += listener
    }

    /**
     * 依登記順序通知所有接收者。一個接收者丟出例外時，之後的接收者不會收到這次通知，例外交給呼叫端處理。
     *
     * @param venueId 工作所屬場地。
     * @param matchId 工作所屬場次。
     * @param operation 工作名稱。
     * @param failure 工作本體丟出的例外，沒有時為 null。
     */
    fun notifySettled(venueId: Uuid, matchId: Uuid, operation: String, failure: Throwable?) {
        listeners.forEach { listener -> listener.onSettled(venueId, matchId, operation, failure) }
    }
}
