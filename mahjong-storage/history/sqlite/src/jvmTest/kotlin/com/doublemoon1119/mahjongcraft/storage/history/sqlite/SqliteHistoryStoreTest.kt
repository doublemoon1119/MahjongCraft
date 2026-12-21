package com.doublemoon1119.mahjongcraft.storage.history.sqlite

import kotlinx.coroutines.test.runTest
import java.nio.file.Files
import java.nio.file.Path
import java.sql.DriverManager
import java.sql.SQLException
import java.util.concurrent.CountDownLatch
import java.util.concurrent.Executors
import java.util.concurrent.TimeUnit
import kotlin.io.path.createTempDirectory
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFailsWith
import kotlin.test.assertFalse
import kotlin.test.assertIs
import kotlin.test.assertTrue
import kotlin.time.Duration.Companion.milliseconds
import kotlin.time.Duration.Companion.seconds
import kotlin.uuid.Uuid

/** 每存檔路徑、schema v1 與暫存事件去重測試。 */
class SqliteHistoryStoreTest {
    /** 生成收據列出資料庫記下不會封存的場次：有遺失的事件、停止記錄、終點沒有完成；完成的終點、沒有紀錄與沒有查詢的場次不列入。 */
    @Test
    fun `the generation receipt lists matches the database will not archive`() {
        val database = SqliteHistoryStore.open(createTempDirectory("mahjongcraft-history-unarchivable-").resolve("history.sqlite"))
        try {
            val (gap, stopped, incomplete, completed, untouched) = List(5) { Uuid.random().toString() }
            val (otherGap, otherStopped, otherIncomplete) = List(3) { Uuid.random().toString() }
            database.recordGaps(mapOf(gap to 3L, otherGap to 3L))
            database.recordRecordingStops(mapOf(stopped to "POLICY_DISABLED", otherStopped to "POLICY_DISABLED"))
            database.recordTerminals(
                terminals = listOf(
                    HistoryTerminalRecord(matchId = incomplete, tableId = Uuid.random().toString(), endedAtEpochMillis = 1L, completed = false),
                    HistoryTerminalRecord(matchId = completed, tableId = Uuid.random().toString(), endedAtEpochMillis = 1L, completed = true),
                    HistoryTerminalRecord(matchId = otherIncomplete, tableId = Uuid.random().toString(), endedAtEpochMillis = 1L, completed = false),
                ),
            )

            val receipt = database.readGenerationReceipt(setOf(gap, stopped, incomplete, completed, untouched))

            assertEquals(setOf(gap, stopped, incomplete), receipt.unarchivable)
        } finally {
            database.close()
        }
    }

    /** 外部寫入的值照舊讀回：整數欄位裡的小數取整數部分，完成旗標的 0 與 1 分別讀成中斷與完成，其他值被拒絕。 */
    @Test
    fun `values written outside the store read back as before`() {
        val path = createTempDirectory("mahjongcraft-history-legacy-values-").resolve("history.sqlite")
        val database = SqliteHistoryStore.open(path)
        try {
            val (event, interrupted, finished, broken) = List(4) { Uuid.random().toString() }
            val table = Uuid.random().toString()
            DriverManager.getConnection("jdbc:sqlite:$path").use { connection ->
                connection.prepareStatement(
                    "INSERT INTO history_pending_event(match_id, sequence, round_number, occurred_at_epoch_millis, payload_version, payload) " +
                        "VALUES (?, 1, 2.5, 10, 1, '{}')",
                ).use { statement ->
                    statement.setString(1, event)
                    statement.executeUpdate()
                }
                listOf(interrupted to 0, finished to 1, broken to 2).forEach { (matchId, completed) ->
                    connection.prepareStatement(
                        "INSERT INTO history_terminal(match_id, table_id, ended_at_epoch_millis, completed) VALUES (?, ?, 5, ?)",
                    ).use { statement ->
                        statement.setString(1, matchId)
                        statement.setString(2, table)
                        statement.setInt(3, completed)
                        statement.executeUpdate()
                    }
                }
            }

            assertEquals(listOf(PendingHistoryRecord(event, 1L, 2, 10L, 1, "{}")), database.readPending(event))
            assertEquals(
                expected = mapOf(
                    interrupted to listOf(HistoryTerminalRecord(interrupted, table, 5L, completed = false)),
                    finished to listOf(HistoryTerminalRecord(finished, table, 5L, completed = true)),
                ),
                actual = database.readTerminals(listOf(interrupted, finished)),
            )
            val failure = assertFailsWith<IllegalStateException> { database.readTerminals(listOf(broken)) }
            assertEquals("Stored boolean 2 is neither 0 nor 1", failure.message)
        } finally {
            database.close()
        }
    }

