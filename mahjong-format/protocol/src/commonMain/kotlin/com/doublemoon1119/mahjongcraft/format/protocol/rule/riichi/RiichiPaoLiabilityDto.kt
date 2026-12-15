package com.doublemoon1119.mahjongcraft.format.protocol.rule.riichi

import com.doublemoon1119.mahjongcraft.format.protocol.model.RelativeDirectionDto
import com.doublemoon1119.mahjongcraft.logic.rules.riichi.RiichiPaoLiability
import kotlinx.serialization.SerialName
import kotlinx.serialization.Serializable

/**
 * [RiichiPaoLiability] 的網路 DTO。
 *
 * @property yaku 由包牌責任承擔的役種。
 * @property direction 責任承擔者相對於持有者的方向。
 */
@Serializable
@SerialName("riichi_pao_liability")
data class RiichiPaoLiabilityDto(
    val yaku: RiichiPaoYakuDto,
    val direction: RelativeDirectionDto,
)
