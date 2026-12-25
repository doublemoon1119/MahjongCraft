package com.doublemoon1119.mahjongcraft.platform.minecraft.mod.server.game.debug.stress

import com.doublemoon1119.mahjongcraft.flow.common.concurrency.AppCoroutineScope
import com.doublemoon1119.mahjongcraft.flow.common.concurrency.CoroutineDispatchers
import com.doublemoon1119.mahjongcraft.flow.server.game.automation.AiDecisionReporter
import com.doublemoon1119.mahjongcraft.platform.minecraft.mod.extension.LinkageIsolatingExtensionFailurePolicy
import com.doublemoon1119.mahjongcraft.platform.minecraft.mod.server.history.StressTestHistorySource
import com.doublemoon1119.mahjongcraft.platform.minecraft.server.game.debug.history.RegisteredHistoryGenerationRuntimeFactory
import com.doublemoon1119.mahjongcraft.platform.minecraft.server.game.debug.history.scenario.HeadlessHistoryScenarios
import com.doublemoon1119.mahjongcraft.platform.minecraft.server.game.debug.stress.StressTestMode
import com.doublemoon1119.mahjongcraft.platform.minecraft.server.game.debug.stress.StressTestStartResult
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.CoroutineDispatcher
import kotlinx.coroutines.CoroutineStart
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.asCoroutineDispatcher
import kotlinx.coroutines.async
import kotlinx.coroutines.job
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.withContext
import net.minecraft.SharedConstants
import net.minecraft.server.Bootstrap
import net.minecraft.server.MinecraftServer
import net.minecraft.server.dedicated.DedicatedServer
import sun.misc.Unsafe
import java.nio.file.Path
import java.util.concurrent.Executors
import kotlin.coroutines.CoroutineContext
import kotlin.io.path.createTempDirectory
import kotlin.io.path.exists
import kotlin.test.AfterTest
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertNull
import kotlin.test.assertTrue
import kotlin.time.Duration

/** 驗證關服收尾開始之後，壓力測試不再發布新的一輪。 */
class StressTestControllerTest {
    /** 測試用的資料夾。名稱保持簡短：專案放在較深的資料夾時，SQLite 的檔案路徑會超過 Windows 的 260 字元上限而開不起來。 */
    private val directory: Path = createTempDirectory("stress")

    /** 這一輪開啟的壓力測試資料庫主檔。 */
    private val databasePath: Path = directory.resolve("stress-test-history.sqlite")

    /** 刪除測試資料夾。 */
    @AfterTest
    fun deleteDirectory() {
        directory.toFile().deleteRecursively()
    }

    /**
     * 開始指令正在開啟資料庫時開始關服：關服的停止等開始指令結束，開始指令不發布新的一輪，回報儲存端不可用，
     * 並關閉剛開啟的資料庫（正常關閉後刪除檔案）。剛開啟的資料庫還在關閉時，關服的停止也仍在等。
     */
    @Test
    fun `a start that is still opening when the server stops does not publish a run`() = runBlocking {
        val controller = controller()
        val entered = CompletableDeferred<Unit>()
        val gate = CompletableDeferred<Unit>()
        val closing = CompletableDeferred<Unit>()
        val closeGate = CompletableDeferred<Unit>()
        controller.openEnvironment = { _, mode ->
            entered.complete(Unit)
            gate.await()
            // 開啟必須成功並建立主檔，否則「檔案不存在」不能證明剛開啟的資料庫已被刪除。
            val environment = StressTestEnvironmentTest.factory().openAt(databasePath, mode, shutdownFlushTimeout = Duration.INFINITE, closeTimeout = Duration.INFINITE)
            checkNotNull(environment).also {
                check(databasePath.exists()) { "the stress database was not created" }
                (it.sink as StressHistorySink.Database).beforeClose = {
                    closing.complete(Unit)
                    closeGate.await()
                }
            }
        }

        // 關服的停止在單一執行緒上恢復：在那條執行緒排一個空工作，空工作跑完時，之前已排進去的恢復也跑過了。
        val shutdownThread = Executors.newSingleThreadExecutor().asCoroutineDispatcher()
        try {
            val starting = async(Dispatchers.Default) { controller.start(server(), SCENARIO, StressTestMode.Fixed(1), StressRunOptions.DEFAULT, null) }
            entered.await()
            // 立即執行到開始等待為止：關服旗標在放行開啟之前已經設下。
            val stopping = async(shutdownThread, start = CoroutineStart.UNDISPATCHED) { controller.stopForShutdown() }
            assertFalse(stopping.isCompleted, "the shutdown stop did not wait for the start in progress")
            gate.complete(Unit)
            closing.await()
            withContext(shutdownThread) {}
            assertFalse(stopping.isCompleted, "the shutdown stop finished while the database opened during shutdown was still closing")
            closeGate.complete(Unit)

            assertEquals(StressTestStartResult.StorageUnavailable, starting.await())
            stopping.await()
        } finally {
            gate.complete(Unit)
            closeGate.complete(Unit)
            coroutineContext.job.children.forEach { it.join() }
            shutdownThread.close()
        }
        assertNull(controller.environment, "a start published its environment during shutdown")
        assertNull(controller.report(), "a start published a run during shutdown")
        assertFalse(databasePath.exists(), "the database opened during shutdown was not closed and deleted")
    }

