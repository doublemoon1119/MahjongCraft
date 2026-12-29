package com.doublemoon1119.mahjongcraft.format.persistence.game

import com.doublemoon1119.mahjongcraft.flow.api.extension.v0.parseCanonicalUuid
import com.doublemoon1119.mahjongcraft.flow.common.game.model.RoundAccounting

/**
 * 將本局分數變化紀錄轉成 persistence DTO。
 *
 * @return 轉換後的結果。
 */
fun RoundAccounting.toPersistenceDto(): RoundAccountingPersistenceDto = RoundAccountingPersistenceDto(
    startScores = startScores.mapKeys { (playerId, _) -> playerId.toString() },
    changesByPlayerId = changesByPlayerId.mapKeys { (playerId, _) -> playerId.toString() },
    linesByPlayerId = linesByPlayerId.entries.associate { (playerId, lines) ->
        playerId.toString() to lines.map { it.toPersistenceDto() }
    },
    unexplainedPlayerIds = unexplainedPlayerIds.map { it.toString() }.toSet(),
)

/**
 * 將 persistence DTO 還原成本局分數變化紀錄。
 *
 * @return 轉換後的結果。
 */
fun RoundAccountingPersistenceDto.toDomain(): RoundAccounting = RoundAccounting(
    startScores = startScores.mapKeys { (playerId, _) -> parseCanonicalUuid(playerId) },
    changesByPlayerId = changesByPlayerId.mapKeys { (playerId, _) -> parseCanonicalUuid(playerId) },
    linesByPlayerId = linesByPlayerId.entries.associate { (playerId, lines) ->
        parseCanonicalUuid(playerId) to lines.map { it.toDomain() }
    },
    unexplainedPlayerIds = unexplainedPlayerIds.map(::parseCanonicalUuid).toSet(),
)
