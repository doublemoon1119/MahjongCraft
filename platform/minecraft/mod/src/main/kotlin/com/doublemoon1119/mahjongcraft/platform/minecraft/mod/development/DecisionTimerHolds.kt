package com.doublemoon1119.mahjongcraft.platform.minecraft.mod.development

import com.doublemoon1119.mahjongcraft.flow.server.game.decision.DecisionTimerHold
import java.util.concurrent.CopyOnWriteArrayList
import kotlin.uuid.Uuid

/** 登記的 [DecisionTimerHold]，任一個停住場地時停住。沒有登記時從不停住。 */
class DecisionTimerHolds : DecisionTimerHold {
    /** 登記的條件。 */
    private val holds = CopyOnWriteArrayList<DecisionTimerHold>()

    /**
     * 登記一個條件。
     *
     * @param hold 要登記的條件。
     */
    fun register(hold: DecisionTimerHold) {
        holds += hold
    }

    override fun holds(venueId: Uuid): Boolean = holds.any { it.holds(venueId) }
}