    /** 角色外觀隨同封存保存，重開後仍只屬於原場次。 */
    @Test
    fun `archived character appearance survives reopening without live actors`() {
        val path = createTempDirectory("mahjongcraft-history-character-").resolve("history.sqlite")
        val database = SqliteHistoryStore.open(path)
        val match = Uuid.random().toString()
        val encoded = "{\"saved_face\":\"example:original\"}"
        database.archive(archive(match).copy(participants = listOf(HistoryParticipantRecord(0, "actor", "example:strategy", encoded))))
        val reopened = SqliteHistoryStore.open(path)
        assertEquals(mapOf("actor" to encoded), reopened.readCharacterAppearances(match))
        assertTrue(reopened.readCharacterAppearances(Uuid.random().toString()).isEmpty())
    }

    /** 超大外觀在 SQL 投影就被略過，不先把整份文字載入記憶體。 */
    @Test
    fun `oversized character column does not prevent other appearances from loading`() {
        val path = createTempDirectory("mahjongcraft-history-character-limit-").resolve("history.sqlite")
        val database = SqliteHistoryStore.open(path)
        val match = Uuid.random().toString()
        database.archive(
            record = archive(match).copy(
                participants = listOf(
                    HistoryParticipantRecord(0, "large", "example:strategy", "x".repeat(400_000)),
                    HistoryParticipantRecord(1, "valid", "example:strategy", "{}"),
                ),
            ),
        )
        assertEquals(mapOf("valid" to "{}"), database.readCharacterAppearances(match))
    }

    /** 新檔建立 schema。重新開啟後仍可讀取且相同事件重送不增加筆數。 */
    @Test
    fun `test schema and pending events survive reopening`() {
        val path = createTempDirectory("mahjongcraft-history-").resolve("world/mahjongcraft/history.sqlite")
        val database = SqliteHistoryStore.open(path)
        val later = pending(sequence = 2, payload = "{\"second\":true}")
        val earlier = pending(sequence = 1, payload = "{\"first\":true}")

        database.appendPending(later)
        database.appendPending(earlier)
        database.appendPending(earlier)

        assertTrue(Files.exists(path))
        assertEquals(listOf(earlier, later), SqliteHistoryStore.open(path).readPending(earlier.matchId))
        DriverManager.getConnection("jdbc:sqlite:$path").use { connection ->
            connection.createStatement().use { statement ->
                statement.executeQuery("SELECT version FROM history_schema_version").use { rows ->
                    assertTrue(rows.next())
                    assertEquals(SqliteHistoryStore.SCHEMA_VERSION, rows.getInt(1))
                }
            }
        }
    }

    /** 已封存 Replay 可讀取。存放大小與解壓後大小都套用同一個位元組上限。 */
    @Test
    fun `test replay payload read is bounded`() {
        val path = createTempDirectory("mahjongcraft-history-").resolve("history.sqlite")
        val database = SqliteHistoryStore.open(path)
        val matchId = Uuid.random().toString()
        val repetitiveMatchId = Uuid.random().toString()
        val repetitive = "{\"payload\":\"${"x".repeat(1_000)}\"}"
        database.archive(record = archiveRecord(matchId = matchId, replayPayload = "{\"payload\":true}"))
        database.archive(record = archiveRecord(matchId = repetitiveMatchId, replayPayload = repetitive))

        assertEquals(
            expected = HistoryReplayPayloadRead.Found("{\"payload\":true}"),
            actual = database.readReplayPayload(matchId, 64),
        )
        assertEquals(HistoryReplayPayloadRead.TooLarge, database.readReplayPayload(matchId, 4))
        assertEquals(HistoryReplayPayloadRead.Missing, database.readReplayPayload(Uuid.random().toString(), 64))
        assertEquals(HistoryReplayPayloadRead.Found(repetitive), database.readReplayPayload(repetitiveMatchId, repetitive.length))
        assertEquals(HistoryReplayPayloadRead.TooLarge, database.readReplayPayload(repetitiveMatchId, repetitive.length - 1))
    }

