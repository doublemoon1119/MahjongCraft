package com.doublemoon1119.mahjongcraft.platform.minecraft.mod.server.concurrency

import com.doublemoon1119.mahjongcraft.flow.common.concurrency.AppCoroutineScopeImpl
import com.doublemoon1119.mahjongcraft.flow.common.concurrency.CoroutineDispatchers
import com.doublemoon1119.mahjongcraft.flow.common.observer.model.ObserverDecisionDelivery
import com.doublemoon1119.mahjongcraft.flow.common.observer.model.ObserverView
import com.doublemoon1119.mahjongcraft.flow.common.observer.model.ObserverViewUpdate
import com.doublemoon1119.mahjongcraft.flow.common.observer.service.ObserverAudienceSource
import com.doublemoon1119.mahjongcraft.flow.common.observer.service.ObserverConnection
import com.doublemoon1119.mahjongcraft.flow.common.observer.service.ObserverVenueSource
import com.doublemoon1119.mahjongcraft.flow.common.observer.service.ObserverViewSender
import com.doublemoon1119.mahjongcraft.flow.server.observer.ObserverViewReplicator
import com.doublemoon1119.mahjongcraft.flow.server.state.AuthoritativeStateStore
import com.doublemoon1119.mahjongcraft.flow.server.state.AuthoritativeStateUpdate
import com.doublemoon1119.mahjongcraft.platform.minecraft.mod.server.concurrency.ServerStopRunner.StopStep
import com.doublemoon1119.mahjongcraft.platform.minecraft.mod.server.observer.NoTimerSampleSource
import com.doublemoon1119.mahjongcraft.platform.minecraft.mod.server.observer.ZeroMonotonicClock
import com.doublemoon1119.mahjongcraft.platform.minecraft.mod.server.observer.promptlessDecisionProjector
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.CoroutineDispatcher
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.awaitCancellation
import kotlinx.coroutines.cancelAndJoin
import kotlinx.coroutines.job
import kotlinx.coroutines.launch
import kotlinx.coroutines.runBlocking
import java.util.concurrent.ExecutorService
import java.util.concurrent.Executors
import java.util.concurrent.TimeUnit
import kotlin.coroutines.CoroutineContext
import kotlin.test.AfterTest
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFailsWith
import kotlin.test.assertTrue
import kotlin.time.Duration.Companion.milliseconds
import kotlin.time.Duration.Companion.seconds
import kotlin.uuid.Uuid

/** [ServerStopRunner] 的關服收尾等待測試。以單一執行緒模擬伺服器主執行緒。 */
class ServerStopRunnerTest {
    /** 模擬伺服器主執行緒的單一執行緒。 */
    private val executor: ExecutorService = Executors.newSingleThreadExecutor { runnable ->
        Thread(runnable, "fake-server-main").apply { isDaemon = true }
    }

    /** 模擬主執行緒的執行緒實例。 */
    private val mainThread: Thread = executor.submit<Thread> { Thread.currentThread() }.get()

    /** 排給模擬主執行緒的工作佇列。 */
    private val queue = MainThreadTaskQueue()

    /** 比照伺服器排程器：已在主執行緒時直接執行，否則排入佇列並請主執行緒處理。 */
    private val mainDispatcher = object : CoroutineDispatcher() {
        override fun isDispatchNeeded(context: CoroutineContext): Boolean = Thread.currentThread() !== mainThread

        override fun dispatch(context: CoroutineContext, block: Runnable) {
            queue.enqueue(block)
            executor.execute { queue.drain() }
        }
    }

    /** 受測的關服收尾執行器。 */
    private val runner = ServerStopRunner(mainDispatcher = mainDispatcher, drain = queue)

    /** 關閉模擬主執行緒。 */
    @AfterTest
    fun shutdownExecutor() {
        executor.shutdownNow()
    }

