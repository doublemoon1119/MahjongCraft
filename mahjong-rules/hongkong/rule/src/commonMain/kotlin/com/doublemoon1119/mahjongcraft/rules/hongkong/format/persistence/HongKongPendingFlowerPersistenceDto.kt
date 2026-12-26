package com.doublemoon1119.mahjongcraft.rules.hongkong.format.persistence

import com.doublemoon1119.mahjongcraft.flow.api.extension.v0.parseCanonicalUuid
import com.doublemoon1119.mahjongcraft.rules.hongkong.logic.component.HongKongPendingFlower
import kotlinx.serialization.SerialName
import kotlinx.serialization.Serializable

/**
 * [HongKongPendingFlower] 的 persistence DTO。
 *
 * @property playerId 亮出花牌的玩家。
 * @property replacementsDue 尚未補的張數。
 * @property round 目前補花的輪次。
 */
@Serializable
@SerialName("hongkong_pending_flower")
data class HongKongPendingFlowerPersistenceDto(
    val playerId: String,
    val replacementsDue: Int,
    val round: Int,
)

/** 將尚待補牌的進度轉為 persistence DTO。 */
fun HongKongPendingFlower.toPersistenceDto(): HongKongPendingFlowerPersistenceDto = HongKongPendingFlowerPersistenceDto(playerId.toString(), replacementsDue, round)

/** 將 persistence DTO 還原為尚待補牌的進度。 */
fun HongKongPendingFlowerPersistenceDto.toDomain(): HongKongPendingFlower = HongKongPendingFlower(parseCanonicalUuid(playerId), replacementsDue, round)
