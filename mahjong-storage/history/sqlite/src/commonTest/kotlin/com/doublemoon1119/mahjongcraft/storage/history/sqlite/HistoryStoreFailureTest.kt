package com.doublemoon1119.mahjongcraft.storage.history.sqlite

import app.cash.sqldelight.db.SqlDriver
import com.doublemoon1119.mahjongcraft.storage.common.sqlite.SqliteFailureException
import com.doublemoon1119.mahjongcraft.storage.common.testing.InterceptingDriver
import com.doublemoon1119.mahjongcraft.storage.common.testing.SilentStorageLog
import com.doublemoon1119.mahjongcraft.storage.common.testing.SuspendingDriver
import com.doublemoon1119.mahjongcraft.storage.common.testing.WrappedSqliteConnections
import com.doublemoon1119.mahjongcraft.storage.common.testing.createTestDirectory
import com.doublemoon1119.mahjongcraft.storage.common.testing.fileConnections
import com.doublemoon1119.mahjongcraft.storage.common.testing.querySql
import com.doublemoon1119.mahjongcraft.storage.common.testing.resolve
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.async
import kotlinx.coroutines.awaitCancellation
import kotlinx.coroutines.cancel
import kotlinx.coroutines.cancelAndJoin
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.launch
import kotlinx.coroutines.test.StandardTestDispatcher
import kotlinx.coroutines.test.runTest
import kotlinx.io.files.Path
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFailsWith
import kotlin.test.assertFalse
import kotlin.test.assertSame
import kotlin.test.assertTrue

/** 驗證 SQLite 底層失敗、取消與錯誤用法時，資料庫邊界保留原本的錯誤與資料。 */
class HistoryStoreFailureTest {
    /** 回滾也失敗時，拋出的仍是原本的錯誤，回滾的失敗附在上面；寫入沒有留下，之後照常使用。 */
    @Test
    fun `a failing rollback keeps the original error`() = runTest {
        val original = StatementFailure()
        val rollback = SqliteFailureException(primaryCode = 10, message = "disk I/O error")
        var failing = true
        val store = openIntercepted(newPath()) { sql -> if (sql == "ROLLBACK" && failing) throw rollback else sql }

        val thrown = assertFailsWith<StatementFailure> {
            store.leasedWriteTransaction {
                insertTombstone()
                throw original
            }
        }

        assertSame(original, thrown)
        assertEquals(listOf<Throwable>(rollback), thrown.suppressedExceptions)
        failing = false
        assertFalse(store.leasedTransaction { isTombstoned(MATCH_ID) })
        store.leasedWriteTransaction { insertTombstone() }
        assertTrue(store.leasedTransaction { isTombstoned(MATCH_ID) })
        store.close()
    }

    /** 提交失敗時回滾並原樣拋出，寫入沒有留下。 */
    @Test
    fun `a failing commit rolls back`() = runTest {
        val failure = SqliteFailureException(primaryCode = 13, message = "database or disk is full")
        var failing = false
        val store = openIntercepted(newPath()) { sql -> if (sql == "COMMIT" && failing) throw failure else sql }
        failing = true

        assertSame(failure, assertFailsWith<SqliteFailureException> { store.leasedWriteTransaction { insertTombstone() } })

        failing = false
        assertFalse(store.leasedTransaction { isTombstoned(MATCH_ID) })
        store.close()
    }

    /** WAL 無法開啟時，新的與既有的資料庫都拒絕開啟，訊息說明資料庫位置與原因。 */
    @Test
    fun `write-ahead logging that cannot be turned on refuses the database`() = runTest {
        val existing = newPath()
        openHistory(existing).close()
        querySql(existing, "PRAGMA journal_mode = DELETE") { }
        listOf(existing, newPath()).forEach { path ->
            val failure = assertFailsWith<IllegalStateException> {
                openIntercepted(path) { sql -> if (sql == "PRAGMA journal_mode = WAL") "PRAGMA journal_mode = DELETE" else sql }
            }

            val message = failure.message.orEmpty()
            assertTrue(message.contains(fileConnections(path.toString()).location) && message.contains("write-ahead logging is not available"), message)
        }
        assertEquals("delete", querySql(existing, "PRAGMA journal_mode") { it.getString(0) }.single())
        openHistory(existing).close()
    }

