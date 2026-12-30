package com.doublemoon1119.mahjongcraft.storage.history.sqlite

import app.cash.sqldelight.db.SqlDriver
import com.doublemoon1119.mahjongcraft.flow.server.state.AuthoritativeStateStore
import com.doublemoon1119.mahjongcraft.storage.common.sqlite.SqliteConnections
import com.doublemoon1119.mahjongcraft.storage.common.testing.SilentStorageLog
import com.doublemoon1119.mahjongcraft.storage.common.testing.WrappedSqliteConnections
import com.doublemoon1119.mahjongcraft.storage.common.testing.createTestDirectory
import com.doublemoon1119.mahjongcraft.storage.common.testing.fileConnections
import com.doublemoon1119.mahjongcraft.storage.common.testing.resolve
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.CoroutineStart
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.async
import kotlinx.coroutines.awaitAll
import kotlinx.coroutines.test.runTest
import kotlinx.coroutines.withContext
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFailsWith
import kotlin.test.assertFalse
import kotlin.test.assertTrue
import kotlin.time.Duration
import kotlin.time.Duration.Companion.seconds

/** 驗證資料庫留著一條連線重複使用，並在失敗與關閉時收掉。 */
class HistoryConnectionReuseTest {
    /** 依序執行的操作共用同一條連線；資料庫關閉時收掉它。 */
    @Test
    fun `operations in sequence share one connection`() = runTest {
        val tracked = TrackedConnections()
        val store = SqliteHistoryStore.open(tracked.connections, SilentStorageLog)
        val afterOpen = tracked.opened

        repeat(3) { store.readReplayIds() }
        store.measureDiskUsage()

        assertEquals(1, tracked.opened - afterOpen)
        assertEquals(1, tracked.active)
        store.close()
        assertTrue(store.awaitClosed(1.seconds))
        assertEquals(0, tracked.active)
    }

    /** 失敗的操作關閉自己的連線，下一次操作使用新的連線。 */
    @Test
    fun `a failed operation does not leave its connection behind`() = runTest {
        val tracked = TrackedConnections()
        val store = SqliteHistoryStore.open(tracked.connections, SilentStorageLog)
        store.readReplayIds()
        val before = tracked.opened

        assertFailsWith<IllegalArgumentException> { store.leasedTransaction { throw IllegalArgumentException("The operation failed") } }
        assertEquals(0, tracked.active)
        store.readReplayIds()

        assertEquals(1, tracked.opened - before)
        store.close()
    }

    /** 同時進行的操作各用一條連線，結束後只留一條；關閉途中才結束的操作也收掉自己的連線。 */
    @Test
    fun `operations at the same time leave one connection`() = runTest {
        val tracked = TrackedConnections()
        val store = SqliteHistoryStore.open(tracked.connections, SilentStorageLog)
        suspend fun runTogether(whileRunning: () -> Unit) {
            val release = CompletableDeferred<Unit>()
            val started = List(3) { CompletableDeferred<Unit>() }
            val operations = started.map { signal ->
                async {
                    store.leasedTransaction {
                        signal.complete(Unit)
                        release.await()
                    }
                }
            }
            started.awaitAll()
            whileRunning()
            release.complete(Unit)
            operations.awaitAll()
        }

        runTogether { assertEquals(3, tracked.active) }
        assertEquals(1, tracked.active)
        runTogether(store::close)

        assertTrue(store.awaitClosed(1.seconds))
        assertEquals(0, tracked.active)
    }

    /** 留著的連線關閉失敗時，等待關閉的一方得知檔案可能仍被占用；已完成的操作不受影響。 */
    @Test
    fun `a connection that fails to close is reported to the one waiting`() = runTest {
        val tracked = TrackedConnections()
        val store = SqliteHistoryStore.open(tracked.connections, SilentStorageLog)
        store.readReplayIds()

        tracked.closeFailure = IllegalStateException("The connection could not close")
        store.close()

        assertFalse(store.awaitClosed(1.seconds))
    }

