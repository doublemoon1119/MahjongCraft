package com.doublemoon1119.mahjongcraft.platform.minecraft.mod.server.game.debug.stress

import com.doublemoon1119.mahjongcraft.flow.common.concurrency.CoroutineDispatchers
import com.doublemoon1119.mahjongcraft.flow.common.error.internal.ExtensionFailurePolicy
import com.doublemoon1119.mahjongcraft.flow.persistence.format.history.replay.ReplayPresentationNotes
import com.doublemoon1119.mahjongcraft.flow.server.game.history.HistoryTilePresentationResolverImpl
import com.doublemoon1119.mahjongcraft.flow.server.game.history.generation.HeadlessFlowHistoryRuntime
import com.doublemoon1119.mahjongcraft.flow.server.game.history.generation.HeadlessHistoryScenario
import com.doublemoon1119.mahjongcraft.flow.server.game.orchestration.AiDecisionExecutor
import com.doublemoon1119.mahjongcraft.flow.server.state.AuthoritativeStateFailureReporter
import com.doublemoon1119.mahjongcraft.flow.server.state.AuthoritativeStateStore
import com.doublemoon1119.mahjongcraft.logic.module.internal.MahjongModuleRegistryImpl
import com.doublemoon1119.mahjongcraft.platform.minecraft.mod.server.history.HistoryManagementResult
import com.doublemoon1119.mahjongcraft.platform.minecraft.mod.server.history.HistoryWriterStage
import com.doublemoon1119.mahjongcraft.platform.minecraft.server.game.debug.stress.StressHistoryMode
import com.doublemoon1119.mahjongcraft.platform.minecraft.table.TableLocationRegistry
import com.doublemoon1119.mahjongcraft.testing.flow.bundled.bundledCoreExtensionRegistries
import com.doublemoon1119.mahjongcraft.testing.flow.bundled.bundledHeadlessHistoryRegistries
import com.doublemoon1119.mahjongcraft.testing.flow.bundled.bundledPersistenceRegistries
import com.doublemoon1119.mahjongcraft.testing.flow.bundled.registerBundledRuleModules
import com.doublemoon1119.mahjongcraft.testing.flow.common.game.testMatchSeed
import kotlinx.coroutines.CoroutineDispatcher
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.withTimeout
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
import kotlin.time.Duration.Companion.milliseconds
import kotlin.time.Duration.Companion.minutes
import kotlin.uuid.Uuid

