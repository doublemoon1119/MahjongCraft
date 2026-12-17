package com.doublemoon1119.mahjongcraft.platform.minecraft.mod.server.game.debug.presentation

import com.doublemoon1119.mahjongcraft.flow.server.game.decision.DecisionTimeoutHold
import kotlin.uuid.Uuid

/**
 * 讓自動測試擋住指定場地的逾時認領，見 [DecisionTimeoutHold]：計時與提示照常，只是到期的決策先不轉成強制自動操作。持有的規則見
 * [DebugVenueHolds]。
 */
internal class DebugDecisionTimeoutHold : DecisionTimeoutHold {
    /** 各場地沒關的持有。 */
    private val holds = DebugVenueHolds()

    /**
     * 擋住場地的逾時認領，直到交出的持有關掉。
     *
     * @param venueId 場地。
     * @return 持有。
     */
    fun open(venueId: Uuid): AutoCloseable = holds.open(venueId)

    override fun holds(venueId: Uuid): Boolean = holds.holds(venueId)
}
