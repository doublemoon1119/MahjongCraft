package com.doublemoon1119.mahjongcraft.storage.history.sqlite

import app.cash.sqldelight.db.SqlDriver
import com.doublemoon1119.mahjongcraft.flow.common.concurrency.CoroutineDispatchers
import com.doublemoon1119.mahjongcraft.flow.common.game.history.HistoryEventDraft
import com.doublemoon1119.mahjongcraft.flow.common.game.history.HistoryFact
import com.doublemoon1119.mahjongcraft.flow.common.game.history.platform.HistoryOutboxEvent
import com.doublemoon1119.mahjongcraft.flow.common.game.history.platform.HistoryRecordingDecision
import com.doublemoon1119.mahjongcraft.flow.common.game.history.platform.HistoryRecordingState
import com.doublemoon1119.mahjongcraft.flow.common.game.history.platform.HistoryRecordingTerminal
import com.doublemoon1119.mahjongcraft.flow.common.game.model.Game
import com.doublemoon1119.mahjongcraft.flow.common.game.model.GameFlowConfig
import com.doublemoon1119.mahjongcraft.flow.server.history.storage.HistoryManagementResult
import com.doublemoon1119.mahjongcraft.flow.server.history.storage.HistoryRetentionCoordinator
import com.doublemoon1119.mahjongcraft.flow.server.history.storage.HistoryRetryResult
import com.doublemoon1119.mahjongcraft.flow.server.history.storage.HistoryStorageSettings
import com.doublemoon1119.mahjongcraft.flow.server.history.storage.HistoryWriteProbe
import com.doublemoon1119.mahjongcraft.flow.server.history.storage.HistoryWriterObserver
import com.doublemoon1119.mahjongcraft.flow.server.history.storage.HistoryWriterStage
import com.doublemoon1119.mahjongcraft.flow.server.history.storage.HistoryWriterStatus
import com.doublemoon1119.mahjongcraft.flow.server.history.storage.cachedSnapshot
import com.doublemoon1119.mahjongcraft.flow.server.state.AuthoritativeStateSnapshot
import com.doublemoon1119.mahjongcraft.flow.server.state.AuthoritativeStateStore
import com.doublemoon1119.mahjongcraft.flow.server.state.AuthoritativeStateUpdate
import com.doublemoon1119.mahjongcraft.format.persistence.history.HistoryRecordingPersistenceMapper
import com.doublemoon1119.mahjongcraft.format.persistence.history.replay.ReplayPresentationNotes
import com.doublemoon1119.mahjongcraft.logic.MahjongCraftPlatformApi
import com.doublemoon1119.mahjongcraft.logic.registry.platform.MahjongModuleRegistryImpl
import com.doublemoon1119.mahjongcraft.rules.testing.bundledCoreExtensionRegistries
import com.doublemoon1119.mahjongcraft.rules.testing.bundledPersistenceRegistries
import com.doublemoon1119.mahjongcraft.storage.common.sqlite.Slf4jStorageLog
import com.doublemoon1119.mahjongcraft.storage.common.testing.WrappedSqliteConnections
import com.doublemoon1119.mahjongcraft.storage.common.testing.fileConnections
import com.doublemoon1119.mahjongcraft.testing.flow.common.game.repository.componentValidatedGameRepository
import com.doublemoon1119.mahjongcraft.testing.flow.time.ManualTimeSource
import com.doublemoon1119.mahjongcraft.testing.logic.table.FakeTableStateFactory
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.CoroutineDispatcher
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.NonCancellable
import kotlinx.coroutines.asCoroutineDispatcher
import kotlinx.coroutines.async
import kotlinx.coroutines.cancelAndJoin
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.delay
import kotlinx.coroutines.job
import kotlinx.coroutines.launch
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.withContext
import kotlinx.coroutines.withTimeout
import java.nio.file.Path
import java.sql.DriverManager
import java.sql.SQLException
import java.util.concurrent.ConcurrentLinkedQueue
import java.util.concurrent.CopyOnWriteArrayList
import java.util.concurrent.CountDownLatch
import java.util.concurrent.Executors
import java.util.concurrent.atomic.AtomicBoolean
import java.util.concurrent.atomic.AtomicInteger
import java.util.concurrent.atomic.AtomicReference
import kotlin.io.path.createDirectories
import kotlin.io.path.createTempDirectory
import kotlin.io.path.deleteExisting
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertNotEquals
import kotlin.test.assertNotNull
import kotlin.test.assertNull
import kotlin.test.assertSame
import kotlin.test.assertTrue
import kotlin.time.Duration
import kotlin.time.Duration.Companion.milliseconds
import kotlin.time.Duration.Companion.seconds
import kotlin.uuid.Uuid

/** 驗證背景 writer 在 SQLite 提交後才確認權威 outbox。 */
class HistoryOutboxWriterTest {
    /** 保留部分紀錄時，SQL 終止證據與缺口提交後可清除已排空的權威 metadata。 */
    @Test
    fun `retained partial metadata is acknowledged only after durable synchronization`() = runBlocking<Unit> {
        val pending = event()
        val store = AuthoritativeStateStore()
        store.load(
            state = AuthoritativeStateSnapshot(
                historyRecordingState = HistoryRecordingState(
                    pendingEvents = listOf(pending),
                    nextSequenceByMatchId = mapOf(pending.matchId to 3L),
                    firstMissingSequenceByMatchId = mapOf(pending.matchId to 2L),
                    terminalByMatchId = mapOf(pending.matchId to HistoryRecordingTerminal(100L, false, pending.venueId)),
                ),
            ),
        )
        val path = createTempDirectory("history-retained-partial-").resolve("history.sqlite")
        val config = historySettings(includeInterruptedMatches = true, retention = Duration.ZERO)
        val writer = writer(store, config)
        try {
            writer.attach(path)
            while (store.snapshot().historyRecordingState.terminalByMatchId.isNotEmpty()) delay(10.milliseconds)
            val recording = store.snapshot().historyRecordingState
            assertTrue(recording.pendingEvents.isEmpty())
            assertTrue(recording.nextSequenceByMatchId.isEmpty())
            val database = openHistory(path)
            assertEquals(setOf(pending.matchId.toString()), database.readTerminalPartialIds())
            assertEquals(2L, database.readGaps()[pending.matchId.toString()])
            assertEquals(1, database.readPending(pending.matchId.toString()).size)
            assertTrue(database.readReplayIds().isEmpty())
        } finally {
            writer.detach()
        }
    }

    /** 已清理場次的舊 outbox 重啟後只丟棄已證明的場次，不製造新缺口。 */
    @Test
    fun `tombstoned inactive outbox is acknowledged without resurrection`() = runBlocking<Unit> {
        val pending = event()
        val store = AuthoritativeStateStore()
        store.load(AuthoritativeStateSnapshot(historyRecordingState = HistoryRecordingState(pendingEvents = listOf(pending))))
        val path = createTempDirectory("history-tombstone-restart-").resolve("history.sqlite")
        val database = openHistory(path)
        database.recordTerminals(listOf(HistoryTerminalRecord(pending.matchId.toString(), pending.venueId.toString(), 100L, false)))
        database.pruneMatches(mapOf(pending.matchId.toString() to "EXPIRED"), 101L)
        val writer = writer(store)
        try {
            writer.attach(path)
            assertTrue(store.snapshot().historyRecordingState.pendingEvents.isEmpty())
            assertTrue(database.readPending(pending.matchId.toString()).isEmpty())
            assertEquals(0, writer.status().knownGapCount)
        } finally {
            writer.detach()
        }
    }

    /** 從存檔還原的可接續場次即使有 tombstone 也保留 Game 與原有待寫事件。 */
    @Test
    fun `tombstoned active outbox remains protected and stops appending`() = runBlocking<Unit> {
        val game = Game(FakeTableStateFactory.create(), GameFlowConfig())
        val pending = event().copy(matchId = game.matchId, venueId = game.id)
        val store = AuthoritativeStateStore()
        store.load(
            state = AuthoritativeStateSnapshot(
                games = mapOf(game.id to game),
                historyRecordingState = HistoryRecordingState(pendingEvents = listOf(pending)),
            ),
        )
        val path = createTempDirectory("history-active-tombstone-").resolve("history.sqlite")
        withDatabase(path) { database ->
            database.recordTerminals(listOf(HistoryTerminalRecord(game.matchId.toString(), game.id.toString(), 100L, false)))
            database.pruneMatches(mapOf(game.matchId.toString() to "EXPIRED"), 101L)
        }
        val stages = CopyOnWriteArrayList<HistoryWriterStage>()
        val writer = writer(store, observer = stageRecorder(stages))
        try {
            assertTrue(writer.attach(path))
            awaitWorkerRounds(writer, stages, rounds = 1)
            assertEquals(game, store.getGame(game.id))
            assertEquals(listOf(pending), store.snapshot().historyRecordingState.pendingEvents)
            assertEquals(HistoryRecordingDecision.STOPPED_PRUNED, store.snapshot().historyRecordingState.decisionsByMatchId[game.matchId])
            assertTrue(withDatabase(path) { it.readPending(game.matchId.toString()).isEmpty() })
        } finally {
            writer.detach()
        }
    }

    /** 同一場同時有墓碑與 Replay（注入的資料庫狀態）時墓碑優先：可接續場次的待寫事件不寫入、也不以 Replay 為由確認移除。 */
    @Test
    fun `a tombstone wins over a replay of the same active match`() = runBlocking<Unit> {
        val game = Game(FakeTableStateFactory.create(), GameFlowConfig())
        val pending = event().copy(matchId = game.matchId, venueId = game.id)
        val store = AuthoritativeStateStore()
        store.load(
            state = AuthoritativeStateSnapshot(
                games = mapOf(game.id to game),
                historyRecordingState = HistoryRecordingState(pendingEvents = listOf(pending)),
            ),
        )
        val path = createTempDirectory("history-tombstone-and-replay-").resolve("history.sqlite")
        withDatabase(path) { database ->
            database.recordTerminals(listOf(HistoryTerminalRecord(game.matchId.toString(), game.id.toString(), 100L, false)))
            database.pruneMatches(mapOf(game.matchId.toString() to "EXPIRED"), 101L)
            val classification = database.classifyPendingMatches(listOf(game.matchId.toString()))
            assertEquals(setOf(game.matchId.toString()), classification.tombstoned)
        }
        // 正常的清理會刪掉 Replay；這裡直接寫入一列，模擬兩者並存。
        DriverManager.getConnection("jdbc:sqlite:$path").use { connection ->
            connection.prepareStatement("INSERT INTO history_replay (match_id, format_version, created_at_epoch_millis, payload) VALUES (?, 1, 102, ?)").use { statement ->
                statement.setString(1, game.matchId.toString())
                statement.setBytes(2, byteArrayOf(0))
                statement.executeUpdate()
            }
        }
        withDatabase(path) { database ->
            val classification = database.classifyPendingMatches(listOf(game.matchId.toString()))
            assertEquals(setOf(game.matchId.toString()), classification.tombstoned)
            assertEquals(setOf(game.matchId.toString()), classification.archived)
        }
        val stages = CopyOnWriteArrayList<HistoryWriterStage>()
        val writer = writer(store, observer = stageRecorder(stages))
        try {
            assertTrue(writer.attach(path))
            awaitWorkerRounds(writer, stages, rounds = 1)
            assertEquals(listOf(pending), store.snapshot().historyRecordingState.pendingEvents)
            assertTrue(withDatabase(path) { it.readPending(game.matchId.toString()).isEmpty() })
        } finally {
            writer.detach()
        }
    }

