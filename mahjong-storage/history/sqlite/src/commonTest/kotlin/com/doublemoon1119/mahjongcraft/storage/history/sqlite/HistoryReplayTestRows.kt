package com.doublemoon1119.mahjongcraft.storage.history.sqlite

import com.doublemoon1119.mahjongcraft.storage.common.testing.executeSql
import com.doublemoon1119.mahjongcraft.storage.common.testing.querySql
import kotlinx.io.files.Path

/**
 * 以正式存放格式（[HistoryReplayPayloadCodec] 壓縮）直接寫入一筆 `history_replay` 列。
 *
 * @param path 歷史資料庫檔案位置。
 * @param matchId 對局 ID。
 * @param json Replay JSON 文字。
 * @param createdAtEpochMillis 封存時間。
 */
internal suspend fun insertStoredReplay(path: Path, matchId: String, json: String, createdAtEpochMillis: Long = 1L) {
    executeSql(
        path = path,
        sql = "INSERT INTO history_replay(match_id, format_version, created_at_epoch_millis, payload) VALUES (?, 1, ?, ?)",
        matchId,
        createdAtEpochMillis,
        HistoryReplayPayloadCodec.compress(json),
    )
}

/**
 * 直接讀出一筆 `history_replay` 列並解壓成 JSON 文字。
 *
 * @param path 歷史資料庫檔案位置。
 * @param matchId 對局 ID。
 * @return 解壓後的 Replay JSON 文字。
 */
internal suspend fun readStoredReplay(path: Path, matchId: String): String {
    val stored = checkNotNull(querySql(path, "SELECT payload FROM history_replay WHERE match_id = ?", matchId) { it.getBytes(0) }.singleOrNull()) { "History replay row is missing" }
    val read = HistoryReplayPayloadCodec.decompress(stored, HISTORY_REPLAY_QUERY_BYTES)
    return checkNotNull(read as? HistoryReplayPayloadRead.Found) { "History replay row cannot be restored: $read" }.payload
}
