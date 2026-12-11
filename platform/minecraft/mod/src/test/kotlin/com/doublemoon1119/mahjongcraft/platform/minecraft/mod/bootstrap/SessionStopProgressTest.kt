package com.doublemoon1119.mahjongcraft.platform.minecraft.mod.bootstrap

import com.doublemoon1119.mahjongcraft.flow.common.concurrency.AppCoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.asCoroutineDispatcher
import kotlinx.coroutines.runBlocking
import java.util.concurrent.Executors
import kotlin.coroutines.CoroutineContext
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.time.Duration
import kotlin.time.Duration.Companion.seconds
import kotlin.uuid.Uuid

/** [SessionStopProgress] 決定停止世界時能不能結算計時器與清除衍生狀態的測試。 */
class SessionStopProgressTest {
    /**
     * 只有准入已關閉、工作全部結束、計時器全部結算、場地寫入已排空而且權威寫入已結束時才清除衍生狀態；
     * 准入沒有關閉或工作沒有結束時不結算計時器。
     */
    @Test
    fun `only a fully finished stop clears in place`(): Unit = runBlocking {
        data class Case(
            val quiescent: Boolean,
            val admissionClosed: Boolean = true,
            val unsettled: Set<Uuid> = emptySet(),
            val drained: Boolean = true,
            val retired: Boolean = true,
            val settles: Boolean,
            val clears: Boolean,
        )
        val cases = listOf(
            Case(quiescent = true, settles = true, clears = true),
            Case(quiescent = true, drained = false, settles = true, clears = false),
            Case(quiescent = true, unsettled = setOf(Uuid.random()), settles = true, clears = false),
            Case(quiescent = true, retired = false, settles = true, clears = false),
            Case(quiescent = true, admissionClosed = false, settles = false, clears = false),
            Case(quiescent = false, settles = false, clears = false),
        )
        cases.forEach { case ->
            val progress = SessionStopProgress(waitDispatcher = Dispatchers.Default)
            var settled = false

            progress.shutdownApplicationWork(
                scope = FixedShutdownScope(case.quiescent),
                admissionClosed = case.admissionClosed,
                timeout = 1.seconds,
                cancellationGrace = 1.seconds,
            )
            progress.settleTimers {
                settled = true
                case.unsettled
            }
            if (case.retired) progress.markAuthorityRetired()

            assertEquals(case.settles, settled, "case: $case")
            assertEquals(case.settles, progress.isApplicationWorkQuiescent, "case: $case")
            assertEquals(case.clears, progress.canClearInPlace(case.drained), "case: $case")
        }
    }

    /** 等待應用工作時使用呼叫端給的時限，不用作用域的預設值。 */
    @Test
    fun `the application wait uses the given deadlines`(): Unit = runBlocking {
        val progress = SessionStopProgress(waitDispatcher = Dispatchers.Default)
        val seen = mutableListOf<Duration>()

        progress.shutdownApplicationWork(
            scope = object : AppCoroutineScope {
                override val coroutineContext: CoroutineContext = Job()

                override fun cancel() = Unit

                override suspend fun shutdown(timeout: Duration, cancellationGrace: Duration): Boolean {
                    seen += listOf(timeout, cancellationGrace)
                    return true
                }
            },
            admissionClosed = true,
            timeout = 7.seconds,
            cancellationGrace = 3.seconds,
        )

        assertEquals(listOf(7.seconds, 3.seconds), seen)
    }

    /** 等待工作結束與結算計時器都在指定的調度器上執行，不在呼叫端的執行緒上。 */
    @Test
    fun `both waits run on the wait dispatcher`(): Unit = runBlocking {
        val executor = Executors.newSingleThreadExecutor { runnable -> Thread(runnable, "stop-wait") }
        try {
            val progress = SessionStopProgress(waitDispatcher = executor.asCoroutineDispatcher())
            val threads = mutableListOf<String>()

            progress.shutdownApplicationWork(
                scope = object : AppCoroutineScope {
                    override val coroutineContext: CoroutineContext = Job()

                    override fun cancel() = Unit

                    override suspend fun shutdown(timeout: Duration, cancellationGrace: Duration): Boolean {
                        threads += Thread.currentThread().name.substringBefore(" @")
                        return true
                    }
                },
                admissionClosed = true,
                timeout = 1.seconds,
                cancellationGrace = 1.seconds,
            )
            progress.settleTimers {
                threads += Thread.currentThread().name.substringBefore(" @")
                emptySet()
            }

            assertEquals(listOf("stop-wait", "stop-wait"), threads)
        } finally {
            executor.shutdown()
        }
    }

    /**
     * 停止時回報固定結果的應用作用域。
     *
     * @property quiescent [shutdown] 回報的結果。
     */
    private class FixedShutdownScope(private val quiescent: Boolean) : AppCoroutineScope {
        override val coroutineContext: CoroutineContext = Job()

        override fun cancel() = Unit

        override suspend fun shutdown(timeout: Duration, cancellationGrace: Duration): Boolean = quiescent
    }
}
