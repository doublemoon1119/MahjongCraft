package com.doublemoon1119.mahjongcraft.flow.persistence.format.history.replay

import kotlinx.serialization.json.JsonElement

/**
 * 精簡 Replay header 中描述場次內容的欄位。
 *
 * @property players 依初始座位排列的玩家。
 * @property rule 開局時保存的規則設定。
 * @property flow 開局時保存的流程設定。
 * @property tileTypes 全場牌種字典，各局的牌種索引指向這裡。
 */
data class DecodedReplayHeader(
    val players: List<DecodedReplayPlayer>,
    val rule: JsonElement,
    val flow: JsonElement,
    val tileTypes: List<JsonElement>,
)
