package com.doublemoon1119.mahjongcraft.logic.table

import kotlin.uuid.Uuid

/**
 * 本局合計中的一位玩家。
 *
 * @property playerId 玩家。
 * @property previousScore 本局第一筆列出的結算之前的分數。
 * @property currentScore 本局結束時的分數。
 * @property lines 從 [previousScore] 到 [currentScore] 依先後列出的收付，同一原因在不同結算或即時收付各列一筆。
 * 收付說明不完整的玩家為空清單，只列分數變化。
 */
data class RoundTotalPlayer(
    val playerId: Uuid,
    val previousScore: Int,
    val currentScore: Int,
    val lines: List<SettlementPaymentReason>,
) {
    init {
        require(lines.isEmpty() || lines.sumOf { it.amount.toLong() } == currentScore.toLong() - previousScore) {
            "Round total lines must add up to the player's change"
        }
    }
}
