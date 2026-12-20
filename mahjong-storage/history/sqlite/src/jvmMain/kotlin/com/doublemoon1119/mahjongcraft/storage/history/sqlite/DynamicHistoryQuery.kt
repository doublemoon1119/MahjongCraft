package com.doublemoon1119.mahjongcraft.storage.history.sqlite

import app.cash.sqldelight.db.QueryResult
import app.cash.sqldelight.db.SqlCursor

/**
 * 動態組成的歷史查詢所綁定的參數值。
 *
 * 外部字串一律以參數綁定，不插入 SQL 文字。
 */
internal sealed interface HistorySqlArgument {
    /**
     * 文字參數，例如對局 ID 或玩家 ID。
     *
     * @property value 綁定的文字。
     */
    data class Text(val value: String) : HistorySqlArgument

    /**
     * 整數參數，例如時間、名次或排序界限。
     *
     * @property value 綁定的整數。
     */
    data class Integer(val value: Long) : HistorySqlArgument
}

/**
 * 在這個資料庫目前的交易中執行一段依查詢條件組成的 SELECT，並立即讀完所有列。
 *
 * 只給無法寫成固定具名查詢的條件組合使用，例如歷史清單的篩選與排序。
 *
 * @param sql 只含 `?` 佔位符的 SELECT。
 * @param arguments 依佔位符順序綁定的參數。
 * @param read 把游標目前所在的一列轉成結果；欄位以 0 起算的位置讀取。
 * @return 依查詢順序排列的所有列。
 */
internal fun <T> SqliteHistoryStore.selectDynamic(sql: String, arguments: List<HistorySqlArgument>, read: (SqlCursor) -> T): List<T> {
    historyDatabase
    return ExposedTransactionDriver.executeQuery(
        identifier = null,
        sql = sql,
        mapper = { cursor ->
            val rows = mutableListOf<T>()
            while (cursor.next().value) rows += read(cursor)
            QueryResult.Value(rows)
        },
        parameters = arguments.size,
    ) {
        arguments.forEachIndexed { index, argument ->
            when (argument) {
                is HistorySqlArgument.Text -> bindString(index, argument.value)
                is HistorySqlArgument.Integer -> bindLong(index, argument.value)
            }
        }
    }.value
}
