package com.doublemoon1119.mahjongcraft.flow.common.game.model

import com.doublemoon1119.mahjongcraft.logic.id.NamespacedId
import kotlin.uuid.Uuid

/**
 * 能說明付款原因的特殊結果詳情，例如包牌者替其他玩家付分的和牌。
 *
 * 結算與對局紀錄會把列出的付款者的分數變化記在指定的原因下。沒有實作或沒有列出時，依一般的和牌付款記錄。
 */
interface PaymentReasonOutcomeDetail : ExtensionRoundOutcomeDetail {
    /**
     * 付款者對應的付款原因識別碼。
     *
     * 付款者必須是這一桌的玩家，原因必須是 `namespace:path` 格式的完整 ID。
     */
    val paymentReasonIdsByPlayerId: Map<Uuid, String>

    /** 付款原因的檢查，供接收規則結果的型別共用。 */
    companion object {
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
}
