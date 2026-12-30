package com.doublemoon1119.mahjongcraft.storage.history.sqlite

import com.doublemoon1119.mahjongcraft.flow.common.game.history.platform.HistoryRecordingState
import com.doublemoon1119.mahjongcraft.flow.server.state.AuthoritativeStateSnapshot
import com.doublemoon1119.mahjongcraft.format.persistence.history.HistoryRecordingPersistenceMapper
import com.doublemoon1119.mahjongcraft.format.persistence.history.replay.ReplayPresentationNotes
import com.doublemoon1119.mahjongcraft.logic.registry.platform.MahjongModuleRegistryImpl
import com.doublemoon1119.mahjongcraft.rules.testing.bundledPersistenceRegistries
import com.doublemoon1119.mahjongcraft.rules.testing.registerBundledRuleModules
import com.doublemoon1119.mahjongcraft.storage.common.sqlite.SqliteFailureException
import com.doublemoon1119.mahjongcraft.storage.common.sqlite.StorageLog
import com.doublemoon1119.mahjongcraft.storage.common.sqlite.StorageLogLevel
import com.doublemoon1119.mahjongcraft.storage.common.testing.InterceptingDriver
import com.doublemoon1119.mahjongcraft.storage.common.testing.SilentStorageLog
import com.doublemoon1119.mahjongcraft.storage.common.testing.WrappedSqliteConnections
import com.doublemoon1119.mahjongcraft.storage.common.testing.createTestDirectory
import com.doublemoon1119.mahjongcraft.storage.common.testing.executeSql
import com.doublemoon1119.mahjongcraft.storage.common.testing.fileConnections
import com.doublemoon1119.mahjongcraft.storage.common.testing.querySql
import com.doublemoon1119.mahjongcraft.storage.common.testing.resolve
import kotlinx.coroutines.test.runTest
import kotlinx.io.files.Path
import kotlin.test.Test
import kotlin.test.assertContentEquals
import kotlin.test.assertEquals
import kotlin.uuid.Uuid

/** 驗證損壞的牌譜只在同一場保留的事件完整、又與已保存的對局摘要相符時才重建，其餘情況都維持原狀。 */
class DamagedReplayRepairTest {
    /** 測試中的對局。 */
    private val matchId = Uuid.random()

    /** 這場對局的完整事件。 */
    private val events = completeMatchEvents(matchId, Uuid.random())

    /** 事件與資料列之間的轉換器。 */
    private val mapper = HistoryRecordingPersistenceMapper(bundledPersistenceRegistries())

    /** 封存服務記錄的訊息。 */
    private val log = RecordingHistoryLog()

    /** 開啟資料庫時，以先前留下的事件重建損壞的牌譜，內容與原本封存的相同，事件隨後移除。 */
    @Test
    fun `retained events repair a damaged replay when the database opens`() = runTest {
        val path = databaseWithArchivedMatch()
        val original = readStoredReplay(path, matchId.toString())
        damage(path)
        val store = openHistory(path)
        store.appendPendingBatch(storedEvents())

        assertEquals(1, archiveService().archiveReady(store, AuthoritativeStateSnapshot(), scanAllPending = true))

        assertEquals(emptyList(), store.readPending(matchId.toString()))
        store.close()
        assertEquals(original, readStoredReplay(path, matchId.toString()))
        assertEquals(1, log.count(StorageLogLevel.INFO))
        assertEquals(0, log.count(StorageLogLevel.WARN))
    }

    /** 連線期間才存入資料庫的事件，存完後就用來重建。待寫佇列還有同場的事件時先等待。 */
    @Test
    fun `events stored while connected repair the replay once the outbox is empty`() = runTest {
        val path = databaseWithArchivedMatch()
        val original = readStoredReplay(path, matchId.toString())
        damage(path)
        val store = openHistory(path)
        val service = archiveService()

        assertEquals(setOf(matchId.toString()), service.findRecoverable(store, archived = setOf(matchId.toString()), pending = events))
        store.appendPendingBatch(storedEvents())
        val staged = AuthoritativeStateSnapshot(historyRecordingState = HistoryRecordingState(pendingEvents = events))
        assertEquals(0, service.archiveReady(store, staged, scanAllPending = false))
        assertEquals(1, service.archiveReady(store, AuthoritativeStateSnapshot(), scanAllPending = false))

        store.close()
        assertEquals(original, readStoredReplay(path, matchId.toString()))
    }