    /** 容量不足與設定總開關分開回報，未知紀錄超標時不刪除資料。 */
    @Test
    fun `oversized unknown data pauses storage without disabling policy`() = runBlocking<Unit> {
        val path = createTempDirectory("history-capacity-pause-").resolve("history.sqlite")
        val database = openHistory(path)
        val id = Uuid.random().toString()
        database.appendPending(PendingHistoryRecord(id, 1L, 1, 100L, 1, "x".repeat(2 * 1024 * 1024)))
        val store = AuthoritativeStateStore(historyRecordingEnabled = true)
        val writer = writer(store, historySettings(maxDiskMiB = 1L))
        try {
            writer.attach(path)
            val status = writer.status()
            assertTrue(status.databaseConnected)
            assertTrue(status.recordingEnabled)
            assertTrue(status.storagePaused)
            assertTrue(database.readTombstones().isEmpty())
            assertEquals(1, database.readPending(id).size)
        } finally {
            writer.detach()
        }
    }

    /** 已保存的待寫事件能跨資料庫重新開啟讀回，且確認不清除缺口。 */
    @Test
    fun `committed events are acknowledged without clearing gaps`() = runBlocking<Unit> {
        val store = AuthoritativeStateStore()
        val event = event()
        store.load(
            state = AuthoritativeStateSnapshot(
                historyRecordingState = HistoryRecordingState(
                    nextSequenceByMatchId = mapOf(event.matchId to 3L),
                    pendingEvents = listOf(event),
                    firstMissingSequenceByMatchId = mapOf(event.matchId to 2L),
                ),
            ),
        )
        val writer = writer(store)
        val path = createTempDirectory("mahjongcraft-history-writer-").resolve("history.sqlite")

        writer.attach(path)
        while (store.snapshot().historyRecordingState.pendingEvents.isNotEmpty()) delay(10.milliseconds)
        writer.detach()

        assertEquals(1, openHistory(path).readPending(event.matchId.toString()).size)
        assertEquals(3L, store.snapshot().historyRecordingState.nextSequenceByMatchId[event.matchId])
        assertEquals(2L, store.snapshot().historyRecordingState.firstMissingSequenceByMatchId[event.matchId])
        assertEquals(2L, openHistory(path).readGaps()[event.matchId.toString()])
        assertFalse(store.isHistoryRecordingEnabled)
    }

    /** 解除接線時在等待保留政策鎖期間被取消，writer 仍回到未接上的狀態，可以重新接上。 */
    @Test
    fun `a detach cancelled while waiting for the retention lock still allows reattaching`() = runBlocking<Unit> {
        val coordinator = HistoryRetentionCoordinator(historySettings().retention)
        val writer = writer(AuthoritativeStateStore(), retentionCoordinator = coordinator)
        val path = createTempDirectory("mahjongcraft-history-writer-").resolve("history.sqlite")
        writer.attach(path)
        val holding = CompletableDeferred<Unit>()
        val release = CompletableDeferred<Unit>()
        val holder = launch(Dispatchers.Default) {
            coordinator.apply(historySettings().retention) {
                holding.complete(Unit)
                release.await()
                true
            }
        }
        try {
            holding.await()

            val detaching = launch(Dispatchers.Default) { writer.detach() }
            // detach 一開始就清掉 session 識別碼，接著停在被佔住的保留政策鎖前。
            while (writer.currentSessionId != null) delay(10.milliseconds)
            detaching.cancelAndJoin()
        } finally {
            release.complete(Unit)
            holder.join()
        }

        writer.attach(path)
        assertNull(writer.lastError)
        writer.detach()
    }

    /**
     * 接上中的 session 卡在資料庫工作時結束 session，不等待那項工作。工作返回後不發布連線，之後可以接上新的 session。
     */
    @Test
    fun `releasing a session does not wait for work stuck while attaching`() = runBlocking<Unit> {
        val coordinator = HistoryRetentionCoordinator(historySettings().retention)
        val writer = writer(AuthoritativeStateStore(), retentionCoordinator = coordinator)
        val path = createTempDirectory("mahjongcraft-history-writer-").resolve("history.sqlite")
        val holding = CompletableDeferred<Unit>()
        val release = CompletableDeferred<Unit>()
        val holder = launch(Dispatchers.Default) {
            coordinator.apply(historySettings().retention) {
                holding.complete(Unit)
                release.await()
                true
            }
        }
        val attaching = try {
            holding.await()
            val attaching = async(Dispatchers.Default) { writer.attach(path) }
            while (writer.currentSessionId == null) delay(10.milliseconds)

            // 保留政策的鎖仍被佔住：接上的工作還卡著時，結束 session 就返回。
            writer.releaseSession()
            assertNull(writer.currentSessionId)
            attaching
        } finally {
            release.complete(Unit)
            holder.join()
        }

        assertFalse(attaching.await())
        assertFalse(writer.status().databaseConnected)
        writer.attach(path)
        assertNull(writer.lastError)
        writer.detach()
    }

    /**
     * 存檔撤除發生在接上途中（卡在資料庫工作時）：工作返回後不發布連線，也解除開好的資料庫；撤除不可逆，之後的接上一律失敗。
     */
    @Test
    fun `retiring during an attach never publishes the connection`() = runBlocking<Unit> {
        val coordinator = HistoryRetentionCoordinator(historySettings().retention)
        val writer = writer(AuthoritativeStateStore(), retentionCoordinator = coordinator)
        val path = createTempDirectory("mahjongcraft-history-writer-").resolve("history.sqlite")
        val holding = CompletableDeferred<Unit>()
        val release = CompletableDeferred<Unit>()
        val holder = launch(Dispatchers.Default) {
            coordinator.apply(historySettings().retention) {
                holding.complete(Unit)
                release.await()
                true
            }
        }
        val attaching = try {
            holding.await()
            val attaching = async(Dispatchers.Default) { writer.attach(path) }
            while (writer.currentSessionId == null) delay(10.milliseconds)

            // 保留政策的鎖仍被佔住：接上的工作還卡著時，撤除就返回。
            writer.retire()
            attaching
        } finally {
            release.complete(Unit)
            holder.join()
        }

        assertFalse(attaching.await())
        assertFalse(writer.status().databaseConnected)
        assertFalse(writer.attach(path))
        assertNull(writer.currentSessionId)
    }

    /** 已接上的 writer 撤除後不再連線，撤除可重複呼叫，之後也不能再接上。 */
    @Test
    fun `a retired writer stays disconnected`() = runBlocking<Unit> {
        val writer = writer(AuthoritativeStateStore())
        val path = createTempDirectory("mahjongcraft-history-writer-").resolve("history.sqlite")
        assertTrue(writer.attach(path))

        writer.retire()
        assertNull(writer.currentSessionId)
        writer.retire()

        assertFalse(writer.status().databaseConnected)
        assertFalse(writer.attach(path))
    }

    /** 不做最後寫入直接結束 session 後，writer 可以重新接上，新 session 已連線、儲存端可用且沒有錯誤。 */
    @Test
    fun `a released session can be attached again`() = runBlocking<Unit> {
        val store = AuthoritativeStateStore()
        val writer = writer(store)
        val path = createTempDirectory("mahjongcraft-history-writer-").resolve("history.sqlite")
        assertTrue(writer.attach(path))
        val firstSession = writer.currentSessionId

        writer.releaseSession()
        writer.releaseSession()

        try {
            assertTrue(writer.attach(path))
            assertTrue(writer.currentSessionId != null && writer.currentSessionId != firstSession)
            assertNull(writer.lastError)
            assertTrue(writer.status().databaseConnected)
            assertTrue(store.isHistoryStorageAvailable)
        } finally {
            writer.detach()
        }
    }

    /**
     * 舊 session 的背景寫入失敗在 session 結束、新 session 接上之後才處理：不改到新 session 的錯誤、連線與儲存端可用性，
     * 新 session 照常寫入。資料庫關閉後的狀態錯誤與 SQL 錯誤各驗一次。
     */
    @Test
    fun `a late failure from a released session does not affect the next session`() = runBlocking<Unit> {
        listOf(IllegalStateException("History database is closed"), SQLException("History database connection lost")).forEach { failure ->
            assertLateFailureLeavesNextSessionIntact(failure)
        }
    }

    /**
     * 讓舊 session 的背景寫入在發布失敗前停住，結束 session 並接上新 session 後才放行，再檢查新 session。
     *
     * @param failure 舊 session 背景寫入第一次量測用量時丟出的失敗。
     */
    private suspend fun assertLateFailureLeavesNextSessionIntact(failure: Exception) {
        val store = AuthoritativeStateStore()
        val inject = AtomicBoolean(true)
        val observer = object : HistoryWriterObserver {
            override fun onStage(stage: HistoryWriterStage, duration: Duration) {
                if (stage == HistoryWriterStage.DISK_USAGE && inject.compareAndSet(true, false)) throw failure
            }

            override fun onEventsWritten(count: Int) = Unit
        }
        val writer = writer(store, observer = observer)
        val reached = CompletableDeferred<Job>()
        val release = CountDownLatch(1)
        writer.beforeWorkerFailurePublish = { error, job ->
            if (error === failure) {
                reached.complete(job)
                release.await()
            }
        }
        val path = createTempDirectory("history-late-failure-").resolve("history.sqlite")
        try {
            assertTrue(writer.attach(path))
            val oldWorker = reached.await()
            writer.releaseSession()
            assertTrue(writer.attach(path))
            release.countDown()
            oldWorker.join()

            assertNull(writer.lastError, failure::class.simpleName)
            assertTrue(writer.status().databaseConnected, failure::class.simpleName)
            assertTrue(store.isHistoryStorageAvailable, failure::class.simpleName)
            val event = event()
            store.load(AuthoritativeStateSnapshot(historyRecordingState = HistoryRecordingState(nextSequenceByMatchId = mapOf(event.matchId to 2L), pendingEvents = listOf(event))))
            while (store.snapshot().historyRecordingState.pendingEvents.isNotEmpty()) delay(10.milliseconds)
            val written = openHistory(path)
            try {
                assertEquals(listOf(event.sequence), written.readPending(event.matchId.toString()).map { it.sequence })
            } finally {
                written.close()
            }
        } finally {
            release.countDown()
            writer.detach()
        }
    }

    /**
     * 資料庫中同鍵的事件與待寫佇列的事件不同時，不以重送覆寫；待寫事件與原始資料都保留，該場記為缺口：
     *
     * - 資料庫的內容是有效、但不同的事件（真正的衝突）；
     * - 資料庫的內容損壞、無法讀取。
     */
    @Test
    fun `a differing or unreadable startup event remains pending and blocks its match`() = runBlocking<Unit> {
        val event = event()
        val mapper = HistoryRecordingPersistenceMapper(bundledPersistenceRegistries())
        val differing = mapper.encodePendingRecord(event.copy(actorPlayerId = Uuid.random()))
        val unreadable = PendingHistoryRecord(event.matchId.toString(), 1, 1, 100, 1, "different")
        listOf(
            "conflict" to (differing to "History event identity conflicts with SQLite content"),
            "unreadable" to (unreadable to "History event in SQLite could not be read for comparison"),
        ).forEach { (name, case) ->
            val (stored, diagnostic) = case
            val store = AuthoritativeStateStore()
            store.load(AuthoritativeStateSnapshot(historyRecordingState = HistoryRecordingState(pendingEvents = listOf(event))))
            val path = createTempDirectory("mahjongcraft-history-writer-").resolve("history.sqlite")
            val database = openHistory(path)
            database.appendPending(stored)

            val writer = writer(store)
            writer.attach(path)

            assertEquals(listOf(event), store.snapshot().historyRecordingState.pendingEvents, name)
            assertEquals(listOf(stored), database.readPending(event.matchId.toString()), name)
            assertTrue(writer.status().knownGapCount > 0, name)
            assertEquals(diagnostic, writer.status().lastError, name)
            writer.detach()
            database.close()
        }
    }

