package com.doublemoon1119.mahjongcraft.format.persistence.game

import kotlinx.serialization.SerialName
import kotlinx.serialization.Serializable

/**
 * 目前仍位於牌牆中的牌張位置 persistence DTO。
 *
 * @property placements 以牌張 UUID 字串索引的牌牆位置。
 */
@Serializable
@SerialName("tile_wall_physical_layout")
data class TileWallPhysicalLayoutPersistenceDto(
    val placements: Map<String, TileWallPlacementPersistenceDto>,
)
