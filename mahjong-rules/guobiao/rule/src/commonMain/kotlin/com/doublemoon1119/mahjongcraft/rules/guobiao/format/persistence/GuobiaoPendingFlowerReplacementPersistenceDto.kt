package com.doublemoon1119.mahjongcraft.rules.guobiao.format.persistence

import com.doublemoon1119.mahjongcraft.flow.api.extension.v0.parseCanonicalUuid
import com.doublemoon1119.mahjongcraft.rules.guobiao.logic.component.GuobiaoPendingFlowerReplacement
import kotlinx.serialization.SerialName
import kotlinx.serialization.Serializable

/**
 * [GuobiaoPendingFlowerReplacement] 的 persistence DTO。
 *
 * @property playerId 亮出花牌的玩家。
 */
@Serializable
@SerialName("guobiao_pending_flower_replacement")
data class GuobiaoPendingFlowerReplacementPersistenceDto(val playerId: String)

/** 將尚待補牌的進度轉為 persistence DTO。 */
fun GuobiaoPendingFlowerReplacement.toPersistenceDto(): GuobiaoPendingFlowerReplacementPersistenceDto = GuobiaoPendingFlowerReplacementPersistenceDto(playerId.toString())

/** 將 persistence DTO 還原為尚待補牌的進度。 */
fun GuobiaoPendingFlowerReplacementPersistenceDto.toDomain(): GuobiaoPendingFlowerReplacement = GuobiaoPendingFlowerReplacement(parseCanonicalUuid(playerId))