/** 驗證壓力測試資料環境依歷史處理方式處理共用權威來源中的對局歷史。 */
class StressTestEnvironmentTest {
    /** 寫入模式下，共用同一個權威來源的兩場三人對局都會寫進壓力測試資料庫且沒有遺失。刪除後資料庫檔案消失。 */
    @Test
    fun `matches sharing the stress store are archived to the stress database`() = runBlocking {
        val path = databasePath()
        val environment = assertNotNull(factory().openAt(path, StressHistoryMode.WRITE))
        try {
            val runtimes = playMatches(environment, count = 2)
            withTimeout(3.minutes) {
                val matchIds = runtimes.map { it.matchId().toString() }.toSet()
                while (!archivedReplayIds(environment, matchIds).containsAll(matchIds)) delay(50.milliseconds)
            }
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
            withTimeout(3.minutes) {
                while (environment.store.snapshot().historyRecordingState.let { it.pendingEvents.isNotEmpty() || it.terminalByMatchId.isNotEmpty() }) {
                    delay(20.milliseconds)
                }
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

    /** 放棄只編碼的環境時，背景工作立即停止：之後產生的待寫事件不再被編碼移除。 */
    @Test
    fun `abandoning stops the encoding work`() = runBlocking {
        val environment = assertNotNull(factory().openAt(databasePath(), StressHistoryMode.ENCODE))
        try {
            environment.abandon()
            environment.abandon()
            val runtime = HeadlessFlowHistoryRuntime.create(
                scenario = HeadlessHistoryScenario.RIICHI_EAST,
                registries = bundledHeadlessHistoryRegistries(),
                store = environment.store,
                decisionExecutor = AiDecisionExecutor.direct(failurePolicy = ExtensionFailurePolicy.Default),
            )
            repeat(RUNNING_STEPS) { runtime.step() }
            delay(500.milliseconds)

            assertTrue(environment.store.snapshot().historyRecordingState.pendingEvents.isNotEmpty())
        } finally {
            environment.closeAndDelete()
        }
    }

    /** 放棄寫進資料庫的環境時，寫入器的 session 結束並解除連線，檔案保留；之後仍可由刪除流程清掉。 */
    @Test
    fun `abandoning releases the stress database`() = runBlocking {
        val path = databasePath()
        val environment = assertNotNull(factory().openAt(path, StressHistoryMode.WRITE))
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
        val runtime = HeadlessFlowHistoryRuntime.create(HeadlessHistoryScenario.RIICHI_EAST, bundledHeadlessHistoryRegistries(), store, decisionExecutor = AiDecisionExecutor.direct(failurePolicy = ExtensionFailurePolicy.Default))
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
        val runtimes = List(2) { HeadlessFlowHistoryRuntime.create(HeadlessHistoryScenario.RIICHI_EAST, bundledHeadlessHistoryRegistries(), store, decisionExecutor = AiDecisionExecutor.direct(failurePolicy = ExtensionFailurePolicy.Default)) }
        runtimes.forEach { runtime -> repeat(RUNNING_STEPS) { runtime.step() } }

        discardStressTables(store, runtimes.map { it.venueId })

        val state = store.snapshot()
        assertTrue(state.rooms.isEmpty() && state.games.isEmpty())
        runtimes.forEach { runtime -> assertEquals(false, state.historyRecordingState.terminalByMatchId[runtime.matchId()]?.completed) }
    }

    /**
     * 輪流推進多場三人對局至結束，待寫事件過多時暫停以等待背景寫入。
     *
     * 各場以固定種子開局。初級 AI 遇到相同局面做相同選擇，因此結果每次相同。
     *
     * @param environment 各場共用的測試資料環境。
     * @param count 要建立並完成的場數。
     * @return 已完成的各場推進器，保留其場次與場地識別碼供斷言使用。
     */
    private suspend fun playMatches(environment: StressTestEnvironment, count: Int) = withTimeout(3.minutes) {
        val registries = bundledHeadlessHistoryRegistries()
        val runtimes = List(count) { index ->
            HeadlessFlowHistoryRuntime.create(
                scenario = HeadlessHistoryScenario.THREE_PLAYER_RIICHI_EAST,
                registries = registries,
                store = environment.store,
                stepTimer = environment.historyTimer,
                decisionExecutor = AiDecisionExecutor.direct(failurePolicy = ExtensionFailurePolicy.Default),
                matchSeed = testMatchSeed(MATCH_SEED + index),
            )
        }
        while (runtimes.any { it.currentGame() != null }) {
            runtimes.filter { it.currentGame() != null }.forEach { runtime -> check(runtime.step()) { "Stress test match made no progress" } }
            while (environment.store.snapshot().historyRecordingState.pendingEvents.size > BACKLOG_PAUSE) delay(10.milliseconds)
        }
        runtimes
    }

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
        /** 待寫事件超過這個數量時等待背景工作追上。 */
        const val BACKLOG_PAUSE = 64

        /** 移除進行中桌子前推進的步數。 */
        const val RUNNING_STEPS = 10

        /** 完整對局使用的固定種子。第 n 場使用此值加 n。 */
        const val MATCH_SEED = 1

        /** 不是 SQLite 資料庫的檔案內容。 */
        const val NOT_A_DATABASE = "this is not a database, it is long enough to fill the sqlite header area of the file"

        /** @return 使用內建規則、測試排程器與獨立位置索引的環境工廠。 */
        internal fun factory(): StressTestEnvironmentFactory {
            val moduleRegistry = MahjongModuleRegistryImpl().apply { registerBundledRuleModules() }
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
     * 讀取壓力測試資料庫中已封存完整 Replay 的場次。
     *
     * @param environment 寫入資料庫的壓力測試環境。
     * @param matchIds 要查詢的場次。
     * @return 已封存的場次。資料庫忙碌時為空。
     */
    private suspend fun archivedReplayIds(environment: StressTestEnvironment, matchIds: Set<String>): Set<String> {
        val writer = checkNotNull(environment.historySource).writer
        val result = writer.generationReceipt(matchIds.mapTo(mutableSetOf(), Uuid::parse), checkNotNull(writer.currentSessionId))
        return (result as? HistoryManagementResult.Success)?.value?.replayBytes?.keys.orEmpty()
    }
}