    /** 待寫候選的分類只查給定的場次，分出已清理與已有 Replay 的場次；沒有場次時不開交易（關閉後仍可呼叫）。 */
    @Test
    fun `pending candidates are classified in one read`() {
        val database = SqliteHistoryStore.open(createTempDirectory("mahjongcraft-history-merged-").resolve("history.sqlite"))
        val archived = Uuid.random().toString()
        val pruned = Uuid.random().toString()
        val otherArchived = Uuid.random().toString()
        val plain = Uuid.random().toString()
        val otherPruned = Uuid.random().toString()
        database.archive(record = archiveRecord(matchId = archived, replayPayload = "{\"rounds\":[]}"))
        database.archive(record = archiveRecord(matchId = otherArchived, replayPayload = "{\"rounds\":[]}"))
        database.recordTerminals(listOf(HistoryTerminalRecord(pruned, "table", 500L, false)))
        assertEquals(1, database.pruneMatches(mapOf(pruned to "EXPIRED"), 500L))
        database.recordTerminals(listOf(HistoryTerminalRecord(otherPruned, "table", 500L, false)))
        assertEquals(1, database.pruneMatches(mapOf(otherPruned to "EXPIRED"), 500L))

        val classification = database.classifyPendingMatches(listOf(archived, pruned, plain))
        assertEquals(setOf(pruned), classification.tombstoned)
        assertEquals(setOf(archived), classification.archived)
        assertEquals(HistoryPendingClassification(emptySet(), emptySet()), database.classifyPendingMatches(listOf(plain)))
        database.close()
        assertEquals(HistoryPendingClassification(emptySet(), emptySet()), database.classifyPendingMatches(emptyList()))
    }

