package com.doublemoon1119.mahjongcraft.storage.history.sqlite

import app.cash.sqldelight.db.SqlDriver
import com.doublemoon1119.mahjongcraft.storage.common.sqlite.SqliteConnections
import com.doublemoon1119.mahjongcraft.storage.common.sqlite.SqliteDiskUsage
import com.doublemoon1119.mahjongcraft.storage.common.sqlite.closing
import com.doublemoon1119.mahjongcraft.storage.common.sqlite.readRows
import com.doublemoon1119.mahjongcraft.storage.common.sqlite.run
import com.doublemoon1119.mahjongcraft.storage.common.sqlite.sqliteFileSizes
import com.doublemoon1119.mahjongcraft.storage.common.testing.SilentStorageLog
import com.doublemoon1119.mahjongcraft.storage.common.testing.createTestDirectory
import com.doublemoon1119.mahjongcraft.storage.common.testing.executeSql
import com.doublemoon1119.mahjongcraft.storage.common.testing.fileConnections
import com.doublemoon1119.mahjongcraft.storage.common.testing.querySql
import com.doublemoon1119.mahjongcraft.storage.common.testing.resolve
import com.doublemoon1119.mahjongcraft.storage.common.testing.withOtherConnection
import kotlinx.coroutines.test.runTest
import kotlinx.io.IOException
import kotlinx.io.files.Path
import kotlinx.io.files.SystemFileSystem
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFails
import kotlin.test.assertFailsWith
import kotlin.test.assertFalse
import kotlin.test.assertIs
import kotlin.test.assertTrue

/** SQLite 歷史保留資料邊界測試。 */
class SqliteHistoryRetentionDatabaseTest {
    /** 清理、墓碑與重新開庫後的延遲寫入皆保持冪等。 */
    @Test
    fun `test pruning persists tombstone and rejects late writes`() = runTest {
        val path = createTestDirectory("mahjongcraft-retention-").resolve("history.sqlite")
        val database = openHistory(path)
        val matchId = "00000000-0000-0000-0000-000000000101"
        database.appendPending(pending(matchId))
        database.recordGaps(mapOf(matchId to 2L))
        database.recordTerminals(listOf(HistoryTerminalRecord(matchId, "table", 500L, false)))

        assertEquals(1, database.pruneMatches(mapOf(matchId to "EXPIRED"), 500L))
        assertEquals(0, database.pruneMatches(mapOf(matchId to "EXPIRED"), 501L))
        val reopened = openHistory(path)
        assertEquals(setOf(matchId), reopened.readTombstones())
        reopened.appendPending(pending(matchId, sequence = 2L))
        reopened.recordGaps(mapOf(matchId to 3L))
        reopened.recordRecordingStops(mapOf(matchId to "LATE"))
        reopened.recordTerminals(listOf(HistoryTerminalRecord(matchId, "table", 600L, false)))
        assertTrue(reopened.readPending(matchId).isEmpty())
        assertTrue(reopened.readRecordingStops().isEmpty())
        assertTrue(reopened.readRetentionCandidates().isEmpty())
    }

    /** 部分候選必須有終端證據，缺口或停止診斷單獨存在時不得產生候選。 */
    @Test
    fun `test retention candidates require persisted terminal`() = runTest {
        val path = createTestDirectory("mahjongcraft-retention-").resolve("history.sqlite")
        val database = openHistory(path)
        val gapOnly = "00000000-0000-0000-0000-000000000102"
        val partial = "00000000-0000-0000-0000-000000000103"
        database.appendPending(pending(gapOnly))
        database.recordGaps(mapOf(gapOnly to 2L))
        database.appendPending(pending(partial))
        database.recordGaps(mapOf(partial to 2L))
        database.recordTerminals(listOf(HistoryTerminalRecord(partial, "table", 700L, false)))

        assertEquals(listOf(partial), database.readRetentionCandidates().map { it.matchId })
        assertTrue(database.readRetentionCandidates().single().interrupted)
    }