    /** 交易進行中被取消時回滾，連線與寫入鎖都釋放。 */
    @Test
    fun `cancelling a transaction rolls it back`() = runTest {
        val store = openHistory(newPath())
        val written = CompletableDeferred<Unit>()
        val operation = launch {
            store.leasedWriteTransaction {
                insertTombstone()
                written.complete(Unit)
                awaitCancellation()
            }
        }
        written.await()

        operation.cancelAndJoin()

        assertFalse(store.leasedTransaction { isTombstoned(MATCH_ID) })
        store.leasedWriteTransaction { insertTombstone() }
        store.close()
    }

    /** 交易內容已經執行完、提交之前被取消時仍回滾。 */
    @Test
    fun `a cancellation before the commit rolls back`() = runTest {
        val store = openHistory(newPath())
        val operation = async {
            assertFailsWith<CancellationException> {
                store.leasedWriteTransaction {
                    insertTombstone()
                    currentCoroutineContext().cancel()
                }
            }
        }
        operation.join()

        assertFalse(store.leasedTransaction { isTombstoned(MATCH_ID) })
        store.close()
    }

    /** 建立新資料庫途中被取消時，仍把結構與版本都提交，不留下無法使用的檔案。 */
    @Test
    fun `cancelling the first open leaves a complete database`() = runTest {
        val path = newPath()
        val creating = CompletableDeferred<Unit>()
        val connections = WrappedSqliteConnections(fileConnections(path.toString()), StandardTestDispatcher(testScheduler)) { connection ->
            SuspendingDriver(
                connection = InterceptingDriver(connection) { sql ->
                    if (sql.startsWith("CREATE TABLE")) creating.complete(Unit)
                    sql
                },
            )
        }
        val opening = launch { SqliteHistoryStore.open(connections, SilentStorageLog) }
        creating.await()

        opening.cancelAndJoin()

        assertTrue(opening.isCancelled)
        val reopened = openHistory(path)
        assertEquals(emptyList(), reopened.readAllPending())
        reopened.close()
    }

    /** 只讀取的交易沒有寫入鎖，會寫入的呼叫不能加入；失敗後外層照常結束。 */
    @Test
    fun `a write cannot join a transaction that only reads`() = runTest {
        val store = openHistory(newPath())

        store.leasedTransaction {
            assertFailsWith<IllegalStateException> { store.leasedWriteTransaction { insertTombstone() } }
        }

        assertFalse(store.leasedTransaction { isTombstoned(MATCH_ID) })
        store.close()
    }

    /** 交易中另外啟動的協程不能使用同一條連線。 */
    @Test
    fun `another coroutine cannot join the transaction`() = runTest {
        val store = openHistory(newPath())

        store.leasedWriteTransaction {
            coroutineScope {
                launch {
                    assertFailsWith<IllegalStateException> { store.leasedTransaction { isTombstoned(MATCH_ID) } }
                }
            }
            insertTombstone()
        }

        assertTrue(store.leasedTransaction { isTombstoned(MATCH_ID) })
        store.close()
    }

    /**
     * 開啟一個可以攔截每段語句的資料庫。
     *
     * @param path 資料庫檔案位置。
     * @param prepare 收到即將執行的語句，傳回真正執行的語句。
     * @return 已開啟的資料庫。
     */
    private suspend fun openIntercepted(path: Path, prepare: (String) -> String): SqliteHistoryStore = SqliteHistoryStore.open(
        connections = WrappedSqliteConnections(fileConnections(path.toString())) { connection: SqlDriver -> InterceptingDriver(connection, prepare) },
        log = SilentStorageLog,
    )

    /** 寫入一筆清理紀錄。 */
    private suspend fun HistoryTransaction.insertTombstone() {
        database.historyTombstoneQueries.insert(match_id = MATCH_ID, pruned_at_epoch_millis = 1L, reason = "test")
    }

    /**
     * 新的資料庫檔案位置，檔案尚不存在。
     *
     * @return 檔案位置。
     */
    private fun newPath(): Path = createTestDirectory("mahjongcraft-history-failure-").resolve("history.sqlite")

    /** 交易內容故意丟出的失敗。沒有可帶入訊息的建構子，因此協程不會為了補上堆疊而複製它，可以比對是否為同一個。 */
    private class StatementFailure : RuntimeException("The statement failed")

    private companion object {
        /** 測試用的對局識別字串。 */
        const val MATCH_ID = "00000000-0000-4000-8000-000000000001"
    }
}
