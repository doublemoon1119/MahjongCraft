package com.doublemoon1119.mahjongcraft.format.protocol.snapshot

import com.doublemoon1119.mahjongcraft.format.protocol.model.IdentifiedTileSnapshotDto
import com.doublemoon1119.mahjongcraft.logic.table.TileWallSnapshot
import kotlinx.serialization.SerialName
import kotlinx.serialization.Serializable

/**
 * [TileWallSnapshot] 的 observer-specific 網路 DTO。
 *
 * @property tiles 按牌牆順序排列的牌快照。
 */
@Serializable
@SerialName("tile_wall_snapshot")
data class TileWallSnapshotDto(
    val tiles: List<IdentifiedTileSnapshotDto>,
)