    /** 墓碑 ID 格式錯誤時，清理確認不可靜默略過。 */
    @Test
    fun `test malformed tombstone proof fails`() = runTest {
        val path = createTestDirectory("mahjongcraft-retention-").resolve("history.sqlite")
        val database = openHistory(path)
        val matchId = "00000000-0000-0000-0000-000000000104"
        database.recordTerminals(listOf(HistoryTerminalRecord(matchId, "table", 800L, false)))
        database.pruneMatches(mapOf(matchId to "EXPIRED"), 800L)
        executeSql(path, "UPDATE history_tombstone SET match_id = 'malformed'")
        assertFailsWith<IllegalStateException> { database.readPruningConfirmations() }
    }

    /** 不存在的 SQLite sidecar 必須計為零，且總和準確。 */
    @Test
    fun `test disk usage treats missing sidecars as zero`() = runTest {
        val path = createTestDirectory("mahjongcraft-retention-").resolve("history.sqlite")
        val database = openHistory(path)
        val usage = database.measureDiskUsage()
        assertTrue(usage.dbBytes > 0L)
        assertEquals(usage.dbBytes + usage.walBytes + usage.shmBytes, usage.totalBytes)
    }

    /** 量測期間其他連線關閉，即使原本是最後一條，sidecar 也不會在量測途中被刪。 */
    @Test
    fun `test measuring keeps sidecars that closing the last other connection would delete`() = runTest {
        val path = createTestDirectory("mahjongcraft-retention-").resolve("history.sqlite")
        var other: SqlDriver? = null
        var closedOther = false
        val database = openMeasured(
            path = path,
            readSize = { file ->
                if (!closedOther) {
                    checkNotNull(other) { "The other connection must be open while the files are measured" }.close()
                    closedOther = true
                }
                sizeOf(file)
            },
        )
        other = connectionWithCommittedWrite(path)
        val usage = try {
            assertTrue(checkNotNull(sizeOf(Path("$path-wal"))) > 0L)
            database.measureDiskUsage()
        } finally {
            other.close()
        }

        assertTrue(closedOther)
        assertTrue(usage.walBytes > 0L, "The WAL must still exist while it is measured.")
        assertTrue(usage.shmBytes > 0L, "The shared-memory file must still exist while it is measured.")
    }

    /** 對照：沒有其他連線時，最後一條連線關閉會刪除兩個 sidecar。 */
    @Test
    fun `test closing the last connection deletes both sidecars`() = runTest {
        val path = createTestDirectory("mahjongcraft-retention-").resolve("history.sqlite")
        openHistory(path).close()
        connectionWithCommittedWrite(path).closing {
            assertTrue(SystemFileSystem.exists(Path("$path-wal")))
            assertTrue(SystemFileSystem.exists(Path("$path-shm")))
        }

        assertFalse(SystemFileSystem.exists(Path("$path-wal")))
        assertFalse(SystemFileSystem.exists(Path("$path-shm")))
    }

    /** 讀取時找不到的 sidecar 計為零。 */
    @Test
    fun `test a sidecar missing when read counts as zero`() = runTest {
        val path = createTestDirectory("mahjongcraft-retention-").resolve("history.sqlite")
        val database = openMeasured(path, readSize = { file -> if (file.name.endsWith("-wal")) null else sizeOf(file) })

        val usage = database.measureDiskUsage()

        assertEquals(0L, usage.walBytes)
        assertTrue(usage.shmBytes > 0L)
    }

    /** sidecar 存在但讀不到大小時回報錯誤，不當成零。 */
    @Test
    fun `test an unreadable sidecar size fails`() = runTest {
        val path = createTestDirectory("mahjongcraft-retention-").resolve("history.sqlite")
        val database = openMeasured(
            path = path,
            readSize = { file ->
                if (file.name.endsWith("-shm")) throw IOException(file.toString())
                sizeOf(file)
            },
        )

        val failure = assertFailsWith<IllegalStateException> { database.measureDiskUsage() }

        assertTrue(failure.message.orEmpty().contains("$path-shm"))
        assertIs<IOException>(failure.cause)
    }

