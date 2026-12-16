package com.doublemoon1119.mahjongcraft.format.protocol.message

import com.doublemoon1119.mahjongcraft.format.protocol.model.WindDto
import kotlinx.serialization.SerialName
import kotlinx.serialization.Serializable

/**
 * Replay 玩家桌況 DTO。
 *
 * @property initialSeatIndex 初始座位索引。
 * @property handTiles 手牌牌索引。
 * @property melds 副露。
 * @property lastDrawn 最近摸牌索引。
 * @property discards 捨牌。
 * @property score 分數。
 * @property seatWind 座風。
 * @property tileAreas 移出手牌、公開擺在桌上的各個牌區（例如三人日麻拔出的北），依規則保存的順序排列。
 */
@Serializable
@SerialName("history_replay_player_state")
data class HistoryReplayPlayerStateDto(
    val initialSeatIndex: Int,
    val handTiles: List<Int>,
    val melds: List<HistoryReplayMeldDto>,
    val lastDrawn: Int?,
    val discards: List<HistoryReplayDiscardDto>,
    val score: Int,
    val seatWind: WindDto,
    val tileAreas: List<HistoryReplayTileAreaDto>,
)