    /**
     * 主執行緒上的同步持有同步鎖、在交付桌子移除時排隊等權威狀態的鎖時開始關服：收尾在主執行緒處理工作，
     * 同步得以完成並釋放同步鎖，作用域關閉與清除同步狀態都在時限內完成。
     */
    @Test
    fun `stop cleanup completes while a main-thread replication still holds its lock`() {
        val venueId = Uuid.random()
        val connection = object : ObserverConnection {
            override val observerId: Uuid = Uuid.random()
        }
        val store = AuthoritativeStateStore()
        val sessionScope = AppCoroutineScopeImpl(dispatchers(mainDispatcher))
        val replicator = ObserverViewReplicator(
            store = store,
            projector = { _, _, _, _ -> ObserverView.HIDDEN },
            decisionProjector = promptlessDecisionProjector(),
            timerSource = NoTimerSampleSource(),
            clock = ZeroMonotonicClock,
            audience = object : ObserverAudienceSource {
                override fun trackingObserversById(): Map<Uuid, Set<Uuid>> = emptyMap()

                override fun isTracking(venueId: Uuid, observerId: Uuid): Boolean = false

                override fun interactingObserversById(): Map<Uuid, Set<Uuid>> = emptyMap()

                override fun isInteracting(venueId: Uuid, observerId: Uuid): Boolean = false

                override fun currentConnection(observerId: Uuid): ObserverConnection? = connection.takeIf { it.observerId == observerId }
            },
            sender = object : ObserverViewSender {
                override fun beginEpoch(connection: ObserverConnection, epoch: Long): Boolean = true

                override fun send(connection: ObserverConnection, venueId: Uuid, epoch: Long, update: ObserverViewUpdate, source: Any?): Boolean = true

                override fun captureSource(venueId: Uuid): ObserverVenueSource = object : ObserverVenueSource {}

                override fun sendDecision(
                    connection: ObserverConnection,
                    venueId: Uuid,
                    epoch: Long,
                    decision: ObserverDecisionDelivery,
                    source: ObserverVenueSource,
                ): Boolean = true

                override suspend fun invalidateVenue(connections: Set<ObserverConnection>, venueId: Uuid, requestId: Uuid): Boolean {
                    store.update { state -> AuthoritativeStateUpdate(state = state, result = Unit) }
                    return true
                }
            },
        )
        replicator.requestVenueInvalidation(
            id = venueId,
            capturedConnections = setOf(connection),
            requestId = Uuid.random(),
            isStillValid = { true },
            qualifiedConnections = { emptySet() },
        )
        val background = CoroutineScope(SupervisorJob() + Dispatchers.Default)
        val holderEntered = CompletableDeferred<Unit>()
        val release = CompletableDeferred<Unit>()
        try {
            background.launch {
                store.update { state ->
                    holderEntered.complete(Unit)
                    release.await()
                    AuthoritativeStateUpdate(state = state, result = Unit)
                }
            }
            runBlocking { holderEntered.await() }

            val unfinished = executor.submit<List<String>> {
                sessionScope.launch(mainDispatcher) { replicator.replicate() }
                release.complete(Unit)
                runner.run(
                    steps = listOf(
                        StopStep("shutdown application scope") { sessionScope.shutdown(500.milliseconds) },
                        StopStep("stop observer replication") { replicator.clearAll() },
                    ),
                    timeout = 5.seconds,
                )
            }

            assertEquals(emptyList(), unfinished.get(5, TimeUnit.SECONDS))
        } finally {
            // 等背景工作完成解鎖及喚醒排程，再由測試收尾關閉模擬主執行緒。
            runBlocking { background.coroutineContext.job.cancelAndJoin() }
        }
    }

    /** 收尾一直無法完成時在時限後放行，取消卡住的步驟，並回報它與之後未執行的步驟。 */
    @Test
    fun `stop cleanup gives up after the timeout`() {
        val log = mutableListOf<String>()

        val unfinished = executor.submit<List<String>> {
            runner.run(
                steps = listOf(
                    StopStep("first") { log += "first" },
                    StopStep("wait forever") {
                        try {
                            awaitCancellation()
                        } finally {
                            log += "cancelled"
                        }
                    },
                    StopStep("after") { log += "after" },
                ),
                timeout = 200.milliseconds,
            )
        }

        assertEquals(listOf("wait forever", "after"), unfinished.get(5, TimeUnit.SECONDS))
        assertEquals(listOf("first", "cancelled"), log)
    }

    /** 一般步驟逾時被取消後，最後的收尾步驟仍依序執行。 */
    @Test
    fun `final steps run after the other steps time out`() {
        val log = mutableListOf<String>()

        val unfinished = executor.submit<List<String>> {
            runner.run(
                steps = listOf(
                    StopStep("wait forever") { awaitCancellation() },
                    StopStep("skipped") { log += "skipped" },
                ),
                finalSteps = listOf(
                    StopStep("release") { log += "release" },
                    StopStep("clear") { log += "clear" },
                ),
                timeout = 200.milliseconds,
            )
        }

        assertEquals(listOf("wait forever", "skipped"), unfinished.get(5, TimeUnit.SECONDS))
        assertEquals(listOf("release", "clear"), log)
    }

