package com.doublemoon1119.mahjongcraft.format.persistence.game

import com.doublemoon1119.mahjongcraft.flow.api.extension.v0.parseCanonicalUuid
import com.doublemoon1119.mahjongcraft.flow.common.game.model.WonTileMove

/**
 * 將待移動的和牌張轉成 persistence DTO。
 *
 * @return 轉換後的結果。
 */
fun WonTileMove.toPersistenceDto(): WonTileMovePersistenceDto = WonTileMovePersistenceDto(
    tileId = tileId.toString(),
    winnerPlayerId = winnerPlayerId.toString(),
    areaId = areaId,
)

/**
 * 將 persistence DTO 還原成待移動的和牌張。
 *
 * @return 轉換後的結果。
 */
fun WonTileMovePersistenceDto.toDomain(): WonTileMove = WonTileMove(
    tileId = parseCanonicalUuid(tileId),
    winnerPlayerId = parseCanonicalUuid(winnerPlayerId),
    areaId = areaId,
)
