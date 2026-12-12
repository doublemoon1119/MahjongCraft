package com.doublemoon1119.mahjongcraft.platform.minecraft.mod.debug.autotest

import com.doublemoon1119.mahjongcraft.testing.flow.common.concurrency.runCurrentUntil
import kotlinx.coroutines.CoroutineDispatcher
import kotlinx.coroutines.test.StandardTestDispatcher
import kotlinx.coroutines.test.TestCoroutineScheduler
import kotlinx.serialization.json.Json
import java.nio.file.Files
import java.time.Clock
import java.time.Instant
import java.time.ZoneOffset
import java.util.Collections
import java.util.concurrent.ConcurrentLinkedQueue
import java.util.concurrent.CountDownLatch
import java.util.concurrent.atomic.AtomicReference
import kotlin.concurrent.thread
import kotlin.io.path.createTempDirectory
import kotlin.io.path.readText
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNull
import kotlin.test.assertTrue
import kotlin.test.fail
import kotlin.time.Duration

/** 等待紀錄記下還在進行的等待與最後看到的情況，只寫出比上次成功寫出更新的版本。 */
class AutotestPendingWaitsTest {
    /** 固定的時鐘。 */
    private val clock: Clock = Clock.fixed(Instant.parse("2026-12-12T00:00:00Z"), ZoneOffset.UTC)

    /** 寫出的紀錄，依寫出順序。背景寫出與測試執行緒都會讀寫。 */
    private val written: MutableList<AutotestPendingWaitRecord> = Collections.synchronizedList(mutableListOf())

    /** 下一次寫出要做的事，在記下內容之前執行。 */
    @Volatile
    private var beforeWrite: () -> Unit = {}

    /** 寫到 [written] 的等待紀錄。停止的等待沒有上限，結果不依賴背景寫出多快結束；放棄最後一次寫出另外測試。 */
    private val waits = AutotestPendingWaits(runId = "run", target = "target", phase = "client", clock = clock, stopWait = Duration.INFINITE) { text ->
        beforeWrite()
        written += Json.decodeFromString(AutotestPendingWaitRecord.serializer(), text)
    }

    /** 登記、記下情況與結束都反映在寫出的紀錄中，依開始順序排列；最後一項結束後寫出空的清單。 */
    @Test
    fun `the record lists active waits with their last observation`() {
        val first = waits.register(owner = "client", step = "hand-order-arrival", operation = "fixture load", gameTime = 10)
        val second = waits.register(owner = "client", step = "hand-order-arrival", operation = "packet release", gameTime = null)
        first.observe("pass 3: 12 of 14 drawn", gameTime = 12)
        waits.publishIfChanged()
        val record = written.single()
        assertEquals(listOf("fixture load", "packet release"), record.waits.map { it.operation })
        assertEquals("pass 3: 12 of 14 drawn", record.waits.first().observation)
        assertEquals(12L, record.waits.first().observedGameTime)
        assertEquals(10L, record.waits.first().startedGameTime)
        assertNull(record.waits.last().observation)
        assertEquals(listOf("run", "target", "client", "2026-12-12T00:00:00Z"), listOf(record.runId, record.target, record.phase, record.updatedAt))

        second.close()
        second.close()
        waits.publishIfChanged()
        assertEquals(listOf("fixture load"), written.last().waits.map { it.operation })
        first.close()
        waits.publishIfChanged()
        assertTrue(written.last().waits.isEmpty())
        assertEquals(3, written.size)
    }

    /** 內容沒有改變時不再寫出，同樣的情況重複記下也不算改變；結束的等待不再更新。 */
    @Test
    fun `an unchanged record is not written again`() {
        val wait = waits.register(owner = "server", step = "archive", operation = "archive", gameTime = 1)
        wait.observe("busy", gameTime = 2)
        waits.publishIfChanged()
        wait.observe("busy", gameTime = 2)
        waits.publishIfChanged()
        assertEquals(1, written.size)
        wait.close()
        wait.observe("after the end", gameTime = 3)
        waits.publishIfChanged()
        assertEquals(2, written.size)
        assertTrue(written.last().waits.isEmpty())
    }

