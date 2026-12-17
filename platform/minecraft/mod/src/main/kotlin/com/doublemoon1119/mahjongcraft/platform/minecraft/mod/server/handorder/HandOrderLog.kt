package com.doublemoon1119.mahjongcraft.platform.minecraft.mod.server.handorder

import com.doublemoon1119.mahjongcraft.platform.minecraft.mod.server.table.delivery.TableStateTicket
import com.doublemoon1119.mahjongcraft.platform.minecraft.tile.handorder.PrivateHandOrderEntry
import kotlin.uuid.Uuid

/**
 * 一張桌子上一場一個開局的本人手牌排列項目。只在伺服器主執行緒使用。
 *
 * - 每位玩家的項目只附加，序號從 0 起連續。
 * - 已被更晚項目取代、確定不會再送出的開頭項目可以裁掉，裁掉後保留的第一個序號隨之前進。
 *
 * @property logId 紀錄的識別碼。同一張桌子換成新紀錄時不同。
 * @param ticket 建立紀錄的寫入的桌子來源。
 * @property loadGeneration 紀錄所屬的權威狀態載入代數。
 * @property matchId 紀錄所屬場次。
 * @property openingGeneration 紀錄所屬的開局世代。
 * @param roundSerial 建立紀錄的寫入的局序。
 */
class HandOrderLog internal constructor(
    val logId: Uuid,
    ticket: TableStateTicket,
    val loadGeneration: Long,
    val matchId: Uuid,
    val openingGeneration: Long,
    roundSerial: Int,
) {
    /** 最後一次寫入時的桌子來源。同一場換了桌子來源時換成新來源。 */
    var ticket: TableStateTicket = ticket
        internal set

    /** 最後接受的局序。 */
    var roundSerial: Int = roundSerial
        internal set

    /** 紀錄所屬的桌子。 */
    val venueId: Uuid get() = ticket.tableId

    /** 各玩家保留的項目。 */
    private val players = mutableMapOf<Uuid, PlayerEntries>()

    /** 有項目的玩家。 */
    val playerIds: Set<Uuid> get() = players.keys

    /**
     * 玩家保留的第一個項目序號。
     *
     * @param playerId 玩家。
     * @return 第一個保留項目的序號。沒有項目時是下一個要附加的序號。
     */
    fun firstSequence(playerId: Uuid): Long = players[playerId]?.first ?: 0L

    /**
     * 玩家下一個要附加的序號。
     *
     * @param playerId 玩家。
     * @return 下一個要附加的序號。
     */
    fun endSequence(playerId: Uuid): Long = players[playerId]?.let { it.first + it.entries.size } ?: 0L

    /**
     * 取得玩家某個序號的項目。
     *
     * @param playerId 玩家。
     * @param sequence 序號。
     * @return 項目。已裁掉或還沒附加時為 null。
     */
    fun entry(playerId: Uuid, sequence: Long): PrivateHandOrderEntry? {
        val entries = players[playerId] ?: return null
        return entries.entries.getOrNull((sequence - entries.first).takeIf { it in 0..Int.MAX_VALUE }?.toInt() ?: return null)
    }

    /**
     * 附加玩家的項目。
     *
     * @param playerId 玩家。
     * @param entries 依生效時間排列的項目。
     * @return 第一個附加項目的序號。
     */
    internal fun append(playerId: Uuid, entries: List<PrivateHandOrderEntry>): Long {
        val player = players.getOrPut(playerId) { PlayerEntries() }
        val first = player.first + player.entries.size
        player.entries += entries
        return first
    }

    /**
     * 裁掉玩家開頭已被取代的項目。
     *
     * 只裁從保留的第一個項目起連續、而且序號小於 [lowerBound] 的項目。一個項目算已被取代，是指它之後有生效時間不早於它、
     * 且不晚於 [settledAt] 的項目。
     *
     * @param playerId 玩家。
     * @param lowerBound 仍可能需要送出的最小序號。
     * @param settledAt 已確定生效的遊戲時間。
     */
    internal fun trim(playerId: Uuid, lowerBound: Long, settledAt: Long) {
        val player = players[playerId] ?: return
        var count = 0
        while (count < player.entries.size && player.first + count < lowerBound) {
            val head = player.entries[count].effectiveAt
            val superseded = (count + 1 until player.entries.size).any { player.entries[it].effectiveAt in head..settledAt }
            if (!superseded) break
            count++
        }
        player.entries.subList(0, count).clear()
        player.first += count
    }

    /**
     * 一位玩家保留的項目。
     *
     * @property first 第一個保留項目的序號。
     * @property entries 保留的項目，依序號排列。
     */
    private class PlayerEntries(var first: Long = 0L, val entries: MutableList<PrivateHandOrderEntry> = mutableListOf())
}
