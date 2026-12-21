package com.doublemoon1119.mahjongcraft.storage.history.sqlite

import app.cash.sqldelight.db.SqlDriver
import com.doublemoon1119.mahjongcraft.flow.server.history.storage.HistoryDiskUsage
import kotlinx.coroutines.CoroutineDispatcher
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Runnable
import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.test.runTest
import kotlin.coroutines.ContinuationInterceptor
import kotlin.coroutines.CoroutineContext
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertSame

/** 驗證歷史資料庫自己切換到連線來源提供的 dispatcher。 */
class HistoryDispatcherTest {
    /** 從別的 dispatcher 呼叫時，開啟、連線、交易與量測都在資料庫的 dispatcher 上進行，結束後回到呼叫端原本的地方。 */
    @Test
    fun `every operation runs on the dispatcher of the connections`() = runTest {
        val connections = CheckedConnections(fileConnections(newDatabase()))
        val caller = currentDispatcher()

        val store = SqliteHistoryStore.open(connections, SilentHistoryLog)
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
        val store = SqliteHistoryStore.open(CheckedConnections(fileConnections(newDatabase())), SilentHistoryLog)

        val gaps = store.leasedWriteTransaction {
            store.recordGaps(mapOf("match" to 3L))
            store.readGaps()
        }

        assertEquals(mapOf("match" to 3L), gaps)
        store.close()
    }

    /** 目前協程的 dispatcher。 */
    private suspend fun currentDispatcher(): ContinuationInterceptor? = currentCoroutineContext()[ContinuationInterceptor]

    /** 新的資料庫檔案位置。 */
    private fun newDatabase(): String = createHistoryDirectory("mahjongcraft-history-dispatcher-").resolve("history.sqlite").toString()

    /**
     * 檢查每次呼叫都在自己的 dispatcher 上，並記下呼叫。
     *
     * @property connections 正式的連線來源。
     */
    private inner class CheckedConnections(private val connections: SqliteHistoryConnections) : SqliteHistoryConnections by connections {
        /** 依序收到的呼叫。 */
        val calls = mutableListOf<String>()

        override val dispatcher: CoroutineDispatcher = object : CoroutineDispatcher() {
            override fun dispatch(context: CoroutineContext, block: Runnable) = Dispatchers.Default.dispatch(context, block)
        }

        override suspend fun prepareLocation(): Boolean = connections.prepareLocation().also { record("prepareLocation") }

        override suspend fun connect(createIfMissing: Boolean): SqlDriver = connections.connect(createIfMissing).also { record("connect") }

        override suspend fun diskUsage(): HistoryDiskUsage = connections.diskUsage().also { record("diskUsage") }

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
