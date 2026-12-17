package com.doublemoon1119.mahjongcraft.platform.minecraft.mod.server.game.debug.presentation

import com.doublemoon1119.mahjongcraft.flow.server.game.decision.DecisionTimerHold
import kotlin.uuid.Uuid

/**
 * 讓自動測試停住指定場地的決策計時，見 [DecisionTimerHold]。持有的規則見 [DebugVenueHolds]。
 */
internal class DebugDecisionTimerHold : DecisionTimerHold {
    /** 各場地沒關的持有。 */
    private val holds = DebugVenueHolds()

    /**
     * 停住場地的決策計時，直到交出的持有關掉。
     *
     * @param venueId 場地。
     * @return 持有。
     */
    fun open(venueId: Uuid): AutoCloseable = holds.open(venueId)

    override fun holds(venueId: Uuid): Boolean = holds.holds(venueId)
}
