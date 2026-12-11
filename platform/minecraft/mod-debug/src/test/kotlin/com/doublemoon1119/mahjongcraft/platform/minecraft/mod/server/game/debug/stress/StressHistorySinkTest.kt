package com.doublemoon1119.mahjongcraft.platform.minecraft.mod.server.game.debug.stress

import com.doublemoon1119.mahjongcraft.platform.minecraft.mod.server.history.HistoryOutboxWriter
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.CoroutineDispatcher
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.CoroutineStart
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.NonCancellable
import kotlinx.coroutines.asCoroutineDispatcher
import kotlinx.coroutines.async
import kotlinx.coroutines.awaitAll
import kotlinx.coroutines.cancelAndJoin
import kotlinx.coroutines.launch
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.test.StandardTestDispatcher
import kotlinx.coroutines.test.advanceTimeBy
import kotlinx.coroutines.test.advanceUntilIdle
import kotlinx.coroutines.test.runCurrent
import kotlinx.coroutines.test.runTest
import kotlinx.coroutines.withContext
import sun.misc.Unsafe
import java.nio.file.Files
import java.nio.file.Path
import java.util.concurrent.Executors
import java.util.concurrent.TimeUnit
import java.util.concurrent.atomic.AtomicInteger
import kotlin.io.path.createTempDirectory
import kotlin.io.path.exists
import kotlin.test.AfterTest
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertTrue
import kotlin.time.Duration
import kotlin.time.Duration.Companion.milliseconds
import kotlin.time.Duration.Companion.seconds

/** 驗證壓力測試資料庫只在確定關閉後才刪除主檔與附屬檔，其他情況都保留。 */
class StressHistorySinkTest {
    /** 測試用的資料夾。 */
    private val directory: Path = createTempDirectory("mahjongcraft-stress-sink-test")

    /** 壓力測試資料庫主檔。 */
    private val databasePath: Path = directory.resolve("stress-test-history.sqlite")

    /** 主檔與 SQLite 附屬檔。 */
    private val files: List<Path> = listOf("", "-wal", "-shm").map { databasePath.resolveSibling(databasePath.fileName.toString() + it) }

    /** 刪除測試資料夾。 */
    @AfterTest
    fun deleteDirectory() {
        directory.toFile().deleteRecursively()
    }

    /** 停止與關閉完成之前檔案都在；關閉完成後主檔與附屬檔一起刪除。 */
    @Test
    fun `files are deleted only after the database closed`() = runBlocking {
        createFiles()
        val closed = CompletableDeferred<Boolean>()
        val sink = sink(timeout = Duration.INFINITE) { closed.await() }

        val closing = launch(Dispatchers.Default, start = CoroutineStart.UNDISPATCHED) { sink.close() }
        try {
            assertTrue(files.all { it.exists() }, "a file was deleted before the database closed")
            assertFalse(closing.isCompleted)
        } finally {
            closed.complete(true)
        }
        closing.join()
        assertTrue(files.none { it.exists() }, "a file was kept after the database closed")
    }

    /**
     * 停止卡住時，呼叫端在期限後得到保留的結果，檔案保留；之後背景的停止晚到成功也不刪檔。
     *
     * 關閉的背景工作與呼叫端都在測試排程器上：期限前一刻仍在等，到期限才返回；放行停止並跑完所有背景工作後再檢查檔案。
     */
    @OptIn(ExperimentalCoroutinesApi::class)
    @Test
    fun `a stuck close returns after the timeout and keeps the files even if it later succeeds`() = runTest {
        createFiles()
        val entered = CompletableDeferred<Unit>()
        val gate = CompletableDeferred<Unit>()
        val finished = CompletableDeferred<Unit>()
        val sink = sink(timeout = STUCK_CLOSE_LIMIT, dispatcher = StandardTestDispatcher(testScheduler)) {
            entered.complete(Unit)
            gate.await()
            finished.complete(Unit)
            true
        }

        try {
            val closing = async { sink.close() }
            runCurrent()
            assertTrue(entered.isCompleted, "the close did not start stopping the writer")
            advanceTimeBy(STUCK_CLOSE_LIMIT - 1.milliseconds)
            runCurrent()
            assertFalse(closing.isCompleted, "the close returned before its limit")
            advanceTimeBy(1.milliseconds)
            runCurrent()
            assertTrue(closing.isCompleted, "the close did not return at its limit")
            assertFalse(closing.await(), "a timed-out close reported deleted files")
            assertTrue(files.all { it.exists() }, "files were deleted after the close timed out")
        } finally {
            gate.complete(Unit)
            advanceUntilIdle()
        }

        assertTrue(finished.isCompleted, "the stuck stop did not finish after it was released")
        assertTrue(files.all { it.exists() }, "a late successful close deleted the files")
        assertFalse(sink.close(), "a later close decided again")
    }

