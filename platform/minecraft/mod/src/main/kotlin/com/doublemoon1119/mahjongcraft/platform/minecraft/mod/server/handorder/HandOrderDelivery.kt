package com.doublemoon1119.mahjongcraft.platform.minecraft.mod.server.handorder

import com.doublemoon1119.mahjongcraft.flow.server.observer.ObserverDecisionProjector
import com.doublemoon1119.mahjongcraft.flow.server.state.AuthoritativeStateStore
import com.doublemoon1119.mahjongcraft.format.protocol.conversion.platform.NetworkJson
import com.doublemoon1119.mahjongcraft.platform.minecraft.mod.logging.mahjongCraftLogger
import com.doublemoon1119.mahjongcraft.platform.minecraft.mod.network.MahjongChannels
import com.doublemoon1119.mahjongcraft.platform.minecraft.mod.server.ServerHolder
import com.doublemoon1119.mahjongcraft.platform.minecraft.mod.server.observer.connection.MinecraftObserverConnection
import com.doublemoon1119.mahjongcraft.platform.minecraft.mod.server.observer.connection.ObserverConnectionListener
import com.doublemoon1119.mahjongcraft.platform.minecraft.mod.server.observer.connection.ObserverConnectionRegistry
import com.doublemoon1119.mahjongcraft.platform.minecraft.mod.server.table.delivery.TableStateDelivery
import com.doublemoon1119.mahjongcraft.platform.minecraft.mod.server.table.delivery.TableStateTicket
import com.doublemoon1119.mahjongcraft.platform.minecraft.tile.handorder.HandOrderEntryPayloadDto
import com.doublemoon1119.mahjongcraft.platform.minecraft.tile.handorder.HandOrderResetPayloadDto
import com.doublemoon1119.mahjongcraft.platform.minecraft.tile.handorder.PrivateHandOrderEntry
import net.minecraft.server.level.ServerPlayer
import kotlin.uuid.Uuid

/**
 * 寫入本人手牌排列紀錄，並把每位玩家自己的項目交付給他目前的連線。除了 [capture]，所有方法只在伺服器主執行緒呼叫。
 *
 * 寫入：
 *
 * - 寫入者的載入代數、桌子來源、場次與開局世代都仍是目前的權威狀態時才寫入，規則見 [HandOrderLogs]。
 * - 寫入後立即交付給已宣告同步輪次的連線。還沒宣告的連線只記下從哪個項目開始是即時收到的，宣告時從那裡開始送。
 *
 * 交付：
 *
 * - 每個封包送出前確認：載入代數相同、桌子目前的權威對局是紀錄的場次與開局世代、玩家是在場真人，
 *   再經 [TableStateDelivery.sendRecorded] 以紀錄的桌子來源送到玩家目前的連線。送成功才推進進度。
 * - 連線對一份紀錄的交付起點與方式在第一次交付時決定並記入進度，先送 [HandOrderResetPayloadDto]，再依序號送
 *   [HandOrderEntryPayloadDto]。reset 送出失敗或暫時收不到時，之後的重試沿用同一個起點與方式。
 * - 宣告同步輪次時重設進度，送出有這位玩家項目的所有紀錄，沒有封包數上限。寫入與 tick 的補送每條連線每次至多 [PACKET_BUDGET] 個封包。
 *
 * 回收：tick 時刪除權威場次已不同、桌子已沒有對局或載入代數已不同的紀錄，並裁掉不會再送出的項目。
 *
 * @property logs 各桌的紀錄。
 * @property store 權威狀態。
 * @property tableStateDelivery 桌子來源的有效性與收件記錄。
 * @property connections 玩家目前的連線。
 * @property serverHolder 目前伺服器。
 * @property json 封包序列化設定。
 */
