package com.doublemoon1119.mahjongcraft.platform.minecraft.mod.server.table.adoption

import kotlin.uuid.Uuid

/**
 * 讀檔後還沒判斷的桌面紀錄（[TableAdoptionRecord]），以桌子索引。一個伺服器 session 一份。
 *
 * - 讀檔時以 [load] 放入；桌子第一次登記時取出（[take]），接手或改為重建之後不再放回。
 * - 這次執行期始終沒有登記的桌子，紀錄留在這裡，下一次存檔原樣寫回（[remaining]）。
 * - 只在伺服器主執行緒修改；查詢讀取已發布的不可變 map，可從任何執行緒呼叫。
 */
class TableAdoptionCandidates {
    /** 以桌子索引的紀錄。 */
    @Volatile private var records: Map<Uuid, TableAdoptionRecord> = emptyMap()

    /**
     * 放入讀檔得到的紀錄，取代先前的內容。
     *
     * @param loaded 讀到的紀錄。
     */
    fun load(loaded: Collection<TableAdoptionRecord>) {
        records = loaded.associateBy { it.entry.tableId }
    }

    /**
     * 桌子的紀錄。
     *
     * @param tableId 桌子。
     * @return 紀錄。沒有或已取出時為 null。
     */
    fun get(tableId: Uuid): TableAdoptionRecord? = records[tableId]

    /**
     * 取出桌子的紀錄，之後不再保留。
     *
     * @param tableId 桌子。
     * @return 紀錄。沒有時為 null。
     */
    fun take(tableId: Uuid): TableAdoptionRecord? = records[tableId]?.also { records = records - tableId }

    /** 還沒取出的紀錄。 */
    fun remaining(): Collection<TableAdoptionRecord> = records.values

    /** 清除全部紀錄。伺服器 session 結束時呼叫。 */
    fun clear() {
        records = emptyMap()
    }
}
