package com.doublemoon1119.mahjongcraft.storage.history.sqlite

import com.doublemoon1119.mahjongcraft.storage.history.sqlite.db.HistoryDatabase
import kotlinx.coroutines.Job
import kotlin.coroutines.CoroutineContext

/**
 * 歷史資料庫進行中的一次交易。讀寫資料庫的操作都以它為接收者，所以只能在交易中執行。
 *
 * 只在 [SqliteHistoryStore] 執行交易內容的期間有效，結束後再使用會失敗。
 *
 * @property driver 在這次交易的連線上執行語句。
 */
internal class HistoryTransaction(val driver: StoreConnectionDriver) {
    /** 這次交易的具名查詢。 */
    val database = HistoryDatabase(driver)
}

/**
 * 協程目前所在的交易。同一個資料庫的巢狀呼叫由它找到並加入外層交易。
 *
 * @property key 所屬資料庫的鍵；各資料庫不同，因此不會加入別的資料庫的交易。
 * @property transaction 進行中的交易。
 * @property writes 是否為會寫入的交易。
 */
internal class RunningHistoryTransaction(
    override val key: Key,
    val transaction: HistoryTransaction,
    val writes: Boolean,
) : CoroutineContext.Element {
    /** 執行交易內容的工作。只有同一個工作可以加入，避免兩個協程同時使用同一條連線。 */
    var owner: Job? = null

    /** 一個資料庫的交易在協程環境中的鍵。 */
    class Key : CoroutineContext.Key<RunningHistoryTransaction>
}
