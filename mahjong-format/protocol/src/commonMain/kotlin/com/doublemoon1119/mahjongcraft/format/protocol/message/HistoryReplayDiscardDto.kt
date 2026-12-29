package com.doublemoon1119.mahjongcraft.format.protocol.message

import kotlinx.serialization.SerialName
import kotlinx.serialization.Serializable

/**
 * Replay 捨牌 DTO。
 *
 * @property tile 捨牌索引。
 * @property isTaken 是否已被副露取走。
 * @property markers 規則提供的公開標記。
 * @property isDiscardedFromDraw 是否為摸進後直接打出的牌（摸切）。
 */
@Serializable
@SerialName("history_replay_discard")
data class HistoryReplayDiscardDto(
    val tile: Int,
    val isTaken: Boolean,
    val markers: Set<String>,
    val isDiscardedFromDraw: Boolean,
)