    /** 開始指令還在開啟資料庫時，停止要求不排在它後面：沒有執行中的那一輪，立即回報沒有可停止的測試。 */
    @Test
    fun `a stop does not wait for a start that is still opening`() = runBlocking {
        val controller = controller()
        val entered = CompletableDeferred<Unit>()
        val gate = CompletableDeferred<Unit>()
        controller.openEnvironment = { _, _ ->
            entered.complete(Unit)
            gate.await()
            null
        }

        val starting = async(Dispatchers.Default) { controller.start(server(), SCENARIO, StressTestMode.Fixed(1), StressRunOptions.DEFAULT, null) }
        try {
            entered.await()

            // 沒有執行中的那一輪時，停止要求不等開始指令，呼叫當下就有結果。
            val stopping = async(start = CoroutineStart.UNDISPATCHED) { controller.stop() }
            assertTrue(stopping.isCompleted, "the stop waited for the start in progress")
            assertFalse(stopping.await())
        } finally {
            gate.complete(Unit)
        }
        assertEquals(StressTestStartResult.StorageUnavailable, starting.await())
    }

    /** 關服收尾開始之後的開始指令不開啟資料庫，直接回報儲存端不可用。 */
    @Test
    fun `a start after the shutdown began opens nothing`() = runBlocking {
        val controller = controller()
        var opened = false
        controller.openEnvironment = { _, _ ->
            opened = true
            null
        }

        controller.stopForShutdown()

        assertEquals(StressTestStartResult.StorageUnavailable, controller.start(server(), SCENARIO, StressTestMode.Fixed(1), StressRunOptions.DEFAULT, null))
        assertFalse(opened, "a start after the shutdown began opened an environment")
    }

    /** @return 以測試排程器與真的資料環境工廠建立的控制器；這些測試不建立任何一輪，用不到牌譜對局的建立。 */
    private fun controller(): StressTestController = StressTestController(
        environments = StressTestEnvironmentTest.factory(),
        runtimes = unsafe.allocateInstance(RegisteredHistoryGenerationRuntimeFactory::class.java) as RegisteredHistoryGenerationRuntimeFactory,
        scope = TestAppScope(),
        dispatchers = TestDispatchers,
        historySource = StressTestHistorySource(),
        aiDecisionReporter = AiDecisionReporter.NONE,
        failurePolicy = LinkageIsolatingExtensionFailurePolicy(),
    )

    /** @return 略過建構的伺服器。開啟資料環境已替換，不會用到它。 */
    private fun server(): MinecraftServer {
        SharedConstants.tryDetectVersion()
        Bootstrap.bootStrap()
        return unsafe.allocateInstance(DedicatedServer::class.java) as DedicatedServer
    }

    /** 不需要額外生命週期的測試應用作用域。 */
    private class TestAppScope : AppCoroutineScope {
        override val coroutineContext: CoroutineContext = Job() + Dispatchers.Default

        override fun cancel() {
            coroutineContext[Job]?.cancel()
        }

        override suspend fun shutdown(timeout: Duration, cancellationGrace: Duration): Boolean {
            coroutineContext[Job]?.cancel()
            return true
        }
    }

    /** 測試使用的 dispatcher 集合。 */
    private object TestDispatchers : CoroutineDispatchers {
        override val default: CoroutineDispatcher = Dispatchers.Default
        override val io: CoroutineDispatcher = Dispatchers.IO
        override val main: CoroutineDispatcher = Dispatchers.Default
        override val aiDecision: CoroutineDispatcher = Dispatchers.Default
        override val aiDecisionParallelism = 1
    }

    private companion object {
        /** 開始指令使用的對局情境。 */
        val SCENARIO: String = HeadlessHistoryScenarios.all.first().identifier

        /** 配置略過建構的物件。 */
        val unsafe: Unsafe = Unsafe::class.java.getDeclaredField("theUnsafe").apply { isAccessible = true }.get(null) as Unsafe
    }
}
