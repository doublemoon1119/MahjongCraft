package com.doublemoon1119.mahjongcraft.rules.guobiao.format.persistence

import com.doublemoon1119.mahjongcraft.format.persistence.api.extension.v0.DiscardEntryPersistenceDto
import com.doublemoon1119.mahjongcraft.rules.guobiao.logic.component.GuobiaoDiscardPile
import kotlinx.serialization.SerialName
import kotlinx.serialization.Serializable
/**
 * [GuobiaoDiscardPile] 的完整 persistence DTO。
 *
 * @property entries 依捨牌順序排列的牌河項目。
 */
@Serializable
@SerialName("guobiao_discard_pile")
data class GuobiaoDiscardPilePersistenceDto(val entries: List<DiscardEntryPersistenceDto>)