    /** 開啟時資料庫只有前半場而無法重建，之後其餘事件存入、湊齊整場時再試一次。 */
    @Test
    fun `a repair refused for missing events is tried again once they arrive`() = runTest {
        val path = databaseWithArchivedMatch()
        val original = readStoredReplay(path, matchId.toString())
        damage(path)
        val store = openHistory(path)
        val service = archiveService()
        store.appendPendingBatch(storedEvents().take(2))
        assertEquals(0, service.archiveReady(store, AuthoritativeStateSnapshot(), scanAllPending = true))

        service.findRecoverable(store, archived = setOf(matchId.toString()), pending = events.drop(2))
        store.appendPendingBatch(storedEvents().drop(2))

        assertEquals(1, service.archiveReady(store, AuthoritativeStateSnapshot(), scanAllPending = false))
        store.close()
        assertEquals(original, readStoredReplay(path, matchId.toString()))
    }

    /** 已保存的對局摘要與事件不同時不重建，清單顯示的結果與打開的牌譜才不會矛盾。只警告一次。 */
    @Test
    fun `a different saved summary keeps the damaged replay`() = runTest {
        listOf(
            "UPDATE history_match SET ended_at_epoch_millis = ended_at_epoch_millis + 1",
            "UPDATE history_match SET rule_id = 'test:other'",
            "UPDATE history_participant SET ai_strategy_id = 'test:other' WHERE seat_index = 2",
            "UPDATE history_participant_result SET final_score = 1 WHERE seat_index = 0",
            "UPDATE history_round SET started_at_epoch_millis = started_at_epoch_millis + 1",
        ).forEach { change ->
            log.entries.clear()
            val path = databaseWithArchivedMatch()
            assertEquals(true, executeSql(path, change) > 0, change)

            assertUnchanged(path, storedEvents(), change)

            assertEquals(1, log.count(StorageLogLevel.WARN), change)
        }
    }

    /** 事件缺少任何一筆，或有事件讀不懂時不重建。只警告一次。 */
    @Test
    fun `incomplete events do not repair the replay`() = runTest {
        val complete = storedEvents()
        listOf(complete.drop(1), complete.dropLast(1), complete.filter { it.sequence != 2L }, complete.map { it.copy(payload = "{}") }).forEach { records ->
            log.entries.clear()

            assertUnchanged(databaseWithArchivedMatch(), records, "sequences: ${records.map { it.sequence }}")

            assertEquals(1, log.count(StorageLogLevel.WARN))
        }
    }

    /** 完好的牌譜與較新版本存放的牌譜都不替換，也不警告。 */
    @Test
    fun `an intact or newer replay is never replaced`() = runTest {
        val intact = databaseWithArchivedMatch()
        assertUnchanged(intact, storedEvents(), "intact", change = null)
        assertUnchanged(databaseWithArchivedMatch(), storedEvents(), "newer", change = "UPDATE history_replay SET format_version = 99, payload = x'00'")

        assertEquals(0, log.count(StorageLogLevel.WARN))
    }

    /** 已清理、停止記錄或有缺口的場次不重建。 */
    @Test
    fun `pruned or incomplete matches are not repaired`() = runTest {
        listOf<suspend (SqliteHistoryStore) -> Unit>(
            // 已清理的場次不再接受事件，先存入事件再留下清理標記。
            {
                it.appendPendingBatch(storedEvents())
                executeSql(it.path, "INSERT INTO history_tombstone (match_id, pruned_at_epoch_millis, reason) VALUES (?, 1, 'test')", matchId.toString())
            },
            { it.recordRecordingStops(mapOf(matchId.toString() to HistoryOutboxWriter.PARTIAL_CONFIG_DISABLED)) },
            { it.recordGaps(mapOf(matchId.toString() to 2L)) },
        ).forEach { exclude ->
            val path = databaseWithArchivedMatch()
            openHistory(path).also { exclude(it) }.close()

            assertUnchanged(path, storedEvents(), "excluded")
        }
    }

