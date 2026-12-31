package com.doublemoon1119.mahjongcraft.flow.common.game.model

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
}
