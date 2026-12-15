package com.doublemoon1119.mahjongcraft.format.protocol.message

import kotlinx.serialization.SerialName
import kotlinx.serialization.Serializable

/**
 * 歷史胡牌手牌 DTO。
 *
 * @property standingTiles 不含和牌張的有序立牌索引。
 * @property winningTile 獨立和牌索引。特殊結算時為 null。
 */
@Serializable
@SerialName("history_replay_winning_hand")
data class HistoryReplayWinningHandDto(
    val standingTiles: List<Int>,
    val winningTile: Int?,
)