    /** 資料庫無法開啟時不啟用記錄，也不移除既有待寫事件。 */
    @Test
    fun `failed open keeps recording disabled and pending event intact`() = runBlocking<Unit> {
        val store = AuthoritativeStateStore()
        val event = event()
        store.load(
            state = AuthoritativeStateSnapshot(
                historyRecordingState = HistoryRecordingState(pendingEvents = listOf(event)),
            ),
        )
        val writer = writer(store)
        val invalidPath = createTempDirectory("mahjongcraft-history-writer-")

        writer.attach(invalidPath)

        assertFalse(store.isHistoryRecordingEnabled)
        assertEquals(listOf(event), store.snapshot().historyRecordingState.pendingEvents)
        writer.detach()
    }

    /** 資料庫開啟失敗時，原本啟用的有效記錄政策仍須保留。 */
    @Test
    fun `failed open preserves enabled recording policy`() = runBlocking<Unit> {
        val store = AuthoritativeStateStore(historyRecordingEnabled = true)
        val writer = writer(store)
        val invalidPath = createTempDirectory("mahjongcraft-history-writer-")

        writer.attach(invalidPath)

        assertTrue(store.isHistoryRecordingEnabled)
        writer.detach()
    }

    /** 成功建立資料庫連線不得將停用的有效記錄政策改為啟用。 */
    @Test
    fun `successful open does not enable disabled recording policy`() = runBlocking<Unit> {
        val store = AuthoritativeStateStore()
        val writer = writer(store)
        val path = createTempDirectory("mahjongcraft-history-writer-").resolve("history.sqlite")

        writer.attach(path)

        assertFalse(store.isHistoryRecordingEnabled)
        writer.detach()
    }

    /** 斷開 writer 後，原本啟用的有效記錄政策仍須保留。 */
    @Test
    fun `enabled recording policy remains after detach`() = runBlocking<Unit> {
        val store = AuthoritativeStateStore(historyRecordingEnabled = true)
        val writer = writer(store)
        val path = createTempDirectory("mahjongcraft-history-writer-").resolve("history.sqlite")

        writer.attach(path)
        writer.detach()

        assertTrue(store.isHistoryRecordingEnabled)
    }

    /** 沒有待寫事件時，設定停用的場次診斷仍須提交至資料庫。 */
    @Test
    fun `stopped recording decision is persisted with an empty outbox`() = runBlocking<Unit> {
        val matchId = Uuid.random()
        val store = AuthoritativeStateStore()
        store.load(
            state = AuthoritativeStateSnapshot(
                historyRecordingState = HistoryRecordingState(
                    decisionsByMatchId = mapOf(matchId to HistoryRecordingDecision.STOPPED_CONFIG_DISABLED),
                ),
            ),
        )
        val writer = writer(store)
        val path = createTempDirectory("mahjongcraft-history-writer-").resolve("history.sqlite")

        writer.attach(path)
        writer.detach()

        assertEquals(
            expected = mapOf(matchId.toString() to "PARTIAL_CONFIG_DISABLED"),
            actual = openHistory(path).readRecordingStops(),
        )
    }

    /** 只有場次已離開權威遊戲且沒有待寫事件時，停止診斷才可由 decisions 移除。 */
    @Test
    fun `decision acknowledgement retains active games and pending events`() = runBlocking<Unit> {
        val activeGame = Game(FakeTableStateFactory.create(), GameFlowConfig())
        val pending = event()
        val removedMatchId = Uuid.random()
        val store = AuthoritativeStateStore()
        store.load(
            state = AuthoritativeStateSnapshot(
                games = mapOf(activeGame.id to activeGame),
                historyRecordingState = HistoryRecordingState(
                    pendingEvents = listOf(pending),
                    decisionsByMatchId = mapOf(
                        activeGame.matchId to HistoryRecordingDecision.STOPPED_CONFIG_DISABLED,
                        pending.matchId to HistoryRecordingDecision.STOPPED_CONFIG_DISABLED,
                        removedMatchId to HistoryRecordingDecision.STOPPED_CONFIG_DISABLED,
                    ),
                ),
            ),
        )
        val allMatchIds = setOf(activeGame.matchId, pending.matchId, removedMatchId)
        store.acknowledgeSynchronizedHistory(store.snapshot().historyRecordingState, decisionIds = allMatchIds, metadataIds = emptySet())
        assertEquals(
            expected = setOf(activeGame.matchId, pending.matchId),
            actual = store.snapshot().historyRecordingState.decisionsByMatchId.keys,
        )

        store.acknowledgeHistoryEvents(setOf(pending.matchId to pending.sequence))
        store.acknowledgeSynchronizedHistory(store.snapshot().historyRecordingState, decisionIds = setOf(pending.matchId), metadataIds = emptySet())
        assertEquals(
            expected = setOf(activeGame.matchId),
            actual = store.snapshot().historyRecordingState.decisionsByMatchId.keys,
        )
    }

    /** 資料庫缺少必要的表而無法開啟時暫停記錄，新對局只留缺口，不累積待寫事件。 */
    @Test
    fun `failed open pauses recording for new games`() = runBlocking<Unit> {
        val store = AuthoritativeStateStore(historyRecordingEnabled = true)
        val writer = writer(store)
        writer.attach(databaseMissingResultTables())
        val game = startMatch(store)

        val recording = store.snapshot().historyRecordingState
        assertTrue(store.isHistoryRecordingEnabled, "Connection failure must not change policy")
        assertFalse(store.isHistoryStorageAvailable)
        assertTrue(writer.status().storagePaused)
        assertTrue(recording.pendingEvents.isEmpty())
        assertEquals(1L, recording.firstMissingSequenceByMatchId[game.matchId])
        assertEquals(HistoryRecordingDecision.STOPPED_STORAGE_UNAVAILABLE, recording.decisionsByMatchId[game.matchId])
        writer.detach()
    }

    /** 開啟失敗時保留的待寫事件，在之後成功開啟的 session 寫入資料庫並恢復記錄。 */
    @Test
    fun `pending events from failed open are written once a later session opens`() = runBlocking<Unit> {
        val pending = event()
        val store = AuthoritativeStateStore(historyRecordingEnabled = true)
        store.load(AuthoritativeStateSnapshot(historyRecordingState = HistoryRecordingState(pendingEvents = listOf(pending))))
        val writer = writer(store)
        writer.attach(databaseMissingResultTables())
        assertEquals(listOf(pending), store.snapshot().historyRecordingState.pendingEvents)
        writer.detach()

        val path = createTempDirectory("history-reopen-").resolve("history.sqlite")
        writer.attach(path)
        try {
            while (store.snapshot().historyRecordingState.pendingEvents.isNotEmpty()) delay(10.milliseconds)
            assertTrue(store.isHistoryStorageAvailable)
            assertEquals(1, openHistory(path).readPending(pending.matchId.toString()).size)
        } finally {
            writer.detach()
        }
    }

    /** 背景寫入遇到 SQL 錯誤而停止時暫停記錄，之後的對局不再累積待寫事件。 */
    @Test
    fun `SQL failure during writing pauses recording`() = runBlocking<Unit> {
        val store = AuthoritativeStateStore(historyRecordingEnabled = true)
        val writer = writer(store)
        val path = createTempDirectory("history-sql-failure-").resolve("history.sqlite")
        writer.attach(path)
        try {
            assertTrue(writer.status().databaseConnected)
            dropTable(path, "history_pending_event")
            startMatch(store)
            while (writer.status().databaseConnected) delay(10.milliseconds)

            assertFalse(store.isHistoryStorageAvailable)
            val later = startMatch(store)
            val recording = store.snapshot().historyRecordingState
            assertTrue(recording.pendingEvents.none { it.matchId == later.matchId })
            assertEquals(HistoryRecordingDecision.STOPPED_STORAGE_UNAVAILABLE, recording.decisionsByMatchId[later.matchId])
        } finally {
            writer.detach()
        }
    }

    /**
     * 建立缺少結果相關表的歷史資料庫，模擬損壞或不完整的資料庫。
     *
     * @return 無法通過結構驗證的資料庫檔案位置。
     */
    private suspend fun databaseMissingResultTables(): Path {
        val path = createTempDirectory("history-missing-tables-").resolve("history.sqlite")
        openHistory(path)
        dropTable(path, "history_participant_result")
        dropTable(path, "history_result_projection")
        return path
    }

    /**
     * 以獨立連線直接刪除資料庫中的一張表。
     *
     * @param path 歷史資料庫檔案位置。
     * @param table 要刪除的表名稱。
     */
    private fun dropTable(path: Path, table: String) {
        DriverManager.getConnection("jdbc:sqlite:$path").use { connection ->
            connection.createStatement().use { statement -> statement.execute("DROP TABLE $table") }
        }
    }

    /** 沒有待寫事件、紀錄狀態也沒有變化時，背景 writer 跑過六輪也不再同步、不讀取墓碑。 */
    @Test
    fun `idle writer does not query the database`() = runBlocking<Unit> {
        val store = AuthoritativeStateStore()
        val stages = CopyOnWriteArrayList<HistoryWriterStage>()
        val writer = writer(store, observer = stageRecorder(stages))
        val path = createTempDirectory("mahjongcraft-history-writer-").resolve("history.sqlite")

        try {
            assertTrue(writer.attach(path))
            awaitWorkerRounds(writer, stages, rounds = 6)
        } finally {
            writer.detach()
        }

        assertTrue(stages.count { it == HistoryWriterStage.DECISION_SYNC } <= 1, "Idle polls must not synchronize again: $stages")
        assertFalse(HistoryWriterStage.TOMBSTONES in stages, "Idle polls must not read tombstones: $stages")
    }

    /** 背景 writer 閒置三輪之後才產生的事件，仍由背景 writer 寫入資料庫。 */
    @Test
    fun `events created after an idle period are written`() = runBlocking<Unit> {
        val store = AuthoritativeStateStore()
        val stages = CopyOnWriteArrayList<HistoryWriterStage>()
        val writer = writer(store, observer = stageRecorder(stages))
        val path = createTempDirectory("mahjongcraft-history-writer-").resolve("history.sqlite")

        try {
            assertTrue(writer.attach(path))
            awaitWorkerRounds(writer, stages, rounds = 3)
            val event = event()
            store.load(
                state = AuthoritativeStateSnapshot(
                    historyRecordingState = HistoryRecordingState(
                        nextSequenceByMatchId = mapOf(event.matchId to 2L),
                        pendingEvents = listOf(event),
                    ),
                ),
            )
            val matchId = event.matchId.toString()
            awaitWhileWorkerHealthy(writer, writerField("worker").get(writer) as Job) { withDatabase(path) { it.readPending(matchId).isEmpty() } }
        } finally {
            writer.detach()
        }
    }

