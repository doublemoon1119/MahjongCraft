package com.doublemoon1119.mahjongcraft.platform.minecraft.mod.server.game.debug.stress

import com.doublemoon1119.mahjongcraft.flow.common.concurrency.CoroutineDispatchers
import com.doublemoon1119.mahjongcraft.flow.common.error.platform.ExtensionFailurePolicy
import com.doublemoon1119.mahjongcraft.flow.server.game.automation.AiDecisionExecutor
import com.doublemoon1119.mahjongcraft.flow.server.game.history.HistoryTilePresentationResolverImpl
import com.doublemoon1119.mahjongcraft.flow.server.game.history.generation.HeadlessFlowHistoryRuntime
import com.doublemoon1119.mahjongcraft.flow.server.history.storage.HistoryManagementResult
import com.doublemoon1119.mahjongcraft.flow.server.history.storage.HistoryWriterStage
import com.doublemoon1119.mahjongcraft.flow.server.state.AuthoritativeStateFailureReporter
import com.doublemoon1119.mahjongcraft.flow.server.state.AuthoritativeStateStore
import com.doublemoon1119.mahjongcraft.format.persistence.history.replay.ReplayPresentationNotes
import com.doublemoon1119.mahjongcraft.logic.registry.platform.MahjongModuleRegistryImpl
import com.doublemoon1119.mahjongcraft.platform.minecraft.server.game.debug.history.scenario.HeadlessHistoryScenarios
import com.doublemoon1119.mahjongcraft.platform.minecraft.server.game.debug.stress.StressHistoryMode
import com.doublemoon1119.mahjongcraft.platform.minecraft.table.space.TableLocationRegistry
import com.doublemoon1119.mahjongcraft.rules.testing.bundledCoreExtensionRegistries
import com.doublemoon1119.mahjongcraft.rules.testing.bundledHeadlessFlowRegistries
import com.doublemoon1119.mahjongcraft.rules.testing.bundledPersistenceRegistries
import com.doublemoon1119.mahjongcraft.rules.testing.registerBundledRuleModules
import com.doublemoon1119.mahjongcraft.rules.testing.seededRandomMoveHeadlessFlowRegistries
import com.doublemoon1119.mahjongcraft.testing.flow.common.game.testMatchSeed
import kotlinx.coroutines.CoroutineDispatcher
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.runBlocking
import java.nio.file.Files
import java.nio.file.Path
import kotlin.io.path.createTempDirectory
import kotlin.io.path.exists
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertNotNull
import kotlin.test.assertNull
import kotlin.test.assertTrue
import kotlin.time.Duration
import kotlin.time.Duration.Companion.milliseconds
import kotlin.uuid.Uuid

/** 驗證壓力測試資料環境依歷史處理方式處理共用權威來源中的對局歷史。 */
class StressTestEnvironmentTest {
    /** 寫入模式下，共用同一個權威來源的兩場三人對局都會寫進壓力測試資料庫且沒有遺失。刪除後資料庫檔案消失。 */
    @Test
    fun `matches sharing the stress store are archived to the stress database`() = runBlocking {
        val path = databasePath()
        val environment = assertNotNull(openUnlimited(path, StressHistoryMode.WRITE))
        try {
            val runtimes = playMatches(environment, count = 2)
            awaitArchived(environment, runtimes.map { it.matchId() }.toSet())
            assertEquals(emptyMap(), environment.store.snapshot().historyRecordingState.firstMissingSequenceByMatchId)
            assertNotNull(environment.historySource, "Writing to the database must let the history screen read the stress test records.")
            val stages = environment.writerTimer.stageSummaries()
            assertTrue(HistoryWriterStage.BATCH_WRITE in stages && HistoryWriterStage.ENCODE in stages, "Writing must time the batch stages, got $stages")
            assertTrue(environment.writerTimer.eventsWritten() > 0)
        } finally {
            environment.closeAndDelete()
        }
        assertFalse(path.exists(), "Deleting the stress environment must remove its database file.")
    }

