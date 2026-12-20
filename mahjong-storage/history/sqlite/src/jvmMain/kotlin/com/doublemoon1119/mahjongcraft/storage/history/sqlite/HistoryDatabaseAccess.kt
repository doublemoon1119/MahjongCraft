package com.doublemoon1119.mahjongcraft.storage.history.sqlite

import com.doublemoon1119.mahjongcraft.storage.history.sqlite.db.HistoryDatabase
import org.jetbrains.exposed.v1.jdbc.transactions.TransactionManager

/**
 * 在這個資料庫目前的交易中使用的 SQLDelight 查詢。
 *
 * 只能在 [SqliteHistoryStore.leasedTransaction] 內使用，查詢要在交易內執行完，不得把查詢或游標帶出交易。
 *
 * @throws IllegalStateException 目前沒有交易，或目前的交易屬於另一個資料庫。
 */
internal val SqliteHistoryStore.historyDatabase: HistoryDatabase
    get() {
        check(TransactionManager.currentOrNull()?.db === database) { "History queries must run inside this store's transaction" }
        return sharedHistoryDatabase
    }

/** 所有資料庫共用的查詢物件；它不保存連線，每次查詢都取用目前交易的連線。開啟資料庫時在連線前的檢查交易中直接使用。 */
internal val sharedHistoryDatabase: HistoryDatabase = HistoryDatabase(ExposedTransactionDriver)