    /** 資料庫的連線關不掉時，detachAndAwaitClosed 只等呼叫端指定的時間，不再另外等最後寫入的時限。 */
    @Test
    fun `a stuck close waits only as long as the caller asked`() = runBlocking<Unit> {
        val release = CountDownLatch(1)
        val writer = writer(AuthoritativeStateStore())
        val workerField = HistoryOutboxWriter::class.java.getDeclaredField("worker").apply { isAccessible = true }
        // 開啟資料庫的過程，以及背景 writer 被取消時，也會關閉連線。接上而且背景 writer 結束之後才開始卡住，只影響最後的關閉。
        val attached = AtomicBoolean(false)
        val path = createTempDirectory("mahjongcraft-history-stuck-close-").resolve("history.sqlite")
        val connections = WrappedSqliteConnections(fileConnections(path.toString())) { connection ->
            object : SqlDriver by connection {
                override fun close() {
                    if (attached.get() && workerField.get(writer) == null) release.await()
                    connection.close()
                }
            }
        }
        try {
            assertTrue(writer.attach(connections, null))
            attached.set(true)
            val closed = withTimeout(30.seconds) { writer.detachAndAwaitClosed(100.milliseconds) }
            assertFalse(closed)
        } finally {
            release.countDown()
        }
    }

    /**
     * 關閉前的最後寫入失敗時，detachAndAwaitClosed 回報 false，事件沒有寫進資料庫，資料庫照常關閉。
     *
     * - 背景 writer 的寫入需要保留政策的鎖。先占住鎖、啟動 detach，等 detach 取消並結束背景 writer（writer 的背景工作欄位清空）
     *   之後才放入事件，再放開鎖：這時只有 detach 的最後寫入會編碼這筆事件。
     * - 編碼環節拋出的例外只注入一次，並確認確實發生在這次最後寫入。
     */
    @Test
    fun `a failed last write is reported when detaching`() = runBlocking<Unit> {
        val store = AuthoritativeStateStore()
        val failures = AtomicInteger()
        val failing = AtomicBoolean(false)
        val observer = object : HistoryWriterObserver {
            override fun onStage(stage: HistoryWriterStage, duration: Duration) {
                if (stage == HistoryWriterStage.ENCODE && failing.compareAndSet(true, false)) {
                    failures.incrementAndGet()
                    error("Injected last write failure")
                }
            }

            override fun onEventsWritten(count: Int) = Unit
        }
        val coordinator = HistoryRetentionCoordinator(historySettings().retention)
        val writer = writer(store, observer = observer, retentionCoordinator = coordinator)
        val path = createTempDirectory("mahjongcraft-history-writer-").resolve("history.sqlite")
        val holding = CompletableDeferred<Unit>()
        val release = CompletableDeferred<Unit>()
        assertTrue(writer.attach(path))
        // 中途失敗或取消時也先放開保留政策，再結束 session、關閉資料庫。
        try {
            assertTrue(writer.status().databaseConnected)
            val database = HistoryOutboxWriter::class.java.getDeclaredField("lastOpenedDatabase").apply { isAccessible = true }.get(writer) as SqliteHistoryStore
            val workerField = HistoryOutboxWriter::class.java.getDeclaredField("worker").apply { isAccessible = true }
            val blocker = launch {
                coordinator.apply(historySettings().retention) {
                    holding.complete(Unit)
                    release.await()
                    true
                }
            }
            val event = event()
            val detaching = try {
                holding.await()

                val detaching = async(Dispatchers.Default) { writer.detachAndAwaitClosed(Duration.INFINITE) }
                while (workerField.get(writer) != null) delay(10.milliseconds)
                store.load(
                    state = AuthoritativeStateSnapshot(
                        historyRecordingState = HistoryRecordingState(
                            nextSequenceByMatchId = mapOf(event.matchId to 2L),
                            pendingEvents = listOf(event),
                        ),
                    ),
                )
                failing.set(true)
                detaching
            } finally {
                release.complete(Unit)
                blocker.join()
            }

            assertFalse(detaching.await())
            assertEquals(1, failures.get(), "the injected failure did not come from the last write")
            assertTrue(database.awaitClosed(Duration.INFINITE), "the database did not close after the failed last write")
            assertTrue(withDatabase(path) { it.readPending(event.matchId.toString()).isEmpty() }, "the failed last write reached the database")
        } finally {
            release.complete(Unit)
            withContext(NonCancellable) { writer.detach() }
        }
    }

    /**
     * 背景 writer 把一批事件提交到資料庫之後、確認之前結束 session：確認不生效，事件留在權威待寫佇列。
     * 下一個 session 重送同一筆事件並確認，資料庫裡只有一筆。
     */
    @Test
    fun `a batch whose session is released before acknowledgement stays pending until the next session`() = runBlocking<Unit> {
        val store = AuthoritativeStateStore()
        val writer = writer(store)
        val reached = CompletableDeferred<Uuid>()
        val release = CountDownLatch(1)
        writer.beforeEventAcknowledgement = { sessionId ->
            if (reached.complete(sessionId)) release.await()
        }
        val workerField = HistoryOutboxWriter::class.java.getDeclaredField("worker").apply { isAccessible = true }
        val path = createTempDirectory("history-late-ack-").resolve("history.sqlite")
        val event = event()
        try {
            assertTrue(writer.attach(path))
            val oldSession = writer.currentSessionId
            val oldWorker = workerField.get(writer) as Job
            store.load(AuthoritativeStateSnapshot(historyRecordingState = HistoryRecordingState(nextSequenceByMatchId = mapOf(event.matchId to 2L), pendingEvents = listOf(event))))
            assertEquals(oldSession, reached.await())
            writer.releaseSession()
            release.countDown()
            oldWorker.join()

            assertEquals(listOf(event), store.snapshot().historyRecordingState.pendingEvents)

            assertTrue(writer.attach(path))
            while (store.snapshot().historyRecordingState.pendingEvents.isNotEmpty()) delay(10.milliseconds)
            val written = openHistory(path)
            try {
                assertEquals(listOf(event.sequence), written.readPending(event.matchId.toString()).map { it.sequence })
            } finally {
                written.close()
            }
        } finally {
            release.countDown()
            writer.detach()
        }
    }

    /**
     * 背景 writer 提交一批事件後、確認之前，detach 接管了同一個 session：背景 writer 的確認不生效，
     * 由 detach 的最後寫入重送同一批並確認。
     */
    @Test
    fun `a background acknowledgement after detach takes over is left to the last write`() = runBlocking<Unit> {
        val store = AuthoritativeStateStore()
        val writer = writer(store)
        val reached = CompletableDeferred<Uuid>()
        val release = CountDownLatch(1)
        val acknowledgements = AtomicInteger()
        writer.beforeEventAcknowledgement = { sessionId ->
            acknowledgements.incrementAndGet()
            if (reached.complete(sessionId)) release.await()
        }
        val path = createTempDirectory("history-detach-takeover-").resolve("history.sqlite")
        val event = event()
        try {
            assertTrue(writer.attach(path))
            store.load(AuthoritativeStateSnapshot(historyRecordingState = HistoryRecordingState(nextSequenceByMatchId = mapOf(event.matchId to 2L), pendingEvents = listOf(event))))
            reached.await()
            val detaching = async(Dispatchers.Default) { writer.detach() }
            // detach 一開始就接管 session，接著等背景 writer 結束。
            while (writer.currentSessionId != null) delay(10.milliseconds)
            release.countDown()

            assertTrue(detaching.await())
            assertEquals(2, acknowledgements.get(), "The last write must resend the batch the background writer could not acknowledge")
            assertTrue(store.snapshot().historyRecordingState.pendingEvents.isEmpty())
        } finally {
            release.countDown()
            writer.detach()
        }
    }

    /** 背景維護的同步在 detach 接管之後才確認：確認被拒絕，不留下同步紀錄，detach 的最後寫入會重新同步。 */
    @Test
    fun `a synchronization rejected after detach takes over is redone by the last write`() = runBlocking<Unit> {
        assertLastWriteResynchronizes(cancelWhileWaitingForStore = false)
    }

    /** 背景維護的同步在等權威狀態的鎖時被 detach 取消：不留下同步紀錄，detach 的最後寫入會重新同步。 */
    @Test
    fun `a synchronization cancelled while waiting for the store is redone by the last write`() = runBlocking<Unit> {
        assertLastWriteResynchronizes(cancelWhileWaitingForStore = true)
    }

    /**
     * 讓背景維護的同步在 detach 接管時中斷，檢查 detach 的最後寫入重新同步。
     *
     * - 接上後先等背景 writer 第一輪的維護與寫入前同步完成，寫入前的同步記下和目前狀態相同的同步紀錄。
     * - 換一個保留政策觸發下一輪維護，停在這次維護的同步開頭。停點在新政策發布前就啟用，背景 writer 不會在啟用前跑過這次維護。
     * - 依 [cancelWhileWaitingForStore]，同步不是在 detach 接管後才放行、確認被拒絕，就是先占住權威狀態的鎖再放行，
     *   讓同步停在等鎖時被 detach 取消，背景 writer 結束後才放開鎖。
     * - 背景 writer 只用一條 I/O 執行緒。放行後排進同一條執行緒的空工作執行時，背景 writer 已經讓出執行緒，
     *   也就是停在權威狀態的鎖前，detach 才開始。
     *
     * @param cancelWhileWaitingForStore 同步是否在等權威狀態的鎖時被取消。
     */
    private suspend fun assertLastWriteResynchronizes(cancelWhileWaitingForStore: Boolean) = coroutineScope {
        val store = AuthoritativeStateStore()
        val coordinator = HistoryRetentionCoordinator(historySettings().retention)
        val io = Executors.newSingleThreadExecutor().asCoroutineDispatcher()
        val writer = writer(store, retentionCoordinator = coordinator, io = io)
        val synchronizations = CopyOnWriteArrayList<Uuid?>()
        val armed = AtomicBoolean(false)
        val reached = CompletableDeferred<Unit>()
        val release = CountDownLatch(1)
        writer.beforeRecordingSynchronization = {
            synchronizations += writer.currentSessionId
            if (armed.get() && reached.complete(Unit)) release.await()
        }
        val workerField = HistoryOutboxWriter::class.java.getDeclaredField("worker").apply { isAccessible = true }
        val storeRelease = CompletableDeferred<Unit>()
        val path = createTempDirectory("history-detach-sync-").resolve("history.sqlite")
        try {
            assertTrue(writer.attach(path))
            // 啟動對帳、第一輪維護、第一輪寫入前各同步一次。
            while (synchronizations.size < 3) delay(10.milliseconds)
            val policy = historySettings().retention
            coordinator.apply(policy.copy(maxMatches = policy.maxMatches + 1)) {
                armed.set(true)
                true
            }
            reached.await()
            val blocked = synchronizations.size
            val detaching = if (cancelWhileWaitingForStore) {
                val holding = CompletableDeferred<Unit>()
                launch(Dispatchers.Default) {
                    store.update { state ->
                        holding.complete(Unit)
                        storeRelease.await()
                        AuthoritativeStateUpdate(state, Unit)
                    }
                }
                holding.await()
                release.countDown()
                // 背景 writer 從停點到權威狀態的鎖之間沒有其他暫停點，讓出執行緒時就是在等鎖。
                withContext(io) {}
                val detaching = async(Dispatchers.Default) { writer.detach() }
                // detach 取消並等到背景 writer 結束之後才放開權威狀態的鎖。
                while (writer.currentSessionId != null || workerField.get(writer) != null) delay(10.milliseconds)
                storeRelease.complete(Unit)
                detaching
            } else {
                val detaching = async(Dispatchers.Default) { writer.detach() }
                while (writer.currentSessionId != null) delay(10.milliseconds)
                release.countDown()
                detaching
            }

            assertTrue(detaching.await())
            assertEquals(blocked + 1, synchronizations.size, "The last write must synchronize again: $synchronizations")
            assertNull(synchronizations.last(), "The last synchronization must come from detach")
        } finally {
            release.countDown()
            storeRelease.complete(Unit)
            writer.detach()
            io.close()
        }
    }