    /** 操作失敗後收掉連線時也沒有關閉成功，之後等待關閉的一方同樣得知檔案可能仍被占用；操作拋出的仍是原本的失敗。 */
    @Test
    fun `a failed close after a failed operation is reported too`() = runTest {
        val tracked = TrackedConnections()
        val store = SqliteHistoryStore.open(tracked.connections, SilentStorageLog)
        tracked.closeFailure = IllegalStateException("The connection could not close")

        val failure = assertFailsWith<IllegalArgumentException> { store.leasedTransaction { throw IllegalArgumentException("The operation failed") } }
        store.close()

        assertEquals("The operation failed", failure.message)
        assertFalse(store.awaitClosed(1.seconds))
    }

    /** 不能等待磁碟的執行緒只拒絕新的操作，留著的連線到真正關閉時才收掉。 */
    @Test
    fun `refusing new operations leaves the connection open`() = runTest {
        val tracked = TrackedConnections()
        val store = SqliteHistoryStore.open(tracked.connections, SilentStorageLog)
        store.readReplayIds()

        store.refuseNewOperations()

        assertFailsWith<IllegalStateException> { store.readReplayIds() }
        assertEquals(1, tracked.active)
        store.close()
        assertTrue(store.awaitClosed(1.seconds))
        assertEquals(0, tracked.active)
    }

    /** 開啟途中就要求結束時，等的是這次開啟的資料庫；它關不掉時不能回報已經關閉。 */
    @Test
    fun `ending a session while it opens waits for the database it opened`() = runTest {
        val opening = CompletableDeferred<Unit>()
        val release = CompletableDeferred<Unit>()
        var opened = 0
        var failedToClose = false
        val failing = WrappedSqliteConnections(
            connections = fileConnections(createTestDirectory("mahjongcraft-history-ending-").resolve("history.sqlite").toString()),
        ) { connection ->
            // 第一條連線只用來開啟資料庫，要能正常關閉。
            val reportsFailure = ++opened > 1
            object : SqlDriver by connection {
                override fun close() {
                    connection.close()
                    failedToClose = failedToClose || reportsFailure
                    check(!reportsFailure) { "The connection could not close" }
                }
            }
        }
        val connections = object : SqliteConnections by failing {
            override suspend fun prepareLocation(): Boolean {
                opening.complete(Unit)
                release.await()
                return failing.prepareLocation()
            }
        }
        val writer = historyWriter(AuthoritativeStateStore())

        // 背景 writer 在真實的執行緒上工作，虛擬時間會讓等待提早到期。
        withContext(Dispatchers.Default) {
            val attaching = async { writer.attach(connections) }
            opening.await()
            val ending = async(start = CoroutineStart.UNDISPATCHED) { writer.detachAndAwaitClosed(Duration.INFINITE) }
            release.complete(Unit)

            assertTrue(attaching.await())
            assertFalse(ending.await())
        }
        assertTrue(failedToClose, "The result must come from closing the database, not from giving up on it")
    }

    /** 計算開啟與尚未關閉的連線。 */
    private class TrackedConnections {
        /** 開過的連線數。 */
        var opened = 0
            private set

        /** 尚未關閉的連線數。 */
        var active = 0
            private set

        /** 設定後，連線關閉時收掉資源並拋出這個失敗。 */
        var closeFailure: Exception? = null

        /** 加上計數的正式連線來源。 */
        val connections: SqliteConnections = WrappedSqliteConnections(
            connections = fileConnections(createTestDirectory("mahjongcraft-history-reuse-").resolve("history.sqlite").toString()),
        ) { connection ->
            opened++
            active++
            object : SqlDriver by connection {
                override fun close() {
                    active--
                    connection.close()
                    closeFailure?.let { throw it }
                }
            }
        }
    }
}
