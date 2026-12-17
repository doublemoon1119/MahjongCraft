package com.doublemoon1119.mahjongcraft.flow.server.game.decision

import kotlin.uuid.Uuid

/**
 * 讓場地上已逾時的決策先不轉成強制自動操作的外部條件，例如開發工具在玩家送出選擇、伺服器採用之前不讓逾時搶先。
 *
 * - 只影響逾時的認領（見 [com.doublemoon1119.mahjongcraft.flow.server.game.command.GameDecisionTimeoutService]）：計時照常進行，
 *   提示與倒數照常送給玩家，玩家的選擇照常接受。
 * - 擋住期間到期的決策保持逾時，條件解除後的下一次認領照常轉成強制自動操作。
 * - 與 [DecisionTimerHold] 不同：那個條件暫停計時，計時暫停時玩家收不到提示。
 */
fun interface DecisionTimeoutHold {
    /**
     * 場地上已逾時的決策目前是否先不認領。須快、不可掛起、不得丟錯。
     *
     * @param venueId 場地。
     * @return 先不認領時為 true。
     */
    fun holds(venueId: Uuid): Boolean

    /** 不擋的實作。 */
    companion object {
        /** 從不擋。 */
        val NONE: DecisionTimeoutHold = DecisionTimeoutHold { false }
    }
}