    /** 重建的內容超過讀取上限時不替換：換上去也打不開，還會失去事件。 */
    @Test
    fun `a rebuilt replay beyond the read limits is not stored`() = runTest {
        val path = databaseWithArchivedMatch()
        damage(path)
        val store = openHistory(path)
        store.appendPendingBatch(storedEvents())

        assertEquals(0, archiveService(replayQueryBytes = 100).archiveReady(store, AuthoritativeStateSnapshot(), scanAllPending = true))

        assertEquals(storedEvents(), store.readPending(matchId.toString()))
        store.close()
    }

    /** 事件分散在資料庫與存檔、合起來完整時，即使重建的牌譜超過讀取上限，存檔中的事件仍要存下來，損壞的牌譜原樣保留。 */
    @Test
    fun `events of a match too large to repair are still kept`() = runTest {
        val path = databaseWithArchivedMatch()
        // 內容要小於上限，才會判定為損壞而不是太大。
        executeSql(path, "UPDATE history_replay SET payload = x'00'")
        val damaged = replayBytes(path)
        val store = openHistory(path)
        val missing = events[1]
        store.appendPendingBatch(storedEvents().filterIndexed { index, _ -> index != 1 })
        val service = archiveService(replayQueryBytes = 100)

        assertEquals(setOf(matchId.toString()), service.findRecoverable(store, archived = setOf(matchId.toString()), pending = listOf(missing)))
        store.appendPendingBatch(listOf(PendingHistoryEvents().encode(missing, mapper)))
        assertEquals(0, service.archiveReady(store, AuthoritativeStateSnapshot(), scanAllPending = false))

        assertEquals(storedEvents(), store.readPending(matchId.toString()))
        store.close()
        assertContentEquals(damaged, replayBytes(path))
    }

    /** 檢查之後牌譜或事件有變動時，交易中會發現而不替換。 */
    @Test
    fun `a change after the check is not overwritten`() = runTest {
        val path = databaseWithArchivedMatch()
        var record: HistoryArchiveRecord? = null
        val source = openHistory(createTestDirectory("mahjongcraft-history-repair-source-").resolve("history.sqlite"))
        source.appendPendingBatch(storedEvents())
        archiveService().archiveReady(source, AuthoritativeStateSnapshot(), scanAllPending = true) { record = it }
        source.close()
        val rebuilt = checkNotNull(record)
        damage(path)
        val damaged = replayBytes(path)
        val store = openHistory(path)
        store.appendPendingBatch(storedEvents())

        assertEquals(ReplayRepairOutcome.CHANGED, store.repairReplay(rebuilt, damaged = byteArrayOf(1), events = storedEvents()))
        assertEquals(ReplayRepairOutcome.CHANGED, store.repairReplay(rebuilt, damaged = damaged, events = storedEvents().dropLast(1)))
        assertContentEquals(damaged, replayBytes(path))
        assertEquals(ReplayRepairOutcome.REPAIRED, store.repairReplay(rebuilt, damaged = damaged, events = storedEvents()))
        store.close()
    }

    /** 寫入失敗時牌譜與事件都維持原狀，之後再次嘗試就能重建。 */
    @Test
    fun `a failed repair changes nothing and is tried again`() = runTest {
        val path = databaseWithArchivedMatch()
        val original = readStoredReplay(path, matchId.toString())
        damage(path)
        val damaged = replayBytes(path)
        var failures = 0
        val store = SqliteHistoryStore.open(
            connections = WrappedSqliteConnections(fileConnections(path.toString())) { connection ->
                InterceptingDriver(connection) { sql ->
                    if (failures == 0 && sql.startsWith("DELETE FROM history_pending_event")) {
                        failures++
                        throw SqliteFailureException(primaryCode = 13, message = "The disk is full")
                    }
                    sql
                }
            },
            log = SilentStorageLog,
            migrations = historySchemaMigrations,
        )
        store.appendPendingBatch(storedEvents())
        val service = archiveService()

        assertEquals(0, service.archiveReady(store, AuthoritativeStateSnapshot(), scanAllPending = true))
        assertEquals(1, failures)
        assertContentEquals(damaged, replayBytes(path))
        assertEquals(storedEvents(), store.readPending(matchId.toString()))

        assertEquals(1, service.archiveReady(store, AuthoritativeStateSnapshot(), scanAllPending = false))
        store.close()
        assertEquals(original, readStoredReplay(path, matchId.toString()))
    }