    /** 只編碼模式下，所有事件編碼後就確認移除，結束場次的記錄狀態也一併清除，且不建立資料庫。 */
    @Test
    fun `encoding drains every event without a database`() = runBlocking {
        val path = databasePath()
        val environment = assertNotNull(factory().openAt(path, StressHistoryMode.ENCODE))
        try {
            playMatches(environment, count = 2)
            while (environment.store.snapshot().historyRecordingState.let { it.pendingEvents.isNotEmpty() || it.terminalByMatchId.isNotEmpty() }) {
                check(!environment.historyFailed()) { "The stress history encoding failed" }
                delay(10.milliseconds)
            }
            val recording = environment.store.snapshot().historyRecordingState
            assertEquals(emptyMap(), recording.firstMissingSequenceByMatchId)
            assertEquals(emptyMap(), recording.nextSequenceByMatchId)
            assertEquals(setOf(HistoryWriterStage.ENCODE), environment.writerTimer.stageSummaries().keys)
            assertTrue(environment.writerTimer.eventsWritten() > 0)
            assertNull(environment.historySource, "Encoding only must not offer stress test records to the history screen.")
            assertFalse(environment.historyFailed())
        } finally {
            environment.closeAndDelete()
        }
        assertFalse(path.exists(), "Encoding only must not create a database file.")
    }

    /**
     * 放棄只編碼的環境會要求取消背景工作：背景工作先正常移除事件，放棄後結束且沒有回報錯誤，之後產生的待寫事件不再被移除。
     */
    @Test
    fun `abandoning stops the encoding work`() = runBlocking {
        val environment = assertNotNull(factory().openAt(databasePath(), StressHistoryMode.ENCODE))
        try {
            val runtime = HeadlessFlowHistoryRuntime.create(
                scenario = HeadlessHistoryScenarios.RIICHI_EAST,
                registries = bundledHeadlessFlowRegistries(),
                store = environment.store,
                decisionExecutor = AiDecisionExecutor.direct(failurePolicy = ExtensionFailurePolicy.Default),
            )
            repeat(RUNNING_STEPS) { check(runtime.step()) { "The match made no progress" } }
            // 背景工作隨時會移除待寫事件，所以看累計的記錄數，不看當下的待寫佇列。
            assertTrue(environment.historyTimer.historyEvents > 0, "The steps recorded no history")
            while (environment.writerTimer.eventsWritten() == 0L || environment.store.snapshot().historyRecordingState.pendingEvents.isNotEmpty()) {
                check(!environment.historyFailed()) { "The stress history encoding failed" }
                delay(10.milliseconds)
            }

            environment.abandon()
            environment.abandon()
            (environment.sink as StressHistorySink.EncodeOnly).awaitStopped()
            assertFalse(environment.historyFailed(), "The encoding stopped because of an error, not because it was abandoned")
            repeat(RUNNING_STEPS) { check(runtime.step()) { "The match made no progress" } }

            assertTrue(environment.store.snapshot().historyRecordingState.pendingEvents.isNotEmpty())
        } finally {
            environment.closeAndDelete()
        }
    }

    /** 放棄寫進資料庫的環境時，寫入器的 session 結束並解除連線，檔案保留；之後仍可由刪除流程清掉。 */
    @Test
    fun `abandoning releases the stress database`() = runBlocking {
        val path = databasePath()
        val environment = assertNotNull(openUnlimited(path, StressHistoryMode.WRITE))
        try {
            environment.abandon()

            assertTrue(environment.historyFailed(), "An abandoned stress database must no longer be connected.")
            assertTrue(path.exists(), "Abandoning must keep the database file.")
        } finally {
            environment.closeAndDelete()
        }
        assertFalse(path.exists(), "Deleting the stress environment must remove its database file.")
    }

    /** 資料庫無法開啟時回傳 null，檔案保留原內容，不被刪除。 */
    @Test
    fun `a database that cannot be opened is kept`() = runBlocking {
        val path = databasePath()
        Files.createDirectories(path.parent)
        Files.writeString(path, NOT_A_DATABASE)

        assertNull(factory().openAt(path, StressHistoryMode.WRITE))

        assertEquals(NOT_A_DATABASE, Files.readString(path))
    }

    /** 不記錄模式下，對局不產生任何待寫事件。 */
    @Test
    fun `history off records nothing`() = runBlocking {
        val environment = assertNotNull(factory().openAt(databasePath(), StressHistoryMode.OFF))
        try {
            playMatches(environment, count = 1)
            assertEquals(0, environment.historyTimer.historyEvents)
            assertTrue(environment.store.snapshot().historyRecordingState.pendingEvents.isEmpty())
            assertEquals(0, environment.writerTimer.eventsWritten())
            assertNull(environment.historySource)
        } finally {
            environment.closeAndDelete()
        }
    }

    /** 打完的桌移除後只剩下待處理的歷史。返回的房間不會留在共用權威來源。 */
    @Test
    fun `discarding a finished table removes its room`() = runBlocking {
        val environment = assertNotNull(factory().openAt(databasePath(), StressHistoryMode.OFF))
        try {
            val runtime = playMatches(environment, count = 1).single()
            assertTrue(runtime.venueId in environment.store.snapshot().rooms, "A finished table returns to its room.")

            discardStressTables(environment.store, listOf(runtime.venueId))

            val state = environment.store.snapshot()
            assertTrue(state.rooms.isEmpty() && state.games.isEmpty())
        } finally {
            environment.closeAndDelete()
        }
    }

