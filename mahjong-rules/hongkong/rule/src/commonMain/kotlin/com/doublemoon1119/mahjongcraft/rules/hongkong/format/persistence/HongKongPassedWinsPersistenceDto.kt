package com.doublemoon1119.mahjongcraft.rules.hongkong.format.persistence

import com.doublemoon1119.mahjongcraft.format.persistence.api.extension.v0.TilePersistenceDto
import com.doublemoon1119.mahjongcraft.format.persistence.api.extension.v0.toDomain
import com.doublemoon1119.mahjongcraft.format.persistence.api.extension.v0.toPersistenceDto
import com.doublemoon1119.mahjongcraft.rules.hongkong.logic.HongKongTileOrder
import com.doublemoon1119.mahjongcraft.rules.hongkong.logic.component.HongKongPassedWins
import kotlinx.serialization.SerialName
import kotlinx.serialization.Serializable

/**
 * [HongKongPassedWins] 的 persistence DTO。
 *
 * @property tiles 放過的牌面，依理牌順序排列。
 */
@Serializable
@SerialName("hongkong_passed_wins")
data class HongKongPassedWinsPersistenceDto(val tiles: List<TilePersistenceDto>)

/** 將過水轉為 persistence DTO。 */
fun HongKongPassedWins.toPersistenceDto(): HongKongPassedWinsPersistenceDto = HongKongPassedWinsPersistenceDto(tiles.sortedWith(HongKongTileOrder).map { it.toPersistenceDto() })

/** 將 persistence DTO 還原為過水。 */
fun HongKongPassedWinsPersistenceDto.toDomain(): HongKongPassedWins = HongKongPassedWins(tiles.mapTo(mutableSetOf()) { it.toDomain() })
