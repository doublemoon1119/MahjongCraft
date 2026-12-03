package com.doublemoon1119.mahjongcraft.platform.minecraft.mod.server.history

import com.doublemoon1119.mahjongcraft.flow.common.concurrency.CoroutineDispatchers
import com.doublemoon1119.mahjongcraft.flow.common.game.history.HistoryEventDraft
import com.doublemoon1119.mahjongcraft.flow.common.game.history.HistoryFact
import com.doublemoon1119.mahjongcraft.flow.common.game.history.internal.HistoryOutboxEvent
import com.doublemoon1119.mahjongcraft.flow.common.game.history.internal.HistoryRecordingDecision
import com.doublemoon1119.mahjongcraft.flow.common.game.history.internal.HistoryRecordingState
import com.doublemoon1119.mahjongcraft.flow.common.game.history.internal.HistoryRecordingTerminal
import com.doublemoon1119.mahjongcraft.flow.common.game.model.Game
import com.doublemoon1119.mahjongcraft.flow.common.game.model.GameFlowConfig
import com.doublemoon1119.mahjongcraft.flow.persistence.format.history.replay.ReplayPresentationNotes
import com.doublemoon1119.mahjongcraft.flow.server.state.AuthoritativeStateSnapshot
import com.doublemoon1119.mahjongcraft.flow.server.state.AuthoritativeStateStore
import com.doublemoon1119.mahjongcraft.flow.server.state.AuthoritativeStateUpdate
import com.doublemoon1119.mahjongcraft.logic.module.internal.MahjongModuleRegistryImpl
import com.doublemoon1119.mahjongcraft.platform.minecraft.config.MinecraftHistoryConfig
import com.doublemoon1119.mahjongcraft.platform.minecraft.config.MinecraftServerConfig
import com.doublemoon1119.mahjongcraft.platform.minecraft.config.MinecraftServerConfigState
import com.doublemoon1119.mahjongcraft.platform.minecraft.table.TableLocationRegistry
import com.doublemoon1119.mahjongcraft.testing.flow.bundled.bundledPersistenceRegistries
import com.doublemoon1119.mahjongcraft.testing.flow.common.game.repository.componentValidatedGameRepository
import com.doublemoon1119.mahjongcraft.testing.logic.table.FakeTableStateFactory
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.CoroutineDispatcher
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.async
import kotlinx.coroutines.cancelAndJoin
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.delay
import kotlinx.coroutines.job
import kotlinx.coroutines.launch
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.withTimeout
import java.nio.file.Path
import java.sql.DriverManager
import java.sql.SQLException
import java.util.concurrent.CopyOnWriteArrayList
import java.util.concurrent.CountDownLatch
import java.util.concurrent.TimeUnit
import java.util.concurrent.atomic.AtomicBoolean
import java.util.concurrent.atomic.AtomicInteger
import kotlin.io.path.createDirectories
import kotlin.io.path.createTempDirectory
import kotlin.io.path.deleteExisting
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertNull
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
        val config = MinecraftServerConfigState(MinecraftServerConfig(history = MinecraftHistoryConfig(includeInterruptedMatches = true, retention = Duration.ZERO)))
        val writer = writer(store, config)
        try {
            writer.attach(path)
            withTimeout(5.seconds) {
                while (store.snapshot().historyRecordingState.terminalByMatchId.isNotEmpty()) delay(10.milliseconds)
            }
            val recording = store.snapshot().historyRecordingState
            assertTrue(recording.pendingEvents.isEmpty())
            assertTrue(recording.nextSequenceByMatchId.isEmpty())
            val database = SqliteHistoryDatabase.open(path)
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
        val database = SqliteHistoryDatabase.open(path)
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
        val database = SqliteHistoryDatabase.open(path)
        database.recordTerminals(listOf(HistoryTerminalRecord(game.matchId.toString(), game.id.toString(), 100L, false)))
        database.pruneMatches(mapOf(game.matchId.toString() to "EXPIRED"), 101L)
        val writer = writer(store)
        try {
            writer.attach(path)
            delay(50.milliseconds)
            assertEquals(game, store.getGame(game.id))
            assertEquals(listOf(pending), store.snapshot().historyRecordingState.pendingEvents)
            assertEquals(HistoryRecordingDecision.STOPPED_PRUNED, store.snapshot().historyRecordingState.decisionsByMatchId[game.matchId])
            assertTrue(database.readPending(game.matchId.toString()).isEmpty())
        } finally {
            writer.detach()
        }
    }

    /** 容量不足與設定總開關分開回報，未知紀錄超標時不刪除資料。 */
    @Test
    fun `oversized unknown data pauses storage without disabling policy`() = runBlocking<Unit> {
        val path = createTempDirectory("history-capacity-pause-").resolve("history.sqlite")
        val database = SqliteHistoryDatabase.open(path)
        val id = Uuid.random().toString()
        database.appendPending(PendingHistoryRecord(id, 1L, 1, 100L, 1, "x".repeat(2 * 1024 * 1024)))
        val store = AuthoritativeStateStore(historyRecordingEnabled = true)
        val writer = writer(store, MinecraftServerConfigState(MinecraftServerConfig(history = MinecraftHistoryConfig(maxDiskMiB = 1L))))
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
        withTimeout(5.seconds) {
            while (store.snapshot().historyRecordingState.pendingEvents.isNotEmpty()) delay(10.milliseconds)
        }
        writer.detach()

        assertEquals(1, SqliteHistoryDatabase.open(path).readPending(event.matchId.toString()).size)
        assertEquals(3L, store.snapshot().historyRecordingState.nextSequenceByMatchId[event.matchId])
        assertEquals(2L, store.snapshot().historyRecordingState.firstMissingSequenceByMatchId[event.matchId])
        assertEquals(2L, SqliteHistoryDatabase.open(path).readGaps()[event.matchId.toString()])
        assertFalse(store.isHistoryRecordingEnabled)
    }

    /** 解除接線時在等待保留政策鎖期間被取消，writer 仍回到未接上的狀態，可以重新接上。 */
    @Test
    fun `a detach cancelled while waiting for the retention lock still allows reattaching`() = runBlocking<Unit> {
        val coordinator = HistoryRetentionCoordinator()
        val writer = writer(AuthoritativeStateStore(), retentionCoordinator = coordinator)
        val path = createTempDirectory("mahjongcraft-history-writer-").resolve("history.sqlite")
        writer.attach(path)
        val holding = CompletableDeferred<Unit>()
        val release = CompletableDeferred<Unit>()
        val holder = launch(Dispatchers.Default) {
            coordinator.apply(MinecraftServerConfigState().current.history.retentionPolicy()) {
                holding.complete(Unit)
                release.await()
                true
            }
        }
        holding.await()

        val detaching = launch(Dispatchers.Default) { writer.detach() }
        withTimeout(5.seconds) {
            // detach 一開始就清掉 session 識別碼，接著停在被佔住的保留政策鎖前。
            while (writer.currentSessionId != null) delay(10.milliseconds)
        }
        detaching.cancelAndJoin()
        release.complete(Unit)
        holder.join()

        writer.attach(path)
        assertNull(writer.lastError)
        writer.detach()
    }

    /**
     * 接上中的 session 卡在資料庫工作時結束 session，不等待那項工作。工作返回後不發布連線，之後可以接上新的 session。
     */
    @Test
    fun `releasing a session does not wait for work stuck while attaching`() = runBlocking<Unit> {
        val coordinator = HistoryRetentionCoordinator()
        val writer = writer(AuthoritativeStateStore(), retentionCoordinator = coordinator)
        val path = createTempDirectory("mahjongcraft-history-writer-").resolve("history.sqlite")
        val holding = CompletableDeferred<Unit>()
        val release = CompletableDeferred<Unit>()
        val holder = launch(Dispatchers.Default) {
            coordinator.apply(MinecraftServerConfigState().current.history.retentionPolicy()) {
                holding.complete(Unit)
                release.await()
                true
            }
        }
        holding.await()
        val attaching = async(Dispatchers.Default) { writer.attach(path) }
        withTimeout(5.seconds) {
            while (writer.currentSessionId == null) delay(10.milliseconds)
        }

        withTimeout(1.seconds) { writer.releaseSession() }
        assertNull(writer.currentSessionId)
        release.complete(Unit)
        holder.join()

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
        val coordinator = HistoryRetentionCoordinator()
        val writer = writer(AuthoritativeStateStore(), retentionCoordinator = coordinator)
        val path = createTempDirectory("mahjongcraft-history-writer-").resolve("history.sqlite")
        val holding = CompletableDeferred<Unit>()
        val release = CompletableDeferred<Unit>()
        val holder = launch(Dispatchers.Default) {
            coordinator.apply(MinecraftServerConfigState().current.history.retentionPolicy()) {
                holding.complete(Unit)
                release.await()
                true
            }
        }
        holding.await()
        val attaching = async(Dispatchers.Default) { writer.attach(path) }
        withTimeout(5.seconds) {
            while (writer.currentSessionId == null) delay(10.milliseconds)
        }

        withTimeout(1.seconds) { writer.retire() }
        release.complete(Unit)
        holder.join()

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
        val releasedInTime = AtomicBoolean(false)
        writer.beforeWorkerFailurePublish = { error, job ->
            if (error === failure) {
                reached.complete(job)
                releasedInTime.set(release.await(5, TimeUnit.SECONDS))
            }
        }
        val path = createTempDirectory("history-late-failure-").resolve("history.sqlite")
        try {
            assertTrue(writer.attach(path))
            val oldWorker = withTimeout(5.seconds) { reached.await() }
            writer.releaseSession()
            assertTrue(writer.attach(path))
            release.countDown()
            withTimeout(5.seconds) { oldWorker.join() }

            assertTrue(releasedInTime.get(), "The old worker must wait until the next session is attached")
            assertNull(writer.lastError, failure::class.simpleName)
            assertTrue(writer.status().databaseConnected, failure::class.simpleName)
            assertTrue(store.isHistoryStorageAvailable, failure::class.simpleName)
            val event = event()
            store.load(AuthoritativeStateSnapshot(historyRecordingState = HistoryRecordingState(nextSequenceByMatchId = mapOf(event.matchId to 2L), pendingEvents = listOf(event))))
            withTimeout(5.seconds) {
                while (store.snapshot().historyRecordingState.pendingEvents.isNotEmpty()) delay(10.milliseconds)
            }
            val written = SqliteHistoryDatabase.open(path)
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

    /** 已寫入的同鍵異內容不可被重送覆寫，待寫事件與原始資料均保留。 */
    @Test
    fun `conflicting startup event remains pending and blocks its match`() = runBlocking<Unit> {
        val event = event()
        val store = AuthoritativeStateStore()
        store.load(AuthoritativeStateSnapshot(historyRecordingState = HistoryRecordingState(pendingEvents = listOf(event))))
        val path = createTempDirectory("mahjongcraft-history-writer-").resolve("history.sqlite")
        val database = SqliteHistoryDatabase.open(path)
        database.appendPending(PendingHistoryRecord(event.matchId.toString(), 1, 1, 100, 1, "different"))

        val writer = writer(store)
        writer.attach(path)

        assertEquals(listOf(event), store.snapshot().historyRecordingState.pendingEvents)
        assertEquals("different", database.readPending(event.matchId.toString()).single().payload)
        assertTrue(writer.status().knownGapCount > 0)
        writer.detach()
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
            actual = SqliteHistoryDatabase.open(path).readRecordingStops(),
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
        store.acknowledgeHistoryDecisions(allMatchIds)
        assertEquals(
            expected = setOf(activeGame.matchId, pending.matchId),
            actual = store.snapshot().historyRecordingState.decisionsByMatchId.keys,
        )

        store.acknowledgeHistoryEvents(setOf(pending.matchId to pending.sequence))
        store.acknowledgeHistoryDecisions(setOf(pending.matchId))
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
            withTimeout(5.seconds) {
                while (store.snapshot().historyRecordingState.pendingEvents.isNotEmpty()) delay(10.milliseconds)
            }
            assertTrue(store.isHistoryStorageAvailable)
            assertEquals(1, SqliteHistoryDatabase.open(path).readPending(pending.matchId.toString()).size)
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
            withTimeout(5.seconds) {
                while (writer.status().databaseConnected) delay(10.milliseconds)
            }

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
    private fun databaseMissingResultTables(): Path {
        val path = createTempDirectory("history-missing-tables-").resolve("history.sqlite")
        SqliteHistoryDatabase.open(path)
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

    /** 沒有待寫事件、紀錄狀態也沒有變化時，背景 writer 不再同步也不讀取墓碑。 */
    @Test
    fun `idle writer does not query the database`() = runBlocking<Unit> {
        val store = AuthoritativeStateStore()
        val stages = CopyOnWriteArrayList<HistoryWriterStage>()
        val writer = writer(store, observer = stageRecorder(stages))
        val path = createTempDirectory("mahjongcraft-history-writer-").resolve("history.sqlite")

        writer.attach(path)
        delay(HISTORY_WRITER_IDLE_POLL_INTERVAL * 6)
        writer.detach()

        assertTrue(stages.count { it == HistoryWriterStage.DECISION_SYNC } <= 1, "Idle polls must not synchronize again: $stages")
        assertFalse(HistoryWriterStage.TOMBSTONES in stages, "Idle polls must not read tombstones: $stages")
    }

    /** 閒置一段時間後才產生的事件，仍由背景 writer 寫入資料庫。 */
    @Test
    fun `events created after an idle period are written`() = runBlocking<Unit> {
        val store = AuthoritativeStateStore()
        val writer = writer(store)
        val path = createTempDirectory("mahjongcraft-history-writer-").resolve("history.sqlite")

        writer.attach(path)
        delay(HISTORY_WRITER_IDLE_POLL_INTERVAL * 3)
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
        try {
            withTimeout(5.seconds) {
                while (SqliteHistoryDatabase.open(path).readPending(matchId).isEmpty()) delay(50.milliseconds)
            }
        } finally {
            writer.detach()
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
        val coordinator = HistoryRetentionCoordinator()
        val writer = writer(store, observer = observer, retentionCoordinator = coordinator)
        val path = createTempDirectory("mahjongcraft-history-writer-").resolve("history.sqlite")
        writer.attach(path)
        assertTrue(writer.status().databaseConnected)
        val database = HistoryOutboxWriter::class.java.getDeclaredField("lastOpenedDatabase").apply { isAccessible = true }.get(writer) as SqliteHistoryDatabase
        val workerField = HistoryOutboxWriter::class.java.getDeclaredField("worker").apply { isAccessible = true }
        val holding = CompletableDeferred<Unit>()
        val release = CompletableDeferred<Unit>()
        val blocker = launch {
            coordinator.apply(MinecraftServerConfigState().current.history.retentionPolicy()) {
                holding.complete(Unit)
                release.await()
                true
            }
        }
        holding.await()

        val detaching = async(Dispatchers.Default) { writer.detachAndAwaitClosed(5.seconds) }
        withTimeout(10.seconds) { while (workerField.get(writer) != null) delay(10.milliseconds) }
        val event = event()
        store.load(
            state = AuthoritativeStateSnapshot(
                historyRecordingState = HistoryRecordingState(
                    nextSequenceByMatchId = mapOf(event.matchId to 2L),
                    pendingEvents = listOf(event),
                ),
            ),
        )
        failing.set(true)
        release.complete(Unit)
        blocker.join()

        assertFalse(withTimeout(10.seconds) { detaching.await() })
        assertEquals(1, failures.get(), "the injected failure did not come from the last write")
        assertTrue(database.awaitClosed(5.seconds), "the database did not close after the failed last write")
        val readBack = SqliteHistoryDatabase.open(path)
        try {
            assertTrue(readBack.readPending(event.matchId.toString()).isEmpty(), "the failed last write reached the database")
        } finally {
            readBack.close()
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
        val releasedInTime = AtomicBoolean(false)
        writer.beforeEventAcknowledgement = { sessionId ->
            if (reached.complete(sessionId)) releasedInTime.set(release.await(5, TimeUnit.SECONDS))
        }
        val workerField = HistoryOutboxWriter::class.java.getDeclaredField("worker").apply { isAccessible = true }
        val path = createTempDirectory("history-late-ack-").resolve("history.sqlite")
        val event = event()
        try {
            assertTrue(writer.attach(path))
            val oldSession = writer.currentSessionId
            val oldWorker = workerField.get(writer) as Job
            store.load(AuthoritativeStateSnapshot(historyRecordingState = HistoryRecordingState(nextSequenceByMatchId = mapOf(event.matchId to 2L), pendingEvents = listOf(event))))
            assertEquals(oldSession, withTimeout(5.seconds) { reached.await() })
            writer.releaseSession()
            release.countDown()
            withTimeout(5.seconds) { oldWorker.join() }

            assertTrue(releasedInTime.get(), "The old worker must wait until its session is released")
            assertEquals(listOf(event), store.snapshot().historyRecordingState.pendingEvents)

            assertTrue(writer.attach(path))
            withTimeout(5.seconds) {
                while (store.snapshot().historyRecordingState.pendingEvents.isNotEmpty()) delay(10.milliseconds)
            }
            val written = SqliteHistoryDatabase.open(path)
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
        val releasedInTime = AtomicBoolean(false)
        val acknowledgements = AtomicInteger()
        writer.beforeEventAcknowledgement = { sessionId ->
            acknowledgements.incrementAndGet()
            if (reached.complete(sessionId)) releasedInTime.set(release.await(5, TimeUnit.SECONDS))
        }
        val path = createTempDirectory("history-detach-takeover-").resolve("history.sqlite")
        val event = event()
        try {
            assertTrue(writer.attach(path))
            store.load(AuthoritativeStateSnapshot(historyRecordingState = HistoryRecordingState(nextSequenceByMatchId = mapOf(event.matchId to 2L), pendingEvents = listOf(event))))
            withTimeout(5.seconds) { reached.await() }
            val detaching = async(Dispatchers.Default) { writer.detach() }
            withTimeout(5.seconds) {
                // detach 一開始就接管 session，接著等背景 writer 結束。
                while (writer.currentSessionId != null) delay(10.milliseconds)
            }
            release.countDown()

            assertTrue(withTimeout(10.seconds) { detaching.await() })
            assertTrue(releasedInTime.get(), "The background writer must wait until detach takes over")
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
     *
     * @param cancelWhileWaitingForStore 同步是否在等權威狀態的鎖時被取消。
     */
    private suspend fun assertLastWriteResynchronizes(cancelWhileWaitingForStore: Boolean) = coroutineScope {
        val store = AuthoritativeStateStore()
        val coordinator = HistoryRetentionCoordinator()
        val writer = writer(store, retentionCoordinator = coordinator)
        val synchronizations = CopyOnWriteArrayList<Uuid?>()
        val armed = AtomicBoolean(false)
        val reached = CompletableDeferred<Unit>()
        val release = CountDownLatch(1)
        val releasedInTime = AtomicBoolean(false)
        writer.beforeRecordingSynchronization = {
            synchronizations += writer.currentSessionId
            if (armed.get() && reached.complete(Unit)) releasedInTime.set(release.await(5, TimeUnit.SECONDS))
        }
        val workerField = HistoryOutboxWriter::class.java.getDeclaredField("worker").apply { isAccessible = true }
        val storeRelease = CompletableDeferred<Unit>()
        val path = createTempDirectory("history-detach-sync-").resolve("history.sqlite")
        try {
            assertTrue(writer.attach(path))
            // 啟動對帳、第一輪維護、第一輪寫入前各同步一次。
            withTimeout(5.seconds) { while (synchronizations.size < 3) delay(10.milliseconds) }
            val policy = MinecraftServerConfigState().current.history.retentionPolicy()
            coordinator.apply(policy.copy(maxMatches = policy.maxMatches + 1)) {
                armed.set(true)
                true
            }
            withTimeout(5.seconds) { reached.await() }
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
                withTimeout(5.seconds) { holding.await() }
                release.countDown()
                val detaching = async(Dispatchers.Default) { writer.detach() }
                // detach 取消並等到背景 writer 結束之後才放開權威狀態的鎖。
                withTimeout(5.seconds) { while (writer.currentSessionId != null || workerField.get(writer) != null) delay(10.milliseconds) }
                storeRelease.complete(Unit)
                detaching
            } else {
                val detaching = async(Dispatchers.Default) { writer.detach() }
                withTimeout(5.seconds) { while (writer.currentSessionId != null) delay(10.milliseconds) }
                release.countDown()
                detaching
            }

            assertTrue(withTimeout(10.seconds) { detaching.await() })
            assertTrue(releasedInTime.get(), "The background maintenance must wait at its synchronization")
            assertEquals(blocked + 1, synchronizations.size, "The last write must synchronize again: $synchronizations")
            assertNull(synchronizations.last(), "The last synchronization must come from detach")
        } finally {
            release.countDown()
            storeRelease.complete(Unit)
            writer.detach()
        }
    }

    /**
     * 新 session 第一次開庫失敗、之後重新連線成功時，前一個 session 留下的封存錯誤已重設，不會出現在新 session 的狀態裡。
     */
    @Test
    fun `reconnecting after a failed first open resets the previous session's archive state`() = runBlocking<Unit> {
        val writer = writer(AuthoritativeStateStore())
        val directory = createTempDirectory("history-archive-reset-")
        val path = directory.resolve("history.sqlite")
        assertTrue(writer.attach(path))
        val archiveService = HistoryOutboxWriter::class.java.getDeclaredField("archiveService").apply { isAccessible = true }.get(writer)
        HistoryArchiveService::class.java.getDeclaredField("lastArchiveError").apply { isAccessible = true }.set(archiveService, "previous session archive error")
        writer.detach()

        // 先在資料庫的位置放一個目錄擋住第一次開庫，移除之後同一個位置就能開啟。
        val nextPath = directory.resolve("next-history.sqlite").createDirectories()
        assertFalse(writer.attach(nextPath))
        nextPath.deleteExisting()
        try {
            assertEquals(HistoryRetryResult.Reconnected, writer.retry(nextPath))
            assertTrue(writer.status().databaseConnected)
            assertNull(writer.status().lastError)
        } finally {
            writer.detach()
        }
    }

    /** 結束 session 只取消進行中的那一次管理操作，發起操作的呼叫端仍在執行，可以繼續做其他事。 */
    @Test
    fun `releasing a session cancels only the running management operation`() = runBlocking<Unit> {
        val coordinator = HistoryRetentionCoordinator()
        val writer = writer(AuthoritativeStateStore(), retentionCoordinator = coordinator)
        val path = createTempDirectory("history-management-cancel-").resolve("history.sqlite")
        assertTrue(writer.attach(path))
        val sessionId = checkNotNull(writer.currentSessionId)
        val managementField = HistoryOutboxWriter::class.java.getDeclaredField("managementJob").apply { isAccessible = true }
        val holding = CompletableDeferred<Unit>()
        val release = CompletableDeferred<Unit>()
        val holder = launch(Dispatchers.Default) {
            coordinator.apply(MinecraftServerConfigState().current.history.retentionPolicy()) {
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
            withTimeout(5.seconds) { while (managementField.get(writer) == null) delay(10.milliseconds) }
            writer.releaseSession()

            val (failure, callerActive) = withTimeout(5.seconds) { caller.await() }
            assertTrue(failure is CancellationException, "The management operation must be cancelled")
            assertTrue(callerActive, "The caller must keep running after its operation is cancelled")
        } finally {
            release.complete(Unit)
            holder.join()
            writer.detach()
        }
    }

    /** 正常 detach 的最後寫入仍會確認：只有最後寫入看得到的事件寫進資料庫，並從權威待寫佇列移除。 */
    @Test
    fun `the last write while detaching acknowledges its batch`() = runBlocking<Unit> {
        val store = AuthoritativeStateStore()
        val coordinator = HistoryRetentionCoordinator()
        val writer = writer(store, retentionCoordinator = coordinator)
        val acknowledgedBy = CopyOnWriteArrayList<Uuid>()
        writer.beforeEventAcknowledgement = { sessionId -> acknowledgedBy += sessionId }
        val path = createTempDirectory("history-detach-ack-").resolve("history.sqlite")
        val event = event()

        val (sessionId, detached) = detachWithLastWriteOf(writer, coordinator, store, path, event)

        assertTrue(detached)
        assertEquals(listOf(sessionId), acknowledgedBy.toList())
        assertTrue(store.snapshot().historyRecordingState.pendingEvents.isEmpty())
        val written = SqliteHistoryDatabase.open(path)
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
        val coordinator = HistoryRetentionCoordinator()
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
            withTimeout(5.seconds) {
                while (store.snapshot().historyRecordingState.pendingEvents.isNotEmpty()) delay(10.milliseconds)
            }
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
            coordinator.apply(MinecraftServerConfigState().current.history.retentionPolicy()) {
                holding.complete(Unit)
                release.await()
                true
            }
        }
        holding.await()
        val detaching = async(Dispatchers.Default) { writer.detach() }
        try {
            withTimeout(10.seconds) { while (workerField.get(writer) != null) delay(10.milliseconds) }
            store.load(AuthoritativeStateSnapshot(historyRecordingState = HistoryRecordingState(nextSequenceByMatchId = mapOf(event.matchId to 2L), pendingEvents = listOf(event))))
        } finally {
            release.complete(Unit)
        }
        blocker.join()
        sessionId to withTimeout(10.seconds) { detaching.await() }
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
        componentValidatedGameRepository(store).updateGame(gameId = table.id, history = { _, _, _ ->
            listOf(HistoryEventDraft(null, HistoryFact.MatchStarted(table, GameFlowConfig(), emptyMap())))
        }) { Game(table, GameFlowConfig()) to Unit }
        return checkNotNull(store.getGame(table.id))
    }

    /**
     * 建立與 production 相同的 mapper、JSON 與 I/O dispatcher 邊界。
     *
     * @param store 受測的權威歷史來源。
     * @param configState 此 session 的有效設定。
     * @param observer 接收背景工作各環節的 observer。null 時不量測。
     * @param retentionCoordinator 排序保留政策與清理的協調器。
     * @return 未附加資料庫的 writer。
     */
    private fun writer(
        store: AuthoritativeStateStore,
        configState: MinecraftServerConfigState = MinecraftServerConfigState(),
        observer: HistoryWriterObserver? = null,
        retentionCoordinator: HistoryRetentionCoordinator = HistoryRetentionCoordinator(),
    ): HistoryOutboxWriter = HistoryOutboxWriter(
        store = store,
        registries = bundledPersistenceRegistries(),
        moduleRegistry = MahjongModuleRegistryImpl(),
        locations = TableLocationRegistry(),
        presentationNotes = ReplayPresentationNotes.NONE,
        configState = configState,
        retentionCoordinator = retentionCoordinator,
        dispatchers = object : CoroutineDispatchers {
            override val default: CoroutineDispatcher = Dispatchers.Default
            override val io: CoroutineDispatcher = Dispatchers.IO
            override val main: CoroutineDispatcher = Dispatchers.Default
            override val aiDecision: CoroutineDispatcher = Dispatchers.Default
            override val aiDecisionParallelism: Int = 1
        },
        observer = observer,
    )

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
