package com.doublemoon1119.mahjongcraft.flow.server.observer

import com.doublemoon1119.mahjongcraft.flow.common.game.model.MatchResult
import com.doublemoon1119.mahjongcraft.flow.common.game.model.RoundResult
import com.doublemoon1119.mahjongcraft.flow.common.observer.model.ObserverResultSendOutcome
import com.doublemoon1119.mahjongcraft.flow.common.observer.service.ObserverAudienceSource
import com.doublemoon1119.mahjongcraft.flow.common.observer.service.ObserverConnection
import com.doublemoon1119.mahjongcraft.flow.common.observer.service.ObserverResultSender
import com.doublemoon1119.mahjongcraft.flow.common.observer.service.ObserverVenueSource
import com.doublemoon1119.mahjongcraft.flow.server.state.AuthoritativeStateSnapshot
import com.doublemoon1119.mahjongcraft.flow.server.state.AuthoritativeStateStore
import com.doublemoon1119.mahjongcraft.flow.server.state.PublishedAuthoritativeState
import kotlin.uuid.Uuid

/**
 * 保存已揭曉的局結算與已公告的終局結果，並依序送到每條連線。
 *
 * - 結果以場地分開保存，只保留場地最近一場的結果：場地是對局時是對局的場次，是房間時是房間的上一場。最近一場換成別場、或場地
 *   消失時，舊結果清掉。回房與中止不改變最近一場，已揭曉但還沒送到的結果仍會送出。
 * - 局結算在揭曉時以目前的權威狀態確認：載入代數、場地的場次與開局世代都和排定時相同才收下，依揭曉順序編號。
 * - 終局結果固定在對局上，公告之後才送；讀檔時已在權威狀態中的終局結果視為已公告。
 * - 每條連線記下每個場地已送到哪裡（帳本）。連線登記時，帳本從當下已存在的結果之後開始，因此登記之前已有的結果不送。
 *   載入替換權威狀態時清掉所有結果，以載入的狀態重新建立已公告的終局與每條連線的帳本。
 * - 同一條連線、同一個場地依序送：局結算依揭曉順序，終局在該場所有局結算之後。一筆暫時送不出時停在那一筆，之後重試；
 *   永遠送不出的一筆越過。只送給結果的受眾：局結算給結算排行中的真人，終局給該場的真人參與者。
 * - 送出前確認：連線仍是玩家目前的連線、場地沒有待交付的失效、結果仍屬於場地最近一場與目前的載入代數。
 * - [deliver] 每次對一條連線最多排出 [DELIVERY_PACKET_LIMIT] 個封包；送不完的排入待重試，由 [tick] 重試。
 * - [tick] 依待重試項目排入的順序輪流重試，每次最多排出 [TICK_PACKET_LIMIT] 個封包、檢查 [TICK_CHECK_LIMIT] 個項目，
 *   而且只檢查開始時已排入的項目，每個最多一次；這次仍送不完的排到最後，下一次從停下的位置接續。
 *
 * 所有方法都由平台在主執行緒呼叫，不掛起；[tick] 由平台定期呼叫。權威提交可在其他執行緒進行；每次呼叫讀到的權威樣本不會比之前呼叫讀到的舊。
 *
 * @property store 房間與對局的權威狀態。
 * @property audience 平台提供的玩家目前連線。
 * @property sender 平台提供的送出管道。
 * @property invalidations 場地是否有待交付的失效。
 */