    /**
     * 新 session 第一次開庫失敗時，狀態只顯示這次的開庫錯誤，不顯示前一個 session 留下的封存錯誤與已知缺口；
     * 之後重新連線成功時，前一個 session 的封存錯誤已重設。
     */
    @Test
    fun `reconnecting after a failed first open resets the previous session's archive state`() = runBlocking<Unit> {
        val store = AuthoritativeStateStore()
        val writer = writer(store)
        val directory = createTempDirectory("history-archive-reset-")
        val path = directory.resolve("history.sqlite")
        assertTrue(writer.attach(path))
        awaitSynchronized(writer, store)
        leavePreviousSessionDiagnostics(writer)
        writer.detach()

        // 先在資料庫的位置放一個目錄擋住第一次開庫，移除之後同一個位置就能開啟。
        val nextPath = directory.resolve("next-history.sqlite").createDirectories()
        assertFalse(writer.attach(nextPath))
        val failed = writer.status()
        assertFalse(failed.databaseConnected)
        assertEquals(0, failed.knownGapCount)
        assertNotNull(failed.lastError)
        assertNotEquals(PREVIOUS_ARCHIVE_ERROR, failed.lastError)
        nextPath.deleteExisting()
        try {
            assertEquals(HistoryRetryResult.Reconnected, writer.retry(nextPath))
            assertTrue(writer.status().databaseConnected)
            assertNull(writer.status().lastError)
        } finally {
            writer.detach()
        }
    }

    /**
     * 同步取得要寫入的權威狀態之後才停止記錄的對局，在下一次寫入前的同步就寫進資料庫，不必等下一輪維護：
     * - 下一次同步取得的權威狀態帶有新的停止原因與最早缺口，資料庫寫入同樣的值。
     * - 確認本身改變權威狀態時，背景 writer 再同步一次；之後幾輪空閒的寫入不再同步。
     */
    @Test
    fun `a recording stop made after the sync samples the state is written by the next sync`() = runBlocking<Unit> {
        val ended = Uuid.random()
        val trigger = Game(FakeTableStateFactory.create(), GameFlowConfig())
        val stoppedLater = Game(FakeTableStateFactory.create(), GameFlowConfig())
        val store = recordingStore(trigger, stoppedLater, stoppedDecisions = mapOf(ended to HistoryRecordingDecision.STOPPED_CONFIG_DISABLED))
        val stages = CopyOnWriteArrayList<HistoryWriterStage>()
        val writer = writer(store, observer = stageRecorder(stages))
        val synchronizations = AtomicInteger()
        writer.beforeRecordingSynchronization = { synchronizations.incrementAndGet() }
        val afterSample = runAfterNextRecordingSample(writer)
        val path = createTempDirectory("history-stop-after-sample-").resolve("history.sqlite")
        try {
            assertTrue(writer.attach(path))
            // 已結束場次的停止診斷寫入後由確認移除；確認改變了權威狀態，背景 writer 再同步一次後停下。
            awaitSynchronized(writer, store)
            assertTrue(ended !in store.snapshot().historyRecordingState.decisionsByMatchId)
            assertEquals(PARTIAL_CONFIG_DISABLED, withDatabase(path) { it.readRecordingStops()[ended.toString()] })

            val sampled = CompletableDeferred<Unit>()
            val resampled = CompletableDeferred<HistoryRecordingState>()
            afterSample.set {
                store.stopHistoryRecording(stoppedLater.matchId)
                afterSample.set { resampled.complete(store.snapshot().historyRecordingState) }
                sampled.complete(Unit)
            }
            store.stopHistoryRecording(trigger.matchId)
            sampled.await()

            val next = resampled.await()
            assertEquals(HistoryRecordingDecision.STOPPED_EXTERNALLY_MODIFIED, next.decisionsByMatchId[stoppedLater.matchId])
            val firstMissing = checkNotNull(next.firstMissingSequenceByMatchId[stoppedLater.matchId])
            val id = stoppedLater.matchId.toString()
            while (withDatabase(path) { id !in it.readRecordingStops() || id !in it.readGaps() }) delay(10.milliseconds)
            assertEquals(PARTIAL_EXTERNALLY_MODIFIED, withDatabase(path) { it.readRecordingStops()[id] })
            assertEquals(firstMissing, withDatabase(path) { it.readGaps()[id] })
            awaitSynchronized(writer, store)
            assertNoFurtherSynchronization(writer, stages, synchronizations)
        } finally {
            writer.detach()
        }
    }

    /**
     * 載入較舊的世界存檔後，已有 Replay 的場次在同步取樣之後又停止記錄並結束，以資料庫為準：
     * - 資料庫已有不同終點的場次，資料庫的終點不變；資料庫還沒有終點的場次補寫存檔中的終點。
     * - 兩場都不寫入停止原因與缺口，存檔中的終點、停止原因、缺口與序號都在之後的同步確認移除。
     * - 寫入不中斷，兩場都收斂之後才停止記錄的其他場次照常寫入停止原因。
     */
    @Test
    fun `a match ending again after its replay was saved keeps the database version`() = runBlocking<Unit> {
        val trigger = Game(FakeTableStateFactory.create(), GameFlowConfig())
        val conflicting = Game(FakeTableStateFactory.create(), GameFlowConfig())
        val unended = Game(FakeTableStateFactory.create(), GameFlowConfig())
        val later = Game(FakeTableStateFactory.create(), GameFlowConfig())
        val store = recordingStore(trigger, conflicting, unended, later)
        val writer = writer(store)
        val afterSample = runAfterNextRecordingSample(writer)
        val path = createTempDirectory("history-ended-after-replay-").resolve("history.sqlite")
        val conflictingId = conflicting.matchId.toString()
        val unendedId = unended.matchId.toString()
        val saved = HistoryTerminalRecord(conflictingId, conflicting.id.toString(), endedAtEpochMillis = 1L, completed = true)
        try {
            assertTrue(writer.attach(path))
            awaitSynchronized(writer, store)
            insertStoredReplay(path = path, matchId = conflictingId, json = "{}")
            insertStoredReplay(path = path, matchId = unendedId, json = "{}")
            insertStoredTerminal(path = path, terminal = saved)

            val unendedTerminalAfterSample = CompletableDeferred<HistoryRecordingTerminal>()
            afterSample.set {
                listOf(conflicting, unended).forEach { game ->
                    store.stopHistoryRecording(game.matchId)
                    store.update { state -> AuthoritativeStateUpdate(state.copy(games = state.games - game.id), Unit) }
                }
                unendedTerminalAfterSample.complete(checkNotNull(store.snapshot().historyRecordingState.terminalByMatchId[unended.matchId]))
            }
            store.stopHistoryRecording(trigger.matchId)
            val unendedTerminal = unendedTerminalAfterSample.await()
            awaitSynchronized(writer, store)

            val recording = store.snapshot().historyRecordingState
            listOf(conflicting.matchId, unended.matchId).forEach { matchId ->
                assertTrue(matchId !in recording.decisionsByMatchId)
                assertTrue(matchId !in recording.terminalByMatchId)
                assertTrue(matchId !in recording.firstMissingSequenceByMatchId)
                assertTrue(matchId !in recording.nextSequenceByMatchId)
            }
            val expectedTerminals = mapOf(
                conflictingId to listOf(saved),
                unendedId to listOf(HistoryTerminalRecord(unendedId, unended.id.toString(), unendedTerminal.endedAtEpochMillis, unendedTerminal.completed)),
            )
            assertEquals(expectedTerminals, withDatabase(path) { it.readTerminals(listOf(conflictingId, unendedId)) })
            withDatabase(path) { database ->
                assertTrue(database.readRecordingStops().keys.none { it == conflictingId || it == unendedId })
                assertTrue(database.readGaps().keys.none { it == conflictingId || it == unendedId })
            }
            assertTrue(store.isHistoryStorageAvailable)
            assertNull(writer.lastError)

            store.stopHistoryRecording(later.matchId)
            val laterId = later.matchId.toString()
            while (withDatabase(path) { it.readRecordingStops()[laterId] != PARTIAL_EXTERNALLY_MODIFIED }) delay(10.milliseconds)
        } finally {
            writer.detach()
        }
    }

    /**
     * 載入較舊的世界存檔後，已有 Replay 的場次在存檔中還有待寫事件或只剩缺口，以資料庫為準：
     * - 待寫事件不寫入，資料庫中同鍵的事件不變，存檔中的事件確認移除。
     * - 只剩缺口的場次不寫入缺口，存檔中的缺口確認移除。
     * - 其他場次的事件照常寫入。
     */
    @Test
    fun `pending events and gaps of a match whose replay was saved are dropped`() = runBlocking<Unit> {
        val superseded = event()
        val other = event()
        val gapOnly = Uuid.random()
        val path = createTempDirectory("history-pending-after-replay-").resolve("history.sqlite")
        val stored = PendingHistoryRecord(
            matchId = superseded.matchId.toString(),
            sequence = superseded.sequence,
            roundNumber = superseded.roundNumber,
            occurredAtEpochMillis = superseded.occurredAtEpochMillis + 1L,
            payloadVersion = 1,
            payload = "{}",
        )
        withDatabase(path) { it.appendPending(stored) }
        insertStoredReplay(path = path, matchId = superseded.matchId.toString(), json = "{}")
        insertStoredReplay(path = path, matchId = gapOnly.toString(), json = "{}")
        val store = AuthoritativeStateStore()
        store.load(
            state = AuthoritativeStateSnapshot(
                historyRecordingState = HistoryRecordingState(
                    pendingEvents = listOf(superseded, other),
                    nextSequenceByMatchId = mapOf(superseded.matchId to 2L, other.matchId to 2L),
                    firstMissingSequenceByMatchId = mapOf(gapOnly to 3L),
                ),
            ),
        )
        val writer = writer(store)
        try {
            assertTrue(writer.attach(path))
            awaitSynchronized(writer, store)

            val recording = store.snapshot().historyRecordingState
            assertTrue(recording.pendingEvents.isEmpty())
            assertTrue(gapOnly !in recording.firstMissingSequenceByMatchId)
            assertTrue(superseded.matchId !in recording.nextSequenceByMatchId)
            withDatabase(path) { database ->
                assertEquals(listOf(stored), database.readPending(superseded.matchId.toString()))
                assertEquals(1, database.readPending(other.matchId.toString()).size)
                assertTrue(gapOnly.toString() !in database.readGaps())
            }
            assertTrue(store.isHistoryStorageAvailable)
            assertNull(writer.lastError)
        } finally {
            writer.detach()
        }
    }