    /** 寫出期間內容改變時，寫出的是開始寫出時的版本，新的版本在下一次寫出。 */
    @Test
    fun `a change during a write is published next`() {
        val wait = waits.register(owner = "client", step = "step", operation = "operation", gameTime = null)
        beforeWrite = {
            beforeWrite = {}
            wait.observe("changed during the write", gameTime = 5)
        }
        waits.publishIfChanged()
        assertNull(written.single().waits.single().observation)
        waits.publishIfChanged()
        assertEquals("changed during the write", written.last().waits.single().observation)
        assertEquals(written.first().revision + 1, written.last().revision)
    }

    /** 寫出失敗時下一次重試同一份內容，失敗次數記在成功寫出的紀錄中。 */
    @Test
    fun `a failed write is retried and counted`() {
        waits.register(owner = "client", step = "step", operation = "operation", gameTime = null)
        beforeWrite = {
            beforeWrite = {}
            error("disk full")
        }
        waits.publishIfChanged()
        assertTrue(written.isEmpty())
        waits.publishIfChanged()
        assertEquals(1L, written.single().failedWrites)
        assertEquals(listOf("operation"), written.single().waits.map { it.operation })
    }

    /** 停止時寫出最後的內容，之後不再開始寫出。 */
    @Test
    fun `stopping publishes the last state`() {
        waits.start()
        waits.register(owner = "client", step = "step", operation = "still waiting", gameTime = null)
        waits.stop()
        assertEquals(listOf("still waiting"), written.last().waits.map { it.operation })
        val count = written.size
        waits.start()
        waits.stop()
        assertEquals(count, written.size)
    }

    /**
     * 背景寫出卡在寫檔時停止：停止等它寫完，再寫出停止時的內容；後到的停止等最後一次寫出完成才返回；重複停止沒有作用，之後不再寫出。
     *
     * 停止的等待沒有上限；確認第一個停止的一方已開始停止、後到的一方已在等最後一次寫出之後才放行卡住的寫出，所以結果不依賴機器快慢。
     */
    @Test
    fun `stopping during a parked write publishes the state at the stop last`() {
        val parked = CountDownLatch(1)
        val resume = CountDownLatch(1)
        val wait = waits.register(owner = "client", step = "step", operation = "operation", gameTime = null)
        beforeWrite = {
            beforeWrite = {}
            parked.countDown()
            resume.await()
        }
        waits.start()
        parked.await()
        wait.observe("at the stop", gameTime = 9)
        val returnedAfter = ConcurrentLinkedQueue<Int>()
        val stopping = mutableListOf<Worker>()
        try {
            stopping += Worker { waits.stop().also { returnedAfter += written.size } }
            awaitCondition(stopping) { waits.stopClaimed }
            stopping += Worker { waits.stop().also { returnedAfter += written.size } }
            awaitCondition(stopping) { waits.finalPublicationWaiters == 1 }
        } finally {
            resume.countDown()
            stopping.forEach(Worker::join)
        }
        waits.stop()
        assertEquals(listOf(null, "at the stop"), written.map { it.waits.single().observation })
        // 兩個同時停止的一方都在最後一次寫出之後才返回。
        assertEquals(listOf(2, 2), returnedAfter.toList())
        wait.observe("after the stop", gameTime = 10)
        waits.publishIfChanged()
        assertEquals(2, written.size)
    }

    /**
     * 第一個停止的一方在等背景寫出時被中斷：放棄最後一次寫出並保留中斷狀態；卡住的寫出之後繼續時寫出它自己的舊內容，之後不再寫出，
     * 之後的停止立刻返回。
     *
     * 中斷在停止開始之後的任何時間點都在等背景寫出或等鎖時生效，所以只確認停止已開始。
     */
    @Test
    fun `an interrupted stop gives up the last write and keeps the interrupt`() {
        val parked = CountDownLatch(1)
        val resume = CountDownLatch(1)
        val wait = waits.register(owner = "client", step = "step", operation = "operation", gameTime = null)
        beforeWrite = {
            beforeWrite = {}
            parked.countDown()
            resume.await()
        }
        waits.start()
        parked.await()
        wait.observe("at the stop", gameTime = 9)
        var interruptedAfter = false
        try {
            val stopping = Worker { waits.stop().also { interruptedAfter = Thread.currentThread().isInterrupted } }
            awaitCondition(listOf(stopping)) { waits.stopClaimed }
            stopping.thread.interrupt()
            stopping.join()
        } finally {
            resume.countDown()
        }
        assertTrue(interruptedAfter)
        // 卡住的寫出放行後寫出它開始時的內容；之後的停止立刻返回，不再寫出。
        awaitCondition(emptyList()) { written.size == 1 }
        waits.publishIfChanged()
        waits.stop()
        assertEquals(listOf(null), written.map { it.waits.single().observation })
    }

