package com.doublemoon1119.mahjongcraft.storage.history.sqlite

import com.doublemoon1119.mahjongcraft.flow.common.concurrency.CoroutineDispatchers
import com.doublemoon1119.mahjongcraft.flow.common.game.history.HistoryFact
import com.doublemoon1119.mahjongcraft.flow.common.game.history.platform.HistoryOutboxEvent
import com.doublemoon1119.mahjongcraft.flow.common.game.history.platform.HistoryRecordingState
import com.doublemoon1119.mahjongcraft.flow.server.history.storage.HistoryRetentionCoordinator
import com.doublemoon1119.mahjongcraft.flow.server.state.AuthoritativeStateSnapshot
import com.doublemoon1119.mahjongcraft.flow.server.state.AuthoritativeStateStore
import com.doublemoon1119.mahjongcraft.format.persistence.history.replay.ReplayPresentationNotes
import com.doublemoon1119.mahjongcraft.logic.registry.platform.MahjongModuleRegistryImpl
import com.doublemoon1119.mahjongcraft.rules.testing.bundledPersistenceRegistries
import com.doublemoon1119.mahjongcraft.testing.flow.time.ManualTimeSource
import kotlinx.coroutines.CoroutineDispatcher
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.test.runTest
import kotlinx.coroutines.withContext
import kotlinx.io.files.Path
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertNull
import kotlin.test.assertTrue
import kotlin.time.Duration
import kotlin.time.Duration.Companion.milliseconds
import kotlin.uuid.Uuid

/** 驗證連線的每段語句都真的暫停時，建立、升級、寫入、封存、查詢、清理與背景寫入都照常運作。 */
class SuspendingHistoryStoreTest {
    /** 從建立到清理的完整流程。 */
    @Test
    fun `a suspending connection supports the whole store`() = runTest {
        val path = createHistoryDirectory("mahjongcraft-history-suspending-").resolve("history.sqlite")
        val store = SqliteHistoryStore.open(suspendingConnections(path), SilentHistoryLog)
        val archived = Uuid.random().toString()
        val interrupted = Uuid.random().toString()
        val replay = "{\"rounds\":[${"1,".repeat(200)}2]}"
        val pending = listOf(archived, interrupted).flatMap { matchId ->
            (1L..3L).map { PendingHistoryRecord(matchId, it, roundNumber = 1, occurredAtEpochMillis = it, payloadVersion = 1, payload = "{\"龍\":$it}") }
        }

        store.appendPendingBatch(pending)
        assertEquals(pending.toSet(), store.readAllPending().toSet())
        val record = HistoryArchiveRecord(
            matchId = archived,
            tableId = Uuid.random().toString(),
            ruleId = "mahjongcraft:test",
            dimensionId = null,
            startedAtEpochMillis = 1L,
            endedAtEpochMillis = 3L,
            participants = listOf(HistoryParticipantRecord(seatIndex = 0, playerId = "owner", aiStrategyId = null)),
            rounds = listOf(HistoryRoundRecord(roundNumber = 1, startedAtEpochMillis = 1L, endedAtEpochMillis = 3L)),
            replayPayload = replay,
        )
        assertTrue(store.archive(record))
        assertFalse(store.archive(record))
        assertEquals(HistoryReplayPayloadRead.Found(replay), store.readReplayPayload(archived, HISTORY_REPLAY_QUERY_BYTES))
        assertEquals(emptyList(), store.readPending(archived))
        val query = SqliteHistoryQuery("owner", false, SqliteHistorySortField.ENDED_AT, SqliteHistorySortDirection.ASC, pageSize = 20)
        assertEquals(listOf(archived), store.readHistoryQueryPage(query).entries.map { it.matchId })

        store.recordTerminals(listOf(HistoryTerminalRecord(interrupted, "table", 5L, completed = false)))
        assertEquals(1, store.pruneMatches(mapOf(interrupted to "EXPIRED"), 6L))
        assertEquals(setOf(interrupted), store.readTombstones())
        store.recoverDiskSpace()
        assertTrue(store.measureDiskUsage().dbBytes > 0L)
        store.close()

        val migrations = HistorySchemaMigrations(
            formatName = HISTORY_DATABASE_FORMAT,
            currentVersion = 2,
            steps = mapOf(1 to { driver -> driver.run("CREATE TABLE upgrade_log (step INTEGER NOT NULL)") }),
        )
        val upgraded = SqliteHistoryStore.open(suspendingConnections(path), SilentHistoryLog, migrations)
        assertEquals(setOf(archived), upgraded.readReplayIds())
        upgraded.close()
        assertEquals(listOf<Long?>(2L), querySql(path, "SELECT version FROM history_schema_version") { it.getLong(0) })
    }

