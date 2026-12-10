package com.doublemoon1119.mahjongcraft.platform.minecraft.mod.server.game.debug.stress

import com.doublemoon1119.mahjongcraft.flow.common.concurrency.AppCoroutineScope
import com.doublemoon1119.mahjongcraft.flow.common.concurrency.CoroutineDispatchers
import com.doublemoon1119.mahjongcraft.flow.server.game.history.generation.HeadlessHistoryScenario
import com.doublemoon1119.mahjongcraft.flow.server.game.orchestration.AiDecisionReporter
import com.doublemoon1119.mahjongcraft.platform.minecraft.mod.extension.LinkageIsolatingExtensionFailurePolicy
import com.doublemoon1119.mahjongcraft.platform.minecraft.mod.server.history.StressTestHistorySource
import com.doublemoon1119.mahjongcraft.platform.minecraft.server.game.debug.history.RegisteredHistoryGenerationRuntimeFactory
import com.doublemoon1119.mahjongcraft.platform.minecraft.server.game.debug.stress.StressTestMode
import com.doublemoon1119.mahjongcraft.platform.minecraft.server.game.debug.stress.StressTestStartResult
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.CoroutineDispatcher
import kotlinx.coroutines.CoroutineStart
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.async
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.withTimeout
import net.minecraft.SharedConstants
import net.minecraft.server.Bootstrap
import net.minecraft.server.MinecraftServer
import net.minecraft.server.dedicated.DedicatedServer
import sun.misc.Unsafe
import java.nio.file.Path
import kotlin.coroutines.CoroutineContext
import kotlin.io.path.createTempDirectory
import kotlin.io.path.exists
import kotlin.test.AfterTest
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertNull
import kotlin.time.Duration
import kotlin.time.Duration.Companion.seconds

/** 驗證關服收尾開始之後，壓力測試不再發布新的一輪。 */
class StressTestControllerTest {
    /** 測試用的資料夾。 */
    private val directory: Path = createTempDirectory("mahjongcraft-stress-controller-test")

    /** 這一輪開啟的壓力測試資料庫主檔。 */
    private val databasePath: Path = directory.resolve("stress-test-history.sqlite")

    /** 刪除測試資料夾。 */
    @AfterTest
    fun deleteDirectory() {
        directory.toFile().deleteRecursively()
    }

    /**
     * 開始指令正在開啟資料庫時開始關服：關服的停止等開始指令結束，開始指令不發布新的一輪，回報儲存端不可用，
     * 並關閉剛開啟的資料庫（正常關閉後刪除檔案）。
     */
    @Test
    fun `a start that is still opening when the server stops does not publish a run`() = runBlocking {
        val controller = controller()
        val entered = CompletableDeferred<Unit>()
        val gate = CompletableDeferred<Unit>()
        controller.openEnvironment = { _, mode ->
            entered.complete(Unit)
            gate.await()
            // 開啟必須成功並建立主檔，否則「檔案不存在」不能證明剛開啟的資料庫已被刪除。
            checkNotNull(StressTestEnvironmentTest.factory().openAt(databasePath, mode)).also {
                check(databasePath.exists()) { "the stress database was not created" }
            }
        }

        val starting = async(Dispatchers.Default) { controller.start(server(), SCENARIO, StressTestMode.Fixed(1), StressRunOptions.DEFAULT, null) }
        val stopping = try {
            withTimeout(10.seconds) { entered.await() }
            // 立即執行到開始等待為止：關服旗標在放行開啟之前已經設下。
            async(Dispatchers.Default, start = CoroutineStart.UNDISPATCHED) { controller.stopForShutdown() }.also {
                assertFalse(it.isCompleted, "the shutdown stop did not wait for the start in progress")
            }
        } finally {
            gate.complete(Unit)
        }

        assertEquals(StressTestStartResult.StorageUnavailable, withTimeout(10.seconds) { starting.await() })
        withTimeout(10.seconds) { stopping.await() }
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
            withTimeout(10.seconds) { entered.await() }

            assertFalse(withTimeout(5.seconds) { controller.stop() })
        } finally {
            gate.complete(Unit)
        }
        assertEquals(StressTestStartResult.StorageUnavailable, withTimeout(10.seconds) { starting.await() })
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
        val SCENARIO: String = HeadlessHistoryScenario.entries.first().identifier

        /** 配置略過建構的物件。 */
        val unsafe: Unsafe = Unsafe::class.java.getDeclaredField("theUnsafe").apply { isAccessible = true }.get(null) as Unsafe
    }
}
