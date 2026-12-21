package com.doublemoon1119.mahjongcraft.storage.history.sqlite

import app.cash.sqldelight.Query
import app.cash.sqldelight.Transacter
import app.cash.sqldelight.db.QueryResult
import app.cash.sqldelight.db.SqlCursor
import app.cash.sqldelight.db.SqlPreparedStatement
import app.cash.sqldelight.driver.jdbc.JdbcDriver
import java.sql.Connection
import java.sql.SQLException

/**
 * 在固定的一條 JDBC 連線上執行語句，直到 [close] 為止。
 *
 * - 連線保持自動提交，交易由使用者明確執行 `BEGIN`、`COMMIT` 與 `ROLLBACK`：JDBC 的 commit 與 rollback 結束後會立刻再開一筆
 *   交易，以 `BEGIN IMMEDIATE` 開始時那一步可能在已經提交之後還要等寫入鎖，甚至逾時失敗。
 * - SQLite 的失敗以 [SqliteFailureException] 回報。
 *
 * @property connection 使用的連線，由這個 driver 關閉。
 */
internal class JdbcConnectionDriver(private val connection: Connection) : JdbcDriver() {
    override fun getConnection(): Connection = connection

    override fun closeConnection(connection: Connection) = Unit

    override fun close() = reportingSqliteFailures { connection.close() }

    override fun newTransaction(): QueryResult<Transacter.Transaction> = throw UnsupportedOperationException("History transactions are started with explicit statements")

    override fun currentTransaction(): Transacter.Transaction? = null

    override fun addListener(vararg queryKeys: String, listener: Query.Listener) = Unit

    override fun removeListener(vararg queryKeys: String, listener: Query.Listener) = Unit

    override fun notifyListeners(vararg queryKeys: String) = Unit

    override fun execute(
        identifier: Int?,
        sql: String,
        parameters: Int,
        binders: (SqlPreparedStatement.() -> Unit)?,
    ): QueryResult<Long> = reportingSqliteFailures {
        if (parameters == 0 && sql.startsWith("PRAGMA ")) {
            // 準備好的語句只推進一步，incremental_vacuum 因此只回收一頁；executeUpdate 執行到結束。
            QueryResult.Value(connection.createStatement().use { it.executeUpdate(sql) }.toLong())
        } else {
            super.execute(identifier, sql, parameters, binders)
        }
    }

    override fun <R> executeQuery(
        identifier: Int?,
        sql: String,
        mapper: (SqlCursor) -> QueryResult<R>,
        parameters: Int,
        binders: (SqlPreparedStatement.() -> Unit)?,
    ): QueryResult<R> = reportingSqliteFailures { super.executeQuery(identifier, sql, mapper, parameters, binders) }
}

/**
 * 執行 [action]，把 JDBC 的失敗轉成 [SqliteFailureException]。
 *
 * @param T 結果型別。
 * @param action 使用 JDBC 的操作。
 * @return [action] 的結果。
 */
internal inline fun <T> reportingSqliteFailures(action: () -> T): T = try {
    action()
} catch (failure: SQLException) {
    // JDBC 沒有結果碼時回報 0，那不是 SQLite 的失敗碼。
    throw SqliteFailureException(
        primaryCode = failure.errorCode.takeIf { it > 0 }?.let(SqliteFailureException::primaryCodeOf),
        message = failure.message ?: "SQLite error ${failure.errorCode}",
        cause = failure,
    )
}
