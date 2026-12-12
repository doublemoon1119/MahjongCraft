package com.doublemoon1119.mahjongcraft.platform.minecraft.mod.debug.autotest

import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.CoroutineStart
import kotlinx.coroutines.Deferred
import kotlinx.coroutines.async
import kotlinx.coroutines.awaitCancellation
import kotlinx.coroutines.job
import kotlinx.coroutines.launch
import kotlinx.coroutines.runBlocking
import java.time.Clock
import java.time.Instant
import java.time.ZoneOffset
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFailsWith
import kotlin.test.assertNull
import kotlin.test.assertSame
import kotlin.test.assertTrue

/** 沒有時限的等待依檢查結果與等待能否結束收尾，並在任何結束方式下從等待紀錄移除。 */
class AutotestWaitLoopTest {
    /** 記憶體中的等待紀錄。 */
    private val waits = AutotestPendingWaits.inMemory(phase = "client", clock = Clock.fixed(Instant.EPOCH, ZoneOffset.UTC))

    /** 檢查之間的暫停次數。 */
    private var pauses = 0

    /**
     * 以 [poll] 等待，遊戲時間固定為 7。
     *
     * @param lifetime 等待已不可能結束的原因。
     * @param pause 檢查之間的暫停。預設只計數、不暫停。
     * @param poll 每次檢查。
     * @return 等待的結果。
     */
    private suspend fun <T> await(
        lifetime: () -> String? = { null },
        pause: suspend () -> Unit = { pauses++ },
        poll: () -> AutotestWaitOutcome<T>,
    ): AutotestWaitResult<T> = awaitWaitOutcome(
        registration = waits.register(owner = "client", step = "step", operation = "operation", gameTime = 0),
        lifetime = lifetime,
        gameTime = { 7 },
        pause = pause,
        poll = poll,
    )

    /** 還沒等到時記下看到的情況並暫停，等到時回傳值並移除登記。 */
    @Test
    fun `pending observations are recorded until the value is ready`() = runBlocking {
        val observations = mutableListOf<String?>()
        var polls = 0
        val result = await {
            observations += waits.snapshot().waits.single().observation
            if (++polls < 3) AutotestWaitOutcome.Pending("poll $polls") else AutotestWaitOutcome.Ready("value")
        }
        assertEquals(AutotestWaitResult.Ready("value"), result)
        assertEquals(listOf(null, "poll 1", "poll 2"), observations)
        assertEquals(2, pauses)
        assertTrue(waits.snapshot().waits.isEmpty())
    }

    /** 檢查回報不可能等到時以它的原因失敗。 */
    @Test
    fun `a failed poll ends the wait`() = runBlocking {
        val result = await<Unit> { AutotestWaitOutcome.Failed("the table moved on") }
        assertEquals(AutotestWaitResult.Failed("the table moved on"), result)
        assertTrue(waits.snapshot().waits.isEmpty())
    }

    /** 等待已不可能結束時不再檢查，以原因失敗。 */
    @Test
    fun `an ended lifetime fails without another poll`() = runBlocking {
        var polls = 0
        var left = false
        val result = await(lifetime = { if (left) "left the world" else null }) {
            polls++
            left = true
            AutotestWaitOutcome.Pending("waiting")
        }
        assertEquals(AutotestWaitResult.Failed("left the world"), result)
        assertEquals(1, polls)
        assertTrue(waits.snapshot().waits.isEmpty())
    }

    /** 取消照常往外傳，登記仍然移除。 */
    @Test
    fun `cancellation removes the registration`() = runBlocking {
        val polled = CompletableDeferred<Unit>()
        val wait = async(start = CoroutineStart.UNDISPATCHED) {
            await<Unit>(pause = { awaitCancellation() }) {
                polled.complete(Unit)
                AutotestWaitOutcome.Pending("waiting")
            }
        }
        polled.await()
        assertEquals(1, waits.snapshot().waits.size)
        wait.cancel()
        wait.join()
        assertTrue(wait.isCancelled)
        assertTrue(waits.snapshot().waits.isEmpty())
    }

    /** 暫停不讓出執行時，每次檢查前仍確認取消：取消之後不再檢查。 */
    @Test
    fun `cancellation is checked before every poll`() = runBlocking {
        var polls = 0
        val wait = async(start = CoroutineStart.UNDISPATCHED) {
            await {
                polls++
                coroutineContext.job.cancel()
                if (polls < 3) AutotestWaitOutcome.Pending("waiting") else AutotestWaitOutcome.Ready(Unit)
            }
        }
        wait.join()
        assertTrue(wait.isCancelled)
        assertEquals(1, polls)
        assertTrue(waits.snapshot().waits.isEmpty())
    }

    /** 檢查期間等待已不可能結束時，即使檢查回報等到也以失敗結束。 */
    @Test
    fun `a ready poll after the lifetime ended fails`() = runBlocking {
        var left = false
        val result = await(lifetime = { if (left) "left the world" else null }) {
            left = true
            AutotestWaitOutcome.Ready("value")
        }
        assertEquals(AutotestWaitResult.Failed("left the world"), result)
    }

