package com.doublemoon1119.mahjongcraft.rules.sichuan.format.persistence

import com.doublemoon1119.mahjongcraft.format.persistence.api.extension.v0.DiscardEntryPersistenceDto
import com.doublemoon1119.mahjongcraft.rules.sichuan.logic.component.SichuanDiscardPile
import kotlinx.serialization.SerialName
import kotlinx.serialization.Serializable
/**
 * [SichuanDiscardPile] 的完整 persistence DTO。
 *
 * @property entries 依捨牌順序排列的牌河項目。
 */
@Serializable
@SerialName("sichuan_discard_pile")
data class SichuanDiscardPilePersistenceDto(val entries: List<DiscardEntryPersistenceDto>)
