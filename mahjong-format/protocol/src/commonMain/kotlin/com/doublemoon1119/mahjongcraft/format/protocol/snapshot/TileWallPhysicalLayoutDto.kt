package com.doublemoon1119.mahjongcraft.format.protocol.snapshot

import kotlinx.serialization.SerialName
import kotlinx.serialization.Serializable

/**
 * 目前仍位於牌牆中的牌張實體位置網路 DTO。
 *
 * @property placements 以牌張 UUID 字串索引的實體位置。
 */
@Serializable
@SerialName("tile_wall_physical_layout")
data class TileWallPhysicalLayoutDto(val placements: Map<String, TileWallPlacementDto>)
