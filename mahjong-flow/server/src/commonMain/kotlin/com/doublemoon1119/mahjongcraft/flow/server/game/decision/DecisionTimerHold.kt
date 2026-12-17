package com.doublemoon1119.mahjongcraft.flow.server.game.decision

import kotlin.uuid.Uuid

/**
 * 讓場地的決策計時停住的外部條件，例如開發工具要求場地上的決策不會逾時。
 *
 * - 停住時 [GameDecisionAvailabilityService.reconcile] 暫停場地的計時器、寫回剩餘時間，不建立新的計時器，所以決策不會逾時，也不進入強制自動操作。
 * - 只影響計時：場地是否接受操作與自動推進照常由呈現與真人在線狀態決定。
 * - 條件解除後，下一次 reconcile 從寫回的剩餘時間繼續。
 */
fun interface DecisionTimerHold {
    /**
     * 場地的決策計時目前是否停住。須快、不可掛起、不得丟錯。
     *
     * @param venueId 場地。
     * @return 停住時為 true。
     */
    fun holds(venueId: Uuid): Boolean

    /** 不停住的實作。 */
    companion object {
        /** 從不停住。 */
        val NONE: DecisionTimerHold = DecisionTimerHold { false }
    }
}
