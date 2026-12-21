package com.doublemoon1119.mahjongcraft.platform.minecraft.mod.server.game.debug.history

import com.doublemoon1119.mahjongcraft.flow.common.concurrency.AppCoroutineScope
import com.doublemoon1119.mahjongcraft.flow.common.concurrency.CoroutineDispatchers
import com.doublemoon1119.mahjongcraft.flow.common.error.platform.ExtensionFailurePolicy
import com.doublemoon1119.mahjongcraft.flow.server.game.automation.AiDecisionExecutor
import com.doublemoon1119.mahjongcraft.flow.server.game.history.generation.HeadlessFlowHistoryRuntime
import com.doublemoon1119.mahjongcraft.flow.server.game.history.generation.HeadlessHistoryRunLimits
import com.doublemoon1119.mahjongcraft.flow.server.history.storage.HistoryRetentionCoordinator
import com.doublemoon1119.mahjongcraft.flow.server.state.AuthoritativeStateStore
import com.doublemoon1119.mahjongcraft.format.persistence.history.replay.ReplayPresentationNotes
import com.doublemoon1119.mahjongcraft.logic.registry.platform.MahjongModuleRegistryImpl
import com.doublemoon1119.mahjongcraft.platform.minecraft.config.MinecraftHistoryConfig
import com.doublemoon1119.mahjongcraft.platform.minecraft.config.MinecraftServerConfig
import com.doublemoon1119.mahjongcraft.platform.minecraft.config.MinecraftServerConfigState
import com.doublemoon1119.mahjongcraft.platform.minecraft.mod.server.history.retentionPolicy
import com.doublemoon1119.mahjongcraft.platform.minecraft.mod.server.history.storageSettings
import com.doublemoon1119.mahjongcraft.platform.minecraft.server.game.debug.history.HistoryGenerationRuntimeFactory
import com.doublemoon1119.mahjongcraft.platform.minecraft.server.game.debug.history.HistoryGenerationStartResult
import com.doublemoon1119.mahjongcraft.platform.minecraft.server.game.debug.history.fixture.HistoryFixtureRuntimeFactory
import com.doublemoon1119.mahjongcraft.rules.testing.bundledPersistenceRegistries
import com.doublemoon1119.mahjongcraft.rules.testing.registerBundledRuleModules
import com.doublemoon1119.mahjongcraft.rules.testing.seededRandomMoveHeadlessFlowRegistries
import com.doublemoon1119.mahjongcraft.storage.history.sqlite.HistoryOutboxWriter
import com.doublemoon1119.mahjongcraft.storage.history.sqlite.JdbcHistoryConnections
import com.doublemoon1119.mahjongcraft.storage.history.sqlite.Slf4jHistoryLog
import com.doublemoon1119.mahjongcraft.testing.flow.common.game.testMatchSeed
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.CoroutineDispatcher
import kotlinx.coroutines.CoroutineStart
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.NonCancellable
import kotlinx.coroutines.async
import kotlinx.coroutines.awaitCancellation
import kotlinx.coroutines.cancelAndJoin
import kotlinx.coroutines.delay
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.withContext
import kotlin.coroutines.CoroutineContext
import kotlin.io.path.createTempDirectory
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertIs
import kotlin.test.assertNotEquals
import kotlin.test.assertNull
import kotlin.test.assertTrue
import kotlin.time.Duration
import kotlin.time.Duration.Companion.milliseconds
import kotlin.time.TestTimeSource

/** 驗證歷史生成控制器的政策前置拒絕與 session 邊界。 */
class HistoryGenerationControllerTest {
    /** 設定停用時不建立隔離 runtime，也不啟動生成工作。 */
    @Test
    fun `disabled policy rejects before runtime creation`() = runBlocking {
        val store = AuthoritativeStateStore(enforcesVenueWriteProofs = true)
        val config = MinecraftServerConfigState(MinecraftServerConfig(history = MinecraftHistoryConfig(enabled = false, includeAiMatches = true)))
        val writer = writer(store, config)
        val path = createTempDirectory("history-controller-").resolve("history.sqlite")
        writer.attach(JdbcHistoryConnections(path))
        try {
            val scope = TestAppScope()
            val controller = HistoryGenerationController(
                writer = writer,
                runtimeFactory = HistoryGenerationRuntimeFactory { error("runtime must not be created") },
                fixtureRuntimeFactory = HistoryFixtureRuntimeFactory { error("runtime must not be created") },
                store = store,
                configState = config,
                scope = scope,
                dispatchers = TestDispatchers,
                limits = UNLIMITED,
            )
            assertEquals(
                expected = HistoryGenerationStartResult.PolicyRejected,
                actual = controller.start("mahjongcraft:riichi/history_scenario/east", 1),
            )
            assertNull(controller.snapshot())
        } finally {
            writer.detach()
        }
    }

