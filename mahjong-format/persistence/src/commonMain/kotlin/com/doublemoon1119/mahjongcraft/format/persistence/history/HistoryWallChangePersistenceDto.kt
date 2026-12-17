package com.doublemoon1119.mahjongcraft.format.persistence.history

import com.doublemoon1119.mahjongcraft.format.persistence.api.extension.v0.IdentifiedTilePersistenceDto
import kotlinx.serialization.SerialName
import kotlinx.serialization.Serializable

/**
 * 活牌牆兩端移除與牌張組件的新版本。
 *
 * @property removedFront 從摸牌端移除的張數。
 * @property removedBack 從另一端移除的張數。
 * @property updatedTiles 留下牌張的完整新版本，不含被移除牌張。
 */
@Serializable
@SerialName("history_wall_change")
data class HistoryWallChangePersistenceDto(
    val removedFront: Int,
    val removedBack: Int,
    val updatedTiles: List<IdentifiedTilePersistenceDto>,
)
