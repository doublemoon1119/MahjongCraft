package com.doublemoon1119.mahjongcraft.format.persistence.game

import kotlinx.serialization.SerialName
import kotlinx.serialization.Serializable

/**
 * 一局完成摘要的 persistence DTO。
 *
 * @property outcomeId 完整 namespaced 結果 ID。
 * @property classification 規則中立的結果分類。
 * @property beneficiaryPlayerIds 得利玩家 UUID 字串集合。
 * @property responsiblePlayerIds 責任玩家 UUID 字串集合。
 * @property transitionDirective 明確莊家推進決策。
 * @property settledScoresByPlayerId 結算後權威分數。
 * @property nextComboCountOverride 指定的下一局連莊次數。沒有指定時為 null。
 * @property settlementStatusIdsByPlayerId 規則自訂的玩家結算狀態。
 * @property paymentReasonsByPlayerId 各玩家因各原因收付的分數，依規則的結算順序排列。
 * @property roundTotal 整局合計。沒有時為 null。
 */
@Serializable
@SerialName("round_completion_summary")
data class RoundCompletionSummaryPersistenceDto(
    val outcomeId: String,
    val classification: RoundCompletionClassificationPersistenceDto,
    val beneficiaryPlayerIds: Set<String>,
    val responsiblePlayerIds: Set<String>,
    val transitionDirective: RoundTransitionDirectivePersistenceDto,
    val settledScoresByPlayerId: Map<String, Int>,
    val nextComboCountOverride: Int?,
    val settlementStatusIdsByPlayerId: Map<String, String>,
    val paymentReasonsByPlayerId: Map<String, List<SettlementPaymentReasonPersistenceDto>>,
    val roundTotal: RoundTotalPersistenceDto?,
)
