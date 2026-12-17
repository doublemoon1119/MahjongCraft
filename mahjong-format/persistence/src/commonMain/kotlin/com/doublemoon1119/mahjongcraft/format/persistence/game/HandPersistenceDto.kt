package com.doublemoon1119.mahjongcraft.format.persistence.game

import com.doublemoon1119.mahjongcraft.format.persistence.api.extension.v0.IdentifiedTilePersistenceDto
import com.doublemoon1119.mahjongcraft.logic.base.Hand
import kotlinx.serialization.SerialName
import kotlinx.serialization.Serializable
/**
 * [Hand] 的完整 persistence DTO，保留立牌、副露與最後摸牌的區分。
 *
 * @property tiles 手牌中的立牌。
 * @property melds 手牌中的副露。
 * @property lastDrawn 最近摸入且尚未整理的牌張。沒有時為 null。
 */
@Serializable
@SerialName("hand")
data class HandPersistenceDto(
    val tiles: List<IdentifiedTilePersistenceDto>,
    val melds: List<MeldPersistenceDto>,
    val lastDrawn: IdentifiedTilePersistenceDto?,
)
