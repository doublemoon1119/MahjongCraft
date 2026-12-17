package com.doublemoon1119.mahjongcraft.rules.riichi.format.persistence

import com.doublemoon1119.mahjongcraft.format.persistence.api.extension.v0.DiscardEntryPersistenceDto
import com.doublemoon1119.mahjongcraft.rules.riichi.logic.component.RiichiDiscardPile
import kotlinx.serialization.SerialName
import kotlinx.serialization.Serializable
/**
 * [RiichiDiscardPile] 的完整 persistence DTO。
 *
 * @property entries 依捨牌順序排列的牌河項目。
 */
@Serializable
@SerialName("riichi_discard_pile")
data class RiichiDiscardPilePersistenceDto(val entries: List<DiscardEntryPersistenceDto>)
