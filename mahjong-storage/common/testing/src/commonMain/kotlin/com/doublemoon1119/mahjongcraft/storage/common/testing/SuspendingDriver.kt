package com.doublemoon1119.mahjongcraft.storage.common.testing

import app.cash.sqldelight.db.QueryResult
import app.cash.sqldelight.db.SqlCursor
import app.cash.sqldelight.db.SqlDriver
import app.cash.sqldelight.db.SqlPreparedStatement
import kotlinx.coroutines.yield
import kotlin.coroutines.Continuation
import kotlin.coroutines.EmptyCoroutineContext
import kotlin.coroutines.startCoroutine

/**
 * 以非同步的結果執行每段語句，前後都真的暫停一次，游標也逐列以非同步的結果推進。模擬非同步連線的資料庫，例如瀏覽器中的 SQLite。
 *
 * @property connection 正式的連線。
 */
class SuspendingDriver(private val connection: SqlDriver) : SqlDriver by connection {
    override fun execute(
        identifier: Int?,
        sql: String,
        parameters: Int,
        binders: (SqlPreparedStatement.() -> Unit)?,
    ): QueryResult<Long> = QueryResult.AsyncValue {
        yield()
        connection.execute(identifier, sql, parameters, binders).await().also { yield() }
    }

    override fun <R> executeQuery(
        identifier: Int?,
        sql: String,
        mapper: (SqlCursor) -> QueryResult<R>,
        parameters: Int,
        binders: (SqlPreparedStatement.() -> Unit)?,
    ): QueryResult<R> = QueryResult.AsyncValue {
        yield()
        connection.executeQuery(
            identifier = identifier,
            sql = sql,
            mapper = { cursor -> QueryResult.Value(completeNow { mapper(AsyncCursor(cursor)).await() }) },
            parameters = parameters,
            binders = binders,
        ).await().also { yield() }
    }

    /**
     * 以非同步的結果推進的游標。
     *
     * @property cursor 正式的游標。
     */
    private class AsyncCursor(private val cursor: SqlCursor) : SqlCursor by cursor {
        override fun next(): QueryResult<Boolean> = QueryResult.AsyncValue { cursor.next().value }
    }

    private companion object {
        /**
         * 執行不會真正暫停的操作並取得結果。正式的游標只在讀取期間有效，因此讀取必須當場完成。
         *
         * @param block 要執行的操作。
         * @return 操作的結果。
         */
        fun <T> completeNow(block: suspend () -> T): T {
            var outcome: Result<T>? = null
            block.startCoroutine(Continuation(EmptyCoroutineContext) { outcome = it })
            return checkNotNull(outcome) { "Reading the rows suspended" }.getOrThrow()
        }
    }
}
