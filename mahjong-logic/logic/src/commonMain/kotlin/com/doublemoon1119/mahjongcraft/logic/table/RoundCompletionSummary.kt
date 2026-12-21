package com.doublemoon1119.mahjongcraft.logic.table

import com.doublemoon1119.mahjongcraft.logic.id.NamespacedId
import kotlin.uuid.Uuid

/**
 * 一局完成後供整場 progression 判定使用的權威摘要。
 *
 * @property outcomeId 完整 namespaced outcome ID。
 * @property classification 規則中立結果分類。
 * @property beneficiaryPlayerIds 此結果的得利者。
 * @property responsiblePlayerIds 此結果的責任玩家。
 * @property transitionDirective 下一任莊家。指定的玩家必須在本桌。
 * @property settledScoresByPlayerId 本局結算後每位玩家的權威分數。
 * @property nextComboCountOverride 指定的下一局連莊次數，從 `0` 到 [TableState.MAX_COMBO_COUNT]，取代換局時照常計算的次數。
 * 只有 [RoundCompletionClassification.FORCED_END] 可以指定；沒有指定時為 null。
 * @property settlementStatusIdsByPlayerId 規則自訂的玩家結算狀態，例如川麻流局時的花豬。沒有時為空。
 * @property paymentReasonsByPlayerId 各玩家本局結算因各原因收付的分數，依規則的結算順序排列。沒有時為空。
 * @property roundTotal 本局較早有列出的胡牌時，從那筆胡牌之前到本局結束的整局合計。沒有時為 null。
 */
data class RoundCompletionSummary(
    val outcomeId: String,
    val classification: RoundCompletionClassification,
    val beneficiaryPlayerIds: Set<Uuid>,
    val responsiblePlayerIds: Set<Uuid> = emptySet(),
    val transitionDirective: RoundTransitionDirective,
    val settledScoresByPlayerId: Map<Uuid, Int>,
    val nextComboCountOverride: Int?,
    val settlementStatusIdsByPlayerId: Map<Uuid, String> = emptyMap(),
    val paymentReasonsByPlayerId: Map<Uuid, List<SettlementPaymentReason>> = emptyMap(),
    val roundTotal: RoundTotal? = null,
) {
    init {
        NamespacedId.requireValid(outcomeId) { "Round completion outcomeId must be a full namespaced id: $outcomeId" }
        require(settlementStatusIdsByPlayerId.keys.all { it in settledScoresByPlayerId }) { "Round completion statuses must belong to the table" }
        require(settlementStatusIdsByPlayerId.values.all(NamespacedId::isValid)) { "Round completion status IDs must be namespaced" }
        require(paymentReasonsByPlayerId.keys.all { it in settledScoresByPlayerId }) { "Round completion payment reasons must belong to the table" }
        require(paymentReasonsByPlayerId.values.all { it.isNotEmpty() && it.map(SettlementPaymentReason::reasonId).distinct().size == it.size }) {
            "Round completion payment reasons must not repeat"
        }
        roundTotal?.let { total ->
            require(total.players.map { it.playerId }.toSet() == settledScoresByPlayerId.keys) { "Round total must list exactly the table players" }
            require(total.players.all { it.currentScore == settledScoresByPlayerId[it.playerId] }) { "Round total must end at the settled scores" }
        }
        require(beneficiaryPlayerIds.all { it in settledScoresByPlayerId }) { "Round completion beneficiaries must belong to the table" }
        require(responsiblePlayerIds.all { it in settledScoresByPlayerId }) { "Round completion responsible players must belong to the table" }
        (transitionDirective as? RoundTransitionDirective.PassTo)?.let { directive ->
            require(directive.nextDealerPlayerId in settledScoresByPlayerId) { "Round completion next dealer must belong to the table" }
        }
        requireConsistentClassification(
            outcomeId = outcomeId,
            classification = classification,
            hasBeneficiariesOrResponsible = beneficiaryPlayerIds.isNotEmpty() || responsiblePlayerIds.isNotEmpty(),
            nextComboCountOverride = nextComboCountOverride,
        )
    }

    /** 結算摘要的分類檢查，供不經建構式讀取摘要的格式（例如牌譜）共用。 */
    companion object {
        /**
         * 確認分類與結果 ID、受益人、指定的下一局連莊次數一致：
         *
         * - [RoundCompletionClassification.FORCED_END] 使用 [RoundConclusion.ForcedEnd.OUTCOME_ID]，沒有受益人或責任玩家。
         * - 其他分類不能指定下一局連莊次數。
         * - 指定的次數在 `0` 到 [TableState.MAX_COMBO_COUNT] 之間。
         *
         * @param outcomeId 完整 namespaced outcome ID。
         * @param classification 規則中立結果分類。
         * @param hasBeneficiariesOrResponsible 是否有受益人或責任玩家。
         * @param nextComboCountOverride 指定的下一局連莊次數。沒有指定時為 null。
         * @throws IllegalArgumentException 不一致。
         */
        fun requireConsistentClassification(
            outcomeId: String,
            classification: RoundCompletionClassification,
            hasBeneficiariesOrResponsible: Boolean,
            nextComboCountOverride: Int?,
        ) {
            if (classification == RoundCompletionClassification.FORCED_END) {
                require(outcomeId == RoundConclusion.ForcedEnd.OUTCOME_ID) { "A forced round end must use the forced round end outcome id" }
                require(!hasBeneficiariesOrResponsible) { "A forced round end has no beneficiaries or responsible players" }
            } else {
                require(nextComboCountOverride == null) { "Only a forced round end may set the next combo count" }
            }
            require(nextComboCountOverride == null || nextComboCountOverride in 0..TableState.MAX_COMBO_COUNT) {
                "Next combo count override must be between 0 and ${TableState.MAX_COMBO_COUNT}"
            }
        }
    }
}