class HandOrderDelivery(
    private val logs: HandOrderLogs,
    private val store: AuthoritativeStateStore,
    private val tableStateDelivery: TableStateDelivery,
    private val connections: ObserverConnectionRegistry,
    private val serverHolder: ServerHolder,
    private val json: NetworkJson,
) : ObserverConnectionListener {
    /** 記錄宣告時的交付失敗。 */
    private val logger = mahjongCraftLogger(HandOrderDelivery::class)

    /** 以玩家索引、玩家目前連線的交付狀態。 */
    private val states = mutableMapOf<Uuid, ConnectionState>()

    /**
     * 捕捉呈現工作建立時的身分。可以在任何執行緒呼叫。
     *
     * @param ticket 工作建立時的桌子來源。沒有時為 null。
     * @param matchId 工作所屬場次。
     * @param openingGeneration 工作所屬的開局世代。
     * @return 工作的身分。沒有桌子來源時為 null。
     */
    fun capture(ticket: TableStateTicket?, matchId: Uuid, openingGeneration: Long): HandOrderSource? = ticket?.let {
        HandOrderSource(ticket = it, loadGeneration = store.published.value.loadGeneration, matchId = matchId, openingGeneration = openingGeneration)
    }

    /**
     * 寫入一批項目並交付。寫入者的身分已不是目前的權威狀態時不寫。
     *
     * @param source 寫入者的身分。
     * @param roundSerial 項目所屬的局序。
     * @param entriesByPlayer 各玩家依生效時間排列的項目。
     */
    fun write(source: HandOrderSource, roundSerial: Int, entriesByPlayer: Map<Uuid, List<PrivateHandOrderEntry>>) {
        val published = store.published.value
        if (published.loadGeneration != source.loadGeneration || !tableStateDelivery.isCurrent(source.ticket)) return
        val game = published.snapshot.games[source.venueId] ?: return
        if (game.matchId != source.matchId || game.openingGeneration != source.openingGeneration) return
        val append = logs.append(source, roundSerial, entriesByPlayer) ?: return
        val log = append.log
        append.firstSequences.forEach { (playerId, firstSequence) ->
            val state = currentState(playerId) ?: return@forEach
            if (state.epoch == null) {
                if (isAuthorized(log, playerId) && state.liveFrom[log.venueId]?.logId != log.logId) {
                    state.liveFrom[log.venueId] = Progress(log.logId, firstSequence, pendingReset = null)
                }
            } else {
                deliverSafely(state, log, playerId, backfill = !append.created, firstSequence = null, budget = PACKET_BUDGET)
            }
        }
    }

    /**
     * 連線宣告了新的同步輪次：重設進度並送出玩家在場的所有紀錄。只送出期間的例外在這裡記錄，不往外拋。
     *
     * @param connection 宣告的連線。
     * @param epoch 新的同步輪次。
     */
    fun beginEpoch(connection: MinecraftObserverConnection, epoch: Long) {
        val state = states[connection.observerId]?.takeIf { it.connection === connection } ?: return
        val liveFrom = state.liveFrom.toMap()
        state.liveFrom.clear()
        state.progress.clear()
        state.epoch = epoch
        logs.all.toList().forEach { log ->
            if (connection.observerId !in log.playerIds) return@forEach
            val live = liveFrom[log.venueId]?.takeIf { it.logId == log.logId }
            deliverSafely(
                state = state,
                log = log,
                playerId = connection.observerId,
                backfill = live == null,
                firstSequence = live?.next,
                budget = Int.MAX_VALUE,
            )
        }
    }

    /** 每次 tick 結束時呼叫：回收紀錄、補送落後的連線並裁掉不會再送出的項目。 */
    fun tick() {
        val now = serverHolder.current()?.overworld()?.gameTime ?: return
        tick(now)
    }

    /**
     * [tick] 的本體。
     *
     * @param now 目前的遊戲時間。
     */
    internal fun tick(now: Long) {
        val published = store.published.value
        logs.all.toList().forEach { log ->
            val game = published.snapshot.games[log.venueId]
            if (game == null || game.matchId != log.matchId || published.loadGeneration != log.loadGeneration) forget(checkNotNull(logs.remove(log.venueId)))
        }
        states.values.forEach states@{ state ->
            if (state.epoch == null || connections.current(state.connection.observerId) !== state.connection) return@states
            val playerId = state.connection.observerId
            logs.all.forEach logs@{ log ->
                if (playerId !in log.playerIds) return@logs
                val progress = state.progress[log.venueId]?.takeIf { it.logId == log.logId }
                if (progress == null || progress.next < log.endSequence(playerId)) {
                    deliverSafely(state, log, playerId, backfill = true, firstSequence = null, budget = PACKET_BUDGET)
                }
            }
        }
        logs.all.forEach { log ->
            log.playerIds.forEach { playerId -> log.trim(playerId, lowerBound(log, playerId), settledAt = now - SETTLED_DELAY_TICKS) }
        }
    }

    /**
     * 桌子移除時刪除仍屬於被移除來源的紀錄。
     *
     * @param ticket 被移除的桌子來源。
     */
    fun clear(ticket: TableStateTicket) {
        logs.removeFrom(ticket)?.let(::forget)
    }

    /** 伺服器工作階段結束時清除所有紀錄與連線狀態。 */
    fun clearAll() {
        logs.clear()
        states.clear()
    }

    override fun connected(connection: MinecraftObserverConnection) {
        states[connection.observerId] = ConnectionState(connection)
    }

    override fun disconnected(connection: MinecraftObserverConnection) {
        if (states[connection.observerId]?.connection === connection) states.remove(connection.observerId)
    }

    /**
     * 以 [deliver] 送出，送出丟出的 [Exception] 記錄後不往外拋：進度停在失敗的項目，由之後的寫入或 tick 接著送，其他收件者與紀錄照常處理。
     *
     * @param state 連線的交付狀態。
     * @param log 紀錄。
     * @param playerId 玩家。
     * @param backfill 見 [deliver]。
     * @param firstSequence 見 [deliver]。
     * @param budget 見 [deliver]。
     */
    private fun deliverSafely(
        state: ConnectionState,
        log: HandOrderLog,
        playerId: Uuid,
        backfill: Boolean,
        firstSequence: Long?,
        budget: Int,
    ) {
        try {
            deliver(state, log, playerId, backfill, firstSequence, budget)
        } catch (failure: Exception) {
            logger.error("Hand order delivery failed: venueId={} playerId={}", log.venueId, playerId, failure)
        }
    }

    /**
     * 從進度開始，把玩家在一份紀錄中的項目送到連線，至多 [budget] 個封包。
     *
     * - 連線對這份紀錄還沒有進度時，先以 [firstSequence] 與 [backfill] 建立進度，之後的重試都沿用。沒有 [firstSequence]
     *   時只在玩家目前能收到這份紀錄時建立，從未能收到的連線不保護任何項目；即時起點轉成的進度不論當下能否收到都建立。
     * - 進度中還沒送出的 [HandOrderResetPayloadDto] 先送，送出後才送項目。
     *
     * @param state 連線的交付狀態，已宣告同步輪次。
     * @param log 紀錄。
     * @param playerId 玩家。
     * @param backfill 建立進度時 reset 的 [HandOrderResetPayloadDto.backfill]。
     * @param firstSequence 建立進度時 reset 的第一個序號。null 時從保留的第一個項目開始。
     * @param budget 這次至多送出的封包數。
     */
    private fun deliver(
        state: ConnectionState,
        log: HandOrderLog,
        playerId: Uuid,
        backfill: Boolean,
        firstSequence: Long?,
        budget: Int,
    ) {
        val epoch = state.epoch ?: return
        var remaining = budget
        val existing = state.progress[log.venueId]?.takeIf { it.logId == log.logId }
        if (existing == null && firstSequence == null && !isAuthorized(log, playerId)) return
        val progress = existing
            ?: Progress(
                logId = log.logId,
                next = (firstSequence ?: log.firstSequence(playerId)).coerceAtLeast(log.firstSequence(playerId)),
                pendingReset = PendingReset(backfill),
            ).also { state.progress[log.venueId] = it }
        progress.pendingReset?.let { pending ->
            val reset = HandOrderResetPayloadDto(
                venueId = log.venueId.toString(),
                epoch = epoch,
                matchId = log.matchId.toString(),
                openingGeneration = log.openingGeneration,
                logId = log.logId.toString(),
                firstSequence = progress.next,
                backfill = pending.backfill,
            )
            if (remaining <= 0 || !send(state, log, playerId) { player -> MahjongChannels.handOrderReset.sendTo(player, json, reset) }) return
            remaining--
            progress.pendingReset = null
        }
        while (remaining > 0 && progress.next < log.endSequence(playerId)) {
            val entry = checkNotNull(log.entry(playerId, progress.next)) { "Hand order entry ${progress.next} was trimmed before it was sent" }
            val payload = HandOrderEntryPayloadDto(
                venueId = log.venueId.toString(),
                epoch = epoch,
                logId = log.logId.toString(),
                sequence = progress.next,
                effectiveGameTime = entry.effectiveAt,
                standingTileIds = entry.order.standing.map { it?.toString() },
                drawnTileId = entry.order.drawnId?.toString(),
                unsortedTileIds = entry.order.unsortedIds.map(Uuid::toString),
            )
            if (!send(state, log, playerId) { player -> MahjongChannels.handOrderEntry.sendTo(player, json, payload) }) return
            remaining--
            progress.next++
        }
    }

    /**
     * 確認授權後以紀錄的桌子來源送出一個封包。
     *
     * @param state 收件連線的交付狀態。
     * @param log 封包所屬的紀錄。
     * @param playerId 收件玩家。
     * @param send 把封包排入玩家連線的動作。
     * @return 已送出時為 true。
     */
    private fun send(state: ConnectionState, log: HandOrderLog, playerId: Uuid, send: (ServerPlayer) -> Unit): Boolean {
        if (!isAuthorized(log, playerId)) return false
        val server = serverHolder.current() ?: return false
        val player = state.connection.currentPlayer(server) ?: return false
        return tableStateDelivery.sendRecorded(log.ticket, state.connection) { send(player) }
    }

    /**
     * 玩家目前是否可以收到這份紀錄：載入代數相同、桌子目前的權威對局是紀錄的場次與開局世代，而且玩家是在場真人。
     *
     * @param log 紀錄。
     * @param playerId 玩家。
     * @return 可以收到時為 true。
     */
    private fun isAuthorized(log: HandOrderLog, playerId: Uuid): Boolean {
        val published = store.published.value
        if (published.loadGeneration != log.loadGeneration) return false
        val game = published.snapshot.games[log.venueId] ?: return false
        return game.matchId == log.matchId && game.openingGeneration == log.openingGeneration && ObserverDecisionProjector.isSeated(game, playerId)
    }

    /**
     * 玩家在一份紀錄中仍可能需要送出的最小序號：
     * - 未宣告的連線：記下的即時起點。
     * - 已宣告、已有這份紀錄進度的連線（含 reset 還沒送出）：下一個待送序號，暫時收不到時也保留，恢復後從那裡接著送。
     * - 已宣告、還沒有進度但能收到的連線：第一個保留的序號。
     * 沒有這些限制時為 [Long.MAX_VALUE]。
     *
     * @param log 紀錄。
     * @param playerId 玩家。
     * @return 最小序號。
     */
    private fun lowerBound(log: HandOrderLog, playerId: Uuid): Long {
        val state = currentState(playerId) ?: return Long.MAX_VALUE
        if (state.epoch == null) return state.liveFrom[log.venueId]?.takeIf { it.logId == log.logId }?.next ?: Long.MAX_VALUE
        val progress = state.progress[log.venueId]?.takeIf { it.logId == log.logId }
        return when {
            progress != null -> progress.next
            isAuthorized(log, playerId) -> log.firstSequence(playerId)
            else -> Long.MAX_VALUE
        }
    }

    /**
     * 玩家目前連線的交付狀態。
     *
     * @param playerId 玩家。
     * @return 交付狀態。玩家沒有登記的連線或連線已換時為 null。
     */
    private fun currentState(playerId: Uuid): ConnectionState? = states[playerId]?.takeIf { connections.current(playerId) === it.connection }

    /**
     * 刪除所有連線對已刪除紀錄的進度與即時起點。
     *
     * @param log 已刪除的紀錄。
     */
    private fun forget(log: HandOrderLog) {
        states.values.forEach { state ->
            if (state.progress[log.venueId]?.logId == log.logId) state.progress.remove(log.venueId)
            if (state.liveFrom[log.venueId]?.logId == log.logId) state.liveFrom.remove(log.venueId)
        }
    }

    /**
     * 一條連線的交付狀態。
     *
     * @property connection 連線。
     * @property epoch 連線宣告的同步輪次。還沒宣告時為 null。
     * @property progress 各桌已送到的紀錄與下一個待送序號。
     * @property liveFrom 還沒宣告時，各桌從哪個項目開始是即時收到的。
     */
    private class ConnectionState(
        val connection: MinecraftObserverConnection,
        var epoch: Long? = null,
        val progress: MutableMap<Uuid, Progress> = mutableMapOf(),
        val liveFrom: MutableMap<Uuid, Progress> = mutableMapOf(),
    )

    /**
     * 一份紀錄中的位置。交付起點一確定就建立，[HandOrderResetPayloadDto] 送出前也保護起點之後的項目不被裁掉。
     *
     * @property logId 紀錄。
     * @property next 下一個序號。還沒送出 reset 時是 reset 的第一個序號。
     * @property pendingReset 還沒成功送出的 reset。已送出時為 null。
     */
    private class Progress(val logId: Uuid, var next: Long, var pendingReset: PendingReset?)

    /**
     * 還沒成功送出的 reset，重試時沿用第一次決定的內容。
     *
     * @property backfill 見 [HandOrderResetPayloadDto.backfill]。
     */
    private class PendingReset(val backfill: Boolean)

    private companion object {
        /** 寫入與 tick 補送時，每條連線每次至多送出的封包數。 */
        const val PACKET_BUDGET: Int = 64

        /** 項目生效多久之後才算確定生效，可以據此裁掉被它取代的項目。 */
        const val SETTLED_DELAY_TICKS: Long = 200L
    }
}
