package com.doublemoon1119.mahjongcraft.format.protocol.message

import kotlinx.serialization.SerialName
import kotlinx.serialization.Serializable

/**
 * Replay 整局合計中一位玩家的 DTO。
 *
 * @property seat 座位索引。
 * @property previousScore 本局第一筆列出的結算之前的分數。
 * @property currentScore 本局結束時的分數。
 * @property lines 依先後列出的收付。只列分數變化的玩家為空清單。
 */
@Serializable
@SerialName("history_round_total_row")
data class HistoryRoundTotalRowDto(
    val seat: Int,
    val previousScore: Int,
    val currentScore: Int,
    val lines: List<HistoryPaymentReasonDto>,
)
