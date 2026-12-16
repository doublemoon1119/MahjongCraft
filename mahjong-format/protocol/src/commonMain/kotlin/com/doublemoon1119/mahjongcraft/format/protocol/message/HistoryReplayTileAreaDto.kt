package com.doublemoon1119.mahjongcraft.format.protocol.message

import kotlinx.serialization.SerialName
import kotlinx.serialization.Serializable

/**
 * 玩家一個移出手牌、公開擺在桌上的牌區。
 *
 * @property areaId 牌區的完整識別碼，由規則定義。
 * @property tiles 牌區內的牌在本局牌目錄中的索引，依規則保存的順序排列。
 */
@Serializable
@SerialName("history_replay_tile_area")
data class HistoryReplayTileAreaDto(
    val areaId: String,
    val tiles: List<Int>,
)
