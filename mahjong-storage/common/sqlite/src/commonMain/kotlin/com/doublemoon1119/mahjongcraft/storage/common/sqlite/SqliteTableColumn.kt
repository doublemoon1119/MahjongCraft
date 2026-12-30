package com.doublemoon1119.mahjongcraft.storage.common.sqlite

import app.cash.sqldelight.db.SqlDriver

/**
 * 一張表的一個欄位。
 *
 * @property name 欄位名稱。
 * @property nullable 是否可以是 null。
 */
class SqliteTableColumn(val name: String, val nullable: Boolean)

/**
 * 讀取一張表的欄位。
 *
 * @param table 固定的表名稱。
 * @return 依定義順序排列的欄位。
 */
suspend fun SqlDriver.readTableColumns(table: String): List<SqliteTableColumn> = readRows("PRAGMA table_info('$table')") { row ->
    SqliteTableColumn(name = checkNotNull(row.getString(1)), nullable = row.getLong(3) == 0L)
}
