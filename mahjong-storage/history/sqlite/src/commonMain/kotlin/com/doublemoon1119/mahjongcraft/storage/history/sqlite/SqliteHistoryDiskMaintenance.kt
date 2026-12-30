package com.doublemoon1119.mahjongcraft.storage.history.sqlite

import app.cash.sqldelight.async.coroutines.awaitAsOne
import app.cash.sqldelight.db.SqlDriver
import com.doublemoon1119.mahjongcraft.flow.server.history.storage.HistoryDiskRecovery
import com.doublemoon1119.mahjongcraft.storage.common.sqlite.SqliteFailureException
import com.doublemoon1119.mahjongcraft.storage.common.sqlite.readRows
import com.doublemoon1119.mahjongcraft.storage.common.sqlite.run

/**
 * 回收資料庫的空間，見 [SqliteHistoryStore.recoverDiskSpace]。
 *
 * @param connection 沒有進行中交易的連線。
 * @return 回收結果。
 */
internal suspend fun recoverDiskSpace(connection: SqlDriver): HistoryDiskRecovery {
    var busy = false
    var supported = false
    var freePagesBefore = 0L
    var freePagesAfter = 0L
    try {
        supported = connection.readNumber("PRAGMA auto_vacuum") == INCREMENTAL_AUTO_VACUUM_MODE
        busy = !connection.checkpoint()
        freePagesBefore = connection.readNumber("PRAGMA freelist_count")
        freePagesAfter = freePagesBefore
        if (!busy && supported && freePagesBefore > 0) {
            connection.run("PRAGMA incremental_vacuum($VACUUM_PAGE_BATCH)")
            freePagesAfter = connection.readNumber("PRAGMA freelist_count")
            // 回收的頁面先寫進 WAL，checkpoint 後主檔才會縮小。
            busy = !connection.checkpoint()
        }
    } catch (failure: SqliteFailureException) {
        if (!failure.isBusy) throw failure
        busy = true
    }
    return HistoryDiskRecovery(
        busy = busy,
        incrementalSupported = supported,
        freePagesBefore = freePagesBefore,
        freePagesAfter = freePagesAfter,
    )
}

/**
 * 把 WAL 寫回主檔並截斷 WAL。
 *
 * @return 完成時為 `true`。有其他連線占用而無法完成時為 `false`。
 */
private suspend fun SqlDriver.checkpoint(): Boolean = readNumber("PRAGMA wal_checkpoint(TRUNCATE)") == 0L

/**
 * 讀取一個 PRAGMA 第一列的第一個數字。
 *
 * @param pragma 固定的語句。
 * @return 數字。
 * @throws IllegalStateException 沒有結果時。
 */
private suspend fun SqlDriver.readNumber(pragma: String): Long = checkNotNull(readRows(pragma) { it.getLong(0) }.firstOrNull()) {
    "History database returned nothing for $pragma"
}

/**
 * 判斷場次是否已有清理墓碑。
 *
 * @param matchId 對局識別字串。
 * @return 已存在清理收據時為 `true`。
 */
internal suspend fun HistoryTransaction.isTombstoned(matchId: String): Boolean = database.historyTombstoneQueries.isTombstoned(matchId).awaitAsOne()

/** SQLite incremental auto-vacuum 模式。 */
private const val INCREMENTAL_AUTO_VACUUM_MODE = 2L

/** 單次最多回收的頁面數，避免全量重建。 */
private const val VACUUM_PAGE_BATCH = 256
