package com.doublemoon1119.mahjongcraft.storage.common.sqlite

import app.cash.sqldelight.Query
import app.cash.sqldelight.Transacter
import app.cash.sqldelight.db.QueryResult
import app.cash.sqldelight.db.SqlCursor
import app.cash.sqldelight.db.SqlDriver
import app.cash.sqldelight.db.SqlPreparedStatement

/**
 * 讓 SQLDelight 查詢在 [SqliteDatabase] 一次交易的連線上執行。
 *
 * - 交易結束後以 [invalidate] 停用；之後執行語句會失敗。
 * - 不自行開始或結束交易，所以產生的 `transaction {}` 一律不可用；交易的開始、提交與回滾只由資料庫邊界負責。
 * - 查詢變更通知不使用：資料庫邊界每次都重新讀取，不保留會自動更新的查詢。
 * - 每段 SQL 在 [StorageLogLevel.TRACE] 等級記錄。
 *
 * @property connection 這次交易的連線，由資料庫邊界關閉。
 * @property log 接收 SQL 記錄。
 */
internal class TransactionConnectionDriver(private val connection: SqlDriver, private val log: StorageLog) : SqlDriver {
    /** 交易是否仍在進行。 */
    private var active = true

    /** 交易結束時呼叫，之後不能再執行語句。 */
    fun invalidate() {
        active = false
    }

    override fun execute(
        identifier: Int?,
        sql: String,
        parameters: Int,
        binders: (SqlPreparedStatement.() -> Unit)?,
    ): QueryResult<Long> = beforeStatement(sql).execute(identifier, sql, parameters, binders)

    override fun <R> executeQuery(
        identifier: Int?,
        sql: String,
        mapper: (SqlCursor) -> QueryResult<R>,
        parameters: Int,
        binders: (SqlPreparedStatement.() -> Unit)?,
    ): QueryResult<R> = beforeStatement(sql).executeQuery(identifier, sql, mapper, parameters, binders)

    override fun newTransaction(): QueryResult<Transacter.Transaction> = throw UnsupportedOperationException("Queries run inside the database's transaction and cannot open their own")

    override fun currentTransaction(): Transacter.Transaction? = null

    override fun addListener(vararg queryKeys: String, listener: Query.Listener) = Unit

    override fun removeListener(vararg queryKeys: String, listener: Query.Listener) = Unit

    override fun notifyListeners(vararg queryKeys: String) = Unit

    override fun close() = Unit

    /**
     * 確認交易仍在進行並記錄語句。
     *
     * @param sql 將要執行的語句。
     * @return 執行語句的連線。
     */
    private fun beforeStatement(sql: String): SqlDriver {
        check(active) { "Queries must run inside this database's transaction" }
        if (log.isEnabled(LOG_SOURCE, StorageLogLevel.TRACE)) log.log(LOG_SOURCE, StorageLogLevel.TRACE, sql)
        return connection
    }

    private companion object {
        /** 記錄的來源名稱。 */
        const val LOG_SOURCE = "TransactionConnectionDriver"
    }
}