    /** 等批次完全結束後，下一批立即可以開始，不會因為前一批還在收尾而回報 busy。 */
    @Test
    fun `next batch starts right after the previous batch finished`() = runBlocking {
        val store = AuthoritativeStateStore(historyRecordingEnabled = true, enforcesVenueWriteProofs = true)
        val config = MinecraftServerConfigState(MinecraftServerConfig(history = MinecraftHistoryConfig(enabled = true, includeAiMatches = true)))
        val writer = writer(store, config)
        val path = createTempDirectory("history-controller-sequential-").resolve("history.sqlite")
        writer.attach(JdbcHistoryConnections(path))
        var creations = 0
        val scope = TestAppScope()
        val controller = HistoryGenerationController(
            writer = writer,
            runtimeFactory = HistoryGenerationRuntimeFactory { scenario ->
                creations++
                HeadlessFlowHistoryRuntime.create(
                    scenario = scenario,
                    registries = seededRandomMoveHeadlessFlowRegistries(creations),
                    decisionExecutor = AiDecisionExecutor.direct(failurePolicy = ExtensionFailurePolicy.Default),
                    matchSeed = testMatchSeed(creations),
                )
            },
            fixtureRuntimeFactory = HistoryFixtureRuntimeFactory { error("runtime must not be created") },
            store = store,
            configState = config,
            scope = scope,
            dispatchers = TestDispatchers,
            limits = UNLIMITED,
        )
        try {
            repeat(2) { index ->
                val started = assertIs<HistoryGenerationStartResult.Started>(controller.start("mahjongcraft:riichi/history_scenario/east", 1), "Batch $index starts")
                val progress = requireNotNull(controller.awaitBatchFinished(started.batchId))
                assertEquals(started.batchId, progress.batchId, "The progress belongs to batch $index")
                assertFalse(progress.running, "Batch $index has finished")
                assertEquals(null, progress.failure)
                assertEquals(1, progress.archived)
            }
        } finally {
            scope.cancelAndJoin()
            writer.detach()
        }
    }

    /** 第二次開始要求回報 busy，取消只在第一場完成後停止批次。 */
    @Test
    fun `busy and cancel stop after current real match`() = runBlocking {
        val store = AuthoritativeStateStore(historyRecordingEnabled = true, enforcesVenueWriteProofs = true)
        val config = MinecraftServerConfigState(MinecraftServerConfig(history = MinecraftHistoryConfig(enabled = true, includeAiMatches = true)))
        val writer = writer(store, config)
        val path = createTempDirectory("history-controller-busy-").resolve("history.sqlite")
        writer.attach(JdbcHistoryConnections(path))
        val entered = CompletableDeferred<Unit>()
        val release = CompletableDeferred<Unit>()
        var creations = 0
        val scope = TestAppScope()
        val controller = HistoryGenerationController(
            writer = writer,
            runtimeFactory = HistoryGenerationRuntimeFactory { scenario ->
                creations++
                entered.complete(Unit)
                release.await()
                HeadlessFlowHistoryRuntime.create(
                    scenario = scenario,
                    registries = seededRandomMoveHeadlessFlowRegistries(creations),
                    decisionExecutor = AiDecisionExecutor.direct(failurePolicy = ExtensionFailurePolicy.Default),
                    matchSeed = testMatchSeed(creations),
                )
            },
            fixtureRuntimeFactory = HistoryFixtureRuntimeFactory { error("runtime must not be created") },
            store = store,
            configState = config,
            scope = scope,
            dispatchers = TestDispatchers,
            limits = UNLIMITED,
        )
        try {
            val started = assertIs<HistoryGenerationStartResult.Started>(controller.start("mahjongcraft:riichi/history_scenario/east", 2))
            assertEquals(started.batchId, controller.snapshot()?.batchId, "The progress belongs to the started batch")
            awaitFactoryEntry(entered, controller)
            assertEquals(HistoryGenerationStartResult.Busy, controller.start("mahjongcraft:riichi/history_scenario/east", 1))
            assertTrue(controller.cancel())
            release.complete(Unit)
            while (checkNotNull(controller.snapshot()) { "The batch progress disappeared" }.running) delay(10.milliseconds)
            val progress = requireNotNull(controller.snapshot())
            assertEquals(1, creations)
            assertEquals(1, progress.generated)
            assertEquals(1, progress.archived)
            assertTrue(progress.cancelRequested)
            assertEquals(null, progress.failure)
        } finally {
            release.complete(Unit)
            scope.cancelAndJoin()
            writer.detach()
            assertEquals(null, controller.snapshot())
        }
    }

