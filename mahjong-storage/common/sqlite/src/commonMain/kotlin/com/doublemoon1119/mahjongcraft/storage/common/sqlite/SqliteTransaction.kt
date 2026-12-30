package com.doublemoon1119.mahjongcraft.storage.common.sqlite

import app.cash.sqldelight.db.SqlDriver

/**
 * [SqliteDatabase] 進行中的一次交易。讀寫資料庫的操作以它為接收者，所以只能在交易中執行。
 *
 * 只在執行交易內容的期間有效，結束後再使用會失敗。
 *
 * @param D 具名查詢的型別。
 * @property driver 在這次交易的連線上執行語句。
 * @property database 這次交易的具名查詢。
 */
class SqliteTransaction<out D> internal constructor(val driver: SqlDriver, val database: D)
