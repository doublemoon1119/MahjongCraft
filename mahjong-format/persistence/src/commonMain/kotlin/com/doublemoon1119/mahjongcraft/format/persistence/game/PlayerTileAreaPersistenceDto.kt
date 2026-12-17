package com.doublemoon1119.mahjongcraft.format.persistence.game

import com.doublemoon1119.mahjongcraft.format.persistence.api.extension.v0.IdentifiedTilePersistenceDto
import kotlinx.serialization.SerialName
import kotlinx.serialization.Serializable
/**
 * 明確保存玩家移出牌區的身分與牌張版本。
 *
 * @property id 區域完整識別碼。
 * @property tiles 此區域內依規則順序排列的牌張。
 */
@Serializable
@SerialName("player_tile_area")
data class PlayerTileAreaPersistenceDto(
    val id: String,
    val tiles: List<IdentifiedTilePersistenceDto>,
)