    /**
     * 換 session 後的開始要求在鎖外等前一個 session 的批次結束（包括取消後的收尾）：等待期間，帶舊 session 的要求立即被拒絕，
     * 不排在等待後面；同一 session 的第二個要求也等收尾完；之後只有一個開始，另一個回報 busy。
     */
    @Test
    fun `waiting for the previous session's batch does not hold the start lock`() = runBlocking {
        val store = AuthoritativeStateStore(historyRecordingEnabled = true, enforcesVenueWriteProofs = true)
        val config = MinecraftServerConfigState(MinecraftServerConfig(history = MinecraftHistoryConfig(enabled = true, includeAiMatches = true)))
        val writer = writer(store, config)
        val firstPath = createTempDirectory("history-controller-stale-").resolve("history.sqlite")
        val secondPath = createTempDirectory("history-controller-fresh-").resolve("history.sqlite")
        writer.attach(JdbcHistoryConnections(firstPath))
        val entered = CompletableDeferred<Unit>()
        val release = CompletableDeferred<Unit>()
        val scope = TestAppScope()
        val controller = HistoryGenerationController(
            writer = writer,
            runtimeFactory = HistoryGenerationRuntimeFactory {
                if (!entered.isCompleted) {
                    entered.complete(Unit)
                    // 舊批次被取消時仍要等放行才結束，模擬收尾很慢的舊批次。
                    withContext(NonCancellable) { release.await() }
                }
                awaitCancellation()
            },
            fixtureRuntimeFactory = HistoryFixtureRuntimeFactory { error("runtime must not be created") },
            store = store,
            configState = config,
            scope = scope,
            dispatchers = TestDispatchers,
            limits = UNLIMITED,
        )
        try {
            val staleSession = checkNotNull(writer.currentSessionId)
            val stale = assertIs<HistoryGenerationStartResult.Started>(controller.start("mahjongcraft:riichi/history_scenario/east", 1))
            awaitFactoryEntry(entered, controller)
            writer.detach()
            writer.attach(JdbcHistoryConnections(secondPath))
            // 立即執行到它開始等前一個 session 的批次為止。
            val freshStart = async(start = CoroutineStart.UNDISPATCHED) { controller.start("mahjongcraft:riichi/history_scenario/east", 1) }

            // 舊批次已取消、還在收尾；同一 session 的第二個開始要求也要等它收尾完，不能先發布。
            val secondStart = async(start = CoroutineStart.UNDISPATCHED) { controller.start("mahjongcraft:riichi/history_scenario/east", 1) }
            // 帶舊 session 的要求在開始鎖內先核對 session，不等前一批收尾。
            val staleStart = async(start = CoroutineStart.UNDISPATCHED) {
                controller.start("mahjongcraft:riichi/history_scenario/east", 1, expectedSessionId = staleSession)
            }

            assertTrue(staleStart.isCompleted, "The stale start must not wait for the previous batch")
            assertEquals(HistoryGenerationStartResult.SessionUnavailable, staleStart.await())
            assertFalse(freshStart.isCompleted, "The fresh start still waits for the previous batch")
            assertFalse(secondStart.isCompleted, "The second start still waits for the previous batch's cleanup")
            release.complete(Unit)
            val results = listOf(freshStart.await(), secondStart.await())
            assertEquals(1, results.count { it == HistoryGenerationStartResult.Busy })
            val fresh = results.filterIsInstance<HistoryGenerationStartResult.Started>().single()
            assertNotEquals(stale.batchId, fresh.batchId, "A later batch gets a new identity")
            assertEquals(fresh.batchId, controller.snapshot()?.batchId, "The progress belongs to the later batch")
        } finally {
            release.complete(Unit)
            scope.cancelAndJoin()
            writer.detach()
        }
    }