    /** 卡住而移除的桌：對局與房間都移除，已記錄的歷史仍留在待寫佇列，並記為未完成的場次。 */
    @Test
    fun `discarding a running table keeps its pending history`() = runBlocking {
        val store = AuthoritativeStateStore(historyRecordingEnabled = true)
        val runtime = HeadlessFlowHistoryRuntime.create(HeadlessHistoryScenarios.RIICHI_EAST, bundledHeadlessFlowRegistries(), store, decisionExecutor = AiDecisionExecutor.direct(failurePolicy = ExtensionFailurePolicy.Default))
        repeat(RUNNING_STEPS) { runtime.step() }
        val matchId = runtime.matchId()
        val pending = store.snapshot().historyRecordingState.pendingEvents.count { it.matchId == matchId }

        discardStressTables(store, listOf(runtime.venueId))

        val state = store.snapshot()
        assertTrue(state.rooms.isEmpty() && state.games.isEmpty())
        assertEquals(pending, state.historyRecordingState.pendingEvents.count { it.matchId == matchId })
        assertEquals(false, state.historyRecordingState.terminalByMatchId[matchId]?.completed)
    }

    /** 停止測試時剩下的多桌以同一筆交易全部移除，各自記為未完成的場次。 */
    @Test
    fun `discarding several running tables ends every match`() = runBlocking {
        val store = AuthoritativeStateStore(historyRecordingEnabled = true)
        val runtimes = List(2) { HeadlessFlowHistoryRuntime.create(HeadlessHistoryScenarios.RIICHI_EAST, bundledHeadlessFlowRegistries(), store, decisionExecutor = AiDecisionExecutor.direct(failurePolicy = ExtensionFailurePolicy.Default)) }
        runtimes.forEach { runtime -> repeat(RUNNING_STEPS) { runtime.step() } }

        discardStressTables(store, runtimes.map { it.venueId })

        val state = store.snapshot()
        assertTrue(state.rooms.isEmpty() && state.games.isEmpty())
        runtimes.forEach { runtime -> assertEquals(false, state.historyRecordingState.terminalByMatchId[runtime.matchId()]?.completed) }
    }

    /**
     * 輪流推進多場三人對局至結束，待寫事件過多時暫停以等待背景寫入。
     *
     * 各場以固定種子開局。AI 的出牌選擇也由固定數字決定，因此結果每次相同。
     *
     * @param environment 各場共用的測試資料環境。
     * @param count 要建立並完成的場數。
     * @return 已完成的各場推進器，保留其場次與場地識別碼供斷言使用。
     */
    private suspend fun playMatches(environment: StressTestEnvironment, count: Int): List<HeadlessFlowHistoryRuntime> {
        val runtimes = List(count) { index ->
            HeadlessFlowHistoryRuntime.create(
                scenario = HeadlessHistoryScenarios.THREE_PLAYER_RIICHI_EAST,
                registries = seededRandomMoveHeadlessFlowRegistries(MATCH_SEED + index),
                store = environment.store,
                stepTimer = environment.historyTimer,
                decisionExecutor = AiDecisionExecutor.direct(failurePolicy = ExtensionFailurePolicy.Default),
                matchSeed = testMatchSeed(MATCH_SEED + index),
            )
        }
        var steps = 0
        while (runtimes.any { it.currentGame() != null }) {
            check(++steps <= MAX_ROUNDS_OF_STEPS) { "Stress test matches did not finish within $MAX_ROUNDS_OF_STEPS rounds of steps" }
            runtimes.filter { it.currentGame() != null }.forEach { runtime -> check(runtime.step()) { "Stress test match made no progress" } }
            while (environment.store.snapshot().historyRecordingState.pendingEvents.size > BACKLOG_PAUSE) {
                check(!environment.historyFailed()) { "The stress history work failed" }
                delay(10.milliseconds)
            }
        }
        return runtimes
    }

    /**
     * 開啟最後寫入與關閉都不限時的環境。
     *
     * @param path 壓力測試資料庫所在路徑。
     * @param mode 歷史處理方式。
     * @return 環境。資料庫無法開啟時為 null。
     */
    private suspend fun openUnlimited(path: Path, mode: StressHistoryMode): StressTestEnvironment? = factory().openAt(path, mode, shutdownFlushTimeout = Duration.INFINITE, closeTimeout = Duration.INFINITE)

