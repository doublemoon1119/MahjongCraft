package com.doublemoon1119.mahjongcraft.storage.common.testing

import app.cash.sqldelight.db.QueryResult
import app.cash.sqldelight.db.SqlCursor
import app.cash.sqldelight.db.SqlDriver
import app.cash.sqldelight.db.SqlPreparedStatement

/**
 * 執行每段語句之前先交給測試，測試可以改掉語句，或拋出失敗。
 *
 * @property connection 正式的連線。
 * @property prepare 收到即將執行的語句，傳回真正執行的語句。
 */
class InterceptingDriver(private val connection: SqlDriver, private val prepare: (String) -> String) : SqlDriver by connection {
    override fun execute(
        identifier: Int?,
        sql: String,
        parameters: Int,
        binders: (SqlPreparedStatement.() -> Unit)?,
    ): QueryResult<Long> = connection.execute(identifier, prepare(sql), parameters, binders)

    override fun <R> executeQuery(
        identifier: Int?,
        sql: String,
        mapper: (SqlCursor) -> QueryResult<R>,
        parameters: Int,
        binders: (SqlPreparedStatement.() -> Unit)?,
    ): QueryResult<R> = connection.executeQuery(identifier, prepare(sql), mapper, parameters, binders)
}
