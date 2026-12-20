package com.doublemoon1119.mahjongcraft.format.persistence.history.replay

import kotlinx.serialization.json.JsonElement
import kotlinx.serialization.json.JsonObject

/**
 * 精簡 Replay 解碼後的單筆交易內容。
 *
 * @property projection 交易結束後可查閱的遊戲內容投影。
 * @property facts 交易中的有序語意事實。牌與玩家參照使用文件內的索引。
 * @property actorSeats 與語意事實對應的玩家初始座位索引。系統事件為 null。
 * @property newTileTypes 交易期間新宣告的牌種索引。
 * @property isRoundOpening 這筆交易是否開啟一局。每局的第一筆交易開啟該局。
 * @property frames 交易中依序呈現的中間段落投影。沒有保存中間段落時為空清單。
 */
data class DecodedReplayTransaction(
    val projection: JsonElement,
    val facts: List<JsonObject>,
    val actorSeats: List<Int?>,
    val newTileTypes: List<Int>,
    val isRoundOpening: Boolean,
    val frames: List<JsonElement> = emptyList(),
)