    /** 封存的 Replay 以壓縮後的 BLOB 存放，存放大小小於 JSON 原文。 */
    @Test
    fun `test archived replay is stored as compressed blob`() {
        val path = createTempDirectory("mahjongcraft-history-").resolve("history.sqlite")
        val database = SqliteHistoryStore.open(path)
        val matchId = Uuid.random().toString()
        val replay = "{\"rounds\":[${List(200) { "{\"tile\":\"m1\",\"seat\":${it % 4}}" }.joinToString(",")}]}"
        database.archive(record = archiveRecord(matchId = matchId, replayPayload = replay))

        DriverManager.getConnection("jdbc:sqlite:$path").use { connection ->
            connection.prepareStatement("SELECT typeof(payload), length(payload) FROM history_replay WHERE match_id = ?").use { statement ->
                statement.setString(1, matchId)
                statement.executeQuery().use { rows ->
                    assertTrue(rows.next())
                    assertEquals("blob", rows.getString(1))
                    assertTrue(rows.getLong(2) < replay.length, "Stored replay should be smaller than its JSON text")
                }
            }
        }
        assertEquals(replay, readStoredReplay(path, matchId))
    }

    /** 同場重複封存時比對解壓後內容：相同回傳 false，不同或既有內容無法還原時拒絕且不覆寫。 */
    @Test
    fun `test repeated replay archive compares restored content`() {
        val path = createTempDirectory("mahjongcraft-history-").resolve("history.sqlite")
        val database = SqliteHistoryStore.open(path)
        val matchId = Uuid.random().toString()
        assertTrue(database.archive(record = archiveRecord(matchId = matchId, replayPayload = "{\"same\":1}")))

        assertFalse(database.archive(record = archiveRecord(matchId = matchId, replayPayload = "{\"same\":1}")))
        val conflict = assertFailsWith<IllegalStateException> {
            database.archive(record = archiveRecord(matchId = matchId, replayPayload = "{\"same\":2}"))
        }
        assertEquals("History replay identity conflicts with existing content", conflict.message)
        assertEquals("{\"same\":1}", readStoredReplay(path, matchId))

        DriverManager.getConnection("jdbc:sqlite:$path").use { connection ->
            connection.prepareStatement("UPDATE history_replay SET payload = ? WHERE match_id = ?").use { statement ->
                statement.setString(1, "{\"same\":1}")
                statement.setString(2, matchId)
                statement.executeUpdate()
            }
        }
        assertFailsWith<IllegalStateException> {
            database.archive(record = archiveRecord(matchId = matchId, replayPayload = "{\"same\":1}"))
        }
    }

    /**
     * 存放版本不是這個版本的程式讀得懂的 Replay（較新、0 或負數）：
     *
     * - 讀取時回報不支援，不載入內容，即使內容本身是有效的目前格式；
     * - 大小上限比內容還小時仍回報不支援，而不是過大；
     * - 同場再次封存視為衝突，不覆寫既有資料列；
     * - 資料列的版本、時間與存放位元組都不變。
     */
    @Test
    fun `test replay with an unknown storage version is kept and reported`() {
        val replay = "{\"payload\":true}"
        listOf(HistoryReplayPayloadCodec.FORMAT_VERSION + 1, 0, -1).forEach { version ->
            val path = createTempDirectory("mahjongcraft-history-").resolve("history.sqlite")
            val database = SqliteHistoryStore.open(path)
            val matchId = Uuid.random().toString()
            DriverManager.getConnection("jdbc:sqlite:$path").use { connection ->
                connection.prepareStatement(
                    "INSERT INTO history_replay(match_id, format_version, created_at_epoch_millis, payload) VALUES (?, ?, 7, ?)",
                ).use { statement ->
                    statement.setString(1, matchId)
                    statement.setInt(2, version)
                    statement.setBytes(3, HistoryReplayPayloadCodec.compress(replay))
                    statement.executeUpdate()
                }
            }
            val before = rawReplayRow(path, matchId)

            assertEquals(HistoryReplayPayloadRead.Unsupported(version), database.readReplayPayload(matchId, 64), "version $version")
            assertEquals(HistoryReplayPayloadRead.Unsupported(version), database.readReplayPayload(matchId, 1), "version $version")
            val conflict = assertFailsWith<IllegalStateException>("version $version") {
                database.archive(record = archiveRecord(matchId = matchId, replayPayload = replay))
            }
            assertEquals("History replay identity conflicts with existing content", conflict.message)
            assertEquals(before, rawReplayRow(path, matchId), "version $version")
            database.close()
        }
    }

    /**
     * 直接讀出一筆 Replay 資料列的版本、封存時間與存放位元組。
     *
     * @param path 歷史資料庫檔案位置。
     * @param matchId 對局 ID。
     * @return 版本、封存時間與存放位元組（以十六進位字串比較）。
     */
    private fun rawReplayRow(path: Path, matchId: String): Triple<Int, Long, String> = DriverManager.getConnection("jdbc:sqlite:$path").use { connection ->
        connection.prepareStatement("SELECT format_version, created_at_epoch_millis, hex(payload) FROM history_replay WHERE match_id = ?").use { statement ->
            statement.setString(1, matchId)
            statement.executeQuery().use { rows ->
                check(rows.next()) { "History replay row is missing" }
                Triple(rows.getInt(1), rows.getLong(2), rows.getString(3))
            }
        }
    }

    /** 新封存的 Replay 記錄目前的存放版本。 */
    @Test
    fun `test archived replay records the current storage version`() {
        val path = createTempDirectory("mahjongcraft-history-").resolve("history.sqlite")
        val database = SqliteHistoryStore.open(path)
        val matchId = Uuid.random().toString()
        database.archive(record = archiveRecord(matchId = matchId, replayPayload = "{\"payload\":true}"))

        DriverManager.getConnection("jdbc:sqlite:$path").use { connection ->
            connection.prepareStatement("SELECT format_version FROM history_replay WHERE match_id = ?").use { statement ->
                statement.setString(1, matchId)
                statement.executeQuery().use { rows ->
                    assertTrue(rows.next())
                    assertEquals(HistoryReplayPayloadCodec.FORMAT_VERSION, rows.getInt(1))
                }
            }
        }
    }

    /** 未壓縮的文字 Replay 讀取時回報無法還原，資料列保留不刪除。 */
    @Test
    fun `test uncompressed replay text is unreadable`() {
        val path = createTempDirectory("mahjongcraft-history-").resolve("history.sqlite")
        val database = SqliteHistoryStore.open(path)
        val matchId = Uuid.random().toString()
        DriverManager.getConnection("jdbc:sqlite:$path").use { connection ->
            connection.prepareStatement(
                "INSERT INTO history_replay(match_id, format_version, created_at_epoch_millis, payload) VALUES (?, 1, 1, ?)",
            ).use { statement ->
                statement.setString(1, matchId)
                statement.setString(2, "{\"payload\":true}")
                statement.executeUpdate()
            }
        }

        assertIs<HistoryReplayPayloadRead.Unreadable>(database.readReplayPayload(matchId, 64))
        assertTrue(matchId in database.readReplayIds())
    }

    /** 同鍵不同內容必須報錯，不覆寫資料庫內原本的權威事件。 */
    @Test
    fun `test conflicting pending event is rejected`() {
        val path = createTempDirectory("mahjongcraft-history-").resolve("history.sqlite")
        val database = SqliteHistoryStore.open(path)
        val original = pending(sequence = 1, payload = "original")
        database.appendPending(original)

        assertFailsWith<IllegalStateException> {
            database.appendPending(original.copy(payload = "different"))
        }
        assertEquals(listOf(original), database.readPending(original.matchId))
    }

    /** 批次末尾發生衝突時，前面新插入的事件也不得留下。 */
    @Test
    fun `test conflicting batch rolls back all new events`() {
        val path = createTempDirectory("mahjongcraft-history-").resolve("history.sqlite")
        val database = SqliteHistoryStore.open(path)
        val original = pending(sequence = 1, payload = "original")
        database.appendPending(original)

        assertFailsWith<IllegalStateException> {
            database.appendPendingBatch(
                records = listOf(pending(sequence = 2, payload = "new"), original.copy(payload = "different")),
            )
        }
        assertEquals(listOf(original), database.readPending(original.matchId))
    }

    /** 未知較新 schema 不得被改寫為目前版本。 */
    @Test
    fun `test newer schema is preserved`() {
        val path = createTempDirectory("mahjongcraft-history-").resolve("history.sqlite")
        SqliteHistoryStore.open(path)
        DriverManager.getConnection("jdbc:sqlite:$path").use { connection ->
            connection.createStatement().use { it.executeUpdate("UPDATE history_schema_version SET version = 2") }
        }

        assertFailsWith<IllegalStateException> { SqliteHistoryStore.open(path) }
        DriverManager.getConnection("jdbc:sqlite:$path").use { connection ->
            connection.createStatement().use { statement ->
                statement.executeQuery("SELECT version FROM history_schema_version").use { rows ->
                    assertTrue(rows.next())
                    assertEquals(2, rows.getInt(1))
                }
            }
        }
    }

    /** 版本表只接受編號 1 這一列：省略編號時自動成為 1，其他編號與第二列都被資料庫拒絕。 */
    @Test
    fun `test schema version table holds only row one`() {
        val path = createTempDirectory("mahjongcraft-history-").resolve("history.sqlite")
        SqliteHistoryStore.open(path)
        DriverManager.getConnection("jdbc:sqlite:$path").use { connection ->
            connection.createStatement().use { statement ->
                statement.executeUpdate("DELETE FROM history_schema_version")
                statement.executeUpdate("INSERT INTO history_schema_version (version) VALUES (${SqliteHistoryStore.SCHEMA_VERSION})")
                statement.executeQuery("SELECT id FROM history_schema_version").use { rows ->
                    assertTrue(rows.next())
                    assertEquals(1, rows.getInt(1))
                }
                assertFailsWith<SQLException> { statement.executeUpdate("INSERT INTO history_schema_version (id, version) VALUES (2, 1)") }
                assertFailsWith<SQLException> { statement.executeUpdate("UPDATE history_schema_version SET id = 0") }
                assertFailsWith<SQLException> { statement.executeUpdate("INSERT INTO history_schema_version (version) VALUES (1)") }
            }
        }

        SqliteHistoryStore.open(path)
    }

    /** 版本表沒有任何一列時視為損壞，不重新寫入版本。 */
    @Test
    fun `test missing schema version row is refused`() {
        val path = createTempDirectory("mahjongcraft-history-").resolve("history.sqlite")
        SqliteHistoryStore.open(path)
        DriverManager.getConnection("jdbc:sqlite:$path").use { connection ->
            connection.createStatement().use { it.executeUpdate("DELETE FROM history_schema_version") }
        }

        assertFailsWith<IllegalStateException> { SqliteHistoryStore.open(path) }
        DriverManager.getConnection("jdbc:sqlite:$path").use { connection ->
            connection.createStatement().use { statement ->
                statement.executeQuery("SELECT COUNT(*) FROM history_schema_version").use { rows ->
                    assertTrue(rows.next())
                    assertEquals(0, rows.getInt(1))
                }
            }
        }
    }

    /** 損壞與未知的既有檔案都應保留，不能當作空資料庫重新建立。 */
    @Test
    fun `test damaged existing file is not replaced`() {
        val path = createTempDirectory("mahjongcraft-history-").resolve("history.sqlite")
        val original = "not a sqlite database".toByteArray()
        Files.write(path, original)

        assertFailsWith<Exception> { SqliteHistoryStore.open(path) }
        assertTrue(original.contentEquals(Files.readAllBytes(path)))
    }

    /** 即使既有檔案是空檔，也不能默默當作首次建庫而覆寫。 */
    @Test
    fun `test empty existing file is not initialized`() {
        val path = createTempDirectory("mahjongcraft-history-").resolve("history.sqlite")
        Files.createFile(path)

        assertFailsWith<IllegalStateException> { SqliteHistoryStore.open(path) }
        assertTrue(Files.exists(path))
    }

    /** 宣稱 v1 卻缺少資料表時，保留原檔並拒絕使用。 */
    @Test
    fun `test missing schema table is rejected`() {
        val path = createTempDirectory("mahjongcraft-history-").resolve("history.sqlite")
        SqliteHistoryStore.open(path)
        DriverManager.getConnection("jdbc:sqlite:$path").use { connection ->
            connection.createStatement().use { it.executeUpdate("DROP TABLE history_replay") }
        }

        val failure = assertFailsWith<IllegalStateException> { SqliteHistoryStore.open(path) }
        assertTrue(failure.message.orEmpty().contains("is missing required tables: history_replay"), failure.message)
        assertTrue(Files.exists(path))
    }

    /** 摘要、Replay 與原始事件刪除必須共用交易。缺口場次不可封存。 */
    @Test
    fun `test archive is atomic and refuses known gaps`() {
        val path = createTempDirectory("mahjongcraft-history-").resolve("history.sqlite")
        val database = SqliteHistoryStore.open(path)
        val event = pending(sequence = 1, payload = "original")
        database.appendPending(event)
        val archive = archive(event.matchId)

        database.recordGaps(mapOf(event.matchId to 2L))
        assertFailsWith<IllegalStateException> { database.archive(archive) }
        assertEquals(listOf(event), database.readPending(event.matchId))
        assertTrue(database.readReplayIds().isEmpty())
    }

    /** 錄製停止診斷可跨重新開啟保留，且相同原因重送具備冪等性。 */
    @Test
    fun `test recording stops survive reopening and are idempotent`() {
        val path = createTempDirectory("mahjongcraft-history-").resolve("history.sqlite")
        val database = SqliteHistoryStore.open(path)
        val matchId = "00000000-0000-0000-0000-000000000003"
        val stops = mapOf(matchId to "PARTIAL_CONFIG_DISABLED")

        database.recordRecordingStops(stops)
        database.recordRecordingStops(stops)

        assertEquals(stops, SqliteHistoryStore.open(path).readRecordingStops())
    }

    /** 缺少記錄停止診斷資料表的既有資料庫會被拒絕，原檔與既有事件保留。 */
    @Test
    fun `test existing schema missing recording stop table is rejected without reset`() {
        val path = createTempDirectory("mahjongcraft-history-").resolve("history.sqlite")
        val database = SqliteHistoryStore.open(path)
        val event = pending(sequence = 1, payload = "original")
        database.appendPending(event)
        DriverManager.getConnection("jdbc:sqlite:$path").use { connection ->
            connection.createStatement().use { it.executeUpdate("DROP TABLE history_recording_stop") }
        }

        val failure = assertFailsWith<IllegalStateException> { SqliteHistoryStore.open(path) }
        assertTrue(failure.message.orEmpty().contains("is missing required tables: history_recording_stop"), failure.message)
        assertTrue(Files.exists(path))
        DriverManager.getConnection("jdbc:sqlite:$path").use { connection ->
            connection.createStatement().use { statement ->
                statement.executeQuery("SELECT payload FROM history_pending_event").use { rows ->
                    assertTrue(rows.next())
                    assertEquals(event.payload, rows.getString(1))
                }
            }
        }
    }

    /** 已記錄停止診斷的對局即使沒有事件缺口，也不得封存。 */
    @Test
    fun `test archive refuses recording stop without a gap`() {
        val path = createTempDirectory("mahjongcraft-history-").resolve("history.sqlite")
        val database = SqliteHistoryStore.open(path)
        val event = pending(sequence = 1, payload = "original")
        database.appendPending(event)
        database.recordRecordingStops(mapOf(event.matchId to "PARTIAL_CONFIG_DISABLED"))

        assertFailsWith<IllegalStateException> { database.archive(archive(event.matchId)) }
        assertEquals(listOf(event), database.readPending(event.matchId))
        assertTrue(database.readReplayIds().isEmpty())
    }

    /** 成功封存後重新開庫，Replay 與摘要保留且原始事件已移除。 */
    @Test
    fun `test archive survives reopening without pending events`() {
        val path = createTempDirectory("mahjongcraft-history-").resolve("history.sqlite")
        val database = SqliteHistoryStore.open(path)
        val event = pending(sequence = 1, payload = "original")
        database.appendPending(event)

        assertTrue(database.archive(archive(event.matchId)))
        val reopened = SqliteHistoryStore.open(path)
        assertEquals(emptyList(), reopened.readPending(event.matchId))
        assertEquals(setOf(event.matchId), reopened.readReplayIds())
    }

    /**
     * 建立含有最小關聯資料的封存測資。
     *
     * @param matchId 封存記錄所屬的對局 ID。
     * @return 含有一位參與者與一回合的封存記錄。
     */
    private fun archive(matchId: String): HistoryArchiveRecord = HistoryArchiveRecord(
        matchId = matchId,
        tableId = "00000000-0000-0000-0000-000000000002",
        ruleId = "mahjongcraft:riichi",
        dimensionId = null,
        startedAtEpochMillis = 100L,
        endedAtEpochMillis = 200L,
        participants = listOf(HistoryParticipantRecord(0, "player-1", null)),
        rounds = listOf(HistoryRoundRecord(1, 100L, 200L)),
        replayPayload = "{}",
    )

    /**
     * 建立固定內容的暫存事件。
     *
     * @param sequence 事件序號。
     * @param payload 事件內容。
     * @return 對應對局的暫存事件記錄。
     */
    private fun pending(sequence: Long, payload: String): PendingHistoryRecord = PendingHistoryRecord(
        matchId = "00000000-0000-0000-0000-000000000001",
        sequence = sequence,
        roundNumber = 1,
        occurredAtEpochMillis = 1234L,
        payloadVersion = 1,
        payload = payload,
    )

    /**
     * 建立沒有參與者與局資料的最小封存資料。
     *
     * @param matchId 對局 ID。
     * @param replayPayload Replay JSON 文字。
     * @return 可直接封存的資料。
     */
    private fun archiveRecord(matchId: String, replayPayload: String): HistoryArchiveRecord = HistoryArchiveRecord(
        matchId = matchId,
        tableId = "00000000-0000-0000-0000-000000000002",
        ruleId = "mahjongcraft:test",
        dimensionId = null,
        startedAtEpochMillis = 1L,
        endedAtEpochMillis = 2L,
        participants = emptyList(),
        rounds = emptyList(),
        replayPayload = replayPayload,
    )

    /** 關閉只影響這個資料庫，可重複呼叫；另一個資料庫開啟失敗時也只關閉它自己。 */
    @Test
    fun `closing affects only this database`() {
        val root = createTempDirectory("mahjongcraft-history-close-")
        val kept = SqliteHistoryStore.open(root.resolve("kept.sqlite"))
        val brokenPath = root.resolve("broken.sqlite")
        SqliteHistoryStore.open(brokenPath).close()
        DriverManager.getConnection("jdbc:sqlite:$brokenPath").use { connection ->
            connection.createStatement().use { it.executeUpdate("UPDATE history_schema_version SET version = 2") }
        }

        assertFailsWith<IllegalStateException> { SqliteHistoryStore.open(brokenPath) }

        kept.readTerminalIds()
        kept.close()
        kept.close()
        assertFailsWith<IllegalStateException> { kept.readTerminalIds() }
    }

    /** 要求關閉時有操作正在使用資料庫：那個操作仍可完成查詢與寫入並提交；要求關閉後的新操作立即失敗。 */
    @Test
    fun `closing waits for an operation in progress`() {
        val database = SqliteHistoryStore.open(createTempDirectory("mahjongcraft-history-lease-").resolve("history.sqlite"))
        val entered = CountDownLatch(1)
        val proceed = CountDownLatch(1)
        val executor = Executors.newSingleThreadExecutor()
        val operation = executor.submit {
            try {
                database.leasedTransaction {
                    entered.countDown()
                    proceed.await()
                    database.historyDatabase.historyTombstoneQueries.insert(match_id = IN_FLIGHT_MATCH_ID, pruned_at_epoch_millis = 1L, reason = "test")
                }
            } finally {
                // 操作在進入之前失敗時也放行測試，失敗由 operation 回報。
                entered.countDown()
            }
        }
        try {
            entered.await()
            database.close()

            assertFailsWith<IllegalStateException> { database.readTerminalIds() }
        } finally {
            proceed.countDown()
            executor.shutdown()
            executor.awaitTermination(Long.MAX_VALUE, TimeUnit.DAYS)
        }
        operation.get()
        val reopened = SqliteHistoryStore.open(database.path)
        try {
            assertEquals(setOf(IN_FLIGHT_MATCH_ID), reopened.readTombstones())
        } finally {
            reopened.close()
        }
    }

    /**
     * 關閉完成的訊號在仍有操作使用資料庫時不會完成；最後一個使用者歸還後才完成。
     *
     * 等待的時限以虛擬時間計算；操作在測試放行前不會結束，所以第一次等待一定逾時。
     */
    @Test
    fun `the closed signal waits for the last user`() = runTest {
        val database = SqliteHistoryStore.open(createTempDirectory("mahjongcraft-history-closed-").resolve("history.sqlite"))
        val entered = CountDownLatch(1)
        val proceed = CountDownLatch(1)
        val executor = Executors.newSingleThreadExecutor()
        val operation = executor.submit {
            try {
                database.leasedTransaction {
                    entered.countDown()
                    proceed.await()
                }
            } finally {
                // 操作在進入之前失敗時也放行測試，失敗由 operation 回報。
                entered.countDown()
            }
        }
        try {
            entered.await()
            database.close()

            assertFalse(database.awaitClosed(100.milliseconds), "the closed signal completed while an operation was still running")
        } finally {
            proceed.countDown()
            executor.shutdown()
            executor.awaitTermination(Long.MAX_VALUE, TimeUnit.DAYS)
        }
        operation.get()
        assertTrue(database.awaitClosed(5.seconds))
    }

    private companion object {
        /** 關閉要求之前已在進行的操作寫入的對局識別字串。 */
        const val IN_FLIGHT_MATCH_ID = "00000000-0000-4000-8000-000000000002"
    }
}
