package com.doublemoon1119.mahjongcraft.storage.history.sqlite

import app.cash.sqldelight.db.SqlDriver
import com.doublemoon1119.mahjongcraft.flow.server.state.AuthoritativeStateStore
import com.doublemoon1119.mahjongcraft.storage.common.sqlite.SqliteConnections
import com.doublemoon1119.mahjongcraft.storage.common.sqlite.SqliteDiskUsage
import com.doublemoon1119.mahjongcraft.storage.common.testing.SilentStorageLog
import com.doublemoon1119.mahjongcraft.storage.common.testing.createTestDirectory
import com.doublemoon1119.mahjongcraft.storage.common.testing.fileConnections
import com.doublemoon1119.mahjongcraft.storage.common.testing.resolve
import kotlinx.coroutines.CoroutineDispatcher
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Runnable
import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.test.runTest
import kotlinx.coroutines.withContext
import kotlin.coroutines.ContinuationInterceptor
import kotlin.coroutines.CoroutineContext
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertSame
import kotlin.test.assertTrue
import kotlin.time.Duration

/** 驗證歷史資料庫自己切換到連線來源提供的 dispatcher。 */
class HistoryDispatcherTest {
    /** 從別的 dispatcher 呼叫時，開啟、連線、交易與量測都在資料庫的 dispatcher 上進行，結束後回到呼叫端原本的地方。 */
    @Test
    fun `every operation runs on the dispatcher of the connections`() = runTest {
        val connections = CheckedConnections(fileConnections(newDatabase()))
        val caller = currentDispatcher()

        val store = SqliteHistoryStore.open(connections, SilentStorageLog)
        store.leasedTransaction { assertSame(connections.dispatcher, currentDispatcher()) }
        store.leasedWriteTransaction { assertSame(connections.dispatcher, currentDispatcher()) }
        store.measureDiskUsage()
        store.recoverDiskSpace()
        store.onDispatcher { assertSame(connections.dispatcher, currentDispatcher()) }

        assertEquals(listOf("prepareLocation", "connect", "connect", "diskUsage"), connections.calls)
        assertSame(caller, currentDispatcher())
        store.close()
    }

    /** 交易中再次呼叫時加入原本的交易，不會因為切換 dispatcher 而被當成別的工作。 */
    @Test
    fun `a nested transaction still joins`() = runTest {
        val store = SqliteHistoryStore.open(CheckedConnections(fileConnections(newDatabase())), SilentStorageLog)

        val gaps = store.leasedWriteTransaction {
            store.recordGaps(mapOf("match" to 3L))
            store.readGaps()
        }

        assertEquals(mapOf("match" to 3L), gaps)
        store.close()
    }

    /** 背景 writer 結束 session 時，留著的連線也在資料庫的 dispatcher 上關閉，不在 writer 的 dispatcher 上。 */
    @Test
    fun `ending a session closes the connection on the dispatcher of the connections`() = runTest {
        val connections = CheckedConnections(fileConnections(newDatabase()))
        val writer = historyWriter(AuthoritativeStateStore())
        // 背景 writer 在真實的執行緒上工作，虛擬時間會讓等待提早到期。
        withContext(Dispatchers.Default) {
            assertTrue(writer.attach(connections))
            assertTrue(writer.detachAndAwaitClosed(Duration.INFINITE))
        }

        assertTrue(connections.closes.isNotEmpty())
        assertTrue(connections.closes.all { it }, "A connection was closed outside the dispatcher: ${connections.closes}")
    }

    /** 目前協程的 dispatcher。 */
    private suspend fun currentDispatcher(): ContinuationInterceptor? = currentCoroutineContext()[ContinuationInterceptor]

    /** 新的資料庫檔案位置。 */
    private fun newDatabase(): String = createTestDirectory("mahjongcraft-history-dispatcher-").resolve("history.sqlite").toString()

    /**
     * 檢查每次呼叫都在自己的 dispatcher 上，並記下呼叫。
     *
     * @property connections 正式的連線來源。
     */
    private inner class CheckedConnections(private val connections: SqliteConnections) : SqliteConnections by connections {
        /** 依序收到的呼叫。 */
        val calls = mutableListOf<String>()

        /** 依序關閉的每一條連線，關閉時 [dispatcher] 是否正在執行工作。 */
        val closes = mutableListOf<Boolean>()

        /** [dispatcher] 是否正在執行工作。 */
        private var running = false

        /** 一次只執行一件工作的執行環境。 */
        private val single = Dispatchers.Default.limitedParallelism(1)

        override val dispatcher: CoroutineDispatcher = object : CoroutineDispatcher() {
            override fun dispatch(context: CoroutineContext, block: Runnable) = single.dispatch(
                context = context,
                block = Runnable {
                    running = true
                    try {
                        block.run()
                    } finally {
                        running = false
                    }
                },
            )
        }

        override suspend fun prepareLocation(): Boolean = connections.prepareLocation().also { record("prepareLocation") }

        override suspend fun connect(createIfMissing: Boolean): SqlDriver = connections.connect(createIfMissing).let { connection ->
            record("connect")
            object : SqlDriver by connection {
                override fun close() {
                    closes += running
                    connection.close()
                }
            }
        }

        override suspend fun diskUsage(): SqliteDiskUsage = connections.diskUsage().also { record("diskUsage") }

        /**
         * 記下一次呼叫。
         *
         * @param call 呼叫的名稱。
         */
        private suspend fun record(call: String) {
            assertSame(dispatcher, currentDispatcher(), call)
            calls += call
        }
    }
}
