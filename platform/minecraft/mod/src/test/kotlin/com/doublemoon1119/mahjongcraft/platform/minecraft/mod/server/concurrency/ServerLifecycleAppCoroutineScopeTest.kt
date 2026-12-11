package com.doublemoon1119.mahjongcraft.platform.minecraft.mod.server.concurrency

import com.doublemoon1119.mahjongcraft.flow.common.concurrency.CoroutineDispatchers
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.CoroutineDispatcher
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.CoroutineStart
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.NonCancellable
import kotlinx.coroutines.async
import kotlinx.coroutines.awaitCancellation
import kotlinx.coroutines.launch
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.test.runTest
import kotlinx.coroutines.withContext
import kotlinx.coroutines.yield
import java.util.concurrent.CountDownLatch
import java.util.concurrent.atomic.AtomicBoolean
import kotlin.concurrent.thread
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertNotSame
import kotlin.test.assertTrue
import kotlin.time.Duration
import kotlin.time.Duration.Companion.milliseconds
import kotlin.time.Duration.Companion.seconds

/** [ServerLifecycleAppCoroutineScope] 對應 integrated/dedicated server session 的生命週期測試。 */
class ServerLifecycleAppCoroutineScopeTest {
    /** 新 server session 必須取消舊 Job 並換成可用的新 Job，停止時再取消目前 Job。 */
    @Test
    fun `test starting a new server session replaces the cancelled job`() {
        val scope = ServerLifecycleAppCoroutineScope(UnconfinedCoroutineDispatchers)
        val initialJob = requireNotNull(scope.coroutineContext[Job])

        scope.startSession()

        val nextJob = requireNotNull(scope.coroutineContext[Job])
        assertNotSame(initialJob, nextJob)
        assertTrue(initialJob.isCancelled)
        assertTrue(nextJob.isActive)

        scope.cancel()
        assertTrue(nextJob.isCancelled)
    }

    /**
     * 停止回報工作是否都已結束：
     *
     * - 時限內完成的工作回報已結束。
     * - 配合取消的工作在寬限內結束，也回報已結束。
     * - 不配合取消的工作在寬限後仍在執行，回報未結束。
     *
     * 時限與寬限以虛擬時間計算。
     */
    @Test
    fun `shutdown reports whether the session work has finished`() = runTest {
        val release = CompletableDeferred<Unit>()
        val cases = listOf<Pair<suspend () -> Unit, Boolean>>(
            suspend {} to true,
            suspend { awaitCancellation() } to true,
            suspend { withContext(NonCancellable) { release.await() } } to false,
        )
        try {
            cases.forEachIndexed { index, (work, quiescent) ->
                val scope = ServerLifecycleAppCoroutineScope(UnconfinedCoroutineDispatchers)
                scope.launch { work() }

                assertEquals(quiescent, scope.shutdown(timeout = 50.milliseconds, cancellationGrace = 50.milliseconds), "case $index")
            }
        } finally {
            release.complete(Unit)
        }
    }

    /**
     * 關閉准入之後：
     *
     * - 新啟動的工作不執行內容；
     * - 關閉之前已經開始的工作不受影響，停止時仍被等待；
     * - 開始新的 session 也不會重新開放准入，關閉前的工作仍屬於原本的 session。
     *
     * 停止的時限以虛擬時間計算，測試放行之前不會推進。
     */
    @Test
    fun `closing admission refuses later launches for good and keeps earlier work joined`() = runTest {
        val scope = ServerLifecycleAppCoroutineScope(UnconfinedCoroutineDispatchers)
        val release = CompletableDeferred<Unit>()
        val earlier = scope.launch { release.await() }
        val ran = AtomicBoolean(false)

        try {
            scope.closeAdmission()
            val later = scope.launch { ran.set(true) }
            scope.startSession()
            val afterRestart = scope.launch { ran.set(true) }

            assertTrue(later.isCancelled)
            assertTrue(afterRestart.isCancelled)
            assertFalse(ran.get())
            assertTrue(earlier.isActive, "work started before the fence keeps running")
            val joined = async { scope.shutdown(timeout = 5.seconds, cancellationGrace = 1.seconds) }
            yield()
            assertFalse(joined.isCompleted, "the stop waits for the earlier work")
            release.complete(Unit)
            assertTrue(joined.await())
            assertFalse(earlier.isCancelled)
        } finally {
            release.complete(Unit)
        }
    }

