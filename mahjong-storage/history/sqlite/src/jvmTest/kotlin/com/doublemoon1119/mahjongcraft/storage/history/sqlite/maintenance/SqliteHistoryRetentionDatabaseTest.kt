package com.doublemoon1119.mahjongcraft.storage.history.sqlite.maintenance

import com.doublemoon1119.mahjongcraft.storage.history.sqlite.HistoryArchiveRecord
import com.doublemoon1119.mahjongcraft.storage.history.sqlite.HistoryParticipantRecord
import com.doublemoon1119.mahjongcraft.storage.history.sqlite.HistoryRoundRecord
import com.doublemoon1119.mahjongcraft.storage.history.sqlite.HistoryTerminalRecord
import com.doublemoon1119.mahjongcraft.storage.history.sqlite.SqliteHistoryStore
import com.doublemoon1119.mahjongcraft.storage.history.sqlite.archive.archive
import com.doublemoon1119.mahjongcraft.storage.history.sqlite.archive.readReplayIds
import com.doublemoon1119.mahjongcraft.storage.history.sqlite.archive.readTombstones
import com.doublemoon1119.mahjongcraft.storage.history.sqlite.archive.recordTerminals
import com.doublemoon1119.mahjongcraft.storage.history.sqlite.writer.PendingHistoryRecord
import com.doublemoon1119.mahjongcraft.storage.history.sqlite.writer.appendPending
import com.doublemoon1119.mahjongcraft.storage.history.sqlite.writer.appendPendingBatch
import com.doublemoon1119.mahjongcraft.storage.history.sqlite.writer.readPending
import com.doublemoon1119.mahjongcraft.storage.history.sqlite.writer.readRecordingStops
import com.doublemoon1119.mahjongcraft.storage.history.sqlite.writer.recordGaps
import com.doublemoon1119.mahjongcraft.storage.history.sqlite.writer.recordRecordingStops
import java.nio.file.AccessDeniedException
import java.nio.file.Files
import java.nio.file.NoSuchFileException
import java.nio.file.Path
import java.sql.Connection
import java.sql.DriverManager
import kotlin.io.path.createTempDirectory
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
    fun `test pruning persists tombstone and rejects late writes`() {
        val path = createTempDirectory("mahjongcraft-retention-").resolve("history.sqlite")
        val database = SqliteHistoryStore.open(path)
        val matchId = "00000000-0000-0000-0000-000000000101"
        database.appendPending(pending(matchId))
        database.recordGaps(mapOf(matchId to 2L))
        database.recordTerminals(listOf(HistoryTerminalRecord(matchId, "table", 500L, false)))

        assertEquals(1, database.pruneMatches(mapOf(matchId to "EXPIRED"), 500L))
        assertEquals(0, database.pruneMatches(mapOf(matchId to "EXPIRED"), 501L))
        val reopened = SqliteHistoryStore.open(path)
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
    fun `test retention candidates require persisted terminal`() {
        val path = createTempDirectory("mahjongcraft-retention-").resolve("history.sqlite")
        val database = SqliteHistoryStore.open(path)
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
    fun `test malformed tombstone proof fails`() {
        val path = createTempDirectory("mahjongcraft-retention-").resolve("history.sqlite")
        val database = SqliteHistoryStore.open(path)
        val matchId = "00000000-0000-0000-0000-000000000104"
        database.recordTerminals(listOf(HistoryTerminalRecord(matchId, "table", 800L, false)))
        database.pruneMatches(mapOf(matchId to "EXPIRED"), 800L)
        DriverManager.getConnection("jdbc:sqlite:$path").use { connection ->
            connection.createStatement().use { statement ->
                statement.executeUpdate("UPDATE history_tombstone SET match_id = 'malformed'")
            }
        }
        assertFailsWith<IllegalStateException> { database.readPruningConfirmations() }
    }

    /** 不存在的 SQLite sidecar 必須計為零，且總和準確。 */
    @Test
    fun `test disk usage treats missing sidecars as zero`() {
        val path = createTempDirectory("mahjongcraft-retention-").resolve("history.sqlite")
        val database = SqliteHistoryStore.open(path)
        val usage = database.measureDiskUsage()
        assertTrue(usage.dbBytes > 0L)
        assertEquals(usage.dbBytes + usage.walBytes + usage.shmBytes, usage.totalBytes)
    }

    /** 量測期間其他連線關閉，即使原本是最後一條，sidecar 也不會在量測途中被刪。 */
    @Test
    fun `test measuring keeps sidecars that closing the last other connection would delete`() {
        val path = createTempDirectory("mahjongcraft-retention-").resolve("history.sqlite")
        val database = SqliteHistoryStore.open(path)
        val other = connectionWithCommittedWrite(path)
        var closedOther = false
        val usage = try {
            assertTrue(Files.size(Path.of("$path-wal")) > 0L)
            database.measureDiskUsage { file ->
                if (!closedOther) {
                    other.close()
                    closedOther = true
                }
                Files.size(file)
            }
        } finally {
            other.close()
        }

        assertTrue(closedOther)
        assertTrue(usage.walBytes > 0L, "The WAL must still exist while it is measured.")
        assertTrue(usage.shmBytes > 0L, "The shared-memory file must still exist while it is measured.")
    }

    /** 對照：沒有其他連線時，最後一條連線關閉會刪除兩個 sidecar。 */
    @Test
    fun `test closing the last connection deletes both sidecars`() {
        val path = createTempDirectory("mahjongcraft-retention-").resolve("history.sqlite")
        SqliteHistoryStore.open(path).close()
        connectionWithCommittedWrite(path).use {
            assertTrue(Files.exists(Path.of("$path-wal")))
            assertTrue(Files.exists(Path.of("$path-shm")))
        }

        assertFalse(Files.exists(Path.of("$path-wal")))
        assertFalse(Files.exists(Path.of("$path-shm")))
    }

    /** 讀取時找不到的 sidecar 計為零。 */
    @Test
    fun `test a sidecar missing when read counts as zero`() {
        val path = createTempDirectory("mahjongcraft-retention-").resolve("history.sqlite")
        val database = SqliteHistoryStore.open(path)

        val usage = database.measureDiskUsage { file ->
            if (file.fileName.toString().endsWith("-wal")) throw NoSuchFileException(file.toString())
            Files.size(file)
        }

        assertEquals(0L, usage.walBytes)
        assertTrue(usage.shmBytes > 0L)
    }

    /** sidecar 存在但讀不到大小時回報錯誤，不當成零。 */
    @Test
    fun `test an unreadable sidecar size fails`() {
        val path = createTempDirectory("mahjongcraft-retention-").resolve("history.sqlite")
        val database = SqliteHistoryStore.open(path)

        val failure = assertFailsWith<IllegalStateException> {
            database.measureDiskUsage { file ->
                if (file.fileName.toString().endsWith("-shm")) throw AccessDeniedException(file.toString())
                Files.size(file)
            }
        }

        assertTrue(failure.message.orEmpty().contains("$path-shm"))
        assertIs<AccessDeniedException>(failure.cause)
    }

    /** 主檔大小讀不到時回報錯誤，即使是找不到檔案也不當成零。 */
    @Test
    fun `test a missing main file size fails`() {
        val path = createTempDirectory("mahjongcraft-retention-").resolve("history.sqlite")
        val database = SqliteHistoryStore.open(path)

        val failure = assertFailsWith<IllegalStateException> {
            database.measureDiskUsage { file ->
                if (file == database.path) throw NoSuchFileException(file.toString())
                Files.size(file)
            }
        }

        assertTrue(failure.message.orEmpty().contains(database.path.toString()))
        assertIs<NoSuchFileException>(failure.cause)
    }

    /** 主檔已被移除時量測失敗，量測連線不會建立新的空資料庫。 */
    @Test
    fun `test measuring does not recreate a removed database`() {
        val path = createTempDirectory("mahjongcraft-retention-").resolve("history.sqlite")
        val database = SqliteHistoryStore.open(path)
        Files.delete(path)

        assertFails { database.measureDiskUsage() }
        assertFalse(Files.exists(path))
    }

    /** 新資料庫啟用 incremental vacuum，重新開啟不得改變既有模式。 */
    @Test
    fun `test fresh database enables incremental vacuum and reopen preserves mode`() {
        val path = createTempDirectory("mahjongcraft-retention-").resolve("history.sqlite")
        SqliteHistoryStore.open(path)
        fun vacuumMode(): Int = DriverManager.getConnection("jdbc:sqlite:$path").use { connection ->
            connection.createStatement().use { statement ->
                statement.executeQuery("PRAGMA auto_vacuum").use { rows ->
                    assertTrue(rows.next())
                    rows.getInt(1)
                }
            }
        }
        assertEquals(2, vacuumMode())
        SqliteHistoryStore.open(path)
        assertEquals(2, vacuumMode())
    }

    /** 讀取連線存在時，回收操作應以 busy 結果安全返回而不破壞資料庫。 */
    @Test
    fun `test recovery remains safe while reader is open`() {
        val path = createTempDirectory("mahjongcraft-retention-").resolve("history.sqlite")
        val database = SqliteHistoryStore.open(path)
        DriverManager.getConnection("jdbc:sqlite:$path").use { reader ->
            reader.createStatement().use { it.execute("PRAGMA journal_mode=WAL") }
            reader.autoCommit = false
            reader.createStatement().use { statement ->
                statement.executeQuery("SELECT * FROM history_schema_version").use { rows -> assertTrue(rows.next()) }
                database.appendPending(pending("00000000-0000-0000-0000-000000000110"))
                val recovery = database.recoverDiskSpace()
                assertTrue(recovery.busy)
                assertTrue(recovery.incrementalSupported)
            }
            reader.rollback()
        }
        assertTrue(database.measureDiskUsage().dbBytes > 0L)
    }

    /** 清理數 MB 暫存事件後，重複有界回收應降低實際檔案大小。 */
    @Test
    fun `test bounded recovery reclaims deleted payload`() {
        val path = createTempDirectory("mahjongcraft-retention-").resolve("history.sqlite")
        val database = SqliteHistoryStore.open(path)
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
    fun `test pruning trigger failure rolls back whole batch`() {
        val path = createTempDirectory("mahjongcraft-retention-").resolve("history.sqlite")
        val database = SqliteHistoryStore.open(path)
        val first = "00000000-0000-0000-0000-000000000108"
        val second = "00000000-0000-0000-0000-000000000109"
        database.appendPendingBatch(listOf(pending(first), pending(second)))
        database.recordTerminals(
            terminals = listOf(
                HistoryTerminalRecord(first, "table", 1100L, false),
                HistoryTerminalRecord(second, "table", 1100L, false),
            ),
        )
        DriverManager.getConnection("jdbc:sqlite:$path").use { connection ->
            connection.createStatement().use { statement ->
                statement.executeUpdate(
                    """CREATE TRIGGER fail_second_prune BEFORE DELETE ON history_pending_event
                        WHEN OLD.match_id = '$second' BEGIN SELECT RAISE(ABORT, 'test prune failure'); END
                    """.trimIndent(),
                )
            }
        }
        assertFailsWith<Exception> {
            database.pruneMatches(mapOf(first to "EXPIRED", second to "EXPIRED"), 1101L)
        }
        assertTrue(database.readTombstones().isEmpty())
        assertEquals(1, database.readPending(first).size)
        assertEquals(1, database.readPending(second).size)
    }

    /** 已完成摘要與 Replay 具備終端證據時可完整清理，未知場次不會產生墓碑。 */
    @Test
    fun `test completed archive is deleted and unknown row is untouched`() {
        val path = createTempDirectory("mahjongcraft-retention-").resolve("history.sqlite")
        val database = SqliteHistoryStore.open(path)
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
     * 開啟原始連線並寫入測試資料，保持開啟，讓 WAL 有內容。寫入失敗時先關閉連線再拋出。
     *
     * @param path 資料庫路徑。
     * @return 仍開著的連線，由呼叫端關閉。
     */
    private fun connectionWithCommittedWrite(path: Path): Connection {
        val connection = DriverManager.getConnection("jdbc:sqlite:$path")
        try {
            connection.createStatement().use { statement ->
                statement.execute("CREATE TABLE probe_write(value INTEGER)")
                statement.execute("INSERT INTO probe_write VALUES (1)")
            }
        } catch (failure: Throwable) {
            runCatching { connection.close() }.exceptionOrNull()?.let(failure::addSuppressed)
            throw failure
        }
        return connection
    }
}