    /**
     * 建立與 production 相同的 writer 依賴邊界。
     *
     * @param store 受測的權威歷史來源。
     * @param configState writer 使用的有效設定。
     * @return 未附加資料庫的歷史 writer。
     */
    private fun writer(
        store: AuthoritativeStateStore,
        configState: MinecraftServerConfigState,
    ): HistoryOutboxWriter = HistoryOutboxWriter(
        store = store,
        registries = bundledPersistenceRegistries(),
        dispatchers = TestDispatchers,
        moduleRegistry = MahjongModuleRegistryImpl().also(::registerBundledRuleModules),
        venueDimension = { null },
        presentationNotes = ReplayPresentationNotes.NONE,
        settings = { configState.current.history.storageSettings() },
        retentionCoordinator = HistoryRetentionCoordinator(MinecraftHistoryConfig().retentionPolicy()),
        log = Slf4jHistoryLog,
        shutdownFlushTimeout = Duration.INFINITE,
        timeSource = TestTimeSource(),
    )

    /**
     * 等生成批次呼叫對局建立入口。批次在那之前就結束或進度消失時測試失敗。
     *
     * @param entered 建立入口被呼叫時完成。
     * @param controller 受測的生成控制器。
     */
    private suspend fun awaitFactoryEntry(entered: CompletableDeferred<Unit>, controller: HistoryGenerationController) {
        while (!entered.isCompleted) {
            check(controller.snapshot()?.running == true) { "The batch ended before creating a match: ${controller.snapshot()}" }
            delay(10.milliseconds)
        }
    }

    /** 不需要額外生命週期的測試應用作用域。 */
    private class TestAppScope : AppCoroutineScope {
        /** 測試作用域的 coroutine context。 */
        override val coroutineContext: CoroutineContext = Job() + Dispatchers.Default

        /** 取消測試作用域中的所有工作。 */
        override fun cancel() {
            coroutineContext[Job]?.cancel()
        }

        /** 取消測試作用域中的所有工作並等它們結束。 */
        suspend fun cancelAndJoin() {
            checkNotNull(coroutineContext[Job]).cancelAndJoin()
        }

        /** 在測試中立即結束作用域。 */
        override suspend fun shutdown(timeout: Duration, cancellationGrace: Duration): Boolean {
            coroutineContext[Job]?.cancel()
            return true
        }
    }

    /** 測試使用的 dispatcher 集合。 */
    private object TestDispatchers : CoroutineDispatchers {
        /** CPU 工作使用預設 dispatcher。 */
        override val default: CoroutineDispatcher = Dispatchers.Default

        /** 檔案工作使用 I/O dispatcher。 */
        override val io: CoroutineDispatcher = Dispatchers.IO

        /** 主執行緒工作使用預設 dispatcher。 */
        override val main: CoroutineDispatcher = Dispatchers.Default

        /** AI 決策工作使用預設 dispatcher。 */
        override val aiDecision: CoroutineDispatcher = Dispatchers.Default

        /** 測試宣告的 AI 決策平行工作數。 */
        override val aiDecisionParallelism = 1
    }

    private companion object {
        /** 成功路徑使用的時間上限：不讓機器速度決定結果。 */
        val UNLIMITED = HistoryGenerationLimits(
            matchTimeout = Duration.INFINITE,
            batchTimeout = Duration.INFINITE,
            writerTimeout = Duration.INFINITE,
            runner = HeadlessHistoryRunLimits(maxDuration = Duration.INFINITE, transferWaitTimeout = Duration.INFINITE),
        )
    }
}