class ObserverResultDelivery(
    private val store: AuthoritativeStateStore,
    private val audience: ObserverAudienceSource,
    private val sender: ObserverResultSender,
    private val invalidations: ObserverVenueInvalidations,
) {
    /**
     * 一筆已揭曉的局結算。
     *
     * @property sequence 同一場內的揭曉順序，從 0 起算。
     * @property result 局結算內容。
     * @property source 揭曉時捕捉的場地來源。
     */
    private class RoundEntry(val sequence: Int, val result: RoundResult, val source: ObserverVenueSource)

    /**
     * 一個場地最近一場的結果。
     *
     * @property matchId 場次。
     */
    private class VenueResults(val matchId: Uuid) {
        /** 依揭曉順序排列的局結算。 */
        val rounds = mutableListOf<RoundEntry>()

        /** 終局是否已公告。讀檔時已存在的終局也算已公告。 */
        var matchPublished = false

        /** 公告後要送出的終局結果與公告時捕捉的場地來源。讀檔時已存在的終局沒有，也不送。 */
        var match: Pair<MatchResult, ObserverVenueSource>? = null
    }

    /**
     * 一條連線在一個場地已送到的位置。
     *
     * @property matchId 場次。換成別場時從頭開始。
     * @property deliveredRounds 已送到或越過的局結算筆數。
     * @property matchDelivered 終局是否已送到或越過。
     */
    private class Progress(val matchId: Uuid, var deliveredRounds: Int, var matchDelivered: Boolean)

    /**
     * 一條連線的帳本。
     *
     * @property connection 這條連線。
     */
    private class ConnectionLedger(val connection: ObserverConnection) {
        /** 以場地索引的已送位置。沒有紀錄的場地從頭開始送。 */
        val venues = mutableMapOf<Uuid, Progress>()
    }

    /**
     * 待重試的連線與場地。
     *
     * @property connection 連線。比較時只看物件身分。
     * @property venueId 場地。
     */
    private class RetryKey(val connection: ObserverConnection, val venueId: Uuid) {
        override fun equals(other: Any?): Boolean = other is RetryKey && other.connection === connection && other.venueId == venueId

        override fun hashCode(): Int = 31 * connection.hashCode() + venueId.hashCode()
    }

    /**
     * 一次對一條連線、一個場地的交付結果。
     *
     * @property packets 排出的封包數。
     * @property pending 是否還有要重試的結果。
     */
    private class Attempt(val packets: Int, val pending: Boolean)

    /** 結果所屬的載入代數。還沒讀過權威狀態時為 `null`。 */
    private var loadGeneration: Long? = null

    /** 以場地索引的結果。 */
    private val venues = mutableMapOf<Uuid, VenueResults>()

    /** 已登記的連線，依登記順序排列。 */
    private val ledgers = mutableListOf<ConnectionLedger>()

    /** 待重試的連線與場地，依排入順序排列。 */
    private val retries = ArrayDeque<RetryKey>()

    /** [retries] 的成員，避免重複排入。 */
    private val retryKeys = mutableSetOf<RetryKey>()

    /**
     * 登記玩家目前的連線，取代同一位玩家之前的連線。帳本從當下已存在的結果之後開始。
     *
     * @param connection 新的連線。
     */
    fun register(connection: ObserverConnection) {
        synchronize()
        removeLedgers { it.connection.observerId == connection.observerId }
        ledgers += ConnectionLedger(connection).also(::startAtCurrent)
    }

    /**
     * 移除離線的連線。已被新連線取代時不影響新連線。
     *
     * @param connection 離線的連線。
     */
    fun unregister(connection: ObserverConnection) {
        removeLedgers { it.connection === connection }
    }

    /**
     * 收下一筆局結算。不送出，呼叫端之後以 [deliver] 送出。
     *
     * @param venueId 場地。
     * @param loadGeneration 排定結算時的載入代數。
     * @param matchId 結算所屬場次。
     * @param openingGeneration 產生結算的提交的開局世代。
     * @param roundSerial 產生結算的提交的局（`TableState.roundSerial`）。
     * @param source 排定結算時捕捉的場地來源。
     * @param result 局結算內容。
     * @return 這筆的揭曉順序。載入代數、場次、開局世代或局已不同時為 `null`，不收下。
     */
    fun reveal(
        venueId: Uuid,
        loadGeneration: Long,
        matchId: Uuid,
        openingGeneration: Long,
        roundSerial: Int,
        source: ObserverVenueSource,
        result: RoundResult,
    ): Int? {
        val published = synchronize()
        if (published.loadGeneration != loadGeneration) return null
        val game = published.snapshot.games[venueId]
        if (game?.matchId != matchId || game.openingGeneration != openingGeneration || game.tableState.roundSerial != roundSerial) return null
        val venue = venueResults(venueId, matchId)
        val sequence = venue.rounds.size
        venue.rounds += RoundEntry(sequence, result, source)
        return sequence
    }

    /**
     * 場地上這一場已收下的局結算筆數。只讀取，不同步權威狀態，也不送出。
     *
     * @param venueId 場地。
     * @param matchId 場次。
     * @return 已收下的筆數。場地最近收下結果的不是這一場時為 0。
     */
    fun revealedRoundCount(venueId: Uuid, matchId: Uuid): Int = venues[venueId]?.takeIf { it.matchId == matchId }?.rounds?.size ?: 0

    /**
     * 公告場地上這一場的終局結果。不送出，呼叫端之後以 [deliver] 送出。
     *
     * @param venueId 場地。
     * @param matchId 結束的場次。
     * @param source 公告時捕捉的場地來源。
     * @return 公告的終局結果。場地已不是這一場、這一場還沒有終局結果或已公告過時為 `null`。
     */
    fun publishMatch(venueId: Uuid, matchId: Uuid, source: ObserverVenueSource): MatchResult? {
        val published = synchronize()
        val result = published.snapshot.games[venueId]?.takeIf { it.matchId == matchId }?.matchResult ?: return null
        val venue = venueResults(venueId, matchId)
        if (venue.matchPublished) return null
        venue.matchPublished = true
        venue.match = result to source
        return result
    }

    /**
     * 把場地還沒送到的結果送給每條連線。送不完的留到 [tick] 重試。
     *
     * @param venueId 場地。
     */
    fun deliver(venueId: Uuid) {
        synchronize()
        ledgers.toList().forEach { ledger ->
            val attempt = attempt(ledger, venueId, DELIVERY_PACKET_LIMIT)
            if (attempt.pending) scheduleRetry(RetryKey(ledger.connection, venueId))
        }
    }

    /** 重試先前送不完的結果，規則見類別說明。 */
    fun tick() {
        synchronize()
        var packets = TICK_PACKET_LIMIT
        var checks = TICK_CHECK_LIMIT
        val stillPending = mutableListOf<RetryKey>()
        while (packets > 0 && checks > 0) {
            val key = retries.removeFirstOrNull() ?: break
            retryKeys -= key
            checks--
            val ledger = ledgers.firstOrNull { it.connection === key.connection } ?: continue
            val attempt = attempt(ledger, key.venueId, minOf(packets, DELIVERY_PACKET_LIMIT))
            packets -= attempt.packets
            if (attempt.pending) stillPending += key
        }
        // 這次仍送不完的等檢查完才排回最後，同一次重試不會再檢查到。
        stillPending.forEach(::scheduleRetry)
    }

    /** 清除所有結果與連線。換伺服器工作階段時呼叫。 */
    fun clear() {
        loadGeneration = null
        venues.clear()
        ledgers.clear()
        retries.clear()
        retryKeys.clear()
    }

    /**
     * 讀取目前的權威狀態，載入代數改變時以載入的狀態重建結果與帳本，再清掉不屬於場地最近一場的結果。
     *
     * @return 讀到的權威狀態。
     */
    private fun synchronize(): PublishedAuthoritativeState {
        val published = store.published.value
        if (loadGeneration != published.loadGeneration) {
            loadGeneration = published.loadGeneration
            venues.clear()
            published.snapshot.games.values.forEach { game -> game.matchResult?.let { venueResults(game.id, it.matchId).matchPublished = true } }
            published.snapshot.rooms.values.forEach { room -> room.lastMatchResult?.let { venueResults(room.id, it.matchId).matchPublished = true } }
            retries.clear()
            retryKeys.clear()
            ledgers.forEach(::startAtCurrent)
        }
        val stale = venues.filter { (venueId, venue) -> latestMatchId(published.snapshot, venueId) != venue.matchId }.keys
        if (stale.isNotEmpty()) {
            venues -= stale
            ledgers.forEach { ledger -> ledger.venues -= stale }
        }
        return published
    }

    /**
     * 取得場地這一場的結果，沒有或是別場時換成這一場的空結果。
     *
     * @param venueId 場地。
     * @param matchId 場次。
     * @return 場地這一場的結果。
     */
    private fun venueResults(venueId: Uuid, matchId: Uuid): VenueResults = venues[venueId]?.takeIf { it.matchId == matchId }
        ?: VenueResults(matchId).also { venues[venueId] = it }

    /**
     * 把帳本設為當下已存在的所有結果都已送到。
     *
     * @param ledger 要設定的帳本。
     */
    private fun startAtCurrent(ledger: ConnectionLedger) {
        ledger.venues.clear()
        venues.forEach { (venueId, venue) -> ledger.venues[venueId] = Progress(venue.matchId, venue.rounds.size, venue.matchPublished) }
    }

    /**
     * 依序把場地還沒送到的結果送給一條連線，最多排出 [packetBudget] 個封包。
     *
     * @param ledger 連線的帳本。
     * @param venueId 場地。
     * @param packetBudget 最多可以排出的封包數。
     * @return 排出的封包數與是否還要重試。
     */
    private fun attempt(ledger: ConnectionLedger, venueId: Uuid, packetBudget: Int): Attempt {
        val connection = ledger.connection
        if (audience.currentConnection(connection.observerId) !== connection) {
            removeLedgers { it === ledger }
            return Attempt(packets = 0, pending = false)
        }
        val venue = venues[venueId] ?: return Attempt(packets = 0, pending = false)
        val progress = ledger.venues[venueId]?.takeIf { it.matchId == venue.matchId }
            ?: Progress(venue.matchId, deliveredRounds = 0, matchDelivered = false).also { ledger.venues[venueId] = it }
        if (invalidations.hasPendingInvalidation(venueId)) return Attempt(packets = 0, pending = hasUndelivered(connection.observerId, venue, progress))
        val generation = checkNotNull(loadGeneration)
        var used = 0
        while (progress.deliveredRounds < venue.rounds.size) {
            val entry = venue.rounds[progress.deliveredRounds]
            val outcome = if (connection.observerId in entry.result.audience) {
                sender.sendRoundResult(connection, venueId, generation, venue.matchId, entry.sequence, entry.result, entry.source, packetBudget - used)
            } else {
                ObserverResultSendOutcome.Skipped
            }
            when (outcome) {
                is ObserverResultSendOutcome.Sent -> used += outcome.packets
                ObserverResultSendOutcome.Deferred -> return Attempt(packets = used, pending = true)
                ObserverResultSendOutcome.Skipped -> Unit
            }
            progress.deliveredRounds++
        }
        val match = venue.match
        if (venue.matchPublished && !progress.matchDelivered) {
            val outcome = if (match != null && connection.observerId in match.first.audience) {
                sender.sendMatchResult(connection, venueId, generation, match.first, match.second, packetBudget - used)
            } else {
                ObserverResultSendOutcome.Skipped
            }
            when (outcome) {
                is ObserverResultSendOutcome.Sent -> used += outcome.packets
                ObserverResultSendOutcome.Deferred -> return Attempt(packets = used, pending = true)
                ObserverResultSendOutcome.Skipped -> Unit
            }
            progress.matchDelivered = true
        }
        return Attempt(packets = used, pending = false)
    }

    /**
     * 判斷場地是否還有要送給玩家的結果。
     *
     * @param observerId 玩家。
     * @param venue 場地的結果。
     * @param progress 玩家連線的已送位置。
     * @return 還有屬於玩家的結果沒送到時為 true。
     */
    private fun hasUndelivered(observerId: Uuid, venue: VenueResults, progress: Progress): Boolean = venue.rounds.drop(progress.deliveredRounds).any { observerId in it.result.audience } ||
        (!progress.matchDelivered && venue.match?.first?.audience?.contains(observerId) == true)

    /**
     * 排入一個待重試項目。已排入時不重複。
     *
     * @param key 連線與場地。
     */
    private fun scheduleRetry(key: RetryKey) {
        if (retryKeys.add(key)) retries.addLast(key)
    }

    /**
     * 移除符合條件的帳本與它們的待重試項目。
     *
     * @param predicate 要移除的帳本。
     */
    private fun removeLedgers(predicate: (ConnectionLedger) -> Boolean) {
        val removed = ledgers.filter(predicate)
        if (removed.isEmpty()) return
        ledgers -= removed.toSet()
        retries.removeAll { key -> removed.any { it.connection === key.connection } }
        retryKeys.removeAll { key -> removed.any { it.connection === key.connection } }
    }

    /** 送出上限。 */
    internal companion object {
        /** 一次交付對一條連線、一個場地最多排出的封包數。 */
        const val DELIVERY_PACKET_LIMIT = 32

        /** 一次重試最多排出的封包數。 */
        const val TICK_PACKET_LIMIT = 64

        /** 一次重試最多檢查的待重試項目數。 */
        const val TICK_CHECK_LIMIT = 256
    }
}

/**
 * 場地最近一場：場地是對局時是對局的場次，是房間時是房間的上一場。
 *
 * @param snapshot 權威狀態。
 * @param venueId 場地。
 * @return 最近一場。場地不存在或從沒開過局時為 `null`。
 */
private fun latestMatchId(snapshot: AuthoritativeStateSnapshot, venueId: Uuid): Uuid? = snapshot.games[venueId]?.matchId ?: snapshot.rooms[venueId]?.lastMatchId