    /**
     * 關閉前取得的情境啟動的工作屬於原本的 session，由停止等待；與關閉同時發生時，工作不是被等待就是不執行。
     *
     * - 啟動與關閉真的並行；停止不設時限。
     * - 工作以不分派的 dispatcher 執行：被接受時在啟動的呼叫中就開始，所以啟動的執行緒結束時，工作是否開始已經確定。
     * - 開始的工作停在測試的閘門前：工作已經開始時，停止必須還沒返回；放行之後停止才返回，工作已經結束。
     */
    @Test
    fun `a launch racing the fence either runs and is joined or never runs`() {
        repeat(RACE_ROUNDS) { round ->
            val scope = ServerLifecycleAppCoroutineScope(UnconfinedCoroutineDispatchers)
            val ran = AtomicBoolean(false)
            val finished = AtomicBoolean(false)
            val gate = CompletableDeferred<Unit>()
            val start = CountDownLatch(1)
            val launcher = thread {
                start.await()
                scope.launch {
                    ran.set(true)
                    gate.await()
                    finished.set(true)
                }
            }
            start.countDown()
            scope.closeAdmission()
            launcher.join()
            val stopping = CoroutineScope(Dispatchers.Unconfined).async(start = CoroutineStart.UNDISPATCHED) {
                scope.shutdown(timeout = Duration.INFINITE, cancellationGrace = Duration.INFINITE)
            }
            try {
                if (ran.get()) assertFalse(stopping.isCompleted, "round $round: the stop returned while started work was still running")
            } finally {
                gate.complete(Unit)
            }

            assertTrue(runBlocking { stopping.await() }, "round $round")
            assertEquals(ran.get(), finished.get(), "round $round: work that started must be joined to its end")
        }
    }

    /**
     * 關閉准入之前取得的情境，在停止開始等待、原本的工作還沒結束時才用來啟動工作：工作仍屬於原本的 session，停止等它也結束。
     *
     * 停止的時限以虛擬時間計算，測試放行之前不會推進。
     */
    @Test
    fun `work attached through a context taken before the fence is joined`() = runTest {
        val scope = ServerLifecycleAppCoroutineScope(UnconfinedCoroutineDispatchers)
        val captured = scope.coroutineContext
        val earlierRelease = CompletableDeferred<Unit>()
        val lateRelease = CompletableDeferred<Unit>()
        scope.launch { earlierRelease.await() }
        try {
            scope.closeAdmission()
            val joined = async { scope.shutdown(timeout = 5.seconds, cancellationGrace = 1.seconds) }
            yield()

            val late = CoroutineScope(captured).launch { lateRelease.await() }
            earlierRelease.complete(Unit)
            yield()

            assertTrue(late.isActive, "the late child attached to the completing session root")
            assertFalse(joined.isCompleted, "the stop waits for the late child")
            lateRelease.complete(Unit)
            assertTrue(joined.await())
        } finally {
            earlierRelease.complete(Unit)
            lateRelease.complete(Unit)
        }
    }

    /** 不需要 Minecraft 執行緒即可驗證 Job 替換語意的測試 dispatcher。 */
    private object UnconfinedCoroutineDispatchers : CoroutineDispatchers {
        /** CPU 工作使用不分派的測試 dispatcher。 */
        override val default: CoroutineDispatcher = Dispatchers.Unconfined

        /** I/O 工作使用不分派的測試 dispatcher。 */
        override val io: CoroutineDispatcher = Dispatchers.Unconfined

        /** 主執行緒工作使用不分派的測試 dispatcher。 */
        override val main: CoroutineDispatcher = Dispatchers.Unconfined

        /** AI 決策工作使用不分派的測試 dispatcher。 */
        override val aiDecision: CoroutineDispatcher = Dispatchers.Unconfined

        /** 測試允許的 AI 決策平行工作數。 */
        override val aiDecisionParallelism = 1
    }

    private companion object {
        /** 啟動與關閉並行的回合數。 */
        const val RACE_ROUNDS = 200
    }
}
