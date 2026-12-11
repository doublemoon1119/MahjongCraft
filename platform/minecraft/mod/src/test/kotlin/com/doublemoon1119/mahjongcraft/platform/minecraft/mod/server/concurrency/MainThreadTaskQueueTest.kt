package com.doublemoon1119.mahjongcraft.platform.minecraft.mod.server.concurrency

import java.util.concurrent.Executors
import java.util.concurrent.TimeUnit
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertTrue
import kotlin.time.Duration.Companion.milliseconds
import kotlin.time.Duration.Companion.seconds
import kotlin.time.TestTimeSource

/** [MainThreadTaskQueue] 的執行批次與關服等待測試。 */
class MainThreadTaskQueueTest {
    /** 一次處理只執行呼叫當下已排入的工作，處理期間新排入的工作留給下一次。 */
    @Test
    fun `drain runs only the tasks queued when it started`() {
        val queue = MainThreadTaskQueue()
        val log = mutableListOf<String>()
        queue.enqueue {
            log += "first"
            queue.enqueue { log += "added while draining" }
        }
        queue.enqueue { log += "second" }

        assertEquals(2, queue.drain())
        assertEquals(listOf("first", "second"), log)

        assertEquals(1, queue.drain())
        assertEquals(listOf("first", "second", "added while draining"), log)
    }

    /**
     * 等待期間由其他執行緒排入的工作會被執行，完成條件成立後立即返回。
     *
     * 時間來源不會自己前進，所以不會逾時。另一個執行緒在抽取開始之後才排入工作。這裡確認跨執行緒排入的工作會被執行，
     * 不確認等待中的抽取被喚醒的時機。
     */
    @Test
    fun `drainUntil runs tasks queued by other threads until the condition holds`() {
        val queue = MainThreadTaskQueue(TestTimeSource())
        val worker = Executors.newSingleThreadExecutor()
        var done = false
        try {
            val enqueued = worker.submit {
                while (!queue.hasDrainingThread) Thread.onSpinWait()
                queue.enqueue { done = true }
            }

            assertTrue(queue.drainUntil(isDone = { done }, timeout = 5.seconds))
            enqueued.get()
        } finally {
            worker.shutdown()
            worker.awaitTermination(Long.MAX_VALUE, TimeUnit.DAYS)
        }
    }

    /** 完成條件一直不成立時在時限後返回 false，不會無限等待。每次檢查完成條件時時間前進一段。 */
    @Test
    fun `drainUntil gives up after the timeout`() {
        val time = TestTimeSource()
        val queue = MainThreadTaskQueue(time)
        var checks = 0

        val result = queue.drainUntil(
            isDone = {
                checks++
                time += 40.milliseconds
                false
            },
            timeout = 100.milliseconds,
        )

        assertFalse(result)
        assertEquals(3, checks)
    }
}
