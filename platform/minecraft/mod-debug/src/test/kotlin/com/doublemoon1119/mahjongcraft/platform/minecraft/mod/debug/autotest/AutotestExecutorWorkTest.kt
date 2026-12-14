package com.doublemoon1119.mahjongcraft.platform.minecraft.mod.debug.autotest

import kotlinx.coroutines.CoroutineStart
import kotlinx.coroutines.cancelAndJoin
import kotlinx.coroutines.launch
import kotlinx.coroutines.runBlocking
import java.util.concurrent.Executor
import java.util.concurrent.RejectedExecutionException
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFailsWith
import kotlin.test.assertFalse
import kotlin.test.assertIs
import kotlin.test.assertTrue

/** [executeDeferred] 在執行緒上執行工作並交回結果。 */
class AutotestExecutorWorkTest {
    /** 只在測試呼叫 [runAll] 時執行排入的工作。 */
    private class ManualExecutor : Executor {
        /** 排入、還沒執行的工作。 */
        private val queued = mutableListOf<Runnable>()

        override fun execute(command: Runnable) {
            queued += command
        }

        /** 依排入順序執行所有工作。 */
        fun runAll() {
            queued.toList().also { queued.clear() }.forEach(Runnable::run)
        }
    }

    /** 工作在執行緒執行之後才完成，以工作的值完成。 */
    @Test
    fun `the result completes after the executor runs the work`() = runBlocking {
        val executor = ManualExecutor()
        val result = executor.executeDeferred { "done" }
        assertFalse(result.isCompleted)

        executor.runAll()

        assertEquals("done", result.await())
    }

    /** 執行緒立即執行工作時，回傳時結果已完成。 */
    @Test
    fun `a direct executor completes the result before returning`() = runBlocking {
        val result = Executor(Runnable::run).executeDeferred { "done" }

        assertTrue(result.isCompleted)
        assertEquals("done", result.await())
    }

    /** 工作丟出例外時以那個例外結束。 */
    @Test
    fun `a thrown work ends the result with its exception`() {
        val executor = ManualExecutor()
        val result = executor.executeDeferred<String> { error("no table") }
        executor.runAll()

        assertEquals("no table", assertIs<IllegalStateException>(result.completionCause()).message)
    }

    /** 等待結果的協程被取消不影響工作，也不影響結果。 */
    @Test
    fun `a cancelled waiter does not cancel the work`() = runBlocking {
        val executor = ManualExecutor()
        val result = executor.executeDeferred { "done" }
        val waiter = launch(start = CoroutineStart.UNDISPATCHED) { result.await() }
        waiter.cancelAndJoin()

        executor.runAll()

        assertEquals("done", result.await())
    }

    /** 執行緒不接受工作時直接丟出。 */
    @Test
    fun `a refused work throws`() {
        assertFailsWith<RejectedExecutionException> { Executor { throw RejectedExecutionException("stopped") }.executeDeferred { "done" } }
    }
}
