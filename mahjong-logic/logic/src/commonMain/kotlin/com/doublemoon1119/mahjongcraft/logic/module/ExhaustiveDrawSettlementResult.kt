package com.doublemoon1119.mahjongcraft.logic.module

import com.doublemoon1119.mahjongcraft.logic.base.ExhaustiveDrawReason
import com.doublemoon1119.mahjongcraft.logic.id.NamespacedId
import com.doublemoon1119.mahjongcraft.logic.table.RevealedHandSettlement
import com.doublemoon1119.mahjongcraft.logic.table.SettlementPaymentReason
import kotlin.uuid.Uuid

/**
 * [MahjongRuleModule.declareExhaustiveDraw] 計算一般流局結算後的結果。
 *
 * @property reason 本次流局的具體原因（由規則模組自行決定其具體型別，例如日麻的 `RiichiExhaustiveDrawReason.Normal`）。
 * @property tenpaiPlayerIds 聽牌的玩家 Uuid 集合，供規則與流局公開政策使用。
 * @property revealedHands 流局後由規則正式公開的手牌及其等待牌。沒有公開的手牌時為空清單。
 * @property stickPotCollectorPlayerIds 本次流局中應收下場上供託（如立直棒）的玩家 Uuid 集合，
 *   通常為空集合。刻意不用規則專屬的具體概念命名（例如日麻的「流局滿貫」）——呼叫端
 *   只在意「這次流局供託該分給誰」。
 * @property scoreDeltas 本次流局造成的玩家分數異動（正負皆可，直接加總到玩家分數）。
 *   若無人需要交換分數則為空 map。
 * @property statusIdsByPlayerId 規則自訂的玩家結算狀態，例如川麻的花豬。列出的玩家顯示這個狀態，取代依聽牌判定的狀態。
 * @property paymentReasonsByPlayerId 各玩家這次因各原因收付的分數，依規則的結算順序排列，例如川麻的查大叫與退槓錢。
 *   付出與收下的玩家都列出同一個原因。列出的玩家各原因的金額加總等於 [scoreDeltas] 中他的分數變化。沒有列出的玩家不顯示原因。
 */
data class ExhaustiveDrawSettlementResult(
    val reason: ExhaustiveDrawReason,
    val tenpaiPlayerIds: Set<Uuid>,
    val revealedHands: List<RevealedHandSettlement> = emptyList(),
    val stickPotCollectorPlayerIds: Set<Uuid>,
    val scoreDeltas: Map<Uuid, Int>,
    val statusIdsByPlayerId: Map<Uuid, String> = emptyMap(),
    val paymentReasonsByPlayerId: Map<Uuid, List<SettlementPaymentReason>> = emptyMap(),
) {
    init {
        require(statusIdsByPlayerId.values.all(NamespacedId::isValid)) { "Settlement status IDs must be namespaced" }
        require(paymentReasonsByPlayerId.all { (playerId, reasons) -> SettlementPaymentReason.isConsistent(reasons, scoreDeltas[playerId]?.toLong() ?: 0L) }) {
            "Payment reasons must be distinct and add up to each player's score change"
        }
    }
}
