package com.doublemoon1119.mahjongcraft.platform.minecraft.mod.server.handorder

import com.doublemoon1119.mahjongcraft.platform.minecraft.mod.server.table.delivery.TableStateTicket
import com.doublemoon1119.mahjongcraft.platform.minecraft.tile.handorder.PrivateHandOrderEntry
import kotlin.uuid.Uuid

/**
 * 各桌的本人手牌排列紀錄，每桌至多一份。只在伺服器主執行緒使用。
 *
 * 寫入時依寫入者的身分決定紀錄：
 *
 * - 沒有紀錄、載入代數或場次不同、或開局世代較大時，以新的紀錄取代。
 * - （開局世代、局序）早於紀錄時拒絕，例如上一局的步驟在下一局發牌之後才寫入。
 * - 其餘附加到同一份紀錄。桌子來源不同時改用寫入者的來源。
 *
 * 寫入者的身分是否仍是目前的權威狀態由呼叫端確認，見 [HandOrderDelivery.write]。
 */
class HandOrderLogs {
    /** 以桌子索引的紀錄。 */
    private val logs = mutableMapOf<Uuid, HandOrderLog>()

    /** 目前所有紀錄。 */
    val all: Collection<HandOrderLog> get() = logs.values

    /**
     * 取得桌子的紀錄。
     *
     * @param venueId 桌子。
     * @return 紀錄。沒有時為 null。
     */
    operator fun get(venueId: Uuid): HandOrderLog? = logs[venueId]

    /**
     * 寫入一批項目。
     *
     * @param source 寫入者的身分。
     * @param roundSerial 項目所屬的局序。
     * @param entriesByPlayer 各玩家依生效時間排列的項目。
     * @return 寫入結果。被拒絕時為 null。
     */
    internal fun append(source: HandOrderSource, roundSerial: Int, entriesByPlayer: Map<Uuid, List<PrivateHandOrderEntry>>): HandOrderAppend? {
        val existing = logs[source.venueId]?.takeIf { log ->
            log.loadGeneration == source.loadGeneration &&
                log.matchId == source.matchId &&
                log.openingGeneration >= source.openingGeneration
        }
        if (existing != null && existing.isLaterThan(source.openingGeneration, roundSerial)) return null
        val log = existing?.also { log ->
            if (log.ticket.entry !== source.ticket.entry) log.ticket = source.ticket
            log.roundSerial = maxOf(log.roundSerial, roundSerial)
        } ?: HandOrderLog(
            logId = Uuid.random(),
            ticket = source.ticket,
            loadGeneration = source.loadGeneration,
            matchId = source.matchId,
            openingGeneration = source.openingGeneration,
            roundSerial = roundSerial,
        ).also { logs[source.venueId] = it }
        val firstSequences = entriesByPlayer.filterValues { it.isNotEmpty() }.mapValues { (playerId, entries) -> log.append(playerId, entries) }
        return HandOrderAppend(log, created = existing == null, firstSequences = firstSequences)
    }

    /**
     * 移除桌子的紀錄。
     *
     * @param venueId 桌子。
     * @return 移除的紀錄。沒有時為 null。
     */
    internal fun remove(venueId: Uuid): HandOrderLog? = logs.remove(venueId)

    /**
     * 只在紀錄仍屬於 [ticket] 這個桌子來源時取出並移除。
     *
     * @param ticket 被移除的桌子來源。
     * @return 移除的紀錄。沒有或屬於其他來源時為 null。
     */
    internal fun removeFrom(ticket: TableStateTicket): HandOrderLog? = logs[ticket.tableId]?.takeIf { it.ticket.entry === ticket.entry }?.also { logs.remove(ticket.tableId) }

    /** 清除所有紀錄。 */
    internal fun clear() {
        logs.clear()
    }

    /**
     * 紀錄的（開局世代、局序）是否晚於寫入者的。
     *
     * @param openingGeneration 寫入者的開局世代。
     * @param roundSerial 寫入者的局序。
     * @return 紀錄較晚時為 true。
     */
    private fun HandOrderLog.isLaterThan(openingGeneration: Long, roundSerial: Int): Boolean = this.openingGeneration > openingGeneration || (this.openingGeneration == openingGeneration && this.roundSerial > roundSerial)
}

/**
 * [HandOrderLogs.append] 的結果。
 *
 * @property log 寫入的紀錄。
 * @property created 這次寫入是否建立了新的紀錄。
 * @property firstSequences 各玩家這次附加的第一個序號。
 */
internal data class HandOrderAppend(val log: HandOrderLog, val created: Boolean, val firstSequences: Map<Uuid, Long>)
