package com.doublemoon1119.mahjongcraft.rules.riichi.format.persistence

import com.doublemoon1119.mahjongcraft.format.persistence.api.extension.v0.RelativeDirectionPersistenceDto
import com.doublemoon1119.mahjongcraft.rules.riichi.logic.component.RiichiPaoLiability
import kotlinx.serialization.SerialName
import kotlinx.serialization.Serializable

/**
 * [RiichiPaoLiability] 的完整 persistence DTO。
 *
 * @property yaku 包牌責任所對應的役種。
 * @property direction 相對方向。
 */
@Serializable
@SerialName("riichi_pao_liability")
data class RiichiPaoLiabilityPersistenceDto(
    val yaku: RiichiPaoYakuPersistenceDto,
    val direction: RelativeDirectionPersistenceDto,
)
