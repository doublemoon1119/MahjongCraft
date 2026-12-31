package com.doublemoon1119.mahjongcraft.flow.common.game.model.platform

import com.doublemoon1119.mahjongcraft.flow.common.game.model.ExtensionRoundOutcomeDetail
import com.doublemoon1119.mahjongcraft.flow.common.game.model.PaymentReasonOutcomeDetail
import com.doublemoon1119.mahjongcraft.logic.MahjongCraftPlatformApi
import com.doublemoon1119.mahjongcraft.logic.id.NamespacedId
import kotlin.uuid.Uuid

/** 付款原因的檢查，供接收規則結果的型別共用。 */
@MahjongCraftPlatformApi
object PaymentReasonContract {
    /**
     * 確認 [detail] 說明的付款原因可以對應到這次的分數變化。沒有說明付款原因時一律通過。
     *
     * @param detail 規則提供的結果詳情。
     * @param scoreDeltas 各玩家這次結算的分數增減。
     * @throws IllegalArgumentException 付款者不在 [scoreDeltas] 中，或原因不是完整 ID 時拋出。
     */
    fun requireValid(detail: ExtensionRoundOutcomeDetail?, scoreDeltas: Map<Uuid, Int>) {
        val reasons = (detail as? PaymentReasonOutcomeDetail)?.paymentReasonIdsByPlayerId.orEmpty()
        require(reasons.keys.all { it in scoreDeltas }) { "Payment reasons must belong to players with a score delta" }
        reasons.values.forEach { reasonId -> NamespacedId.requireValid(reasonId) { "Payment reason ID must be namespaced: $reasonId" } }
    }
}
