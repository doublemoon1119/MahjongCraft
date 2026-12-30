package com.doublemoon1119.mahjongcraft.storage.common.sqlite

import kotlinx.coroutines.Job
import kotlin.coroutines.CoroutineContext

/**
 * 協程目前所在的交易。同一個資料庫的巢狀呼叫由它找到並加入外層交易。
 *
 * @param D 具名查詢的型別。
 * @property key 所屬資料庫的鍵；各資料庫不同，因此不會加入別的資料庫的交易。
 * @property transaction 進行中的交易。
 * @property writes 是否為會寫入的交易。
 */
internal class RunningSqliteTransaction<D>(
    override val key: Key<D>,
    val transaction: SqliteTransaction<D>,
    val writes: Boolean,
) : CoroutineContext.Element {
    /** 執行交易內容的工作。只有同一個工作可以加入，避免兩個協程同時使用同一條連線。 */
    var owner: Job? = null

    /**
     * 一個資料庫的交易在協程環境中的鍵。
     *
     * @param D 具名查詢的型別。
     */
    class Key<D> : CoroutineContext.Key<RunningSqliteTransaction<D>>
}
