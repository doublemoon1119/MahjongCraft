package com.doublemoon1119.mahjongcraft.flow.persistence.format.game

import com.doublemoon1119.mahjongcraft.flow.common.game.model.RuleDecisionWinOutcome
import com.doublemoon1119.mahjongcraft.flow.persistence.format.core.parseCanonicalUuid
import kotlin.uuid.Uuid

/**
 * 將規則選擇流程成立的和牌結果轉成 persistence DTO。
 *
 * @return 轉換後的結果。
 */
fun RuleDecisionWinOutcome.toPersistenceDto(): RuleDecisionWinOutcomePersistenceDto = RuleDecisionWinOutcomePersistenceDto(
    outcomeId = outcomeId,
    winnerPlayerIds = winnerPlayerIds.mapTo(mutableSetOf(), Uuid::toString),
    responsiblePlayerIds = responsiblePlayerIds.mapTo(mutableSetOf(), Uuid::toString),
    winningTileId = winningTileId.toString(),
    revealsWinnerHands = revealsWinnerHands,
)

/**
 * 將 persistence DTO 還原成規則選擇流程成立的和牌結果。
 *
 * @return 轉換後的結果。
 */
fun RuleDecisionWinOutcomePersistenceDto.toDomain(): RuleDecisionWinOutcome = RuleDecisionWinOutcome(
    outcomeId = outcomeId,
    winnerPlayerIds = winnerPlayerIds.mapTo(mutableSetOf(), ::parseCanonicalUuid),
    responsiblePlayerIds = responsiblePlayerIds.mapTo(mutableSetOf(), ::parseCanonicalUuid),
    winningTileId = parseCanonicalUuid(winningTileId),
    revealsWinnerHands = revealsWinnerHands,
)
