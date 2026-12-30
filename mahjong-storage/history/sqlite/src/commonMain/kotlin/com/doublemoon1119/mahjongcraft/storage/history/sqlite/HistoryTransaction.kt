package com.doublemoon1119.mahjongcraft.storage.history.sqlite

import com.doublemoon1119.mahjongcraft.storage.common.sqlite.SqliteTransaction
import com.doublemoon1119.mahjongcraft.storage.history.sqlite.db.HistoryDatabase

/** 歷史資料庫進行中的一次交易。讀寫資料庫的操作都以它為接收者，所以只能在交易中執行。 */
internal typealias HistoryTransaction = SqliteTransaction<HistoryDatabase>
