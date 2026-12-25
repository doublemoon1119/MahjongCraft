package com.doublemoon1119.mahjongcraft.rules.hongkong.format.persistence

import com.doublemoon1119.mahjongcraft.format.persistence.api.extension.v0.RelativeDirectionPersistenceDto
import com.doublemoon1119.mahjongcraft.format.persistence.api.extension.v0.toDomain
import com.doublemoon1119.mahjongcraft.format.persistence.api.extension.v0.toPersistenceDto
import com.doublemoon1119.mahjongcraft.rules.hongkong.logic.component.HongKongLiability
import com.doublemoon1119.mahjongcraft.rules.hongkong.logic.component.HongKongLiabilityKind
import kotlinx.serialization.SerialName
import kotlinx.serialization.Serializable

/**
 * [HongKongLiability] 的 persistence DTO。
 *
 * @property kind 包牌成立的原因。
 * @property direction 包牌者相對於食糊者的方位。
 */
@Serializable
@SerialName("hongkong_liability")
data class HongKongLiabilityPersistenceDto(
    val kind: HongKongLiabilityKindPersistenceValue,
    val direction: RelativeDirectionPersistenceDto,
)

/** [HongKongLiabilityKind] 的穩定保存值。 */
@Serializable
enum class HongKongLiabilityKindPersistenceValue {
    /** 十二章包。 */
    TWELVE_TILES,

    /** 大三元包。 */
    BIG_THREE_DRAGONS,
}

/** 將包牌責任轉為 persistence DTO。 */
fun HongKongLiability.toPersistenceDto(): HongKongLiabilityPersistenceDto = HongKongLiabilityPersistenceDto(
    kind = when (kind) {
        HongKongLiabilityKind.TWELVE_TILES -> HongKongLiabilityKindPersistenceValue.TWELVE_TILES
        HongKongLiabilityKind.BIG_THREE_DRAGONS -> HongKongLiabilityKindPersistenceValue.BIG_THREE_DRAGONS
    },
    direction = direction.toPersistenceDto(),
)

/** 將 persistence DTO 還原為包牌責任。 */
fun HongKongLiabilityPersistenceDto.toDomain(): HongKongLiability = HongKongLiability(
    kind = when (kind) {
        HongKongLiabilityKindPersistenceValue.TWELVE_TILES -> HongKongLiabilityKind.TWELVE_TILES
        HongKongLiabilityKindPersistenceValue.BIG_THREE_DRAGONS -> HongKongLiabilityKind.BIG_THREE_DRAGONS
    },
    direction = direction.toDomain(),
)
