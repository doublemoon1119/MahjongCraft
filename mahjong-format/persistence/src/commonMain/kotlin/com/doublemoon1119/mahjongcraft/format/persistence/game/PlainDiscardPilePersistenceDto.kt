package com.doublemoon1119.mahjongcraft.format.persistence.game

import com.doublemoon1119.mahjongcraft.format.persistence.api.extension.v0.DiscardEntryPersistenceDto
import kotlinx.serialization.SerialName
import kotlinx.serialization.Serializable

/**
 * 一般牌河的存檔 DTO。
 *
 * @property entries 依捨牌順序排列的捨牌紀錄。
 */
@Serializable
@SerialName("plain_discard_pile")
internal data class PlainDiscardPilePersistenceDto(val entries: List<DiscardEntryPersistenceDto>)
