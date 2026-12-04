package com.doublemoon1119.mahjongcraft.flow.server.state

import com.doublemoon1119.mahjongcraft.flow.common.game.history.internal.HistoryRecordingState
import com.doublemoon1119.mahjongcraft.flow.common.game.model.Game
import com.doublemoon1119.mahjongcraft.flow.common.room.model.internal.Room
import kotlin.uuid.Uuid

/**
 * 伺服器目前持有的完整 Room 與 Game 狀態快照。
 *
 * - 每個場地的索引必須等於它狀態的 ID，同一個 ID 不能同時是房間與對局。
 * - 同一份快照內，不同場地的對局不能屬於同一個場次。
 *
 * @property rooms 以場地 UUID 索引的等待階段狀態。
 * @property games 以場地 UUID 索引的進行中狀態。
 * @property historyRecordingState 與 Game 生命週期分離的待寫歷史事件。
 * @property gameRevisions 以場地 UUID 索引的對局版本，由 [AuthoritativeStateStore] 在提交時指定。對局新出現，或共同內容的來源
 *   （場次、桌況實例、AI 操控的玩家、對局設定、本局結算摘要與整場是否結束）改變時給它新的版本；只改其他資料（例如尚未收齊的
 *   規則選擇）時版本不變。
 *   版本取自整個 store 遞增的序號，同一個場地換下一場對局也不會變小。只存在記憶體，不保存。
 */
data class AuthoritativeStateSnapshot(
    val rooms: Map<Uuid, Room> = emptyMap(),
    val games: Map<Uuid, Game> = emptyMap(),
    val historyRecordingState: HistoryRecordingState = HistoryRecordingState(),
    val gameRevisions: Map<Uuid, Long> = emptyMap(),
) {
    init {
        require(rooms.all { (id, room) -> id == room.id }) { "Room index must match its state ID" }
        require(games.all { (id, game) -> id == game.id }) { "Game index must match its state ID" }
        require(rooms.keys.intersect(games.keys).isEmpty()) {
            "The same venue ID must not exist as both a room and a game"
        }
        require(games.values.distinctBy { it.matchId }.size == games.size) { "Two venues must not host the same match" }
    }
}
