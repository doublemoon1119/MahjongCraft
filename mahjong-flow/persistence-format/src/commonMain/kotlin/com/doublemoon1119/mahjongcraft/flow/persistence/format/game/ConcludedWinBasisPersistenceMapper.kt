package com.doublemoon1119.mahjongcraft.flow.persistence.format.game

import com.doublemoon1119.mahjongcraft.flow.common.game.model.ConcludedWinBasis
import com.doublemoon1119.mahjongcraft.flow.common.internal.parseCanonicalUuid
import kotlin.uuid.Uuid

/**
 * 將結束本局的和牌依據轉成 persistence DTO。
 *
 * @return 轉換後的結果。
 */
fun ConcludedWinBasis.toPersistenceDto(): ConcludedWinBasisPersistenceDto = ConcludedWinBasisPersistenceDto(
    outcomeId = outcomeId,
    winnerPlayerIds = winnerPlayerIds.mapTo(mutableSetOf(), Uuid::toString),
    winningTileId = winningTileId.toString(),
    reactionSourcePlayerId = reactionSourcePlayerId?.toString(),
    responsiblePlayerIds = responsiblePlayerIds.mapTo(mutableSetOf(), Uuid::toString),
)

/**
 * 將 persistence DTO 還原成結束本局的和牌依據。
 *
 * @return 轉換後的結果。
 */
fun ConcludedWinBasisPersistenceDto.toDomain(): ConcludedWinBasis = ConcludedWinBasis(
    outcomeId = outcomeId,
    winnerPlayerIds = winnerPlayerIds.mapTo(mutableSetOf(), ::parseCanonicalUuid),
    winningTileId = parseCanonicalUuid(winningTileId),
    reactionSourcePlayerId = reactionSourcePlayerId?.let(::parseCanonicalUuid),
    responsiblePlayerIds = responsiblePlayerIds.mapTo(mutableSetOf(), ::parseCanonicalUuid),
)
