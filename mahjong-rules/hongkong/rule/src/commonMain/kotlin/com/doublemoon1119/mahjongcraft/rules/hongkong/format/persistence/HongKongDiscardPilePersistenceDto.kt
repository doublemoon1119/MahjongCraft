package com.doublemoon1119.mahjongcraft.rules.hongkong.format.persistence

import com.doublemoon1119.mahjongcraft.format.persistence.api.extension.v0.DiscardEntryPersistenceDto
import com.doublemoon1119.mahjongcraft.rules.hongkong.logic.component.HongKongDiscardPile
import kotlinx.serialization.SerialName
import kotlinx.serialization.Serializable
/**
 * [HongKongDiscardPile] 的完整 persistence DTO。
 *
 * @property entries 依捨牌順序排列的牌河項目。
 */
@Serializable
@SerialName("hongkong_discard_pile")
data class HongKongDiscardPilePersistenceDto(val entries: List<DiscardEntryPersistenceDto>)
