package com.doublemoon1119.mahjongcraft.platform.minecraft.mod.debug.autotest

import kotlinx.coroutines.runBlocking
import java.time.Clock
import java.time.Instant
import java.time.ZoneOffset
import java.util.concurrent.Executor
import java.util.concurrent.RejectedExecutionException
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertTrue

/** [AutotestServerSampling] 同時最多一次讀取，讀完才判斷，排入或讀取失敗時以原因結束。 */
class AutotestServerSamplingTest {
    /** 只在測試呼叫 [run] 時執行排入的工作。 */
    private class ManualExecutor : Executor {
        /** 排入、還沒執行的工作。 */
        val queued = ArrayDeque<Runnable>()

        override fun execute(command: Runnable) {
            queued += command
        }

        /** 執行排入的第一個工作。 */
        fun run() = queued.removeFirst().run()
    }

    /** 讀取還沒完成時不再排入，也不判斷；完成後在呼叫的執行緒判斷，下一次檢查才排入新的讀取。 */
    @Test
    fun `one read is in flight and evaluated on the caller`() = runBlocking {
        val executor = ManualExecutor()
        var reads = 0
        val sampling = AutotestServerSampling(executor) { ++reads }
        val evaluated = mutableListOf<Pair<Int, Thread>>()
        val evaluate = { read: Int -> AutotestWaitOutcome.Ready(read).also { evaluated += read to Thread.currentThread() } }

        assertTrue(sampling.poll(evaluate) is AutotestWaitOutcome.Pending)
        assertTrue(sampling.poll(evaluate) is AutotestWaitOutcome.Pending)
        assertEquals(1, executor.queued.size)
        executor.run()
        assertEquals(AutotestWaitOutcome.Ready(1), sampling.poll(evaluate))
        assertEquals(listOf(1 to Thread.currentThread()), evaluated)
        assertTrue(sampling.poll(evaluate) is AutotestWaitOutcome.Pending)
        assertEquals(1, executor.queued.size)
    }

    /** 執行緒不接受讀取時失敗。 */
    @Test
    fun `a refused read fails`() = runBlocking {
        val sampling = AutotestServerSampling<Int>({ throw RejectedExecutionException("stopped") }) { 1 }

        val outcome = sampling.poll { AutotestWaitOutcome.Ready(it) }

        assertTrue(outcome is AutotestWaitOutcome.Failed && "stopped" in outcome.reason, "$outcome")
    }

    /** 讀取丟出例外時失敗，不判斷。 */
    @Test
    fun `a thrown read fails without evaluation`() = runBlocking {
        val executor = ManualExecutor()
        val sampling = AutotestServerSampling<Int>(executor) { error("broken read") }
        var evaluations = 0

        sampling.poll { AutotestWaitOutcome.Ready(it).also { evaluations++ } }
        executor.run()
        val outcome = sampling.poll { AutotestWaitOutcome.Ready(it).also { evaluations++ } }

        assertTrue(outcome is AutotestWaitOutcome.Failed && "broken read" in outcome.reason, "$outcome")
        assertEquals(0, evaluations)
    }

    /** 讀取以 [Error] 結束時也是失敗，不往外丟、不判斷。 */
    @Test
    fun `an error from the read fails without evaluation`() = runBlocking {
        val executor = ManualExecutor()
        val sampling = AutotestServerSampling<Int>(executor) { throw AssertionError("broken invariant") }

        sampling.poll { AutotestWaitOutcome.Ready(it) }
        executor.run()
        val outcome = sampling.poll { AutotestWaitOutcome.Ready(it) }

        assertTrue(outcome is AutotestWaitOutcome.Failed && "broken invariant" in outcome.reason, "$outcome")
    }

    /** 伺服器收下讀取後停止、讀取永遠不執行：等待在依附的對象結束時失敗，不會一直等。 */
    @Test
    fun `an undrained read ends with the wait's lifetime`() = runBlocking {
        val executor = ManualExecutor()
        val sampling = AutotestServerSampling(executor) { 1 }
        var stopped = false

        val result = awaitWaitOutcome(
            registration = waits.register(owner = "client", step = "step", operation = "operation", gameTime = 0),
            lifetime = { "The server stopped".takeIf { stopped } },
            gameTime = { 0 },
            pause = { stopped = true },
            poll = { sampling.poll { AutotestWaitOutcome.Ready(it) } },
        )

        assertEquals(AutotestWaitResult.Failed("The server stopped"), result)
        assertEquals(1, executor.queued.size)
    }

    /** 讀取已完成但世界在判斷前換掉：讀到的內容不被採用，以世界換掉結束。 */
    @Test
    fun `a completed read is not used after the world changes`() = runBlocking {
        val executor = ManualExecutor()
        val sampling = AutotestServerSampling(executor) { 1 }
        var swapped = false
        var evaluations = 0

        val result = awaitWaitOutcome(
            registration = waits.register(owner = "client", step = "step", operation = "operation", gameTime = 0),
            lifetime = { "The world changed".takeIf { swapped } },
            gameTime = { 0 },
            pause = {
                executor.run()
                swapped = true
            },
            poll = { sampling.poll { AutotestWaitOutcome.Ready(it).also { evaluations++ } } },
        )

        assertEquals(AutotestWaitResult.Failed("The world changed"), result)
        assertEquals(0, evaluations)
    }

    /** 記憶體中的等待紀錄。 */
    private val waits = AutotestPendingWaits.inMemory(phase = "client", clock = Clock.fixed(Instant.EPOCH, ZoneOffset.UTC))
}