    /** 世界、連線、伺服器任一換掉或伺服器停止時等待不可能結束；只換連線（世界與伺服器相同）也算。 */
    @Test
    fun `the lifetime ends when any anchor changes or the server stops`() {
        val world = Any()
        val connection = Any()
        val server = Any()
        val captured = AutotestWaitAnchors(world, connection, server)
        assertNull(waitLifetimeEnd("load", captured, AutotestWaitAnchors(world, connection, server), serverRunning = true))
        assertEquals(
            expected = "The connection changed while waiting for load",
            actual = waitLifetimeEnd("load", captured, AutotestWaitAnchors(world, Any(), server), serverRunning = true),
        )
        assertEquals("The world changed while waiting for load", waitLifetimeEnd("load", captured, AutotestWaitAnchors(null, connection, server), serverRunning = true))
        assertEquals("The server changed while waiting for load", waitLifetimeEnd("load", captured, AutotestWaitAnchors(world, connection, Any()), serverRunning = true))
        assertEquals("The server stopped while waiting for load", waitLifetimeEnd("load", captured, AutotestWaitAnchors(world, connection, server), serverRunning = false))
        assertNull(waitLifetimeEnd("load", AutotestWaitAnchors(null, null, null), AutotestWaitAnchors(null, null, null), serverRunning = false))
    }

    /** 工作還沒完成、完成、被取消與失敗各自有不同的結果。 */
    @Test
    fun `a deferred maps to distinct outcomes`() = runBlocking {
        assertEquals(AutotestWaitOutcome.Pending("Not finished"), deferredOutcome("load", CompletableDeferred<String>()))
        assertEquals(AutotestWaitOutcome.Ready("done"), deferredOutcome("load", CompletableDeferred("done")))
        val cancelled = CompletableDeferred<String>().apply { cancel() }
        assertEquals(AutotestWaitOutcome.Failed("load was cancelled"), deferredOutcome("load", cancelled))
        val failed = CompletableDeferred<String>().apply { completeExceptionally(IllegalStateException("no table")) }
        assertEquals(AutotestWaitOutcome.Failed("load failed: java.lang.IllegalStateException: no table"), deferredOutcome("load", failed))
    }

    /** 檢查的協程已被取消時，已完成的工作照樣交回結果，不把呼叫端的取消當成工作被取消。 */
    @Test
    fun `a completed deferred is read even when the caller is cancelled`() = runBlocking {
        var outcome: AutotestWaitOutcome<String>? = null
        launch {
            coroutineContext.job.cancel()
            outcome = deferredOutcome("load", CompletableDeferred("done"))
        }.join()
        assertEquals(AutotestWaitOutcome.Ready("done"), outcome)
    }

    /** 工作以 [Error] 結束時也是失敗的結果，不往外丟。 */
    @Test
    fun `an error from the work is a failed outcome`() = runBlocking {
        val failed = CompletableDeferred<String>().apply { completeExceptionally(AssertionError("bad hand")) }
        assertEquals(AutotestWaitOutcome.Failed("load failed: java.lang.AssertionError: bad hand"), deferredOutcome("load", failed))
    }

    /** 已完成的工作的值：正常時回傳值，失敗時丟出原本的例外，被取消時丟出以取消為原因的一般例外。 */
    @Test
    fun `a completed value keeps failures and wraps cancellation`() = runBlocking {
        assertEquals("done", CompletableDeferred("done").completedValue("load"))
        val failure = IllegalArgumentException("no seat")
        val failed = CompletableDeferred<String>().apply { completeExceptionally(failure) }
        assertSame(failure, assertFailsWith<IllegalArgumentException> { failed.completedValue("load") })
        val cancellation = CancellationException("stopped by the action")
        val cancelled = CompletableDeferred<String>().apply { completeExceptionally(cancellation) }
        val wrapped = assertFailsWith<IllegalStateException> { cancelled.completedValue("load") }
        assertEquals("load was cancelled", wrapped.message)
        assertSame(cancellation, wrapped.cause)
    }

    /** 開始的那一步與交回的工作合起來：開始還沒完成或失敗時看開始的那一步，完成後看交回的工作。 */
    @Test
    fun `a nested deferred follows the start and then the work`() = runBlocking {
        val start = CompletableDeferred<Deferred<String>>()
        assertEquals(AutotestWaitOutcome.Pending("Not finished"), nestedDeferredOutcome("load", start))
        val work = CompletableDeferred<String>()
        start.complete(work)
        assertEquals(AutotestWaitOutcome.Pending("Not finished"), nestedDeferredOutcome("load", start))
        work.complete("done")
        assertEquals(AutotestWaitOutcome.Ready("done"), nestedDeferredOutcome("load", start))

        val refused = CompletableDeferred<Deferred<String>>().apply { completeExceptionally(IllegalStateException("no player")) }
        assertEquals(AutotestWaitOutcome.Failed("load failed: java.lang.IllegalStateException: no player"), nestedDeferredOutcome("load", refused))
    }
}
