package com.doublemoon1119.mahjongcraft.storage.history.sqlite

import com.doublemoon1119.mahjongcraft.flow.server.history.storage.HistoryRetryResult
import com.doublemoon1119.mahjongcraft.storage.common.testing.fileConnections
import java.nio.file.Path
import kotlin.uuid.Uuid
import kotlinx.io.files.Path as KotlinxPath

/**
 * 以正式的連線開啟一個檔案的歷史資料庫，不留下記錄。
 *
 * @param path 資料庫檔案位置。
 * @return 已開啟的資料庫。
 */
internal suspend fun openHistory(path: Path): SqliteHistoryStore = openHistory(KotlinxPath(path.toString()))

/**
 * 以正式的 JDBC 連線接上一個檔案的歷史資料庫。
 *
 * @param path 資料庫檔案位置。
 * @param world 世界的平台憑證。沒有時為 null。
 * @return 成功接上時為 true。
 */
internal suspend fun HistoryOutboxWriter.attach(path: Path, world: Any? = null): Boolean = attach(fileConnections(path.toString()), world)

/**
 * 以正式的 JDBC 連線重新接上一個檔案的歷史資料庫。
 *
 * @param path 資料庫檔案位置。
 * @param expectedSessionId 要求建立時的 session。
 * @param world 世界的平台憑證。沒有時為 null。
 * @return 重新連線、已連線或失敗結果。
 */
internal suspend fun HistoryOutboxWriter.retry(
    path: Path,
    expectedSessionId: Uuid? = currentSessionId,
    world: Any? = null,
): HistoryRetryResult = retry(fileConnections(path.toString()), expectedSessionId, world)

/**
 * 以正式存放格式直接寫入一筆 `history_replay` 列。
 *
 * @param path 歷史資料庫檔案位置。
 * @param matchId 對局 ID。
 * @param json Replay JSON 文字。
 * @param createdAtEpochMillis 封存時間。
 */
internal suspend fun insertStoredReplay(path: Path, matchId: String, json: String, createdAtEpochMillis: Long = 1L) = insertStoredReplay(
    path = KotlinxPath(path.toString()),
    matchId = matchId,
    json = json,
    createdAtEpochMillis = createdAtEpochMillis,
)

/**
 * 直接讀出一筆 `history_replay` 列並解壓成 JSON 文字。
 *
 * @param path 歷史資料庫檔案位置。
 * @param matchId 對局 ID。
 * @return 解壓後的 Replay JSON 文字。
 */
internal suspend fun readStoredReplay(path: Path, matchId: String): String = readStoredReplay(KotlinxPath(path.toString()), matchId)
