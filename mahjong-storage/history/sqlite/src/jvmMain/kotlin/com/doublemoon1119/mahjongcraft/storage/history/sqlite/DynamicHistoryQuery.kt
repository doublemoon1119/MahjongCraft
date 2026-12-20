package com.doublemoon1119.mahjongcraft.storage.history.sqlite

import app.cash.sqldelight.db.QueryResult
import app.cash.sqldelight.db.SqlCursor

/**
 * 在這個資料庫目前的交易中執行一段依查詢條件組成的 SELECT，並立即讀完所有列。
 *
 * 只給無法寫成固定具名查詢的條件組合使用，例如歷史清單的篩選與排序。
 *
 * @param statement 只含 `?` 佔位符的 SELECT 與依序綁定的參數。
 * @param read 把游標目前所在的一列轉成結果；欄位以 0 起算的位置讀取。
 * @return 依查詢順序排列的所有列。
 */
internal fun <T> SqliteHistoryStore.selectDynamic(statement: HistorySqlStatement, read: (SqlCursor) -> T): List<T> = driver.executeQuery(
    identifier = null,
    sql = statement.sql,
    mapper = { cursor ->
        val rows = mutableListOf<T>()
        while (cursor.next().value) rows += read(cursor)
        QueryResult.Value(rows)
    },
    parameters = statement.arguments.size,
) {
    statement.arguments.forEachIndexed { index, argument ->
        when (argument) {
            is HistorySqlArgument.Text -> bindString(index, argument.value)
            is HistorySqlArgument.Integer -> bindLong(index, argument.value)
        }
    }
}.value