    /** 主檔不存在時回報錯誤，不當成零。 */
    @Test
    fun `test a missing main file size fails`() = runTest {
        val path = createTestDirectory("mahjongcraft-retention-").resolve("history.sqlite")
        val database = openMeasured(path, readSize = { file -> if (file.name == path.name) null else sizeOf(file) })

        val failure = assertFailsWith<IllegalStateException> { database.measureDiskUsage() }

        assertEquals("Database size is unavailable because the file is missing: ${database.path}", failure.message)
    }

    /** 主檔已被移除時量測失敗，量測連線不會建立新的空資料庫。 */
    @Test
    fun `test measuring does not recreate a removed database`() = runTest {
        val path = createTestDirectory("mahjongcraft-retention-").resolve("history.sqlite")
        val database = openHistory(path)
        SystemFileSystem.delete(path)

        assertFails { database.measureDiskUsage() }
        assertFalse(SystemFileSystem.exists(path))
    }

    /** 新資料庫啟用 incremental vacuum，重新開啟不得改變既有模式。 */
    @Test
    fun `test fresh database enables incremental vacuum and reopen preserves mode`() = runTest {
        val path = createTestDirectory("mahjongcraft-retention-").resolve("history.sqlite")
        openHistory(path)
        suspend fun vacuumMode(): Long? = querySql(path, "PRAGMA auto_vacuum") { it.getLong(0) }.single()
        assertEquals(2L, vacuumMode())
        openHistory(path)
        assertEquals(2L, vacuumMode())
    }

    /** 讀取連線存在時，回收操作應以 busy 結果安全返回而不破壞資料庫。 */
    @Test
    fun `test recovery remains safe while reader is open`() = runTest {
        val path = createTestDirectory("mahjongcraft-retention-").resolve("history.sqlite")
        val connections = fileConnections(path.toString())
        // 讀取連線到最後才結束，等多久都一樣忙碌，不需要等滿正式的時限。
        val impatient = object : SqliteConnections by connections {
            override suspend fun connect(createIfMissing: Boolean): SqlDriver = connections.connect(createIfMissing).also { it.run("PRAGMA busy_timeout = 1") }
        }
        val database = SqliteHistoryStore.open(impatient, SilentStorageLog)
        withOtherConnection(path) { reader ->
            reader.run("BEGIN")
            assertTrue(reader.readRows("SELECT * FROM history_schema_version") { it.getLong(0) }.isNotEmpty())
            database.appendPending(pending("00000000-0000-0000-0000-000000000110"))
            val recovery = database.recoverDiskSpace()
            assertTrue(recovery.busy)
            assertTrue(recovery.incrementalSupported)
            reader.run("ROLLBACK")
        }
        assertTrue(database.measureDiskUsage().dbBytes > 0L)
    }

    /** 清理數 MB 暫存事件後，重複有界回收應降低實際檔案大小。 */
    @Test
    fun `test bounded recovery reclaims deleted payload`() = runTest {
        val path = createTestDirectory("mahjongcraft-retention-").resolve("history.sqlite")
        val database = openHistory(path)
        val matchId = "00000000-0000-0000-0000-000000000107"
        database.appendPending(pending(matchId).copy(payload = "x".repeat(3 * 1024 * 1024)))
        database.recordTerminals(listOf(HistoryTerminalRecord(matchId, "table", 1000L, false)))
        val before = database.measureDiskUsage().totalBytes
        assertEquals(1, database.pruneMatches(mapOf(matchId to "EXPIRED"), 1001L))
        repeat(4) { database.recoverDiskSpace() }
        val after = database.measureDiskUsage().totalBytes
        assertTrue(after < before)
    }

    /** 第二場次刪除觸發 SQLite 中止時，整批刪除與墓碑必須回滾。 */
    @Test
    fun `test pruning trigger failure rolls back whole batch`() = runTest {
        val path = createTestDirectory("mahjongcraft-retention-").resolve("history.sqlite")
        val database = openHistory(path)
        val first = "00000000-0000-0000-0000-000000000108"
        val second = "00000000-0000-0000-0000-000000000109"
        database.appendPendingBatch(listOf(pending(first), pending(second)))
        database.recordTerminals(
            terminals = listOf(
                HistoryTerminalRecord(first, "table", 1100L, false),
                HistoryTerminalRecord(second, "table", 1100L, false),
            ),
        )
        executeSql(
            path = path,
            sql = """CREATE TRIGGER fail_second_prune BEFORE DELETE ON history_pending_event
                WHEN OLD.match_id = '$second' BEGIN SELECT RAISE(ABORT, 'test prune failure'); END
            """.trimIndent(),
        )
        assertFailsWith<Exception> {
            database.pruneMatches(mapOf(first to "EXPIRED", second to "EXPIRED"), 1101L)
        }
        assertTrue(database.readTombstones().isEmpty())
        assertEquals(1, database.readPending(first).size)
        assertEquals(1, database.readPending(second).size)
    }

