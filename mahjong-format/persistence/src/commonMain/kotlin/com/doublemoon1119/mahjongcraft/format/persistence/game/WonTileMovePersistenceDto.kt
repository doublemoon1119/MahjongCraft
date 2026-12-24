package com.doublemoon1119.mahjongcraft.format.persistence.game

import com.doublemoon1119.mahjongcraft.flow.common.game.model.WonTileMove
import kotlinx.serialization.SerialName
import kotlinx.serialization.Serializable

/**
 * [WonTileMove] 的 persistence DTO。
 *
 * @property tileId 這次和下的牌的 UUID 字串。
 * @property winnerPlayerId 收下這張牌的贏家的 UUID 字串。
 * @property areaId 贏家放這張牌的牌區識別碼。
 */
@Serializable
@SerialName("won_tile_move")
data class WonTileMovePersistenceDto(
    val tileId: String,
    val winnerPlayerId: String,
    val areaId: String,
)