    /**
     * 背景寫出一直卡住時停止放棄最後一次寫出，兩個停止的一方都返回；卡住的寫出之後繼續時寫出它自己的舊內容，之後不再寫出。
     *
     * 上限設為零，寫出在兩個停止都返回之後才放行，所以結果不依賴機器快慢。
     */
    @Test
    fun `a stop gives up on a stuck write and only that write may finish later`() {
        val parked = CountDownLatch(1)
        val resume = CountDownLatch(1)
        val finished = CountDownLatch(1)
        val stuck = AutotestPendingWaits(runId = "run", target = "target", phase = "client", clock = clock, stopWait = Duration.ZERO) { text ->
            parked.countDown()
            resume.await()
            written += Json.decodeFromString(AutotestPendingWaitRecord.serializer(), text)
            finished.countDown()
        }
        val wait = stuck.register(owner = "client", step = "step", operation = "operation", gameTime = null)
        stuck.start()
        try {
            parked.await()
            wait.observe("at the stop", gameTime = 9)
            List(2) { Worker { stuck.stop() } }.forEach(Worker::join)
            assertTrue(written.isEmpty())
        } finally {
            resume.countDown()
        }
        finished.await()
        // 卡住的寫出放行後寫出它開始時的內容；停止之後不再寫出新的內容。
        stuck.publishIfChanged()
        assertEquals(listOf(null), written.map { it.waits.single().observation })
    }

    /**
     * 背景寫出在第一次執行時就寫，之後每隔 [AutotestPendingWaits.PUBLISH_INTERVAL] 才再寫；停止先等背景工作結束，才寫出停止時的內容，之後不再寫出。
     *
     * 背景工作在虛擬時間的排程上執行，停止在另一條執行緒進行。測試先確認停止已在等背景工作、而背景工作還沒結束也還沒寫出最後一次，才推進排程；
     * 虛擬時間在停止期間不前進，所以結果不依賴機器快慢。
     */
    @Test
    fun `the background publisher writes at once, then after each interval, and a stop waits for it to end`() {
        val scheduler = TestCoroutineScheduler()
        val jobEndedAtWrite = mutableListOf<Boolean?>()
        lateinit var record: AutotestPendingWaits
        record = recordOn(StandardTestDispatcher(scheduler), stopWait = Duration.INFINITE) { jobEndedAtWrite += record.publisherJob?.isCompleted }
        val wait = record.register(owner = "client", step = "step", operation = "operation", gameTime = null)
        record.start()
        scheduler.runCurrent()
        assertEquals(listOf<String?>(null), written.map { it.waits.single().observation })
        wait.observe("in the interval", gameTime = 1)
        scheduler.advanceTimeBy(AutotestPendingWaits.PUBLISH_INTERVAL)
        assertEquals(1, written.size)
        scheduler.runCurrent()
        assertEquals(listOf(null, "in the interval"), written.map { it.waits.single().observation })
        wait.observe("at the stop", gameTime = 2)
        val stopping = Worker { record.stop() }
        awaitCondition(listOf(stopping)) { record.awaitingPublisherEnd }
        assertTrue(record.publisherJob?.isCompleted == false)
        assertEquals(2, written.size)
        scheduler.runCurrentUntil { !stopping.thread.isAlive }
        stopping.join()
        assertTrue(record.publisherJob?.isCancelled == true)
        assertEquals(listOf(null, "in the interval", "at the stop"), written.map { it.waits.single().observation })
        // 最後一次寫出時背景工作已經結束。
        assertEquals(true, jobEndedAtWrite.last())
        wait.observe("after the stop", gameTime = 3)
        scheduler.advanceTimeBy(AutotestPendingWaits.PUBLISH_INTERVAL * 3)
        scheduler.runCurrent()
        assertEquals(3, written.size)
    }