    /**
     * 狀態查詢不顯示前一個 session 的封存錯誤與已知缺口：
     * - 沒有 session 時不顯示。
     * - 下一個 session 已發布、第一次啟動對帳還在等保留政策的鎖時不顯示。
     * - 第一次啟動對帳完成後顯示新 session 自己的狀態，之後新 session 自己的缺口與封存錯誤照常顯示。
     */
    @Test
    fun `status hides the previous session's diagnostics until the next session finishes its first reconciliation`() = runBlocking<Unit> {
        val coordinator = HistoryRetentionCoordinator(historySettings().retention)
        val store = AuthoritativeStateStore()
        val writer = writer(store, retentionCoordinator = coordinator)
        val directory = createTempDirectory("history-status-handover-")
        val release = CompletableDeferred<Unit>()
        try {
            assertTrue(writer.attach(directory.resolve("first.sqlite")))
            awaitSynchronized(writer, store)
            leavePreviousSessionDiagnostics(writer)
            val previous = writer.status()
            assertEquals(1, previous.knownGapCount)
            assertEquals(PREVIOUS_ARCHIVE_ERROR, previous.lastError)
            writer.detach()
            assertDisconnectedWithoutDiagnostics(writer.status())

            val holding = CompletableDeferred<Unit>()
            val holder = launch(Dispatchers.Default) {
                coordinator.apply(historySettings().retention) {
                    holding.complete(Unit)
                    release.await()
                    false
                }
            }
            holding.await()
            val attaching = async(Dispatchers.Default) { writer.attach(directory.resolve("second.sqlite")) }
            while (writer.currentSessionId == null) delay(10.milliseconds)
            assertDisconnectedWithoutDiagnostics(writer.status())
            release.complete(Unit)

            assertTrue(attaching.await())
            holder.join()
            val next = writer.status()
            assertTrue(next.databaseConnected)
            assertEquals(0, next.knownGapCount)
            assertNull(next.lastError)
            awaitSynchronized(writer, store)
            leavePreviousSessionDiagnostics(writer)
            val own = writer.status()
            assertEquals(1, own.knownGapCount)
            assertEquals(PREVIOUS_ARCHIVE_ERROR, own.lastError)
        } finally {
            release.complete(Unit)
            writer.detach()
        }
    }

    /**
     * 狀態查詢讀取期間發生交接、權威缺口也跟著增加時，不混用兩邊的資料：
     * - 只橫跨一次交接時重讀，回報交接後的狀態與交接後的權威缺口。
     * - 兩次讀取都橫跨交接時只回權威存檔本身的摘要，不帶任何 session 的連線、缺口或錯誤，權威缺口是最後一次讀到的。
     */
    @Test
    fun `status sampled across a session handover never mixes sessions`() = runBlocking<Unit> {
        val missing = Uuid.random()
        val first = Game(FakeTableStateFactory.create(), GameFlowConfig())
        val second = Game(FakeTableStateFactory.create(), GameFlowConfig())
        val store = recordingStore(first, second)
        store.update { state ->
            val recording = state.historyRecordingState
            AuthoritativeStateUpdate(
                state = state.copy(
                    historyRecordingState = recording.copy(
                        nextSequenceByMatchId = recording.nextSequenceByMatchId + (missing to 3L),
                        firstMissingSequenceByMatchId = recording.firstMissingSequenceByMatchId + (missing to 2L),
                    ),
                ),
                result = Unit,
            )
        }
        val writer = writer(store)
        val handovers = ConcurrentLinkedQueue<suspend () -> Unit>()
        writer.afterStatusSample = { handovers.poll()?.let { handover -> runBlocking { handover() } } }
        val directory = createTempDirectory("history-status-sample-")
        try {
            assertTrue(writer.attach(directory.resolve("first.sqlite")))
            awaitSynchronized(writer, store)
            leavePreviousSessionDiagnostics(writer)
            handovers += {
                writer.detach()
                store.stopHistoryRecording(first.matchId)
            }
            val retried = writer.status()
            assertTrue(handovers.isEmpty())
            assertFalse(retried.databaseConnected)
            assertEquals(2, retried.knownGapCount)
            assertNull(retried.lastError)

            assertTrue(writer.attach(directory.resolve("second.sqlite")))
            awaitSynchronized(writer, store)
            leavePreviousSessionDiagnostics(writer)
            handovers += { writer.detach() }
            handovers += {
                assertTrue(writer.attach(directory.resolve("third.sqlite")))
                store.stopHistoryRecording(second.matchId)
            }
            val summary = writer.status()
            assertTrue(handovers.isEmpty())
            assertFalse(summary.databaseConnected)
            assertEquals(3, summary.knownGapCount)
            assertNull(summary.lastError)
        } finally {
            writer.detach()
        }
    }

    /** 結束 session 只取消進行中的那一次管理操作，發起操作的呼叫端仍在執行，可以繼續做其他事。 */
    @Test
    fun `releasing a session cancels only the running management operation`() = runBlocking<Unit> {
        val coordinator = HistoryRetentionCoordinator(historySettings().retention)
        val writer = writer(AuthoritativeStateStore(), retentionCoordinator = coordinator)
        val path = createTempDirectory("history-management-cancel-").resolve("history.sqlite")
        assertTrue(writer.attach(path))
        val sessionId = checkNotNull(writer.currentSessionId)
        val managementField = HistoryOutboxWriter::class.java.getDeclaredField("managementJob").apply { isAccessible = true }
        val holding = CompletableDeferred<Unit>()
        val release = CompletableDeferred<Unit>()
        val holder = launch(Dispatchers.Default) {
            coordinator.apply(historySettings().retention) {
                holding.complete(Unit)
                release.await()
                true
            }
        }
        try {
            holding.await()
            val caller = async(Dispatchers.Default) {
                val outcome = runCatching { writer.beginGeneration(Game(FakeTableStateFactory.create(), GameFlowConfig()), sessionId) }
                outcome.exceptionOrNull() to coroutineContext.job.isActive
            }
            while (managementField.get(writer) == null) delay(10.milliseconds)
            writer.releaseSession()

            val (failure, callerActive) = caller.await()
            assertTrue(failure is CancellationException, "The management operation must be cancelled")
            assertTrue(callerActive, "The caller must keep running after its operation is cancelled")
        } finally {
            release.complete(Unit)
            holder.join()
            writer.detach()
        }
    }

    /**
     * 管理指令的統計讀完時 session 已被撤銷、下一個 session 正在接上：
     * - 舊 session 的要求回覆 session 已變更，新 session 的要求回覆忙碌，不帶任何統計快取。
     * - 舊統計不寫進快取，也不認領啟動摘要，新 session 第一次統計時兩者都還是空的。
     * - 舊工作離開後，新 session 照常發布自己的統計。
     */
    @Test
    fun `management statistics of a released session stay out of the next session`() = runBlocking<Unit> {
        val writer = writer(AuthoritativeStateStore())
        val directory = createTempDirectory("history-management-statistics-")
        val reached = CountDownLatch(1)
        val release = CountDownLatch(1)
        val nextSessionView = CompletableDeferred<List<Any?>>()
        try {
            assertTrue(writer.attach(directory.resolve("first.sqlite")))
            val previous = checkNotNull(writer.currentSessionId)
            assertNotNull(writerField("cachedStorageSnapshot").get(writer))
            stopBackgroundWriter(writer)
            writer.afterStatisticsRead = { sessionId ->
                if (sessionId == previous) {
                    reached.countDown()
                    release.await()
                } else {
                    nextSessionView.complete(
                        value = listOf("cachedStorageSnapshot", "startupStorageLogged", "attemptedStoragePolicy", "storageRefreshMark").map { writerField(it).get(writer) },
                    )
                }
            }
            val stale = async(Dispatchers.Default) { runCatching { writer.storage(previous) } }
            reached.await()
            writer.releaseSession()
            val attaching = async(Dispatchers.Default) { writer.attach(directory.resolve("second.sqlite")) }
            val next = awaitNextSession(writer, previous)
            assertEquals(HistoryManagementResult.SessionChanged, writer.storage(previous))
            assertEquals(HistoryManagementResult.Busy(cachedSnapshot = null), writer.storage(next))
            // 上面兩次要求都經過發布鎖，接上時的清除已完成；舊操作仍佔著保留政策，新 session 的統計還不能開始。
            val handoverMark = writerField("storageRefreshMark").get(writer)
            release.countDown()

            assertRejectedForReleasedSession(stale.await())
            val view = nextSessionView.await()
            assertEquals(listOf(null, false, null), view.take(3))
            // 時間來源凍結時新的時間點與舊的相等，所以比對是不是同一個物件。
            assertSame(handoverMark, view[3], "The stale statistics must not replace the refresh mark")
            assertTrue(attaching.await())
            assertNotNull(writerField("cachedStorageSnapshot").get(writer))
            assertEquals(true, writerField("startupStorageLogged").get(writer))
            val refreshed = writer.storage(next)
            assertTrue(refreshed is HistoryManagementResult.Success<*> && refreshed.sessionId == next)
        } finally {
            release.countDown()
            writer.detach()
        }
    }

    /** 背景 writer 的週期統計讀完時 session 已被撤銷、下一個 session 已發布：舊統計不寫進快取，也不認領新 session 的啟動摘要。 */
    @Test
    fun `background statistics of a released session stay out of the next session`() = runBlocking<Unit> {
        val writer = writer(AuthoritativeStateStore())
        val directory = createTempDirectory("history-background-statistics-")
        val reads = AtomicInteger()
        val reached = CountDownLatch(1)
        val release = CountDownLatch(1)
        val nextSessionView = CompletableDeferred<List<Any?>>()
        val first = AtomicReference<Uuid?>(null)
        // 第一個 session 的第一次統計是接上時的啟動統計，第二次是背景 writer 第一輪維護後的統計。
        writer.afterStatisticsRead = { sessionId ->
            first.compareAndSet(null, sessionId)
            if (sessionId == first.get()) {
                if (reads.incrementAndGet() == 2) {
                    reached.countDown()
                    release.await()
                }
            } else {
                nextSessionView.complete(value = listOf("cachedStorageSnapshot", "startupStorageLogged").map { writerField(it).get(writer) })
            }
        }
        try {
            assertTrue(writer.attach(directory.resolve("first.sqlite")))
            val previous = checkNotNull(writer.currentSessionId)
            reached.await()
            writer.releaseSession()
            val attaching = async(Dispatchers.Default) { writer.attach(directory.resolve("second.sqlite")) }
            awaitNextSession(writer, previous)
            release.countDown()

            assertEquals(listOf(null, false), nextSessionView.await())
            assertTrue(attaching.await())
        } finally {
            release.countDown()
            writer.detach()
        }
    }

    /** 啟動對帳的統計讀完時 session 已被撤銷：接上失敗，統計快取與啟動摘要都不留下，下一個 session 照常認領自己的啟動摘要。 */
    @Test
    fun `startup statistics of a released session are not published`() = runBlocking<Unit> {
        val writer = writer(AuthoritativeStateStore())
        val directory = createTempDirectory("history-startup-statistics-")
        val reached = CountDownLatch(1)
        val release = CountDownLatch(1)
        val armed = AtomicBoolean(true)
        writer.afterStatisticsRead = {
            if (armed.getAndSet(false)) {
                reached.countDown()
                release.await()
            }
        }
        try {
            val attaching = async(Dispatchers.Default) { writer.attach(directory.resolve("first.sqlite")) }
            reached.await()
            writer.releaseSession()
            release.countDown()

            assertFalse(attaching.await())
            assertNull(writerField("cachedStorageSnapshot").get(writer))
            assertEquals(false, writerField("startupStorageLogged").get(writer))
            assertTrue(writer.attach(directory.resolve("second.sqlite")))
            assertNotNull(writerField("cachedStorageSnapshot").get(writer))
            assertEquals(true, writerField("startupStorageLogged").get(writer))
        } finally {
            release.countDown()
            writer.detach()
        }
    }

