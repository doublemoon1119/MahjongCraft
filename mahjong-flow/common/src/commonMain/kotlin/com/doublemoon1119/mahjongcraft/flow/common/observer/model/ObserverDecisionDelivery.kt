package com.doublemoon1119.mahjongcraft.flow.common.observer.model

import com.doublemoon1119.mahjongcraft.flow.common.game.model.PlayerDecisionPhase
import com.doublemoon1119.mahjongcraft.flow.common.game.model.internal.DecisionTimeStatus

/** 送到客戶端的決策元件。 */
sealed interface ObserverDecisionDelivery {
    /** 清除這個場地的決策提示與倒數。 */
    data object None : ObserverDecisionDelivery

    /**
     * 顯示決策提示與倒數。
     *
     * @property phase 決策種類。
     * @property remaining 送出當下依伺服器時間算出的剩餘時間。
     * @property prompt 決策提示。無法依規則產生時為 `null`。
     */
    data class Active(
        val phase: PlayerDecisionPhase,
        val remaining: DecisionTimeStatus,
        val prompt: ObserverDecisionPrompt?,
    ) : ObserverDecisionDelivery
}
