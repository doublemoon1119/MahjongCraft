package com.doublemoon1119.mahjongcraft.format.protocol.message

import kotlinx.serialization.SerialName
import kotlinx.serialization.Serializable

/**
 * Replay 對局識別資料 DTO。
 *
 * @property matchId 對局識別碼。
 * @property venueId 場地識別碼。
 * @property players 依初始座位排序的玩家識別資料。
 */
@Serializable
@SerialName("history_replay_identity")
data class HistoryReplayIdentityDto(
    val matchId: String,
    val venueId: String,
    val players: List<HistoryReplayPlayerIdentityDto>,
)