    /**
     * 手動清理結果發布前 session 已被撤銷、下一個 session 已發布：舊結果超過磁碟上限也不改變磁碟上限的暫停狀態，
     * 下一個 session 第一次更新時看到的仍是撤銷前的狀態。
     */
    @Test
    fun `a cleanup result of a released session leaves the disk limit state alone`() = runBlocking<Unit> {
        val coordinator = HistoryRetentionCoordinator(historySettings().retention)
        val writer = writer(AuthoritativeStateStore(), retentionCoordinator = coordinator)
        val directory = createTempDirectory("history-disk-limit-")
        val tracker = writerField("diskLimitTracker").get(writer)
        val trackerSession = HistoryDiskLimitTracker::class.java.getDeclaredField("sessionId").apply { isAccessible = true }
        val trackerPaused = HistoryDiskLimitTracker::class.java.getDeclaredField("paused").apply { isAccessible = true }
        val reached = CountDownLatch(1)
        val release = CountDownLatch(1)
        val nextSessionView = CompletableDeferred<Pair<Any?, Any?>>()
        try {
            assertTrue(writer.attach(directory.resolve("first.sqlite")))
            val previous = checkNotNull(writer.currentSessionId)
            stopBackgroundWriter(writer)
            assertEquals(previous to false, trackerSession.get(tracker) to trackerPaused.get(tracker))
            coordinator.apply(historySettings().retention.copy(maxDiskBytes = 1))
            writer.beforeDiskLimitPublish = { sessionId ->
                if (sessionId == previous) {
                    reached.countDown()
                    release.await()
                } else {
                    nextSessionView.complete(trackerSession.get(tracker) to trackerPaused.get(tracker))
                }
            }
            val stale = async(Dispatchers.Default) { runCatching { writer.runCleanup(previous) } }
            reached.await()
            writer.releaseSession()
            val attaching = async(Dispatchers.Default) { writer.attach(directory.resolve("second.sqlite")) }
            awaitNextSession(writer, previous)
            release.countDown()

            assertRejectedForReleasedSession(stale.await())
            assertEquals(previous to false, nextSessionView.await())
            assertTrue(attaching.await())
        } finally {
            release.countDown()
            writer.detach()
        }
    }

    /** detach 接管後、最後寫入還在等保留政策的鎖時，沒有 session 的管理要求回覆未連線，不帶已接管 session 的統計快取。 */
    @Test
    fun `management requests after detach takes over carry no statistics`() = runBlocking<Unit> {
        val coordinator = HistoryRetentionCoordinator(historySettings().retention)
        val writer = writer(AuthoritativeStateStore(), retentionCoordinator = coordinator)
        assertTrue(writer.attach(createTempDirectory("history-detach-statistics-").resolve("history.sqlite")))
        assertNotNull(writerField("cachedStorageSnapshot").get(writer))
        val holding = CompletableDeferred<Unit>()
        val release = CompletableDeferred<Unit>()
        val holder = launch(Dispatchers.Default) {
            coordinator.apply(historySettings().retention) {
                holding.complete(Unit)
                release.await()
                true
            }
        }
        try {
            holding.await()
            val detaching = async(Dispatchers.Default) { writer.detach() }
            while (writer.currentSessionId != null) delay(10.milliseconds)

            assertEquals(HistoryManagementResult.Disconnected(cachedSnapshot = null), writer.storage())
            assertNull(writerField("cachedStorageSnapshot").get(writer))
            release.complete(Unit)
            detaching.await()
        } finally {
            release.complete(Unit)
            holder.join()
            writer.detach()
        }
    }

    /** 管理工作在 session 被撤銷後才失敗：回覆 session 已變更而不是失敗，錯誤也不留到下一個 session 的狀態。 */
    @Test
    fun `a management failure after a handover is not reported to the next session`() = runBlocking<Unit> {
        val writer = writer(AuthoritativeStateStore())
        val directory = createTempDirectory("history-management-failure-")
        val reached = CountDownLatch(1)
        val release = CountDownLatch(1)
        try {
            assertTrue(writer.attach(directory.resolve("first.sqlite")))
            val previous = checkNotNull(writer.currentSessionId)
            stopBackgroundWriter(writer)
            writer.afterStatisticsRead = { sessionId ->
                if (sessionId == previous) {
                    reached.countDown()
                    release.await()
                    error(PREVIOUS_ARCHIVE_ERROR)
                }
            }
            val stale = async(Dispatchers.Default) { writer.storage(previous) }
            reached.await()
            writer.releaseSession()
            val attaching = async(Dispatchers.Default) { writer.attach(directory.resolve("second.sqlite")) }
            awaitNextSession(writer, previous)
            release.countDown()

            assertEquals(HistoryManagementResult.SessionChanged, stale.await())
            assertTrue(attaching.await())
            assertNull(writer.status().lastError)
        } finally {
            release.countDown()
            writer.detach()
        }
    }

    /**
     * 寫入觀察留下的事件：背景寫入只寫其他事件，留下的事件留在待寫佇列；detach 的最後寫入照常寫入它，並回報提交的那一批。
     */
    @OptIn(MahjongCraftPlatformApi::class)
    @Test
    fun `events held from background writes are written by the last write`() = runBlocking<Unit> {
        val store = AuthoritativeStateStore()
        val writer = writer(store)
        val first = event()
        val held = first.copy(sequence = 2L, transactionFirstSequence = 2L)
        val firstSeen = AtomicBoolean()
        val firstAcknowledged = CompletableDeferred<Unit>()
        val committed = CopyOnWriteArrayList<HistoryOutboxEvent>()
        writer.writeProbe = object : HistoryWriteProbe {
            override fun heldFromBackgroundWrite(candidates: List<HistoryOutboxEvent>): Set<HistoryOutboxEvent> {
                // 看過第一筆之後，待寫事件不再有它表示它已寫入並確認；留下的事件是否還在由下面的檢查決定。
                if (first in candidates) {
                    firstSeen.set(true)
                } else if (firstSeen.get()) {
                    firstAcknowledged.complete(Unit)
                }
                return setOf(held)
            }

            override fun onFinalWriteCommitted(events: List<HistoryOutboxEvent>) {
                committed += events
            }
        }
        val path = createTempDirectory("history-probe-hold-").resolve("history.sqlite")
        try {
            assertTrue(writer.attach(path))
            store.load(AuthoritativeStateSnapshot(historyRecordingState = HistoryRecordingState(nextSequenceByMatchId = mapOf(first.matchId to 3L), pendingEvents = listOf(first, held))))
            firstAcknowledged.await()
            assertEquals(listOf(held), store.snapshot().historyRecordingState.pendingEvents)
            assertTrue(committed.isEmpty(), "the background write reported a final write")

            assertTrue(writer.detach())

            assertEquals(listOf(held), committed.toList())
            assertTrue(store.snapshot().historyRecordingState.pendingEvents.isEmpty())
            val written = openHistory(path)
            try {
                assertEquals(listOf(1L, 2L), written.readPending(first.matchId.toString()).map { it.sequence })
            } finally {
                written.close()
            }
        } finally {
            writer.detach()
        }
    }

    /** 正常 detach 的最後寫入仍會確認：只有最後寫入看得到的事件寫進資料庫，並從權威待寫佇列移除。 */
    @Test
    fun `the last write while detaching acknowledges its batch`() = runBlocking<Unit> {
        val store = AuthoritativeStateStore()
        val coordinator = HistoryRetentionCoordinator(historySettings().retention)
        val writer = writer(store, retentionCoordinator = coordinator)
        val acknowledgedBy = CopyOnWriteArrayList<Uuid>()
        writer.beforeEventAcknowledgement = { sessionId -> acknowledgedBy += sessionId }
        val path = createTempDirectory("history-detach-ack-").resolve("history.sqlite")
        val event = event()

        val (sessionId, detached) = detachWithLastWriteOf(writer, coordinator, store, path, event)

        assertTrue(detached)
        assertEquals(listOf(sessionId), acknowledgedBy.toList())
        assertTrue(store.snapshot().historyRecordingState.pendingEvents.isEmpty())
        val written = openHistory(path)
        try {
            assertEquals(listOf(event.sequence), written.readPending(event.matchId.toString()).map { it.sequence })
        } finally {
            written.close()
        }
    }

    /**
     * detach 的最後寫入提交後、確認前被強制結束 session：確認不生效，事件留在權威待寫佇列，detach 停止繼續寫入。
     * 下一個 session 重送並確認。
     */
    @Test
    fun `releasing during the last write revokes its acknowledgement`() = runBlocking<Unit> {
        val store = AuthoritativeStateStore()
        val coordinator = HistoryRetentionCoordinator(historySettings().retention)
        val writer = writer(store, retentionCoordinator = coordinator)
        val acknowledgedBy = CopyOnWriteArrayList<Uuid>()
        writer.beforeEventAcknowledgement = { sessionId ->
            acknowledgedBy += sessionId
            writer.releaseSession()
        }
        val path = createTempDirectory("history-detach-release-").resolve("history.sqlite")
        val event = event()

        val (sessionId, detached) = detachWithLastWriteOf(writer, coordinator, store, path, event)

        assertTrue(detached)
        assertEquals(listOf(sessionId), acknowledgedBy.toList())
        assertEquals(listOf(event), store.snapshot().historyRecordingState.pendingEvents)
        writer.beforeEventAcknowledgement = {}
        assertTrue(writer.attach(path))
        try {
            while (store.snapshot().historyRecordingState.pendingEvents.isNotEmpty()) delay(10.milliseconds)
        } finally {
            writer.detach()
        }
    }

    /**
     * 讓 [event] 只由 detach 的最後寫入處理：先占住保留政策的鎖並啟動 detach，等背景 writer 結束後才放入事件，再放開鎖。
     *
     * @param writer 尚未接上的 writer。
     * @param coordinator 建立 [writer] 時帶入的保留政策協調器。
     * @param store [writer] 使用的權威狀態。
     * @param path 歷史資料庫位置。
     * @param event 只交給最後寫入的事件。
     * @return 被 detach 的 session 與 detach 的結果。
     */
    private suspend fun detachWithLastWriteOf(
        writer: HistoryOutboxWriter,
        coordinator: HistoryRetentionCoordinator,
        store: AuthoritativeStateStore,
        path: Path,
        event: HistoryOutboxEvent,
    ): Pair<Uuid, Boolean> = coroutineScope {
        assertTrue(writer.attach(path))
        val sessionId = checkNotNull(writer.currentSessionId)
        val workerField = HistoryOutboxWriter::class.java.getDeclaredField("worker").apply { isAccessible = true }
        val holding = CompletableDeferred<Unit>()
        val release = CompletableDeferred<Unit>()
        val blocker = launch {
            coordinator.apply(historySettings().retention) {
                holding.complete(Unit)
                release.await()
                true
            }
        }
        holding.await()
        val detaching = async(Dispatchers.Default) { writer.detach() }
        try {
            while (workerField.get(writer) != null) delay(10.milliseconds)
            store.load(AuthoritativeStateSnapshot(historyRecordingState = HistoryRecordingState(nextSequenceByMatchId = mapOf(event.matchId to 2L), pendingEvents = listOf(event))))
        } finally {
            release.complete(Unit)
        }
        blocker.join()
        sessionId to detaching.await()
    }

    /**
     * 建立已有進行中、記錄中對局的權威狀態。對局還沒產生事件，資料庫也沒有這些對局的事件。
     *
     * @param games 進行中的對局。
     * @param stoppedDecisions 另外放入的已結束場次記錄決策。
     * @return 已載入狀態的權威狀態來源。
     */
    private suspend fun recordingStore(
        vararg games: Game,
        stoppedDecisions: Map<Uuid, HistoryRecordingDecision> = emptyMap(),
    ): AuthoritativeStateStore {
        val store = AuthoritativeStateStore(historyRecordingEnabled = true)
        store.load(
            state = AuthoritativeStateSnapshot(
                games = games.associateBy { it.id },
                historyRecordingState = HistoryRecordingState(
                    nextSequenceByMatchId = games.associate { it.matchId to 1L },
                    decisionsByMatchId = games.associate { it.matchId to HistoryRecordingDecision.RECORDING } + stoppedDecisions,
                ),
            ),
        )
        return store
    }