    /** 最後的收尾步驟有自己的時限，卡住時也會放行並回報。 */
    @Test
    fun `final steps give up after their own timeout`() {
        val unfinished = executor.submit<List<String>> {
            runner.run(
                steps = emptyList(),
                finalSteps = listOf(StopStep("stuck final") { awaitCancellation() }),
                finalTimeout = 200.milliseconds,
            )
        }

        assertEquals(listOf("stuck final"), unfinished.get(5, TimeUnit.SECONDS))
    }

    /** 一個最後收尾步驟卡住到逾時，之後的最後收尾步驟仍各自執行。 */
    @Test
    fun `a stuck final step does not skip the final steps after it`() {
        val log = mutableListOf<String>()

        val unfinished = executor.submit<List<String>> {
            runner.run(
                steps = emptyList(),
                finalSteps = listOf(
                    StopStep("stuck final") { awaitCancellation() },
                    StopStep("detach") { log += "detach" },
                    StopStep("clear") { log += "clear" },
                ),
                finalTimeout = 200.milliseconds,
            )
        }

        assertEquals(listOf("stuck final"), unfinished.get(5, TimeUnit.SECONDS))
        assertEquals(listOf("detach", "clear"), log)
    }

    /**
     * 等待本身拋出例外時，那一段的工作被取消，尚未執行的一般步驟不再前進；之後仍嘗試每一個最後步驟，即使前一個最後步驟的等待也拋出例外。
     * 全部嘗試完才拋出第一個例外，其餘依發生順序為它的 suppressed。
     *
     * 以受控的佇列製造「已排入但尚未執行」：拋出例外的等待不處理任何工作。
     */
    @Test
    fun `a failing wait stops the steps and still tries every final step`() {
        val log = mutableListOf<String>()
        val pending = ArrayDeque<Runnable>()
        val dispatcher = object : CoroutineDispatcher() {
            override fun dispatch(context: CoroutineContext, block: Runnable) {
                pending += block
            }
        }
        val waitFailures = ArrayDeque(listOf<Throwable?>(IllegalStateException("wait 1"), null, IllegalStateException("wait 2"), null, null))
        val drain = MainThreadDrain { isDone, _ ->
            waitFailures.removeFirst()?.let { throw it }
            while (!isDone()) pending.removeFirst().run()
            true
        }
        val controlled = ServerStopRunner(mainDispatcher = dispatcher, drain = drain)

        val failure = assertFailsWith<IllegalStateException> {
            controlled.run(
                steps = listOf(StopStep("first") { log += "first" }, StopStep("second") { log += "second" }),
                finalSteps = listOf(StopStep("final 1") { log += "final 1" }, StopStep("final 2") { log += "final 2" }),
            )
        }

        assertEquals("wait 1", failure.message)
        assertEquals(listOf("wait 2"), failure.suppressed.map { it.message })
        assertEquals(listOf("final 2"), log)
        assertTrue(waitFailures.isEmpty())
    }

    /** 步驟依清單順序執行。單一步驟失敗（包括步驟自己丟出取消）只回報該步驟，之後的步驟照常執行。 */
    @Test
    fun `steps run in order and a failing step does not stop the rest`() {
        val log = mutableListOf<String>()

        val unfinished = executor.submit<List<String>> {
            runner.run(
                steps = listOf(
                    StopStep("first") { log += "first" },
                    StopStep("failing") { error("stop failure") },
                    StopStep("cancelling itself") { throw CancellationException("step cancelled itself") },
                    StopStep("last") { log += "last" },
                ),
                timeout = 5.seconds,
            )
        }

        assertEquals(listOf("failing", "cancelling itself"), unfinished.get(5, TimeUnit.SECONDS))
        assertEquals(listOf("first", "last"), log)
    }

    /**
     * 建立以指定排程器作為主執行緒的 dispatcher 集合。
     *
     * @param main 模擬主執行緒的排程器。
     * @return 其餘工作使用 [Dispatchers.Default] 的 dispatcher 集合。
     */
    private fun dispatchers(main: CoroutineDispatcher): CoroutineDispatchers = object : CoroutineDispatchers {
        override val default: CoroutineDispatcher = Dispatchers.Default
        override val io: CoroutineDispatcher = Dispatchers.Default
        override val main: CoroutineDispatcher = main
        override val aiDecision: CoroutineDispatcher = Dispatchers.Default
        override val aiDecisionParallelism: Int = 1
    }
}
