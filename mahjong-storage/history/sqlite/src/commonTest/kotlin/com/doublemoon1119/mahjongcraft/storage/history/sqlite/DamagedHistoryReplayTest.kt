package com.doublemoon1119.mahjongcraft.storage.history.sqlite

import com.doublemoon1119.mahjongcraft.flow.common.game.history.platform.HistoryOutboxEvent
import com.doublemoon1119.mahjongcraft.flow.common.game.history.platform.HistoryRecordingDecision
import com.doublemoon1119.mahjongcraft.flow.common.game.history.platform.HistoryRecordingState
import com.doublemoon1119.mahjongcraft.flow.server.state.AuthoritativeStateSnapshot
import com.doublemoon1119.mahjongcraft.flow.server.state.AuthoritativeStateStore
import com.doublemoon1119.mahjongcraft.format.persistence.history.HistoryRecordingPersistenceMapper
import com.doublemoon1119.mahjongcraft.rules.testing.bundledPersistenceRegistries
import com.doublemoon1119.mahjongcraft.storage.common.sqlite.SqliteFailureException
import com.doublemoon1119.mahjongcraft.storage.common.testing.InterceptingDriver
import com.doublemoon1119.mahjongcraft.storage.common.testing.WrappedSqliteConnections
import com.doublemoon1119.mahjongcraft.storage.common.testing.createTestDirectory
import com.doublemoon1119.mahjongcraft.storage.common.testing.executeSql
import com.doublemoon1119.mahjongcraft.storage.common.testing.fileConnections
import com.doublemoon1119.mahjongcraft.storage.common.testing.querySql
import com.doublemoon1119.mahjongcraft.storage.common.testing.resolve
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.test.runTest
import kotlinx.coroutines.withContext
import kotlinx.io.files.Path
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertTrue
import kotlin.uuid.Uuid

/** 驗證資料庫中的牌譜已經損壞，而載入的較舊世界存檔還留有同一場的待寫事件時，不丟掉最後一份完整的紀錄。 */
class DamagedHistoryReplayTest {
    /** 測試中的對局。 */
    private val matchId = Uuid.random()

    /** 這場對局的完整事件。 */
    private val events = completeMatchEvents(matchId, Uuid.random())

    /** 存檔還有完整的一場時，事件改存進資料庫，損壞的牌譜原樣保留。 */
    @Test
    fun `a whole match is kept when its replay is damaged`() = runTest {
        val path = databaseWithReplay("UPDATE history_replay SET payload = substr(payload, 1, length(payload) - 4)")

        writePending(path, events)

        assertEquals(events.map { it.sequence }, storedSequences(path))
        assertEquals(1, querySql(path, "SELECT match_id FROM history_replay") { it.getString(0) }.size)
    }

    /** 前半場在關閉前已經存進資料庫時，剩下的事件也照常存入，合起來仍是完整的一場。 */
    @Test
    fun `the rest of a partly kept match is kept too`() = runTest {
        val path = databaseWithReplay("UPDATE history_replay SET payload = x'00'")
        val store = openHistory(path)
        store.appendPendingBatch(events.take(2).map { PendingHistoryEvents().encode(it, historyMapper()) })
        store.close()

        writePending(path, events.drop(2))

        assertEquals(events.map { it.sequence }, storedSequences(path))
    }

    /** 資料庫已有終局、只缺中間的事件時，補上那一筆就是完整的一場，因此照常存入。 */
    @Test
    fun `an event missing in the middle is kept when it completes the match`() = runTest {
        val path = databaseWithReplay("UPDATE history_replay SET payload = x'00'")
        val store = openHistory(path)
        store.appendPendingBatch(events.filterIndexed { index, _ -> index != 1 }.map { PendingHistoryEvents().encode(it, historyMapper()) })
        store.close()

        writePending(path, listOf(events[1]))

        assertEquals(events.map { it.sequence }, storedSequences(path))
    }

