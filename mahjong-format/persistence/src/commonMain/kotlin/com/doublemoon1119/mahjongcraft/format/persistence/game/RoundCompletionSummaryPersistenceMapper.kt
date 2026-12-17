package com.doublemoon1119.mahjongcraft.format.persistence.game

import com.doublemoon1119.mahjongcraft.flow.api.extension.v0.parseCanonicalUuid
import com.doublemoon1119.mahjongcraft.format.persistence.api.extension.v0.toDomain
import com.doublemoon1119.mahjongcraft.format.persistence.api.extension.v0.toPersistenceDto
import com.doublemoon1119.mahjongcraft.logic.table.RoundCompletionClassification
import com.doublemoon1119.mahjongcraft.logic.table.RoundCompletionSummary
import kotlin.uuid.Uuid

/**
 * 將一局完成摘要轉成 persistence DTO。
 *
 * @return 轉換後的結果。
 */
fun RoundCompletionSummary.toPersistenceDto(): RoundCompletionSummaryPersistenceDto = RoundCompletionSummaryPersistenceDto(
    outcomeId = outcomeId,
    classification = RoundCompletionClassificationPersistenceDto.valueOf(classification.name),
    beneficiaryPlayerIds = beneficiaryPlayerIds.map(Uuid::toString).toSet(),
    responsiblePlayerIds = responsiblePlayerIds.map(Uuid::toString).toSet(),
    transitionDirective = transitionDirective.toPersistenceDto(),
    settledScoresByPlayerId = settledScoresByPlayerId.mapKeys { (playerId, _) -> playerId.toString() },
    nextComboCountOverride = nextComboCountOverride,
)

/**
 * 將 persistence DTO 還原成一局完成摘要。
 *
 * @return 轉換後的結果。
 */
fun RoundCompletionSummaryPersistenceDto.toDomain(): RoundCompletionSummary = RoundCompletionSummary(
    outcomeId = outcomeId,
    classification = RoundCompletionClassification.valueOf(classification.name),
    beneficiaryPlayerIds = beneficiaryPlayerIds.map(::parseCanonicalUuid).toSet(),
    responsiblePlayerIds = responsiblePlayerIds.map(::parseCanonicalUuid).toSet(),
    transitionDirective = transitionDirective.toDomain(),
    settledScoresByPlayerId = settledScoresByPlayerId.mapKeys { (playerId, _) -> parseCanonicalUuid(playerId) },
    nextComboCountOverride = nextComboCountOverride,
)
