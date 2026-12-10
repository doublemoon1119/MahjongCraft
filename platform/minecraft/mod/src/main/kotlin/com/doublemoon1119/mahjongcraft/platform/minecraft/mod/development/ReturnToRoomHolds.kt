package com.doublemoon1119.mahjongcraft.platform.minecraft.mod.development

import com.doublemoon1119.mahjongcraft.flow.server.game.orchestration.ReturnToRoomHold
import java.util.concurrent.CopyOnWriteArrayList
import kotlin.uuid.Uuid

/** 登記的 [ReturnToRoomHold]，依登記順序逐一等待。沒有登記時立即返回。 */
class ReturnToRoomHolds : ReturnToRoomHold {
    /** 依登記順序等待的等待點。 */
    private val holds = CopyOnWriteArrayList<ReturnToRoomHold>()

    /**
     * 登記一個等待點。
     *
     * @param hold 要登記的等待點。
     */
    fun register(hold: ReturnToRoomHold) {
        holds += hold
    }

    override suspend fun beforeReturn(venueId: Uuid, matchId: Uuid) {
        holds.forEach { it.beforeReturn(venueId, matchId) }
    }
}