    /** 解得開卻不是這場對局的牌譜時也算損壞：不是牌譜的 JSON、不是 JSON，以及別場對局的牌譜。 */
    @Test
    fun `a replay with invalid content is damaged`() = runTest {
        val anotherMatch = replayOf(completeMatchEvents(Uuid.random(), Uuid.random()))
        listOf("{}", "not json", anotherMatch).forEach { content ->
            val path = databaseWithReplay(change = null, replay = content)

            writePending(path, events)

            assertEquals(events.map { it.sequence }, storedSequences(path), "content: ${content.take(20)}")
        }
    }

    /** 資料庫中的前半場有讀不懂的事件時，合起來無法還原整場，照常以資料庫為準。 */
    @Test
    fun `events that cannot restore the match are dropped`() = runTest {
        val path = databaseWithReplay("UPDATE history_replay SET payload = x'00'")
        val store = openHistory(path)
        store.appendPendingBatch(events.take(1).map { PendingHistoryEvents().encode(it, historyMapper()).copy(payload = "{}") })
        store.close()

        writePending(path, events.drop(1))

        assertEquals(listOf(1L), storedSequences(path))
    }

    /** 存檔與資料庫合起來都缺少前面的事件時無法還原整場，照常以資料庫為準。 */
    @Test
    fun `an incomplete match is still dropped when its replay is damaged`() = runTest {
        val path = databaseWithReplay("UPDATE history_replay SET payload = x'00'")

        writePending(path, events.drop(1))

        assertEquals(emptyList(), storedSequences(path))
    }

    /** 存檔記錄這場停止記錄過或有缺口時，它的事件不是完整的紀錄，照常以資料庫為準。 */
    @Test
    fun `events of a stopped match or a match with a gap are not kept`() = runTest {
        val recordings = listOf(
            HistoryRecordingState(decisionsByMatchId = mapOf(matchId to HistoryRecordingDecision.STOPPED_EXTERNALLY_MODIFIED)),
            HistoryRecordingState(firstMissingSequenceByMatchId = mapOf(matchId to events.size + 1L)),
        )
        recordings.forEach { recording ->
            val path = databaseWithReplay("UPDATE history_replay SET payload = x'00'")

            writePending(path, events, recording)

            assertEquals(emptyList(), storedSequences(path), "recording: $recording")
        }
    }

    /** 完好的牌譜與較新版本寫出的牌譜都算已經保存，存檔中的事件照常移除。 */
    @Test
    fun `a readable or newer replay still replaces the pending events`() = runTest {
        listOf(null, "UPDATE history_replay SET format_version = 99, payload = x'00'").forEach { change ->
            val path = databaseWithReplay(change)

            writePending(path, events)

            assertEquals(emptyList(), storedSequences(path), "change: $change")
        }
    }

    /** 較新版本的牌譜多了這個版本不認得的欄位時，仍算已經保存，不當成損壞。 */
    @Test
    fun `a newer replay with unknown fields is not damaged`() = runTest {
        val newer = replayOf(events).replaceFirst(Regex("\"formatVersion\":\\d+"), "\"formatVersion\":99,\"addedLater\":true")
        assertTrue("addedLater" in newer)
        val path = databaseWithReplay(change = null, replay = newer)

        writePending(path, events)

        assertEquals(emptyList(), storedSequences(path))
    }

