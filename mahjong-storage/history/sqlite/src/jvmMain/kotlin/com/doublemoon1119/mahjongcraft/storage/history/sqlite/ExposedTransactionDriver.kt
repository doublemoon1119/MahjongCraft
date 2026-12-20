package com.doublemoon1119.mahjongcraft.storage.history.sqlite

import app.cash.sqldelight.Query
import app.cash.sqldelight.Transacter
import app.cash.sqldelight.db.QueryResult
import app.cash.sqldelight.driver.jdbc.JdbcDriver
import org.jetbrains.exposed.v1.jdbc.transactions.TransactionManager
import java.sql.Connection

/**
 * 在目前的 Exposed 交易所用的連線上執行 SQLDelight 的單一語句，讓兩者在同一個交易中讀寫。
 *
 * - 只能在 Exposed 交易內呼叫。連線由 Exposed 開關與提交，這裡不關閉。
 * - 不開 SQLDelight 自己的交易：同一條連線上再開一個交易會和 Exposed 的交易衝突，所以 [newTransaction] 一律拋出例外，
 *   [currentTransaction] 一律回報沒有交易。
 * - 不支援查詢變更通知。
 */
internal object ExposedTransactionDriver : JdbcDriver() {
    override fun getConnection(): Connection = TransactionManager.current().connection.connection as Connection

    override fun closeConnection(connection: Connection) = Unit

    override fun newTransaction(): QueryResult<Transacter.Transaction> = throw UnsupportedOperationException("History queries run inside the Exposed transaction and cannot open their own")

    override fun currentTransaction(): Transacter.Transaction? = null

    override fun addListener(vararg queryKeys: String, listener: Query.Listener) = Unit

    override fun removeListener(vararg queryKeys: String, listener: Query.Listener) = Unit

    override fun notifyListeners(vararg queryKeys: String) = Unit
}