    /**
     * 同一個資料庫只做一次關閉決定：第一次的停止還在進行時開始的關閉、以及之後的關閉都等同一個結果，停止只執行一次；
     * 第一次的結果是保留時，之後的關閉也不刪檔（第二次停止會因為已經沒有連線而回報正常，不能讓它決定刪檔）。
     */
    @Test
    fun `repeated closes share one decision and never delete kept files`() = runBlocking {
        createFiles()
        val entered = CompletableDeferred<Unit>()
        val gate = CompletableDeferred<Unit>()
        val detaches = AtomicInteger()
        val sink = sink(timeout = Duration.INFINITE) {
            if (detaches.incrementAndGet() == 1) {
                entered.complete(Unit)
                gate.await()
                false
            } else {
                true
            }
        }

        val first = async(Dispatchers.Default) { sink.close() }
        val second = try {
            entered.await()
            async(Dispatchers.Default, start = CoroutineStart.UNDISPATCHED) { sink.close() }.also { second ->
                assertFalse(second.isCompleted, "a close that started while the first was stopping did not wait for it")
            }
        } finally {
            gate.complete(Unit)
        }

        assertEquals(listOf(false, false), listOf(first.await(), second.await()))
        assertFalse(sink.close(), "a later close decided again")
        assertEquals(1, detaches.get())
        assertTrue(files.all { it.exists() }, "a repeated close deleted files that the first close kept")
    }

    /**
     * 呼叫端被取消只是不再等待：決定照常完成並刪除檔案，之後的關閉得到與磁碟一致的結果。
     */
    @Test
    fun `cancelling the caller does not change the decision`() = runBlocking {
        createFiles()
        val entered = CompletableDeferred<Unit>()
        val gate = CompletableDeferred<Unit>()
        val detaches = AtomicInteger()
        val sink = sink(timeout = Duration.INFINITE) {
            detaches.incrementAndGet()
            entered.complete(Unit)
            gate.await()
            true
        }

        val cancelled = launch(Dispatchers.Default) { sink.close() }
        try {
            entered.await()
            cancelled.cancelAndJoin()
            assertTrue(files.all { it.exists() }, "files were deleted before the database closed")
        } finally {
            gate.complete(Unit)
            // 決定在接收器自己的背景工作裡，測試失敗時也等它結束再清掉資料夾。
            withContext(NonCancellable) { sink.close() }
        }
        assertTrue(sink.close(), "the decision did not delete the files after its caller was cancelled")
        assertEquals(1, detaches.get(), "the cancelled caller's decision was replaced by a new one")
        assertTrue(files.none { it.exists() }, "the decision and the files on disk disagree")
    }

    /**
     * 關閉不需要呼叫端的執行緒：第一次關閉的呼叫端在單一執行緒上等待時，同一條執行緒以阻塞方式等第二次關閉（如同關服時伺服器執行緒的收尾），
     * 仍然得到結果。
     */
    @Test
    fun `a blocking close on the first caller's thread does not wait for that thread`() {
        createFiles()
        val entered = CompletableDeferred<Unit>()
        val gate = CompletableDeferred<Unit>()
        val sink = sink(timeout = Duration.INFINITE) {
            entered.complete(Unit)
            gate.await()
            true
        }
        val thread = Executors.newSingleThreadExecutor()
        try {
            val single = thread.asCoroutineDispatcher()
            val first = CoroutineScope(single).async { sink.close() }
            runBlocking { entered.await() }
            val blocked = thread.submit<Boolean> {
                gate.complete(Unit)
                runBlocking { sink.close() }
            }
            assertTrue(blocked.get(), "the blocking close did not finish while its thread was busy")
            assertTrue(runBlocking { first.await() })
        } finally {
            gate.complete(Unit)
            thread.shutdown()
            thread.awaitTermination(Long.MAX_VALUE, TimeUnit.NANOSECONDS)
        }
    }

