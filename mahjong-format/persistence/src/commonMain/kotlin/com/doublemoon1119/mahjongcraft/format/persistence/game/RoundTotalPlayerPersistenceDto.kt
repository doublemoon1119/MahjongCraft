package com.doublemoon1119.mahjongcraft.format.persistence.game

import kotlinx.serialization.SerialName
import kotlinx.serialization.Serializable

/**
 * 整局合計中一位玩家的 persistence DTO。
 *
 * @property playerId 玩家 UUID 字串。
 * @property previousScore 本局第一筆列出的結算之前的分數。
 * @property currentScore 本局結束時的分數。
 * @property lines 依先後列出的收付。只列分數變化的玩家為空清單。
 */
@Serializable
@SerialName("round_total_player")
data class RoundTotalPlayerPersistenceDto(
    val playerId: String,
    val previousScore: Int,
    val currentScore: Int,
    val lines: List<SettlementPaymentReasonPersistenceDto>,
)
