package com.doublemoon1119.mahjongcraft.flow.server.observer

import com.doublemoon1119.mahjongcraft.flow.server.game.decision.ActiveDecisionTimer

/** 一位觀察者在一個場地的決策元件應是什麼，見 [ObserverDecisionProjector.resolve]。 */
sealed interface DecisionResolution {
    /** 沒有在計時等這位觀察者做決策。 */
    data object None : DecisionResolution

    /**
     * 對局正在計時等這位觀察者做這個計時器的決策。
     *
     * @property timer 決策與它的計時器。
     */
    data class Active(val timer: ActiveDecisionTimer) : DecisionResolution

    /** 對局已在等這位觀察者的下一個決策，計時器還是上一個決策的。客戶端維持它已顯示的提示，等新的計時器。 */
    data object Unsettled : DecisionResolution
}