    /** 資料庫沒有關閉、或停止本身失敗時，檔案保留。 */
    @Test
    fun `a failed close keeps the files`() = runBlocking {
        createFiles()

        sink(timeout = Duration.INFINITE) { false }.close()
        assertTrue(files.all { it.exists() }, "files were deleted although the database did not close")

        sink(timeout = Duration.INFINITE) { error("detach failed") }.close()
        assertTrue(files.all { it.exists() }, "files were deleted although stopping failed")
    }

    /**
     * 取得專屬路徑時跳過主檔已存在、或只有附屬檔存在的名稱，佔下第一個空著的名稱並建立空主檔；既有檔案不受影響。
     * 所在資料夾不存在時先建立。
     */
    @Test
    fun `reserving a path skips names that are already used`() = runBlocking {
        val historyDatabase = directory.resolve("world/history.sqlite")
        Files.createDirectories(historyDatabase.parent)
        Files.writeString(historyDatabase.resolveSibling("taken.sqlite"), "existing")
        Files.writeString(historyDatabase.resolveSibling("companion.sqlite-wal"), "wal")

        val reserved = StressTestEnvironmentTest.factory().reserveDatabasePath(historyDatabase, sequenceOf("taken.sqlite", "companion.sqlite", "free.sqlite"))

        assertEquals(historyDatabase.resolveSibling("free.sqlite"), reserved)
        assertEquals(0L, Files.size(reserved))
        assertEquals("existing", Files.readString(historyDatabase.resolveSibling("taken.sqlite")))
        assertFalse(historyDatabase.resolveSibling("companion.sqlite").exists())

        val missingFolder = directory.resolve("new-world/history.sqlite")
        assertTrue(StressTestEnvironmentTest.factory().reserveDatabasePath(missingFolder, sequenceOf("first.sqlite")).exists())
    }

    /** 同時取得、候選名稱完全相同的兩次執行拿到不同的路徑。 */
    @Test
    fun `concurrent runs reserve different paths`() = runBlocking {
        val historyDatabase = directory.resolve("history.sqlite")
        val names = listOf("a.sqlite", "b.sqlite")

        val reserved = List(2) { async(Dispatchers.IO) { StressTestEnvironmentTest.factory().reserveDatabasePath(historyDatabase, names.asSequence()) } }.awaitAll()

        assertEquals(names.map(historyDatabase::resolveSibling).toSet(), reserved.toSet())
    }

    /** 建立主檔與附屬檔。 */
    private fun createFiles() {
        files.forEach { Files.writeString(it, "data") }
    }

    /**
     * 建立使用指定停止流程的資料庫接收器。
     *
     * @param timeout 等停止完成的上限。
     * @param dispatcher 執行關閉與刪除的 dispatcher。
     * @param detach 停止寫入並等資料庫關閉。
     * @return 接收器。
     */
    private fun sink(
        timeout: Duration,
        dispatcher: CoroutineDispatcher = Dispatchers.IO,
        detach: suspend (Duration) -> Boolean,
    ): StressHistorySink.Database = StressHistorySink.Database(
        writer = unusedWriter(),
        databasePath = databasePath,
        closeTimeout = timeout,
        detachAndAwaitClosed = detach,
        closeDispatcher = dispatcher,
    )

    /** @return 不會被使用的寫入元件；這些測試只呼叫關閉。 */
    private fun unusedWriter(): HistoryOutboxWriter {
        val unsafe = Unsafe::class.java.getDeclaredField("theUnsafe").apply { isAccessible = true }.get(null) as Unsafe
        return unsafe.allocateInstance(HistoryOutboxWriter::class.java) as HistoryOutboxWriter
    }

    private companion object {
        /** 卡住的停止所用的等待上限。 */
        val STUCK_CLOSE_LIMIT = 10.seconds
    }
}
