package com.doublemoon1119.mahjongcraft.storage.history.sqlite.maintenance

import com.doublemoon1119.mahjongcraft.flow.server.history.storage.HistoryDiskRecovery
import com.doublemoon1119.mahjongcraft.flow.server.history.storage.HistoryDiskUsage
import com.doublemoon1119.mahjongcraft.storage.history.sqlite.HistoryTombstoneTable
import com.doublemoon1119.mahjongcraft.storage.history.sqlite.SqliteHistoryStore
import org.jetbrains.exposed.v1.core.eq
import org.jetbrains.exposed.v1.jdbc.selectAll
import java.io.IOException
import java.nio.file.NoSuchFileException
import java.nio.file.Path
import java.sql.SQLException
import java.sql.Statement

/**
 * 以指定的讀取方式量測三個檔案的大小，其餘行為同 [measureDiskUsage]。
 *
 * @param readSize 讀取檔案位元組數的方式。
 * @return 三個檔案的大小摘要。
 */
internal fun SqliteHistoryStore.measureDiskUsage(readSize: (Path) -> Long): HistoryDiskUsage = withLease {
    measurementDataSource.connection.use { connection ->
        connection.createStatement().use { statement ->
            statement.executeQuery("PRAGMA main.schema_version").use { result ->
                check(result.next()) { "History database schema version is unavailable" }
            }
        }
        HistoryDiskUsage(
            dbBytes = fileSize(path, readSize),
            walBytes = sidecarSize(Path.of("$path-wal"), readSize),
            shmBytes = sidecarSize(Path.of("$path-shm"), readSize),
        )
    }
}

/**
 * 在使用權內回收空間，見 [recoverDiskSpace]。
 *
 * @return 回收結果。
 */
internal fun SqliteHistoryStore.recoverDiskSpaceInLease(): HistoryDiskRecovery {
    var busy = false
    var supported = false
    var freePagesBefore = 0L
    var freePagesAfter = 0L
    dataSource.connection.use { connection ->
        try {
            connection.createStatement().use { statement ->
                statement.executeQuery("PRAGMA auto_vacuum").use { result ->
                    check(result.next()) { "History auto-vacuum mode is unavailable" }
                    supported = result.getInt(1) == INCREMENTAL_AUTO_VACUUM_MODE
                }
                busy = !checkpoint(statement)
                freePagesBefore = freePageCount(statement)
                freePagesAfter = freePagesBefore
                if (!busy && supported && freePagesBefore > 0) {
                    // execute 只推進一步、只回收一頁；executeUpdate 執行到結束，回收整批。
                    statement.executeUpdate("PRAGMA incremental_vacuum($VACUUM_PAGE_BATCH)")
                    freePagesAfter = freePageCount(statement)
                    // 回收的頁面先寫進 WAL，checkpoint 後主檔才會縮小。
                    busy = !checkpoint(statement)
                }
            }
        } catch (error: SQLException) {
            if (error.errorCode != SQLITE_BUSY && error.errorCode != SQLITE_LOCKED) throw error
            busy = true
        }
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
 * @param statement 同一連線上的查詢。
 * @return 完成時為 `true`。有其他連線占用而無法完成時為 `false`。
 */
private fun SqliteHistoryStore.checkpoint(statement: Statement): Boolean = statement.executeQuery("PRAGMA wal_checkpoint(TRUNCATE)").use { result ->
    check(result.next()) { "History checkpoint result is unavailable" }
    result.getInt(1) == 0
}

/**
 * 讀取資料庫目前未使用、可回收的頁數。
 *
 * @param statement 同一連線上的查詢。
 * @return 空頁數。
 */
private fun SqliteHistoryStore.freePageCount(statement: Statement): Long = statement.executeQuery("PRAGMA freelist_count").use { result ->
    check(result.next()) { "History free page count is unavailable" }
    result.getLong(1)
}

/**
 * 判斷場次是否已有清理墓碑。須在同一交易中呼叫。
 *
 * @param matchId 對局識別字串。
 * @return 已存在清理收據時為 `true`。
 */
internal fun SqliteHistoryStore.isTombstoned(matchId: String): Boolean = HistoryTombstoneTable.selectAll()
    .where { HistoryTombstoneTable.matchId eq matchId }.any()

/**
 * 讀取檔案大小。主資料庫大小未知時不得回報零。
 *
 * @param file 要量測的檔案。
 * @param readSize 讀取檔案位元組數的方式。
 * @return 檔案位元組數。
 * @throws IllegalStateException 無法量測時拋出，保留原因與路徑。
 */
private fun SqliteHistoryStore.fileSize(file: Path, readSize: (Path) -> Long): Long = try {
    readSize(file)
} catch (failure: IOException) {
    throw IllegalStateException("History database size is unavailable: $file", failure)
}

/**
 * 讀取 SQLite sidecar 的大小。
 *
 * - 讀取時檔案不存在，大小計為 0。
 * - 檔案存在但讀不到大小時，拋出 [IllegalStateException]。
 *
 * @param file sidecar 檔案路徑。
 * @param readSize 讀取檔案位元組數的方式。
 * @return sidecar 位元組數。
 */
private fun SqliteHistoryStore.sidecarSize(file: Path, readSize: (Path) -> Long): Long = try {
    readSize(file)
} catch (_: NoSuchFileException) {
    0L
} catch (failure: IOException) {
    throw IllegalStateException("History database size is unavailable: $file", failure)
}

/** SQLite incremental auto-vacuum 模式。 */
private const val INCREMENTAL_AUTO_VACUUM_MODE = 2

/** 單次最多回收的頁面數，避免全量重建。 */
private const val VACUUM_PAGE_BATCH = 256

/** SQLite 有其他連線占用的錯誤碼。 */
private const val SQLITE_BUSY = 5

/** SQLite 表或資料庫被鎖定的錯誤碼。 */
private const val SQLITE_LOCKED = 6
