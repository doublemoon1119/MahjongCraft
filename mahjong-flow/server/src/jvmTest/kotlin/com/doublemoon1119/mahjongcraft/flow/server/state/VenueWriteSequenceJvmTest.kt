package com.doublemoon1119.mahjongcraft.flow.server.state

import com.doublemoon1119.mahjongcraft.flow.common.error.internal.ExtensionFailurePolicy
import com.doublemoon1119.mahjongcraft.flow.server.game.service.GameFailureDiagnosticsReporter
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.CoroutineDispatcher
import kotlinx.coroutines.Runnable
import kotlinx.coroutines.asCoroutineDispatcher
import kotlinx.coroutines.async
import kotlinx.coroutines.awaitAll
import kotlinx.coroutines.awaitCancellation
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.withTimeout
import java.util.concurrent.ConcurrentHashMap
import java.util.concurrent.ConcurrentLinkedQueue
import java.util.concurrent.CopyOnWriteArrayList
import java.util.concurrent.CountDownLatch
import java.util.concurrent.Executor
import java.util.concurrent.ExecutorService
import java.util.concurrent.Executors
import java.util.concurrent.RejectedExecutionException
import java.util.concurrent.Semaphore
import java.util.concurrent.TimeUnit
import java.util.concurrent.atomic.AtomicBoolean
import java.util.concurrent.atomic.AtomicInteger
import kotlin.coroutines.CoroutineContext
import kotlin.test.AfterTest
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertTrue
import kotlin.time.Duration.Companion.seconds
import kotlin.uuid.Uuid

/** [VenueWriteSequence] 在真實執行緒與會拒絕工作的調度器上的順序與結算。 */
class VenueWriteSequenceJvmTest {
    /** 受測場地。 */
    private val venue = Uuid.random()

    /** 壓力測試與中止測試的交接執行者。 */
    private val worker: ExecutorService = Executors.newFixedThreadPool(WORKER_THREADS)

    @AfterTest
    fun shutDown() {
        worker.shutdownNow()
    }

    /**
     * 中間批次 B 首次派送被拒絕，C 正常派送：
     * - B 的步驟不執行，放棄回呼只呼叫一次，而且在 A 結束之後。
     * - 放棄回呼的錯誤交給接收點之後，C 才排入執行。
     * - 交接的父 Job 最終結束。
     */
    @Test
    fun `a batch rejected on its first dispatch is settled in order`() = runBlocking {
        val harness = RejectingHarness()
        val order = CopyOnWriteArrayList<String>()
        val pendingDuringB = CopyOnWriteArrayList<Int>()
        val sequence = sequence(harness.dispatcher) { _, failures -> harness.record(order, pendingDuringB, "B delivered ${failures.size}") }
        val aGate = CompletableDeferred<Unit>()
        sequence.write(venue) {
            handOff("A") {
                aGate.await()
                order += "A"
            }
        }
        harness.runAll()

        harness.rejectNext.set(true)
        sequence.write(venue) { handOff("B", onAbandoned = { abandonB(harness, order, pendingDuringB) }) { order += "B ran" } }
        harness.awaitRedispatchedRun()
        sequence.write(venue) { handOff("C", onAbandoned = { order += "C abandoned" }) { order += "C ran" } }
        harness.runAll()
        aGate.complete(Unit)
        harness.runAll()

        assertFinished(sequence)
        assertEquals(listOf("A", "B abandoned", "B delivered 1", "C ran"), order)
        assertEquals(listOf(0, 0), pendingDuringB, "C is not scheduled before B is settled")
    }