    /** 已完成摘要與 Replay 具備終端證據時可完整清理，未知場次不會產生墓碑。 */
    @Test
    fun `test completed archive is deleted and unknown row is untouched`() = runTest {
        val path = createTestDirectory("mahjongcraft-retention-").resolve("history.sqlite")
        val database = openHistory(path)
        val matchId = "00000000-0000-0000-0000-000000000105"
        database.appendPending(pending(matchId))
        database.archive(
            record = HistoryArchiveRecord(
                matchId = matchId, tableId = "table", ruleId = "rule", dimensionId = null, startedAtEpochMillis = 100L, endedAtEpochMillis = 200L,
                participants = listOf(HistoryParticipantRecord(0, "player", null)),
                rounds = listOf(HistoryRoundRecord(1, 100L, 200L)), replayPayload = "{}",
            ),
        )
        database.recordTerminals(listOf(HistoryTerminalRecord(matchId, "table", 200L, true)))
        assertEquals(0, database.pruneMatches(mapOf("00000000-0000-0000-0000-000000000106" to "EXPIRED"), 900L))
        assertEquals(1, database.pruneMatches(mapOf(matchId to "EXPIRED"), 900L))
        assertEquals(setOf(matchId), database.readTombstones())
        assertTrue(database.readReplayIds().isEmpty())
    }

    /**
     * 建立測試用暫存事件。
     *
     * @param matchId 事件所屬的對局 ID。
     * @param sequence 事件序號，預設為第一筆。
     * @return 帶有固定時間與空 payload 的暫存事件。
     */
    private fun pending(matchId: String, sequence: Long = 1L): PendingHistoryRecord = PendingHistoryRecord(
        matchId = matchId,
        sequence = sequence,
        roundNumber = 1,
        occurredAtEpochMillis = 100L,
        payloadVersion = 1,
        payload = "{}",
    )

    /**
     * 讀取檔案大小。
     *
     * @param file 檔案位置。
     * @return 位元組數；檔案不存在時為 null。
     */
    private fun sizeOf(file: Path): Long? = SystemFileSystem.metadataOrNull(file)?.size

    /**
     * 開啟一個以 [readSize] 讀取檔案大小的歷史資料庫，其餘使用正式的連線。
     *
     * @param path 資料庫路徑。
     * @param readSize 讀取檔案大小的方式，見 [sqliteFileSizes]。
     * @return 已開啟的資料庫。
     */
    private suspend fun openMeasured(path: Path, readSize: (Path) -> Long?): SqliteHistoryStore {
        val connections = fileConnections(path.toString())
        val measured = object : SqliteConnections by connections {
            override suspend fun diskUsage(): SqliteDiskUsage = sqliteFileSizes(location, readSize)
        }
        return SqliteHistoryStore.open(measured, SilentStorageLog)
    }

    /**
     * 開啟原始連線並寫入測試資料，保持開啟，讓 WAL 有內容。寫入失敗時先關閉連線再拋出。
     *
     * @param path 資料庫路徑。
     * @return 仍開著的連線，由呼叫端關閉。
     */
    private suspend fun connectionWithCommittedWrite(path: Path): SqlDriver {
        val connection = fileConnections(path.toString()).connect(createIfMissing = false)
        try {
            connection.executeSql("CREATE TABLE probe_write(value INTEGER)")
            connection.executeSql("INSERT INTO probe_write VALUES (1)")
        } catch (failure: Throwable) {
            runCatching { connection.close() }.exceptionOrNull()?.let(failure::addSuppressed)
            throw failure
        }
        return connection
    }
}
