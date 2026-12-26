package com.doublemoon1119.mahjongcraft.rules.hongkong.format.persistence

import com.doublemoon1119.mahjongcraft.format.persistence.api.extension.v0.TilePersistenceDto
import com.doublemoon1119.mahjongcraft.format.persistence.api.extension.v0.toDomain
import com.doublemoon1119.mahjongcraft.format.persistence.api.extension.v0.toPersistenceDto
import com.doublemoon1119.mahjongcraft.rules.hongkong.logic.HongKongTileOrder
import com.doublemoon1119.mahjongcraft.rules.hongkong.logic.component.HongKongPassedClaims
import kotlinx.serialization.SerialName
import kotlinx.serialization.Serializable

/**
 * [HongKongPassedClaims] 的 persistence DTO。
 *
 * @property tiles 打過與放過的牌面，依理牌順序排列。
 */
@Serializable
@SerialName("hongkong_passed_claims")
data class HongKongPassedClaimsPersistenceDto(val tiles: List<TilePersistenceDto>)

/** 將打過與放過的牌轉為 persistence DTO。 */
fun HongKongPassedClaims.toPersistenceDto(): HongKongPassedClaimsPersistenceDto = HongKongPassedClaimsPersistenceDto(tiles.sortedWith(HongKongTileOrder).map { it.toPersistenceDto() })

/** 將 persistence DTO 還原為打過與放過的牌。 */
fun HongKongPassedClaimsPersistenceDto.toDomain(): HongKongPassedClaims = HongKongPassedClaims(tiles.mapTo(mutableSetOf()) { it.toDomain() })
