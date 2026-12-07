package com.doublemoon1119.mahjongcraft.flow.common.observer.model

import com.doublemoon1119.mahjongcraft.flow.common.game.model.PlayerDecisionIdentity
import com.doublemoon1119.mahjongcraft.flow.common.game.model.internal.PlayerDecisionTimer

/**
 * 一位觀察者在一個場地目前應看到的決策提示與倒數。只有對局的在場真人、而且對局正在計時等他做決策時才是 [Active]。
 *
 * 與 [ObserverView] 分開同步：決策只取決於這位玩家的決策與計時器，其他人的動作不讓它重送。
 */
sealed interface ObserverDecision {
    /** 沒有在計時等這位觀察者做決策。 */
    data object None : ObserverDecision

    /**
     * 對局正在計時等這位觀察者做決策。
     *
     * @property decision 正在等的決策。
     * @property timer 這次決策的計時器。剩餘時間在送出時才依伺服器時間算出。
     * @property prompt 依對局內容產生的提示。無法依規則產生時為 `null`，接收端只顯示倒數。
     */
    data class Active(
        val decision: PlayerDecisionIdentity,
        val timer: PlayerDecisionTimer,
        val prompt: ObserverDecisionPrompt?,
    ) : ObserverDecision
}
