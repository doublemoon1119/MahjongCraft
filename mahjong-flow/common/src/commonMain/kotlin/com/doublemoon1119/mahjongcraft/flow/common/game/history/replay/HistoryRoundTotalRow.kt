package com.doublemoon1119.mahjongcraft.flow.common.game.history.replay

import com.doublemoon1119.mahjongcraft.logic.table.SettlementPaymentReason

/**
 * 牌譜中整局合計的一位玩家。
 *
 * @property seatIndex 座位索引。
 * @property previousScore 本局第一筆列出的結算之前的分數。
 * @property currentScore 本局結束時的分數。
 * @property lines 依先後列出的收付。只列分數變化的玩家為空清單。
 */
data class HistoryRoundTotalRow(
    val seatIndex: Int,
    val previousScore: Int,
    val currentScore: Int,
    val lines: List<SettlementPaymentReason>,
) {
    init {
        require(lines.isEmpty() || lines.sumOf { it.amount.toLong() } == currentScore.toLong() - previousScore) {
            "Replay round total lines must add up to the player's change"
        }
    }
}
