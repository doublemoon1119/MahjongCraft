package com.doublemoon1119.mahjongcraft.format.persistence.game

import kotlinx.serialization.SerialName
import kotlinx.serialization.Serializable

/**
 * 本局分數變化紀錄的 persistence DTO，見 `RoundAccounting`。
 *
 * @property startScores 第一筆列出的胡牌結算之前，每位玩家的分數。
 * @property changesByPlayerId 每位玩家記下的分數變化合計。
 * @property linesByPlayerId 每位玩家依先後列出的收付。
 * @property unexplainedPlayerIds 有某一筆分數變化沒有完整收付說明的玩家 UUID 字串。
 */
@Serializable
@SerialName("round_accounting")
data class RoundAccountingPersistenceDto(
    val startScores: Map<String, Int>,
    val changesByPlayerId: Map<String, Long>,
    val linesByPlayerId: Map<String, List<SettlementPaymentReasonPersistenceDto>>,
    val unexplainedPlayerIds: Set<String>,
)
