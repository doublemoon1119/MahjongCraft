package com.doublemoon1119.mahjongcraft.platform.minecraft.mod.development

import java.util.concurrent.CopyOnWriteArrayList
import kotlin.uuid.Uuid

/** 登記的 [TablePresentationHold]。沒有登記時呈現工作不等待。 */
class TablePresentationHolds {
    /** 依登記順序等待的等待點。 */
    private val holds = CopyOnWriteArrayList<TablePresentationHold>()

    /**
     * 登記一個等待點。
     *
     * @param hold 要登記的等待點。
     */
    fun register(hold: TablePresentationHold) {
        holds += hold
    }

    /**
     * 依登記順序等過所有等待點。
     *
     * @param venueId 工作所屬場地。
     * @param matchId 工作所屬場次。
     * @param operation 工作名稱。
     */
    suspend fun await(venueId: Uuid, matchId: Uuid, operation: String) {
        holds.forEach { hold -> hold.await(venueId, matchId, operation) }
    }
}
