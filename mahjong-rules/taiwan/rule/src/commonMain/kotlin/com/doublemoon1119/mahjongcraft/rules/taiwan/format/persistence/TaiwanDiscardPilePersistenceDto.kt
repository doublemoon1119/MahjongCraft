package com.doublemoon1119.mahjongcraft.rules.taiwan.format.persistence

import com.doublemoon1119.mahjongcraft.format.persistence.api.extension.v0.DiscardEntryPersistenceDto
import com.doublemoon1119.mahjongcraft.rules.taiwan.logic.component.TaiwanDiscardPile
import kotlinx.serialization.SerialName
import kotlinx.serialization.Serializable
/**
 * [TaiwanDiscardPile] 的完整 persistence DTO。
 *
 * @property entries 依捨牌順序排列的牌河項目。
 */
@Serializable
@SerialName("taiwan_discard_pile")
data class TaiwanDiscardPilePersistenceDto(val entries: List<DiscardEntryPersistenceDto>)