    /**
     * B 與 C 都在等前一批，A 結束後喚醒 B 的派送被拒絕：
     * - B 放棄，放棄回呼只呼叫一次。
     * - 放棄回呼的錯誤交給接收點之後，C 才排入執行，並照常執行。
     */
    @Test
    fun `a batch rejected while resuming is settled in order`() = runBlocking {
        val harness = RejectingHarness()
        val order = CopyOnWriteArrayList<String>()
        val pendingDuringB = CopyOnWriteArrayList<Int>()
        val sequence = sequence(harness.dispatcher) { _, failures -> harness.record(order, pendingDuringB, "B delivered ${failures.size}") }
        val aGate = CompletableDeferred<Unit>()
        sequence.write(venue) {
            handOff("A") {
                aGate.await()
                order += "A"
            }
        }
        sequence.write(venue) { handOff("B", onAbandoned = { abandonB(harness, order, pendingDuringB) }) { order += "B ran" } }
        sequence.write(venue) { handOff("C", onAbandoned = { order += "C abandoned" }) { order += "C ran" } }
        harness.runAll()

        aGate.complete(Unit)
        harness.rejectNext.set(true)
        // 只執行 A 的恢復；B 在其他執行緒結算期間測試執行緒不取任何工作，提早排入的 C 會留在佇列中被看見。
        assertEquals(1, harness.pendingCount)
        harness.runOne()
        harness.awaitRedispatchedRun()
        harness.runAll()

        assertFinished(sequence)
        assertEquals(listOf("A", "B abandoned", "B delivered 1", "C ran"), order)
        assertEquals(listOf(0, 0), pendingDuringB, "C is not scheduled before B is settled")
    }

    /**
     * B 的放棄回呼：記錄後丟錯，讓錯誤交給接收點。
     *
     * @param harness 執行交接的工具。
     * @param order 結算順序。
     * @param pendingCounts 每次結算時的排隊工作數。
     */
    private fun abandonB(harness: RejectingHarness, order: MutableList<String>, pendingCounts: MutableList<Int>) {
        harness.record(order, pendingCounts, "B abandoned")
        throw IllegalStateException("B returned with a failure")
    }

    /**
     * 關閉序列後確認排空，交接的父 Job 也結束。
     *
     * @param sequence 受測序列。
     */
    private suspend fun assertFinished(sequence: VenueWriteSequence) {
        sequence.close()
        assertTrue(sequence.awaitDrained(5.seconds))
        withTimeout(5.seconds) { sequence.handoffJob.join() }
    }

    /** 多執行緒同時寫入少數場地：同一場地不重疊持有，交接依提交順序執行，最後全部排空。 */
    @Test
    fun `concurrent writes keep each venue exclusive and its handoffs in commit order`() = runBlocking {
        val sequence = sequence()
        val venues = List(4) { Uuid.random() }
        val holders = ConcurrentHashMap<Uuid, AtomicInteger>()
        val committed = ConcurrentHashMap<Uuid, MutableList<Int>>()
        val handedOff = ConcurrentHashMap<Uuid, MutableList<Int>>()
        val overlaps = AtomicInteger()
        val writers = Executors.newFixedThreadPool(8)
        try {
            val writerDispatcher = writers.asCoroutineDispatcher()
            (0 until 2_000).map { index ->
                async(writerDispatcher) {
                    val target = venues[index % venues.size]
                    sequence.write(target) {
                        val holding = holders.getOrPut(target) { AtomicInteger() }
                        if (holding.incrementAndGet() != 1) overlaps.incrementAndGet()
                        val order = committed.getOrPut(target) { mutableListOf() }.let { list ->
                            list += index
                            list.size
                        }
                        holding.decrementAndGet()
                        handOff("record") { handedOff.getOrPut(target) { mutableListOf() } += order }
                    }
                }
            }.awaitAll()
            sequence.close()
            assertTrue(sequence.awaitDrained(10.seconds))
        } finally {
            writers.shutdownNow()
        }
        assertEquals(0, overlaps.get())
        venues.forEach { target ->
            val count = committed.getValue(target).size
            assertEquals((1..count).toList(), handedOff.getValue(target))
        }
        assertEquals(0, sequence.registeredVenueCount)
    }

