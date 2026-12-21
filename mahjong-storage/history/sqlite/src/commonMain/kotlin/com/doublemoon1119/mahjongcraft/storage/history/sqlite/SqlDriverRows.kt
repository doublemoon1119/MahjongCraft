package com.doublemoon1119.mahjongcraft.storage.history.sqlite

import app.cash.sqldelight.db.QueryResult
import app.cash.sqldelight.db.SqlCursor
import app.cash.sqldelight.db.SqlDriver

/**
 * 執行一段 SELECT 或 PRAGMA，並立即讀完所有列。
 *
 * 只給無法寫成固定具名查詢的語句使用，例如歷史清單的篩選與排序，以及資料庫設定。
 *
 * @param statement 只含 `?` 佔位符的語句與依序綁定的參數。
 * @param read 把游標目前所在的一列轉成結果；欄位以 0 起算的位置讀取。
 * @return 依查詢順序排列的所有列。
 */
internal suspend fun <T> SqlDriver.readRows(statement: HistorySqlStatement, read: (SqlCursor) -> T): List<T> = executeQuery(
    identifier = null,
    sql = statement.sql,
    mapper = { cursor -> cursor.readAll(read) },
    parameters = statement.arguments.size,
) {
    statement.arguments.forEachIndexed { index, argument ->
        when (argument) {
            is HistorySqlArgument.Text -> bindString(index, argument.value)
            is HistorySqlArgument.Integer -> bindLong(index, argument.value)
        }
    }
}.await()

/**
 * 執行一段沒有參數的 SELECT 或 PRAGMA，並立即讀完所有列。
 *
 * @param sql 固定的語句。
 * @param read 把游標目前所在的一列轉成結果；欄位以 0 起算的位置讀取。
 * @return 依查詢順序排列的所有列。
 */
internal suspend fun <T> SqlDriver.readRows(sql: String, read: (SqlCursor) -> T): List<T> = readRows(HistorySqlStatement(sql, emptyList()), read)

/**
 * 執行一段沒有參數、不回傳內容的語句。
 *
 * @param sql 固定的語句。
 */
internal suspend fun SqlDriver.run(sql: String) {
    execute(identifier = null, sql = sql, parameters = 0).await()
}

/**
 * 讀完游標的所有列。一般的游標當場讀完；游標逐列非同步推進時，由取得結果的一方等待。
 *
 * @param read 把目前所在的一列轉成結果。
 * @return 所有列。
 */
private fun <T> SqlCursor.readAll(read: (SqlCursor) -> T): QueryResult<List<T>> = when (val first = next()) {
    is QueryResult.Value -> {
        val rows = mutableListOf<T>()
        var present = first.value
        while (present) {
            rows += read(this)
            present = next().value
        }
        QueryResult.Value(rows)
    }
    is QueryResult.AsyncValue -> QueryResult.AsyncValue {
        val rows = mutableListOf<T>()
        var present = first.await()
        while (present) {
            rows += read(this)
            present = next().await()
        }
        rows
    }
}
