package com.doublemoon1119.mahjongcraft.storage.history.sqlite

import app.cash.sqldelight.Query
import app.cash.sqldelight.Transacter
import app.cash.sqldelight.db.QueryResult
import app.cash.sqldelight.db.SqlCursor
import app.cash.sqldelight.db.SqlPreparedStatement
import app.cash.sqldelight.driver.jdbc.JdbcDriver
import java.sql.Connection

/**
 * 讓 SQLDelight 查詢在歷史資料庫目前的交易連線上執行的 driver。
 *
 * - 連線由 [SqliteHistoryStore] 的交易提供；交易之外執行查詢會失敗，不會另外開連線。
 * - 不自行開始或結束交易，所以產生的 `transaction {}` 一律不可用；交易的開始、提交與回滾只由資料庫邊界負責。
 * - 查詢變更通知不使用：資料庫邊界每次都重新讀取，不保留會自動更新的查詢。
 * - 每段 SQL 在 trace 等級記錄。
 *
 * @property transactionConnection 傳回目前執行緒在這個資料庫的交易連線；不在交易中時為 null。
 */
internal class StoreConnectionDriver(private val transactionConnection: () -> Connection?) : JdbcDriver() {
    /** 記錄 SQL 的記錄器。 */
    private val logger = historyLogger(StoreConnectionDriver::class)

    override fun getConnection(): Connection = checkNotNull(transactionConnection()) { "History queries must run inside this store's transaction" }

    override fun closeConnection(connection: Connection) = Unit

    override fun newTransaction(): QueryResult<Transacter.Transaction> = throw UnsupportedOperationException("History queries run inside the store's transaction and cannot open their own")

    override fun currentTransaction(): Transacter.Transaction? = null

    override fun addListener(vararg queryKeys: String, listener: Query.Listener) = Unit

    override fun removeListener(vararg queryKeys: String, listener: Query.Listener) = Unit

    override fun notifyListeners(vararg queryKeys: String) = Unit

    override fun execute(
        identifier: Int?,
        sql: String,
        parameters: Int,
        binders: (SqlPreparedStatement.() -> Unit)?,
    ): QueryResult<Long> {
        if (logger.isTraceEnabled) logger.trace(sql)
        return super.execute(identifier, sql, parameters, binders)
    }

    override fun <R> executeQuery(
        identifier: Int?,
        sql: String,
        mapper: (SqlCursor) -> QueryResult<R>,
        parameters: Int,
        binders: (SqlPreparedStatement.() -> Unit)?,
    ): QueryResult<R> {
        if (logger.isTraceEnabled) logger.trace(sql)
        return super.executeQuery(identifier, sql, mapper, parameters, binders)
    }
}