    /**
     * 讓下一次同步取得要寫入的權威狀態之後，執行一次測試放入的動作。停點在接上 session 之前設定，動作之後再放入。
     *
     * @param writer 受測的 writer。
     * @return 放入動作的位置；動作執行一次後清空。
     */
    private fun runAfterNextRecordingSample(writer: HistoryOutboxWriter): AtomicReference<(suspend () -> Unit)?> {
        val action = AtomicReference<(suspend () -> Unit)?>(null)
        writer.afterRecordingSample = { action.getAndSet(null)?.let { pending -> runBlocking { pending() } } }
        return action
    }

    /**
     * 等背景 writer 寫完待寫事件，並且最近一次同步寫入的權威狀態就是目前的狀態，之後沒有變動就不會再同步。
     *
     * @param writer 受測的 writer。
     * @param store 受測 writer 的權威狀態來源。
     */
    private suspend fun awaitSynchronized(writer: HistoryOutboxWriter, store: AuthoritativeStateStore) {
        val synchronizedField = HistoryOutboxWriter::class.java.getDeclaredField("synchronizedRecording").apply { isAccessible = true }
        while (true) {
            val current = store.snapshot().historyRecordingState
            if (current.pendingEvents.isEmpty() && synchronizedField.get(writer) == current) break
            delay(10.milliseconds)
        }
    }

    /**
     * 在目前 session 留下一個資料庫已知缺口與一個封存錯誤，代表交接後不應再顯示的舊診斷。
     *
     * @param writer 受測的 writer，背景 writer 已同步完畢。
     */
    private fun leavePreviousSessionDiagnostics(writer: HistoryOutboxWriter) {
        HistoryOutboxWriter::class.java.getDeclaredField("knownGaps").apply { isAccessible = true }
            .set(writer, mapOf(Uuid.random().toString() to 1L))
        val archiveService = HistoryOutboxWriter::class.java.getDeclaredField("archiveService").apply { isAccessible = true }.get(writer)
        HistoryArchiveService::class.java.getDeclaredField("lastArchiveError").apply { isAccessible = true }.set(archiveService, PREVIOUS_ARCHIVE_ERROR)
    }

    /**
     * 確認背景 writer 之後再走過三輪寫入機會都沒有再同步。
     *
     * @param writer 受測的 writer。
     * @param stages 受測 writer 的 observer 記下的環節。
     * @param synchronizations 受測 writer 開始同步的次數。
     */
    private suspend fun assertNoFurtherSynchronization(writer: HistoryOutboxWriter, stages: List<HistoryWriterStage>, synchronizations: AtomicInteger) {
        val before = synchronizations.get()
        awaitWorkerRounds(writer, stages, rounds = 3)
        assertEquals(before, synchronizations.get())
    }

    /**
     * 等下一個 session 發布身分。
     *
     * @param writer 受測的 writer。
     * @param previous 已撤銷的 session。
     * @return 下一個 session 的識別碼。
     */
    private suspend fun awaitNextSession(writer: HistoryOutboxWriter, previous: Uuid): Uuid {
        var current = writer.currentSessionId
        while (current == null || current == previous) {
            delay(10.milliseconds)
            current = writer.currentSessionId
        }
        return current
    }

    /**
     * 等背景 writer 從現在起再開始 [rounds] + 1 輪。每一輪在開頭量測磁碟用量，沒有錯誤時下一輪在前一輪的寫入機會之後才開始，
     * 所以前 [rounds] 輪都已走過寫入機會。背景 writer 回報錯誤或結束時測試失敗。
     *
     * @param writer 受測的 writer。
     * @param stages 受測 writer 的 observer 記下的環節。
     * @param rounds 要走過寫入機會的輪數。
     */
    private suspend fun awaitWorkerRounds(writer: HistoryOutboxWriter, stages: List<HistoryWriterStage>, rounds: Int) {
        val worker = writerField("worker").get(writer) as Job
        val start = stages.count { it == HistoryWriterStage.DISK_USAGE }
        awaitWhileWorkerHealthy(writer, worker) { stages.count { it == HistoryWriterStage.DISK_USAGE } < start + rounds + 1 }
    }

    /**
     * [waiting] 成立時持續等待。等待中與結束時，背景 writer 回報錯誤或已經結束都讓測試失敗。
     *
     * @param writer 受測的 writer。
     * @param worker 受測 session 的背景工作。
     * @param waiting 還要繼續等待時為 `true`。
     */
    private suspend fun awaitWhileWorkerHealthy(writer: HistoryOutboxWriter, worker: Job, waiting: suspend () -> Boolean) {
        while (true) {
            check(writer.lastError == null) { "The background writer failed: ${writer.lastError}" }
            check(worker.isActive) { "The background writer stopped" }
            if (!waiting()) return
            delay(10.milliseconds)
        }
    }

    /**
     * 停掉目前 session 的背景 writer，之後只有測試發起的管理操作會走到統計與磁碟上限的停點。
     *
     * @param writer 已接上 session 的 writer。
     */
    private suspend fun stopBackgroundWriter(writer: HistoryOutboxWriter) {
        (writerField("worker").get(writer) as Job).cancelAndJoin()
    }

    /**
     * 撤銷後才完成的管理操作只會回覆 session 已變更，或因撤銷而被取消。
     *
     * @param outcome 舊 session 的管理操作結果。
     */
    private fun assertRejectedForReleasedSession(outcome: Result<HistoryManagementResult<*>>) {
        val failure = outcome.exceptionOrNull()
        if (failure == null) {
            assertEquals(HistoryManagementResult.SessionChanged, outcome.getOrNull())
        } else {
            assertTrue(failure is CancellationException, "Unexpected failure: $failure")
        }
    }

    private fun writerField(name: String) = HistoryOutboxWriter::class.java.getDeclaredField(name).apply { isAccessible = true }

    private fun assertDisconnectedWithoutDiagnostics(status: HistoryWriterStatus) {
        assertFalse(status.databaseConnected)
        assertEquals(0, status.knownGapCount)
        assertNull(status.lastError)
    }

    /**
     * 另外開一個連線操作同一個歷史資料庫，用完就關閉。
     *
     * @param path 歷史資料庫檔案位置。
     * @param block 使用資料庫的操作。
     * @return [block] 傳回的值。
     */
    private suspend fun <T> withDatabase(path: Path, block: suspend (SqliteHistoryStore) -> T): T {
        val database = openHistory(path)
        try {
            return block(database)
        } finally {
            database.close()
        }
    }

    /**
     * 以單一 INSERT 直接寫入一筆終局摘要，用於背景 writer 運作中預先放入資料庫的資料。
     *
     * 單一寫入語句會直接嘗試取得寫入權。遇到暫時的寫入競爭時依連線設定等待，
     * 避免讀取交易升級成寫入時可能立即收到的 `SQLITE_BUSY`。
     *
     * @param path 歷史資料庫檔案位置。
     * @param terminal 要寫入的終局摘要。
     */
    private fun insertStoredTerminal(path: Path, terminal: HistoryTerminalRecord) {
        DriverManager.getConnection("jdbc:sqlite:$path").use { connection ->
            connection.prepareStatement(
                "INSERT INTO history_terminal(match_id, table_id, ended_at_epoch_millis, completed) VALUES (?, ?, ?, ?)",
            ).use { statement ->
                statement.setString(1, terminal.matchId)
                statement.setString(2, terminal.tableId)
                statement.setLong(3, terminal.endedAtEpochMillis)
                statement.setBoolean(4, terminal.completed)
                statement.executeUpdate()
            }
        }
    }

    /**
     * 記錄背景 writer 完成的環節。
     *
     * @param stages 依完成順序加入的環節。
     * @return 只記錄環節、不處理寫入事件數的 observer。
     */
    private fun stageRecorder(stages: MutableList<HistoryWriterStage>): HistoryWriterObserver = object : HistoryWriterObserver {
        override fun onStage(stage: HistoryWriterStage, duration: Duration) {
            stages += stage
        }

        override fun onEventsWritten(count: Int) = Unit
    }

    /**
     * 透過正式 repository 開始一場會產生歷史事件的新對局。
     *
     * @param store 受測的權威歷史來源。
     * @return 已提交的對局。
     */
    private suspend fun startMatch(store: AuthoritativeStateStore): Game {
        val table = FakeTableStateFactory.create()
        componentValidatedGameRepository(store, bundledCoreExtensionRegistries().componentRegistry).updateGame(gameId = table.id, history = { _, _, _ ->
            listOf(HistoryEventDraft(null, HistoryFact.MatchStarted(table, GameFlowConfig(), emptyMap())))
        }) { Game(table, GameFlowConfig()) to Unit }
        return checkNotNull(store.getGame(table.id))
    }

    /**
     * 建立與 production 相同的 mapper、JSON 與 I/O dispatcher 邊界。
     *
     * @param store 受測的權威歷史來源。
     * @param storageSettings 此 session 的有效牌譜設定。
     * @param observer 接收背景工作各環節的 observer。null 時不量測。
     * @param retentionCoordinator 排序保留政策與清理的協調器。
     * @param io 背景 writer 與最後寫入使用的 I/O dispatcher。
     * @return 未附加資料庫的 writer。
     */
    private fun writer(
        store: AuthoritativeStateStore,
        storageSettings: HistoryStorageSettings = historySettings(),
        observer: HistoryWriterObserver? = null,
        retentionCoordinator: HistoryRetentionCoordinator = HistoryRetentionCoordinator(historySettings().retention),
        io: CoroutineDispatcher = Dispatchers.IO,
    ): HistoryOutboxWriter = HistoryOutboxWriter(
        store = store,
        registries = bundledPersistenceRegistries(),
        moduleRegistry = MahjongModuleRegistryImpl(),
        venueDimension = { null },
        presentationNotes = ReplayPresentationNotes.NONE,
        settings = { storageSettings },
        retentionCoordinator = retentionCoordinator,
        log = Slf4jStorageLog,
        dispatchers = object : CoroutineDispatchers {
            override val default: CoroutineDispatcher = Dispatchers.Default
            override val io: CoroutineDispatcher = io
            override val main: CoroutineDispatcher = Dispatchers.Default
            override val aiDecision: CoroutineDispatcher = Dispatchers.Default
            override val aiDecisionParallelism: Int = 1
        },
        observer = observer,
        shutdownFlushTimeout = Duration.INFINITE,
        timeSource = ManualTimeSource(),
    )

    private companion object {
        const val PREVIOUS_ARCHIVE_ERROR = "previous session archive error"
        const val PARTIAL_CONFIG_DISABLED = "PARTIAL_CONFIG_DISABLED"
        const val PARTIAL_EXTERNALLY_MODIFIED = "PARTIAL_EXTERNALLY_MODIFIED"
    }

    /** 不依賴桌況快照的最小可序列化事件。 */
    private fun event(): HistoryOutboxEvent = HistoryOutboxEvent(
        matchId = Uuid.random(),
        venueId = Uuid.random(),
        roundNumber = 1,
        sequence = 1L,
        occurredAtEpochMillis = 100L,
        actorPlayerId = null,
        fact = HistoryFact.ReturnedToRoom,
    )
}