    /** 上限為零時停止不等背景工作：背景工作已取消但還沒結束時，鎖沒有人持有就寫出停止時的內容；背景工作之後結束，不再寫出。 */
    @Test
    fun `a zero budget stop still writes the last state when the lock is free`() {
        val scheduler = TestCoroutineScheduler()
        val record = recordOn(StandardTestDispatcher(scheduler), stopWait = Duration.ZERO)
        val wait = record.register(owner = "client", step = "step", operation = "operation", gameTime = null)
        record.start()
        scheduler.runCurrent()
        wait.observe("at the stop", gameTime = 1)
        record.stop()
        assertTrue(record.publisherJob?.isCancelled == true && record.publisherJob?.isCompleted == false)
        assertEquals(listOf(null, "at the stop"), written.map { it.waits.single().observation })
        scheduler.runCurrent()
        assertTrue(record.publisherJob?.isCompleted == true)
        wait.observe("after the stop", gameTime = 2)
        scheduler.advanceTimeBy(AutotestPendingWaits.PUBLISH_INTERVAL * 3)
        scheduler.runCurrent()
        assertEquals(2, written.size)
    }

    /**
     * 寫到 [written]、背景工作在 [dispatcher] 上執行的等待紀錄。
     *
     * @param dispatcher 背景寫出工作的排程。
     * @param stopWait 停止時各段等待的上限。
     * @param beforeEachWrite 每次寫出記下內容之前要做的事。
     * @return 等待紀錄，還沒開始寫出。
     */
    private fun recordOn(dispatcher: CoroutineDispatcher, stopWait: Duration, beforeEachWrite: () -> Unit = {}): AutotestPendingWaits = AutotestPendingWaits(
        runId = "run",
        target = "target",
        phase = "client",
        clock = clock,
        stopWait = stopWait,
        publisherDispatcher = dispatcher,
    ) { text ->
        beforeEachWrite()
        written += Json.decodeFromString(AutotestPendingWaitRecord.serializer(), text)
    }

    /**
     * 等 [condition] 成立。只看狀態，不依賴時間；[workers] 中有執行緒先結束時失敗，以免條件不會再成立時一直等。
     *
     * @param workers 條件成立前應該還在執行的工作。
     * @param condition 等的條件。
     */
    private fun awaitCondition(workers: List<Worker>, condition: () -> Boolean) {
        while (!condition()) {
            workers.firstOrNull { !it.thread.isAlive }?.let { fail("${it.thread.name} ended before the condition held") }
            Thread.onSpinWait()
        }
    }

    /**
     * 在另一條執行緒執行的工作；[join] 時把它丟出的例外帶回測試執行緒。
     *
     * @param body 工作。
     */
    private class Worker(body: () -> Unit) {
        /** 工作丟出的例外。 */
        private val failure = AtomicReference<Throwable?>()

        /** 執行工作的執行緒。 */
        val thread: Thread = thread {
            try {
                body()
            } catch (error: Throwable) {
                failure.set(error)
            }
        }

        /** 等工作結束，有例外時丟出。 */
        fun join() {
            thread.join()
            failure.get()?.let { throw it }
        }
    }

    /** 寫到檔案時以整個取代寫出；寫出失敗時保留上一份檔案。 */
    @Test
    fun `a file record keeps the last good file when a write fails`() {
        val root = createTempDirectory("autotest-pending-waits")
        try {
            val file = root.resolve("phases").resolve("target-client${AutotestPendingWaits.FILE_SUFFIX}")
            val waits = AutotestPendingWaits.toFile(file = file, runId = "run", target = "target", phase = "client", clock = clock)
            val wait = waits.register(owner = "client", step = "step", operation = "first", gameTime = null)
            waits.publishIfChanged()
            val good = file.readText()
            // 暫存檔的位置被資料夾佔住，下一次寫出必定失敗。
            Files.createDirectories(file.resolveSibling("${file.fileName}.tmp").resolve("blocked"))
            wait.observe("second", gameTime = null)
            waits.publishIfChanged()
            assertEquals(good, file.readText())
        } finally {
            Files.walk(root).use { paths -> paths.sorted(Comparator.reverseOrder()).forEach(Files::delete) }
        }
    }

    /** 只保存在記憶體的紀錄不寫出，開始與停止都沒有作用。 */
    @Test
    fun `an in-memory record is never written`() {
        val memory = AutotestPendingWaits.inMemory(phase = "client", clock = clock)
        memory.start()
        memory.register(owner = "client", step = "step", operation = "operation", gameTime = null)
        memory.stop()
        assertEquals(1, memory.snapshot().waits.size)
    }
}