    /** 檢查時暫時讀不到資料庫中的事件，不當成無法還原：這次暫停記錄並留著待寫事件，下次載入照常存入。 */
    @Test
    fun `a failed read keeps the pending events for the next load`() = runTest {
        val path = databaseWithReplay("UPDATE history_replay SET payload = x'00'")
        var failures = 0
        val connections = WrappedSqliteConnections(fileConnections(path.toString())) { connection ->
            InterceptingDriver(connection) { sql ->
                if (failures == 0 && READ_PENDING_EVENTS in sql.replace(Regex("\\s+"), " ")) {
                    failures++
                    throw SqliteFailureException(primaryCode = 10, message = "The file could not be read")
                }
                sql
            }
        }

        val state = stateWith(events)
        withContext(Dispatchers.Default) {
            val writer = historyWriter(state)
            try {
                assertFalse(writer.attach(connections, null))
            } finally {
                writer.detach()
            }
        }
        assertEquals(1, failures)
        assertEquals(events, state.snapshot().historyRecordingState.pendingEvents)

        writePending(path, state.snapshot().historyRecordingState.pendingEvents)

        assertEquals(events.map { it.sequence }, storedSequences(path))
    }

    /**
     * 建立一個已有這場牌譜的資料庫，再改動牌譜的資料列。
     *
     * @param change 改動資料列的 SQL。null 時不改動。
     * @param replay 牌譜的內容。null 時為這場對局正確的牌譜。
     * @return 資料庫檔案位置。
     */
    private suspend fun databaseWithReplay(change: String?, replay: String? = null): Path {
        val path = createTestDirectory("mahjongcraft-history-damaged-replay-").resolve("history.sqlite")
        openHistory(path).close()
        insertStoredReplay(path = path, matchId = matchId.toString(), json = replay ?: replayOf(events))
        if (change != null) executeSql(path, change)
        return path
    }

    /**
     * 把完整的事件編碼成封存用的牌譜。
     *
     * @param matchEvents 一場對局的完整事件。
     * @return 牌譜的 JSON 文字。
     */
    private suspend fun replayOf(matchEvents: List<HistoryOutboxEvent>): String = historyWriter(AuthoritativeStateStore()).encodeReplay(matchEvents).toString()

    /**
     * 以背景 writer 處理存檔中的待寫事件，處理完就結束。
     *
     * @param path 資料庫檔案位置。
     * @param pending 存檔中的待寫事件。
     * @param recording 存檔中其餘的記錄狀態。
     */
    private suspend fun writePending(path: Path, pending: List<HistoryOutboxEvent>, recording: HistoryRecordingState = HistoryRecordingState()) {
        val state = stateWith(pending, recording)
        // 背景 writer 以真實時間等待，不使用測試的虛擬時間。
        withContext(Dispatchers.Default) {
            val writer = historyWriter(state)
            try {
                assertTrue(writer.attach(fileConnections(path.toString()), null))
                awaitPendingWritten(writer, state)
            } finally {
                writer.detach()
            }
        }
    }

    /**
     * 存檔中有這些待寫事件的權威狀態。
     *
     * @param pending 待寫事件。
     * @param recording 其餘的記錄狀態。
     * @return 載入完成的權威狀態。
     */
    private suspend fun stateWith(
        pending: List<HistoryOutboxEvent>,
        recording: HistoryRecordingState = HistoryRecordingState(),
    ): AuthoritativeStateStore = AuthoritativeStateStore().apply {
        val saved = recording.copy(nextSequenceByMatchId = mapOf(matchId to events.size + 1L), pendingEvents = pending)
        load(AuthoritativeStateSnapshot(historyRecordingState = saved))
    }

    /**
     * 資料庫中這場對局的待寫事件序號。
     *
     * @param path 資料庫檔案位置。
     * @return 由小到大的序號。
     */
    private suspend fun storedSequences(path: Path): List<Long> {
        val store = openHistory(path)
        return store.readPending(matchId.toString()).map { it.sequence }.also { store.close() }
    }

    /**
     * 正式的事件轉換器。
     *
     * @return 事件轉換器。
     */
    private fun historyMapper(): HistoryRecordingPersistenceMapper = HistoryRecordingPersistenceMapper(bundledPersistenceRegistries())

    private companion object {
        /** 讀取一場全部待寫事件的語句開頭。 */
        const val READ_PENDING_EVENTS: String = "FROM history_pending_event WHERE match_id = ? ORDER BY sequence"
    }
}
