package com.doublemoon1119.mahjongcraft.platform.minecraft.mod.development

import com.doublemoon1119.mahjongcraft.flow.server.game.decision.DecisionTimeoutHold
import java.util.concurrent.CopyOnWriteArrayList
import kotlin.uuid.Uuid

/** 登記的 [DecisionTimeoutHold]，任一個擋住場地時擋住。沒有登記時從不擋。 */
class DecisionTimeoutHolds : DecisionTimeoutHold {
    /** 登記的條件。 */
    private val holds = CopyOnWriteArrayList<DecisionTimeoutHold>()

    /**
     * 登記一個條件。
     *
     * @param hold 要登記的條件。
     */
    fun register(hold: DecisionTimeoutHold) {
        holds += hold
    }

    override fun holds(venueId: Uuid): Boolean = holds.any { it.holds(venueId) }
}
