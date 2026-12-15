package com.doublemoon1119.mahjongcraft.format.protocol.message

import kotlinx.serialization.SerialName
import kotlinx.serialization.Serializable

/**
 * 歷史對局中可公開的單局索引。
 *
 *
 * @property roundNumber 局序號。
 * @property startedAtEpochMillis 該局開始 UTC epoch milliseconds。
 * @property endedAtEpochMillis 該局結束 UTC epoch milliseconds。
 */
@Serializable
@SerialName("history_round_summary")
data class HistoryRoundSummaryDto(
    val roundNumber: Int,
    val startedAtEpochMillis: Long?,
    val endedAtEpochMillis: Long?,
)