    /** 大量批次排在卡住的步驟後面時中止：全部放棄、各自交還一次，不耗盡呼叫堆疊。 */
    @Test
    fun `aborting a long queue of batches abandons each step once`() = runBlocking {
        val sequence = sequence()
        val returned = AtomicInteger()
        val blocked = CountDownLatch(1)
        sequence.write(venue) {
            handOff("blocked") {
                blocked.countDown()
                awaitCancellation()
            }
        }
        assertTrue(blocked.await(5, TimeUnit.SECONDS))
        repeat(BATCHES) {
            sequence.write(venue) { handOff("queued", onAbandoned = { returned.incrementAndGet() }) { } }
        }
        sequence.abort()
        assertTrue(sequence.awaitDrained(30.seconds))
        assertEquals(BATCHES, returned.get())
        assertEquals(BATCHES.toLong(), sequence.abandonedSteps)
    }

    /**
     * 建立受測序列。
     *
     * @param dispatcher 執行交接的調度器。
     * @param failureSink 接收無法隔離的錯誤。
     * @return 受測序列。
     */
    private fun sequence(
        dispatcher: CoroutineDispatcher = worker.asCoroutineDispatcher(),
        failureSink: VenueHandoffFailureSink = VenueHandoffFailureSink { _, _ -> },
    ): VenueWriteSequence = VenueWriteSequence(
        dispatcher = dispatcher,
        reporter = GameFailureDiagnosticsReporter.NONE,
        failurePolicy = ExtensionFailurePolicy.Default,
        failureSink = failureSink,
    )

    /**
     * 由測試執行緒逐一執行交接的調度器，可要求拒絕下一次派送。
     *
     * 底層執行者經 `asCoroutineDispatcher()` 包裝：被拒絕的工作會被取消並改派到其他執行緒。外層再包一次，
     * 記下改派的工作何時執行完。
     */
    private class RejectingHarness {
        /** 下一次派送是否拒絕。 */
        val rejectNext = AtomicBoolean(false)

        /** 等待測試執行緒執行的工作。 */
        private val pending = ConcurrentLinkedQueue<Runnable>()

        /** 改派到其他執行緒的工作執行完的次數。 */
        private val redispatchedRuns = Semaphore(0)

        /** 建立這個工具的測試執行緒。 */
        private val testThread = Thread.currentThread()

        /** 排隊並可拒絕的底層調度器。 */
        private val queued = Executor { task ->
            if (rejectNext.getAndSet(false)) throw RejectedExecutionException("rejected once")
            pending += task
        }.asCoroutineDispatcher()

        /** 交給受測序列的調度器。 */
        val dispatcher = object : CoroutineDispatcher() {
            override fun dispatch(context: CoroutineContext, block: Runnable) {
                queued.dispatch(context) {
                    try {
                        block.run()
                    } finally {
                        if (Thread.currentThread() !== testThread) redispatchedRuns.release()
                    }
                }
            }
        }

        /** 正在排隊的工作數。 */
        val pendingCount: Int
            get() = pending.size

        /** 在測試執行緒上執行排隊的第一個工作。 */
        fun runOne() {
            checkNotNull(pending.poll()) { "no task is pending" }.run()
        }

        /** 在測試執行緒上執行排隊的工作，直到佇列為空。 */
        fun runAll() {
            while (true) (pending.poll() ?: return).run()
        }

        /** 等改派到其他執行緒的一個工作執行完。 */
        fun awaitRedispatchedRun() {
            assertTrue(redispatchedRuns.tryAcquire(5, TimeUnit.SECONDS), "the redispatched task did not run")
        }

        /**
         * 記錄一次結算，以及當下還在排隊的工作數。
         *
         * @param order 結算順序。
         * @param pendingCounts 每次結算時的排隊工作數。
         * @param entry 要記錄的結算。
         */
        fun record(order: MutableList<String>, pendingCounts: MutableList<Int>, entry: String) {
            pendingCounts += pending.size
            order += entry
        }
    }

    private companion object {
        /** 中止時排隊的批次數。 */
        const val BATCHES = 20_000

        /** 交接執行者的執行緒數。 */
        const val WORKER_THREADS = 4
    }
}