    /** @return 新建暫存資料夾中的資料庫路徑。此時尚未建立資料庫檔案。 */
    private fun databasePath(): Path = createTempDirectory("mahjongcraft-stress-test-").resolve("stress-test-history.sqlite")

    /** 測試使用的 dispatcher 集合。 */
    private object TestDispatchers : CoroutineDispatchers {
        override val default: CoroutineDispatcher = Dispatchers.Default
        override val io: CoroutineDispatcher = Dispatchers.IO
        override val main: CoroutineDispatcher = Dispatchers.Default
        override val aiDecision: CoroutineDispatcher = Dispatchers.Default
        override val aiDecisionParallelism = 1
    }

    /** 測試推進與待寫佇列的控制數值，以及共用的環境工廠。 */
    internal companion object {
        /** 待寫事件超過這個數量時等待背景工作追上，低於佇列容量，不會留下缺口。 */
        const val BACKLOG_PAUSE = 192

        /** 輪流推進各場對局的輪數上限，與單場生成的步數上限相同。 */
        const val MAX_ROUNDS_OF_STEPS = 10_000

        /** 移除進行中桌子前推進的步數。 */
        const val RUNNING_STEPS = 10

        /** 完整對局使用的固定種子。第 n 場使用此值加 n。 */
        const val MATCH_SEED = 1

        /** 不是 SQLite 資料庫的檔案內容。 */
        const val NOT_A_DATABASE = "this is not a database, it is long enough to fill the sqlite header area of the file"

        /** @return 使用內建規則、測試排程器與獨立位置索引的環境工廠。 */
        internal fun factory(): StressTestEnvironmentFactory {
            val moduleRegistry = MahjongModuleRegistryImpl().also(::registerBundledRuleModules)
            return StressTestEnvironmentFactory(
                registries = bundledPersistenceRegistries(),
                dispatchers = TestDispatchers,
                moduleRegistry = moduleRegistry,
                locations = TableLocationRegistry(),
                presentationNotes = ReplayPresentationNotes.NONE,
                tilePresentationResolver = HistoryTilePresentationResolverImpl(moduleRegistry, bundledCoreExtensionRegistries().componentRegistry),
                failureReporter = AuthoritativeStateFailureReporter.NONE,
            )
        }
    }

    /**
     * 等已結束的 [matchIds] 都封存成完整 Replay。永遠不會完整封存的情況讓測試直接失敗：
     *
     * - 寫入元件回報錯誤，或收據回覆忙碌以外的失敗。
     * - 紀錄出現序號缺口或未完成的場次，或場次被清理。
     * - 權威狀態已不再留有某場的任何紀錄（寫入元件確認後才移除），收據卻沒有它的 Replay，也就是它只存成了不完整的紀錄。
     *   先讀權威狀態再取收據，讀到已移除時，收據一定已經反映它的結果。
     *
     * @param environment 寫入資料庫的壓力測試環境。
     * @param matchIds 已打完的場次。
     */
    private suspend fun awaitArchived(environment: StressTestEnvironment, matchIds: Set<Uuid>) {
        val writer = checkNotNull(environment.historySource).writer
        val ids = matchIds.mapTo(mutableSetOf(), Uuid::toString)
        while (true) {
            check(!environment.historyFailed()) { "The stress history writer failed" }
            val recording = environment.store.snapshot().historyRecordingState
            assertEquals(emptyMap(), recording.firstMissingSequenceByMatchId, "A stress test match has a history gap")
            assertTrue(recording.terminalByMatchId.values.all { it.completed }, "A stress test match ended without completing")
            val settled = matchIds.filterTo(mutableSetOf()) { id ->
                id !in recording.terminalByMatchId &&
                    id !in recording.nextSequenceByMatchId &&
                    id !in recording.decisionsByMatchId &&
                    recording.pendingEvents.none { it.matchId == id }
            }
            when (val result = writer.generationReceipt(matchIds, checkNotNull(writer.currentSessionId))) {
                is HistoryManagementResult.Success -> {
                    val archived = result.value.replayBytes.keys
                    assertTrue(ids.none { it in result.value.pruned }, "A stress test match was pruned: ${result.value.pruned}")
                    if (archived.containsAll(ids)) return
                    val partial = settled.filterNot { it.toString() in archived }
                    assertTrue(partial.isEmpty(), "A stress test match was stored without a complete replay: $partial")
                }
                is HistoryManagementResult.Busy -> Unit
                else -> error("The stress history receipt failed: $result")
            }
            delay(10.milliseconds)
        }
    }
}
