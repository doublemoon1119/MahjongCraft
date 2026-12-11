package com.doublemoon1119.mahjongcraft.logic.table

import com.doublemoon1119.mahjongcraft.logic.base.NamespacedId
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
 */
data class RoundCompletionSummary(
    val outcomeId: String,
    val classification: RoundCompletionClassification,
    val beneficiaryPlayerIds: Set<Uuid>,
    val responsiblePlayerIds: Set<Uuid> = emptySet(),
    val transitionDirective: RoundTransitionDirective,
    val settledScoresByPlayerId: Map<Uuid, Int>,
    val nextComboCountOverride: Int?,
) {
    init {
        NamespacedId.requireValid(outcomeId) { "Round completion outcomeId must be a full namespaced id: $outcomeId" }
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
