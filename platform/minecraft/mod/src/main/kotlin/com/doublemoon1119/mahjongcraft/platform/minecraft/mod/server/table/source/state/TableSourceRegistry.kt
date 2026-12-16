package com.doublemoon1119.mahjongcraft.platform.minecraft.mod.server.table.source.state

import com.doublemoon1119.mahjongcraft.flow.server.state.venue.VenueAvailability
import com.doublemoon1119.mahjongcraft.platform.minecraft.mod.server.event.state.TableActivations
import com.doublemoon1119.mahjongcraft.platform.minecraft.table.space.TableLocationEntry
import kotlin.uuid.Uuid

/**
 * 記錄每張桌子在這次執行期的來源狀態：可用、等待重建或已消失。
 *
 * - 只有 [TableSource.Ready] 的場地可用（[isAvailable]），其他狀態與沒有紀錄的場地都不可用；權威狀態拒絕改變不可用場地的寫入。
 * - 桌子登記（[register]）後等待重建；重建在持有場地寫入時完成，之後以新的識別碼成為可用（[activate]）。
 * - 消失（[markLost]）只在消失的位置項目就是目前來源的項目時生效；另一張同 UUID 的桌子已經接手時不影響它。
 * - 重建標記（[stamp]）帶著這次執行期的識別碼，上一次執行期存進實體的標記一律不符。重建期間（[rebuilding]）生成的實體蓋上
 *   這次重建的標記（[spawnStamp]）。
 * - 狀態只在伺服器執行緒修改；查詢讀取已發布的不可變 map，可從任何執行緒（包括權威交易內）呼叫。
 */
class TableSourceRegistry :
    VenueAvailability,
    TableActivations {
    /** 以場地索引的來源狀態。 */
    @Volatile private var sources: Map<Uuid, TableSource> = emptyMap()

    /** 這次執行期的識別碼，[clear] 時換新。 */
    @Volatile private var epoch: Uuid = Uuid.random()

    /** 下一個配發的識別碼。只在伺服器執行緒使用。 */
    private var nextId = 1L

    /** 正在重建的場地與候選識別碼。只在伺服器執行緒使用。 */
    private var rebuild: Pair<Uuid, Long>? = null

    override fun isAvailable(venueId: Uuid): Boolean = sources[venueId] is TableSource.Ready

    /**
     * 場地目前的來源狀態。
     *
     * @param venueId 場地。
     * @return 來源狀態。沒有紀錄時為 null。
     */
    fun get(venueId: Uuid): TableSource? = sources[venueId]

    override fun current(venueId: Uuid): Long? = (sources[venueId] as? TableSource.Ready)?.activation

    override fun stamp(venueId: Uuid): String? = current(venueId)?.let(::stampOf)

    override fun spawnStamp(venueId: Uuid): String? = rebuild?.takeIf { it.first == venueId }?.let { stampOf(it.second) } ?: stamp(venueId)

    /**
     * 以 [activation] 重建 [venueId] 期間執行 [block]，期間生成的受管理實體蓋上這次重建的標記。只在伺服器執行緒呼叫，不可巢狀。
     *
     * @param venueId 場地。
     * @param activation 候選識別碼，見 [nextActivation]。
     * @param block 重建本體。
     * @return [block] 的結果。
     */
    fun <T> rebuilding(venueId: Uuid, activation: Long, block: () -> T): T {
        check(rebuild == null) { "Nested table rebuild: active=$rebuild requested=$venueId" }
        rebuild = venueId to activation
        return try {
            block()
        } finally {
            rebuild = null
        }
    }

    /**
     * 識別碼的標記。
     *
     * @param activation 識別碼。
     * @return 以 [TableActivations.STAMP_PREFIX] 開頭、帶這次執行期識別碼的標記。
     */
    private fun stampOf(activation: Long): String = "${TableActivations.STAMP_PREFIX}$epoch/$activation"

    /** 可用的場地與它們的狀態。 */
    fun ready(): Map<Uuid, TableSource.Ready> = sources.mapNotNull { (venueId, source) -> (source as? TableSource.Ready)?.let { venueId to it } }.toMap()

    /** 這次執行期登記過、還有來源狀態的場地。 */
    fun registeredVenues(): Set<Uuid> = sources.keys

    /** 等待重建的場地與它們的狀態。 */
    fun pending(): Map<Uuid, TableSource.Pending> = sources.mapNotNull { (venueId, source) -> (source as? TableSource.Pending)?.let { venueId to it } }.toMap()

    /**
     * 桌子以 [entry] 登記。目前已是同一個項目的可用或等待重建時不變；其他情況（沒有紀錄、已消失或換了位置）改為等待重建。
     *
     * @param entry 登記的位置項目。
     * @return 改為等待重建時的狀態；沒有改變時為 null。
     */
    fun register(entry: TableLocationEntry): TableSource.Pending? {
        val current = sources[entry.tableId]
        if ((current is TableSource.Ready || current is TableSource.Pending) && current.entry === entry) return null
        return TableSource.Pending(entry, nextId++).also { publish(entry.tableId, it) }
    }

    /**
     * 桌子在 [entry] 消失。
     *
     * @param entry 消失時的位置項目。
     * @return 這次消失生效時的狀態。目前的來源是另一個項目（例如同 UUID 的桌子已在別處接手）時不變，回傳 null。
     */
    fun markLost(entry: TableLocationEntry): TableSource.Missing? {
        val current = sources[entry.tableId]
        if (current != null && current.entry !== entry) return null
        if (current is TableSource.Missing) return current
        return TableSource.Missing(entry, nextId++).also { publish(entry.tableId, it) }
    }

    /**
     * 配發一次重建使用的候選識別碼。重建生成的實體帶著它；重建完成時以 [activate] 讓它生效。
     *
     * @return 候選識別碼。
     */
    fun nextActivation(): Long = nextId++

    /**
     * 重建完成：仍在等待同一次重建（[attempt]）時改為以 [activation] 可用。
     *
     * @param venueId 場地。
     * @param attempt 重建開始時讀到的等待識別碼。
     * @param activation 重建使用的候選識別碼，見 [nextActivation]。
     * @return 生效時為 true；等待已換新或桌子已消失時為 false。
     */
    fun activate(venueId: Uuid, attempt: Long, activation: Long): Boolean {
        val current = sources[venueId] as? TableSource.Pending ?: return false
        if (current.attempt != attempt) return false
        publish(venueId, TableSource.Ready(current.entry, activation))
        return true
    }

    /**
     * 場地的權威狀態與位置都已移除時忘記它。目前仍是 [entry] 時才移除。
     *
     * @param entry 移除的位置項目。
     */
    fun forget(entry: TableLocationEntry) {
        if (sources[entry.tableId]?.entry === entry) sources = sources - entry.tableId
    }

    /** 清除這次執行期的所有狀態。伺服器工作階段結束時呼叫。 */
    fun clear() {
        sources = emptyMap()
        epoch = Uuid.random()
    }

    /**
     * 發布一個場地的新狀態。
     *
     * @param venueId 場地。
     * @param source 新狀態。
     */
    private fun publish(venueId: Uuid, source: TableSource) {
        sources = sources + (venueId to source)
    }
}
