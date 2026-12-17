package com.doublemoon1119.mahjongcraft.platform.minecraft.table.space

import kotlin.uuid.Uuid

/**
 * 保存單次 server save 的麻將桌最後已知位置，並提供依 chunk 查詢的記憶體索引。
 *
 * 變更與 chunk 索引查詢必須由 Minecraft server thread 呼叫。[snapshot] 與 [get] 讀取
 * 不可變 map 的已發布版本，可供歷史 I/O 工作取得位置摘要。
 */
class TableLocationRegistry {
    /** 以桌子 UUID 索引的持久化資料。 */
    @Volatile private var entriesByTableId: Map<Uuid, TableLocationEntry> = emptyMap()

    /** 由持久化資料重建、不另外保存的 chunk 反向索引。 */
    private var tableIdsByChunk: Map<DimensionChunkKey, Set<Uuid>> = emptyMap()

    /** 已確認消失、還沒清掉的位置項目，以桌子 UUID 索引。只在 server thread 讀寫，不保存。 */
    private var lostEntries: Map<Uuid, TableLocationEntry> = emptyMap()

    /** 位置資料實際改變時通知平台 persistence adapter。 */
    private var dirtyListener: (Map<Uuid, TableLocationEntry>) -> Unit = {}

    /**
     * 取得指定桌子的目前位置資料。
     *
     * @param tableId 麻將桌 UUID。
     * @return 目前位置與 revision。未登記時為 `null`。
     */
    fun get(tableId: Uuid): TableLocationEntry? = entriesByTableId[tableId]

    /**
     * 取得指定 dimension chunk 內所有預期桌子的位置資料。
     *
     * @param key dimension 與 chunk 座標。
     * @return 該 chunk 內已登記桌子的位置資料。
     */
    fun getByChunk(key: DimensionChunkKey): List<TableLocationEntry> = tableIdsByChunk[key]
        .orEmpty()
        .mapNotNull(entriesByTableId::get)

    /**
     * 從 chunk 索引只擷取有界數量，不先複製整個 chunk 的清單。
     *
     * @param key 同維度的 chunk。
     * @param limit 最多讀取的位置筆數。
     * @return 數量不超過上限的位置快照。
     */
    fun getByChunk(key: DimensionChunkKey, limit: Int): List<TableLocationEntry> {
        require(limit >= 0) { "Table lookup limit must not be negative" }
        return tableIdsByChunk[key].orEmpty().asSequence().take(limit).mapNotNull(entriesByTableId::get).toList()
    }

    /** 取得目前所有位置資料的不可變快照。 */
    fun snapshot(): Map<Uuid, TableLocationEntry> = entriesByTableId.toMap()

    /**
     * 載入已保存資料並重建反向索引，不觸發 dirty callback。
     *
     * @param entries 從存檔還原的位置資料。桌子 UUID 必須唯一。
     */
    fun load(entries: Collection<TableLocationEntry>) {
        require(entries.map(TableLocationEntry::tableId).distinct().size == entries.size) {
            "Table location data contains duplicate table IDs"
        }
        entriesByTableId = entries.associateBy(TableLocationEntry::tableId)
        rebuildChunkIndex()
    }

    /**
     * 登記或修正桌子位置。
     *
     * - 相同位置、而且目前的項目沒有記為消失時，回傳原本的項目，不改變 revision 或 dirty 狀態。
     * - 位置改變，或目前的項目已記為消失（同一張桌子消失後又放回原位）時，換一個新項目、revision 遞增。
     *   比對項目身分的延遲工作因此把消失之前的請求視為過期。
     *
     * @param tableId 麻將桌 UUID。
     * @param location 新確認的位置。
     * @return 已登記的位置與 revision。
     */
    fun put(tableId: Uuid, location: TableLocation): TableLocationEntry {
        val existing = entriesByTableId[tableId]
        if (existing?.location == location && lostEntries[tableId] !== existing) return existing

        val next = TableLocationEntry(tableId, location, (existing?.revision ?: 0L) + 1L)
        entriesByTableId = entriesByTableId + (tableId to next)
        lostEntries = lostEntries - tableId
        rebuildChunkIndex()
        dirtyListener(entriesByTableId)
        return next
    }

    /**
     * 記下桌子在這個位置項目已確認消失。項目仍留在索引中，等權威清理刪除；之後同一張桌子在任何位置重新登記都會換新項目，
     * 見 [put]。
     *
     * @param entry 確認消失時的位置項目。已不是目前的項目時不做事。
     * @return 有記下時為 `true`。
     */
    fun markLost(entry: TableLocationEntry): Boolean {
        if (entriesByTableId[entry.tableId] !== entry) return false
        lostEntries = lostEntries + (entry.tableId to entry)
        return true
    }

    /**
     * 位置項目是否已記為消失。
     *
     * @param entry 位置項目。
     * @return 是目前的項目而且已記為消失時為 `true`。
     */
    fun isLost(entry: TableLocationEntry): Boolean = lostEntries[entry.tableId] === entry

    /**
     * 只有 revision 仍符合延遲工作的預期時才移除位置。
     *
     * @param tableId 麻將桌 UUID。
     * @param expectedRevision 延遲工作預期的 revision。`null` 表示不比對版本。
     * @return 確實移除資料時為 `true`。
     */
    fun remove(tableId: Uuid, expectedRevision: Long? = null): Boolean {
        val existing = entriesByTableId[tableId] ?: return false
        if (expectedRevision != null && existing.revision != expectedRevision) return false
        entriesByTableId = entriesByTableId - tableId
        lostEntries = lostEntries - tableId
        rebuildChunkIndex()
        dirtyListener(entriesByTableId)
        return true
    }

    /**
     * 設定位置改變 callback。
     *
     * @param listener 資料變更後接收目前完整快照的 callback。
     */
    fun setDirtyListener(listener: (Map<Uuid, TableLocationEntry>) -> Unit) {
        dirtyListener = listener
    }

    /** 清除目前 session 的記憶體資料，不觸發 dirty callback。 */
    fun clear() {
        entriesByTableId = emptyMap()
        tableIdsByChunk = emptyMap()
        lostEntries = emptyMap()
    }

    /** 依目前位置資料完整重建 chunk 反向索引。 */
    private fun rebuildChunkIndex() {
        tableIdsByChunk = entriesByTableId.values
            .groupBy { entry ->
                DimensionChunkKey(
                    dimensionId = entry.location.dimensionId,
                    chunkX = entry.location.chunkX,
                    chunkZ = entry.location.chunkZ,
                )
            }
            .mapValues { (_, entries) -> entries.map(TableLocationEntry::tableId).toSet() }
    }
}