    /** 背景 writer 把待寫事件寫進資料庫後才從權威狀態移除，結束後重新開啟仍讀得到。 */
    @Test
    fun `the background writer saves pending events`() = runTest {
        // 背景 writer 以真實時間等待，不使用測試的虛擬時間。
        withContext(Dispatchers.Default) {
            listOf<(Path) -> SqliteHistoryConnections>({ fileConnections(it.toString()) }, ::suspendingConnections).forEach { connect ->
                val path = createHistoryDirectory("mahjongcraft-history-writer-").resolve("history.sqlite")
                val event = HistoryOutboxEvent(
                    matchId = Uuid.random(),
                    venueId = Uuid.random(),
                    roundNumber = 1,
                    sequence = 1L,
                    occurredAtEpochMillis = 100L,
                    actorPlayerId = null,
                    fact = HistoryFact.ReturnedToRoom,
                )
                val state = AuthoritativeStateStore()
                state.load(AuthoritativeStateSnapshot(historyRecordingState = HistoryRecordingState(nextSequenceByMatchId = mapOf(event.matchId to 2L), pendingEvents = listOf(event))))
                val writer = writer(state)
                try {
                    assertTrue(writer.attach(connect(path), null))
                    while (state.snapshot().historyRecordingState.pendingEvents.isNotEmpty()) {
                        assertNull(writer.lastError)
                        delay(10.milliseconds)
                    }
                } finally {
                    writer.detach()
                }

                val reopened = openHistory(path)
                assertEquals(listOf(1L), reopened.readPending(event.matchId.toString()).map { it.sequence })
                reopened.close()
            }
        }
    }

    /**
     * 每段語句都暫停的正式連線。
     *
     * @param path 資料庫檔案位置。
     * @return 連線來源。
     */
    private fun suspendingConnections(path: Path): SqliteHistoryConnections = WrappedHistoryConnections(fileConnections(path.toString()), ::SuspendingDriver)

    /**
     * 建立與正式環境相同的背景 writer。
     *
     * @param state 權威歷史來源。
     * @return 尚未接上資料庫的 writer。
     */
    private fun writer(state: AuthoritativeStateStore): HistoryOutboxWriter = HistoryOutboxWriter(
        store = state,
        registries = bundledPersistenceRegistries(),
        moduleRegistry = MahjongModuleRegistryImpl(),
        venueDimension = { null },
        presentationNotes = ReplayPresentationNotes.NONE,
        settings = { historySettings() },
        retentionCoordinator = HistoryRetentionCoordinator(historySettings().retention),
        log = SilentHistoryLog,
        dispatchers = object : CoroutineDispatchers {
            override val default: CoroutineDispatcher = Dispatchers.Default
            override val io: CoroutineDispatcher = Dispatchers.Default
            override val main: CoroutineDispatcher = Dispatchers.Default
            override val aiDecision: CoroutineDispatcher = Dispatchers.Default
            override val aiDecisionParallelism: Int = 1
        },
        shutdownFlushTimeout = Duration.INFINITE,
        timeSource = ManualTimeSource(),
    )
}
