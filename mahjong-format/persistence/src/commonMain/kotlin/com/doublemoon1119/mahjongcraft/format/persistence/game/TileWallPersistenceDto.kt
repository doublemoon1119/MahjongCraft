package com.doublemoon1119.mahjongcraft.format.persistence.game

import com.doublemoon1119.mahjongcraft.format.persistence.api.extension.v0.IdentifiedTilePersistenceDto
import kotlinx.serialization.SerialName
import kotlinx.serialization.Serializable
/**
 * 牌牆的 persistence DTO。
 *
 * @property tiles 依牌牆順序排列的實體牌。
 */
@Serializable
@SerialName("tile_wall")
data class TileWallPersistenceDto(val tiles: List<IdentifiedTilePersistenceDto>)
