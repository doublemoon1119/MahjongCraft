package com.doublemoon1119.mahjongcraft.format.persistence.game

import kotlinx.serialization.SerialName
import kotlinx.serialization.Serializable

/**
 * 整局合計的 persistence DTO。
 *
 * @property players 每位玩家的合計，依座位順序排列。
 */
@Serializable
@SerialName("round_total")
data class RoundTotalPersistenceDto(val players: List<RoundTotalPlayerPersistenceDto>)
