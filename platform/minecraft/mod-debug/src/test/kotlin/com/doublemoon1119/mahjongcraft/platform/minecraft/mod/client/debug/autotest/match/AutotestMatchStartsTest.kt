package com.doublemoon1119.mahjongcraft.platform.minecraft.mod.client.debug.autotest.match

import com.doublemoon1119.mahjongcraft.platform.minecraft.mod.debug.autotest.AUTOTEST_POLL_INTERVAL
import kotlinx.coroutines.CoroutineStart
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.Job
import kotlinx.coroutines.cancelAndJoin
import kotlinx.coroutines.launch
import kotlinx.coroutines.test.advanceTimeBy
import kotlinx.coroutines.test.runCurrent
import kotlinx.coroutines.test.runTest
import java.util.concurrent.Executor
import java.util.concurrent.RejectedExecutionException
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFailsWith
import kotlin.test.assertFalse
import kotlin.test.assertTrue

/** [AutotestMatchStarts] 在呼叫端被取消之後仍等到排入的開局結束。 */
@OptIn(ExperimentalCoroutinesApi::class)
class AutotestMatchStartsTest {
    /** 呼叫端在排入工作執行前被取消：收尾先等排入工作，再等它交回的開局，兩者都結束才完成。 */
    @Test
    fun `settling waits for a queued submission and its start after the caller is cancelled`() = runTest {
        val executor = ManualExecutor()
        val starts = AutotestMatchStarts()
        val start = Job()
        val caller = launch(start = CoroutineStart.UNDISPATCHED) { starts.submit(executor) { start }.await() }
        caller.cancelAndJoin()

        var settled: Boolean? = null
        val settling = launch { settled = starts.settle { true } }
        advanceTimeBy(POLLS)
        assertFalse(settling.isCompleted, "The submission has not run")

        executor.runAll()
        advanceTimeBy(POLLS)
        assertFalse(settling.isCompleted, "The start is still running")

        start.complete()
        advanceTimeBy(POLLS)
        assertTrue(settling.isCompleted)
        assertEquals(true, settled)
    }

    /** 伺服器收下排入工作後停止、工作永遠不執行：收尾不再等，回報沒有全部結束。 */
    @Test
    fun `settling stops waiting when the server stops`() = runTest {
        val starts = AutotestMatchStarts()
        starts.submit(ManualExecutor()) { Job() }
        var running = true

        var settled: Boolean? = null
        val settling = launch { settled = starts.settle { running } }
        advanceTimeBy(POLLS)
        assertFalse(settling.isCompleted)

        running = false
        advanceTimeBy(POLLS)
        assertTrue(settling.isCompleted)
        assertEquals(false, settled)
    }

    /** 開局的工作在伺服器停止後仍沒有結束時，收尾不再等。 */
    @Test
    fun `settling stops waiting for a start when the server stops`() = runTest {
        val executor = ManualExecutor()
        val starts = AutotestMatchStarts()
        starts.submit(executor) { Job() }
        executor.runAll()
        var running = true

        var settled: Boolean? = null
        val settling = launch { settled = starts.settle { running } }
        advanceTimeBy(POLLS)
        assertFalse(settling.isCompleted)

        running = false
        advanceTimeBy(POLLS)
        assertEquals(false, settled)
    }

    /** 排入工作失敗或沒有排入開局時沒有開局要等，收尾照樣完成。 */
    @Test
    fun `a failed or empty submission settles without a start`() = runTest {
        val executor = ManualExecutor()
        val starts = AutotestMatchStarts()
        starts.submit(executor) { error("The player left") }
        starts.submit(executor) { null }
        executor.runAll()

        var settled: Boolean? = null
        launch { settled = starts.settle { true } }
        runCurrent()
        assertEquals(true, settled)
    }

    /** 執行緒不接受工作時直接丟出，不記下任何東西。 */
    @Test
    fun `a rejected submission is not recorded`() = runTest {
        val starts = AutotestMatchStarts()
        assertFailsWith<RejectedExecutionException> { starts.submit({ throw RejectedExecutionException("stopped") }) { Job() } }

        var settled: Boolean? = null
        launch { settled = starts.settle { true } }
        runCurrent()
        assertEquals(true, settled)
    }

    private companion object {
        /** 足夠收尾檢查幾次的時間。 */
        val POLLS = AUTOTEST_POLL_INTERVAL * 3
    }

    /** 由測試決定何時執行工作的執行緒。 */
    private class ManualExecutor : Executor {
        /** 還沒執行的工作。 */
        private val queued = mutableListOf<Runnable>()

        override fun execute(command: Runnable) {
            queued += command
        }

        /** 依排入順序執行所有工作。 */
        fun runAll() {
            queued.toList().also { queued.clear() }.forEach(Runnable::run)
        }
    }
}