    /**
     * 放入事件後處理兩次，確認牌譜與事件都沒有變動。
     *
     * @param path 已封存這場對局的資料庫。
     * @param records 放入資料庫的事件。
     * @param description 失敗時顯示的情況。
     * @param change 處理前改動牌譜的 SQL。預設讓牌譜損壞，null 時不改動。
     */
    private suspend fun assertUnchanged(path: Path, records: List<PendingHistoryRecord>, description: String, change: String? = DAMAGE) {
        if (change != null) executeSql(path, change)
        val before = replayBytes(path)
        val store = openHistory(path)
        store.appendPendingBatch(records)
        val service = archiveService()

        repeat(2) { assertEquals(0, service.archiveReady(store, AuthoritativeStateSnapshot(), scanAllPending = true), description) }

        assertEquals(records, store.readPending(matchId.toString()), description)
        store.close()
        assertContentEquals(before, replayBytes(path), description)
    }

    /**
     * 建立一個已經封存這場對局的資料庫。
     *
     * @return 資料庫檔案位置。
     */
    private suspend fun databaseWithArchivedMatch(): Path {
        val path = createTestDirectory("mahjongcraft-history-repair-").resolve("history.sqlite")
        val store = openHistory(path)
        store.appendPendingBatch(storedEvents())
        assertEquals(1, archiveService().archiveReady(store, AuthoritativeStateSnapshot(), scanAllPending = true))
        store.close()
        return path
    }

    /**
     * 讓資料庫中的牌譜損壞。
     *
     * @param path 資料庫檔案位置。
     */
    private suspend fun damage(path: Path) {
        executeSql(path, DAMAGE)
    }

    /**
     * 讀出牌譜的存放位元組。
     *
     * @param path 資料庫檔案位置。
     * @return 存放位元組。
     */
    private suspend fun replayBytes(path: Path): ByteArray = checkNotNull(querySql(path, "SELECT payload FROM history_replay") { it.getBytes(0) }.single())

    /**
     * 完整事件的資料列。
     *
     * @return 依序號排列的資料列。
     */
    private fun storedEvents(): List<PendingHistoryRecord> = events.map { PendingHistoryEvents().encode(it, mapper) }

    /**
     * 正式的封存服務。
     *
     * @param replayQueryBytes 查詢時讀取牌譜的位元組上限。
     * @return 記錄訊息到 [log] 的封存服務。
     */
    private fun archiveService(replayQueryBytes: Int = HISTORY_REPLAY_QUERY_BYTES): HistoryArchiveService = HistoryArchiveService(
        mapper = mapper,
        registries = bundledPersistenceRegistries(),
        moduleRegistry = MahjongModuleRegistryImpl().also(::registerBundledRuleModules),
        venueDimension = { null },
        presentationNotes = ReplayPresentationNotes.NONE,
        log = log,
        replayQueryBytes = replayQueryBytes,
    )

    /** 留下每一則訊息的等級。 */
    private class RecordingHistoryLog : StorageLog {
        /** 依序記下的等級。 */
        val entries = mutableListOf<StorageLogLevel>()

        /**
         * 計算一種等級的訊息數量。
         *
         * @param level 等級。
         * @return 訊息數量。
         */
        fun count(level: StorageLogLevel): Int = entries.count { it == level }

        override fun isEnabled(source: String, level: StorageLogLevel): Boolean = true

        override fun log(source: String, level: StorageLogLevel, message: String, cause: Throwable?) {
            entries += level
        }
    }

    private companion object {
        /** 截斷牌譜的存放內容。 */
        const val DAMAGE: String = "UPDATE history_replay SET payload = substr(payload, 1, length(payload) - 4)"
    }
}
