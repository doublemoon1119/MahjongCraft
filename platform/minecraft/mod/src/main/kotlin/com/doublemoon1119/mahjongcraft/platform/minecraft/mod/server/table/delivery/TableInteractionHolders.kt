package com.doublemoon1119.mahjongcraft.platform.minecraft.mod.server.table.delivery

import com.doublemoon1119.mahjongcraft.platform.minecraft.mod.server.ServerHolder
import com.doublemoon1119.mahjongcraft.platform.minecraft.mod.server.observer.connection.MinecraftObserverConnection
import com.doublemoon1119.mahjongcraft.platform.minecraft.mod.server.observer.connection.ObserverConnectionRegistry
import kotlin.uuid.Uuid

/**
 * 剛直接操作過麻將桌、仍在可操作距離內的玩家。
 *
 * 玩家點擊麻將桌時登記一筆記錄，之後即使玩家所在位置收不到控制點區塊的世界內容，也能收到這張桌子的公開內容與點擊的回覆。
 * 記錄在以下任一條件不成立時失效：
 *
 * - 記錄的連線仍是玩家目前的連線，且仍接受封包；
 * - 玩家與桌子的控制點在同一個維度，距離不超過 [MAX_DISTANCE_SQUARED] 的平方根；
 * - 記錄的桌子來源仍是目前的來源（一般查詢）；移除通知只比對被移除的同一個來源。
 *
 * 只在伺服器主執行緒使用。
 *
 * @property serverHolder 目前的伺服器。
 * @property connections 玩家目前的連線。
 * @property delivery 桌子來源的有效性。
 */
class TableInteractionHolders(
    private val serverHolder: ServerHolder,
    private val connections: ObserverConnectionRegistry,
    private val delivery: TableStateDelivery,
) {
    /**
     * 一次點擊建立的記錄。比較時只看物件身分，同一位玩家再次點擊同一張桌子會建立新的記錄。
     *
     * @property connection 點擊所在的連線。
     * @property ticket 點擊時的桌子來源。
     */
    class Holder internal constructor(
        val connection: MinecraftObserverConnection,
        val ticket: TableStateTicket,
    )

    /** 以 (桌子, 玩家) 索引的目前記錄。 */
    private val holders = mutableMapOf<Pair<Uuid, Uuid>, Holder>()

    /**
     * 登記一次點擊，取代同一位玩家在同一張桌子的舊記錄。
     *
     * @param connection 點擊所在的連線。
     * @param ticket 點擊時的桌子來源。
     * @return 新的記錄。
     */
    fun record(connection: MinecraftObserverConnection, ticket: TableStateTicket): Holder = Holder(connection, ticket).also { holder ->
        holders[ticket.tableId to connection.observerId] = holder
    }

    /**
     * 判斷記錄仍是玩家在這張桌子的目前記錄，而且仍然有效。
     *
     * @param holder 要確認的記錄。
     * @return 仍有效時為 true。
     */
    fun isCurrent(holder: Holder): Boolean = holders[holder.ticket.tableId to holder.connection.observerId] === holder && isNearby(holder) && delivery.isCurrent(holder.ticket)

    /**
     * 取得目前每張桌子有效記錄的玩家。距離或連線已失效的記錄在這裡移除。
     *
     * @return 以桌子索引的玩家集合。沒有任何玩家的桌子不會出現在結果中。
     */
    fun interactingObserversById(): Map<Uuid, Set<Uuid>> {
        purge()
        val result = mutableMapOf<Uuid, MutableSet<Uuid>>()
        holders.values.filter { delivery.isCurrent(it.ticket) }.forEach { holder ->
            result.getOrPut(holder.ticket.tableId) { mutableSetOf() } += holder.connection.observerId
        }
        return result
    }

    /**
     * 判斷玩家目前是否有這張桌子的有效記錄。
     *
     * @param tableId 桌子。
     * @param observerId 玩家。
     * @return 有有效記錄時為 true。
     */
    fun isInteracting(tableId: Uuid, observerId: Uuid): Boolean = holders[tableId to observerId]?.let(::isCurrent) == true

    /**
     * 取走指向被移除來源、而且連線與距離仍有效的記錄的連線。
     *
     * @param removal 被移除的來源。
     * @return 仍在被移除的桌子旁邊的連線。
     */
    fun takeConnectionsHolding(removal: TableStateTicket): Set<MinecraftObserverConnection> {
        val matching = holders.filterValues { holder ->
            holder.ticket.sessionId == removal.sessionId && holder.ticket.entry === removal.entry
        }
        matching.keys.forEach(holders::remove)
        return matching.values.filter(::isNearby).mapTo(mutableSetOf()) { it.connection }
    }

    /** 清除所有記錄。換伺服器工作階段時呼叫。 */
    fun clear() {
        holders.clear()
    }

    /** 移除連線或距離已失效的記錄。來源失效的記錄留給移除通知取走。 */
    private fun purge() {
        holders.values.removeAll { !isNearby(it) }
    }

    /** 記錄的連線仍是玩家目前的連線，且玩家與控制點同維度並在可操作距離內。 */
    private fun isNearby(holder: Holder): Boolean {
        val server = serverHolder.current() ?: return false
        if (connections.current(holder.connection.observerId) !== holder.connection) return false
        val player = holder.connection.currentPlayer(server) ?: return false
        val location = holder.ticket.entry.location
        if (player.serverLevel().dimension().location().toString() != location.dimensionId) return false
        return player.distanceToSqr(location.x + 0.5, location.y + 0.5, location.z + 0.5) <= MAX_DISTANCE_SQUARED
    }

    /** [MAX_DISTANCE_SQUARED] 所在的伴生物件。 */
    companion object {
        /** 可操作距離的平方，與房間畫面保持開啟的距離相同。 */
        const val MAX_DISTANCE_SQUARED: Double = 64.0
    }
}
