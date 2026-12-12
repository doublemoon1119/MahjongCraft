package com.doublemoon1119.mahjongcraft.flow.server.game.orchestration

import com.doublemoon1119.mahjongcraft.flow.common.error.internal.ExtensionFailurePolicy
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.asCoroutineDispatcher
import kotlinx.coroutines.async
import kotlinx.coroutines.awaitAll
import kotlinx.coroutines.launch
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.yield
import java.util.concurrent.Executors
import java.util.concurrent.TimeUnit
import java.util.concurrent.atomic.AtomicBoolean
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertTrue
import kotlin.time.Duration
import kotlin.uuid.Uuid

/** [AiDecisionExecutor.takeUnfinishedStrategyPeak] 在多條執行緒同時開始、結束策略工作時仍不漏算。 */
class AiDecisionExecutorPeakConcurrencyTest {
    /**
     * 每次讀取峰值前先看當下的工作數。讀到的峰值涵蓋那個時刻，因此不得小於它。讀取與重設若分開進行，期間開始的工作會被漏掉，
     * 峰值就可能小於當下的數量。
     *
     * - 決策沒有時限，所有工作都由策略自己結束。
     * - 第一個決策停在策略內，直到讀取端讀完第一次，所以至少有一次讀取發生在有工作執行時。
     * - 呼叫端都結束後關閉並等待執行策略的執行緒，工作結束時的計數更新都完成後才檢查歸零。
     * - 讀取與重設分開的錯誤要在某個工作剛好於兩者之間開始時才會顯現，這部分仍是壓力測試，不保證每次都抓到。
     */
    @Test
    fun `peak reads never miss calls running during the read`() = runBlocking {
        val workerPool = Executors.newFixedThreadPool(WORKER_THREADS)
        val workers = workerPool.asCoroutineDispatcher()
        val readers = Executors.newSingleThreadExecutor().asCoroutineDispatcher()
        try {
            val executor = AiDecisionExecutor(
                dispatcher = workers,
                capacity = CAPACITY,
                failurePolicy = ExtensionFailurePolicy.Default,
                timeout = Duration.INFINITE,
            )
            val done = AtomicBoolean(false)
            val violations = mutableListOf<String>()
            var reads = 0
            val firstRunning = CompletableDeferred<Int>()
            val heldEntered = CompletableDeferred<Unit>()
            val firstRead = CompletableDeferred<Unit>()
            val playerId = Uuid.random()
            val held = async(Dispatchers.Default) {
                executor.decide(gameId = Uuid.random(), matchId = Uuid.random(), playerId = playerId, strategyKey = null, decide = {
                    heldEntered.complete(Unit)
                    firstRead.await()
                    "held"
                }, fallback = { "fallback" })
            }
            heldEntered.await()
            val reader = launch(readers) {
                do {
                    val finished = done.get()
                    val running = executor.unfinishedStrategyCalls
                    val peak = executor.takeUnfinishedStrategyPeak()
                    firstRunning.complete(running)
                    reads++
                    firstRead.complete(Unit)
                    if (peak < running || peak > CAPACITY) violations += "peak=$peak running=$running"
                } while (!finished)
            }
            try {
                (1..CALLERS).map {
                    async(Dispatchers.Default) {
                        repeat(DECISIONS_PER_CALLER) {
                            executor.decide(gameId = Uuid.random(), matchId = Uuid.random(), playerId = playerId, strategyKey = null, decide = {
                                yield()
                                "decided"
                            }, fallback = { "fallback" })
                        }
                    }
                }.awaitAll()
                assertEquals("held", held.await())
            } finally {
                done.set(true)
                firstRead.complete(Unit)
                reader.join()
            }
            workerPool.shutdown()
            workerPool.awaitTermination(Long.MAX_VALUE, TimeUnit.DAYS)

            assertEquals(emptyList(), violations)
            assertTrue(firstRunning.await() >= 1, "The first read saw the held decision running")
            assertEquals(0, executor.unfinishedStrategyCalls)
            executor.takeUnfinishedStrategyPeak()
            assertEquals(0, executor.takeUnfinishedStrategyPeak())
        } finally {
            workerPool.shutdown()
            workerPool.awaitTermination(Long.MAX_VALUE, TimeUnit.DAYS)
            workers.close()
            readers.close()
        }
    }

    private companion object {
        /** 執行策略的執行緒數。 */
        const val WORKER_THREADS = 4

        /** 策略工作可同時執行的容量上限。 */
        const val CAPACITY = 6

        /** 同時發出決策的呼叫端數。 */
        const val CALLERS = 8

        /** 每個呼叫端發出的決策數。 */
        const val DECISIONS_PER_CALLER = 2_000
    }
}
