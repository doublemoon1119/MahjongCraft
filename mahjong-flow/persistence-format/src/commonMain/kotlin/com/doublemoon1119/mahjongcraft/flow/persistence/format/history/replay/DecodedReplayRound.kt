package com.doublemoon1119.mahjongcraft.flow.persistence.format.history.replay

import kotlinx.serialization.json.JsonElement

/**
 * 精簡 Replay 解碼後的一局內容。
 *
 * @property number 局在場次中的序號，從 1 起算。
 * @property openingTileTypes 開局時各張牌的牌種索引，依局內牌索引排列。
 * @property initial 開局時、套用第一筆交易之前的遊戲內容投影。
 * @property transactions 依順序排列的交易。
 */
data class DecodedReplayRound(
    val number: Int,
    val openingTileTypes: List<Int>,
    val initial: JsonElement,
    val transactions: List<DecodedReplayTransaction>,
)
