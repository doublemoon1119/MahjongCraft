package com.doublemoon1119.mahjongcraft.flow.server.observer

import com.doublemoon1119.mahjongcraft.flow.common.observer.model.ObserverView
import com.doublemoon1119.mahjongcraft.flow.common.observer.service.ObserverAudienceSource
import com.doublemoon1119.mahjongcraft.flow.common.observer.service.ObserverConnection
import com.doublemoon1119.mahjongcraft.flow.common.observer.service.ObserverViewSender
import com.doublemoon1119.mahjongcraft.flow.server.state.AuthoritativeStateSnapshot
import com.doublemoon1119.mahjongcraft.flow.server.state.AuthoritativeStateStore
import com.doublemoon1119.mahjongcraft.flow.server.state.PublishedAuthoritativeState
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.merge
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlin.concurrent.atomics.AtomicReference
import kotlin.concurrent.atomics.ExperimentalAtomicApi
import kotlin.uuid.Uuid

/**
 * 依權威狀態把每個場地目前的觀察者視圖送到每條已初始化的客戶端連線。這是唯一送出桌況內容的地方。
 *
 * - 每條連線記下客戶端目前持有的視圖（帳本），只記實際送出成功或確認相同的內容。每一輪只送出與帳本不同的內容；送出失敗或略過時
 *   帳本不變，下一輪自然再送。
 * - 收件對象：場地可見範圍內與有互動資格的玩家、目前對局的在場真人、目前房間的真人成員、帳本中仍有紀錄的場地，以及有待回覆互動的
 *   場地。因此玩家離開範圍或場地消失時，仍會收到對應的內容。
 * - 送出前在同一段不中斷的工作中確認：權威狀態樣本的載入代數與場地物件、連線、身分都和計算視圖時相同；任一不同就不送，下一輪重算。
 *   依同一個權威物件算出的內容，在確認當下仍是這位玩家有權看到的。
 * - 連線第一次要求內容、或權威狀態載入替換後，先通知新的同步輪次；通知送達前不送任何視圖，客戶端據此丟掉舊內容與晚到的舊視圖。
 *
 * [replicate] 由平台在主執行緒呼叫：交付場地失效之後到本輪結束都不掛起，[ObserverAudienceSource]、[ObserverViewSender] 與
 * [ObserverInteractionReply] 的查詢、複查與送出因此不會和其他主執行緒工作交錯。權威提交可在其他執行緒進行，由送出前的樣本比對處理；
 * 比對之後才發生的提交不影響該次送出，下一輪送新的內容。
 *
 * @property store 房間與對局的權威狀態。
 * @property projector 由場地與身分算出視圖。
 * @property audience 平台提供的可見範圍與連線。
 * @property sender 平台提供的送出管道。
 */
@OptIn(ExperimentalAtomicApi::class)
class ObserverViewReplicator(
    private val store: AuthoritativeStateStore,
    private val projector: ObserverViewProjector,
    private val audience: ObserverAudienceSource,
    private val sender: ObserverViewSender,
) : ObserverViewRequester {
    /**
     * 客戶端在一個場地目前持有的視圖，以及算出它時的來源。
     *
     * @property venue 計算 [view] 時場地的權威物件。比較時只看物件身分。
     * @property role 計算 [view] 時的身分。
     * @property view 客戶端目前持有的視圖。
     */
    private class SentView(
        val venue: Any?,
        val role: ObserverRole,
        val view: ObserverView,
    )

    /**
     * 一條已初始化連線的同步狀態。
     *
     * @property connection 這條連線。
     * @property epoch 這條連線目前的同步輪次。
     */
    private class ConnectionState(
        val connection: ObserverConnection,
        val epoch: Long,
    ) {
        /** 同步輪次的通知是否已送達。送達之前不送任何視圖。 */
        var announced = false

        /** 以場地索引的已送視圖。沒有紀錄的場地等同客戶端持有 [ObserverView.HIDDEN]。 */
        val ledger = mutableMapOf<Uuid, SentView>()

        /** 下一次比對時不論內容是否相同都要送出的場地。送出成功後逐一移除。 */
        val forcedVenueIds = mutableSetOf<Uuid>()
    }

    /**
     * 一次互動要求。
     *
     * @property connection 提出互動的連線。
     * @property venueId 互動的場地。
     * @property reply 視圖同步後送出的回覆。
     */
    private class PendingInteraction(
        val connection: ObserverConnection,
        val venueId: Uuid,
        val reply: ObserverInteractionReply,
    ) {
        /** [later] 是否取代這個互動。 */
        fun isSupersededBy(later: PendingInteraction): Boolean = reply.supersedesPending && later.reply.supersedesPending && later.connection === connection && later.venueId == venueId
    }

    /**
     * 一次待交付的場地失效請求。
     *
     * @property requestId 本次清理請求的唯一識別碼。
     * @property connections 登記時帳本中有這個場地的連線，以及清理前捕捉的連線。
     * @property isStillValid 交付前確認來源仍有效的檢查。
     * @property qualifiedConnections 交付當下對原來源獨立合格的連線。
     */
    private class PendingInvalidation(
        val requestId: Uuid,
        val connections: Set<ObserverConnection>,
        val isStillValid: () -> Boolean,
        val qualifiedConnections: () -> Set<ObserverConnection>,
    )

    /** 保護所有同步狀態，並確保同一時間只有一輪在進行。 */
    private val mutex = Mutex()

    /** 以玩家索引的已初始化連線。 */
    private val connections = mutableMapOf<Uuid, ConnectionState>()

    /** 下一個配發的同步輪次。整個實例只會遞增。 */
    private var nextEpoch = 1L

    /** 上一輪看到的權威狀態載入代數。還沒跑過任何一輪時為 `null`。 */
    private var seenLoadGeneration: Long? = null

    /**
     * 各場地在帳本中有紀錄的連線。
     *
     * [requestVenueInvalidation] 不等待鎖，因此不能直接讀帳本。這份原子快照讓它在自己的線性化點捕捉既有收件連線。
     */
    private val ledgerConnectionsSnapshot = AtomicReference<Map<Uuid, Set<ObserverConnection>>>(emptyMap())

    /** 尚未處理的初始化要求。 */
    private val pendingInitializations = AtomicReference<List<ObserverConnection>>(emptyList())

    /** 尚未處理的場地重送要求。 */
    private val pendingRefreshes = AtomicReference<Set<Uuid>>(emptySet())

    /** 尚未完成的互動要求。 */
    private val pendingInteractions = AtomicReference<List<PendingInteraction>>(emptyList())

    /** 不等待鎖的待交付失效請求。 */
    private val pendingInvalidations = AtomicReference<Map<Uuid, PendingInvalidation>>(emptyMap())

    /** 每次登記要求時遞增，讓 [run] 立即排一輪，不等下一次定期檢查。 */
    private val requestSignal = MutableStateFlow(0L)

    override fun requestInitialization(connection: ObserverConnection) {
        pendingInitializations.update { it + connection }
        signal()
    }

    override fun requestRefresh(venueId: Uuid) {
        pendingRefreshes.update { it + venueId }
        signal()
    }

    /**
     * 玩家與場地互動後，在送出該場地的視圖之後送出互動回覆。
     *
     * 回覆與視圖使用同一份權威狀態樣本、同一條連線，所以客戶端處理回覆時已持有一致的場地內容。
     *
     * - 宣告 [ObserverInteractionReply.supersedesPending] 的新互動，取代同一條連線對同一個場地尚未完成、同樣宣告取代的舊互動。
     * - 每一輪在等待視圖同步之前確認連線仍是玩家目前的連線、且 [ObserverInteractionReply.isStillWanted]；任一不成立就丟棄。
     * - 視圖已同步，但玩家對這個場地沒有任何可見內容時丟棄。
     * - 視圖尚未同步、複查不通過或回覆暫時送不出時，留到下一輪再試。
     *
     * @param connection 提出互動的連線。
     * @param venueId 互動的場地。
     * @param reply 視圖同步後送出的回覆。
     */
    fun requestInteraction(connection: ObserverConnection, venueId: Uuid, reply: ObserverInteractionReply) {
        val interaction = PendingInteraction(connection, venueId, reply)
        pendingInteractions.update { pending -> pending.filterNot { it.isSupersededBy(interaction) } + interaction }
        signal()
    }

    /**
     * 登記一筆場地失效通知並立即返回。實際交付在下一輪開始時、與一般視圖共用同一個鎖。
     *
     * @param id 即將失效的場地。
     * @param capturedConnections 清理前捕捉的連線，即使可見範圍已移除仍應通知。交付時只送給仍是玩家目前連線的對象。
     * @param requestId 本次清理請求的唯一識別碼。舊請求不得清除同場地的新請求。
     * @param isStillValid 交付前確認清理來源仍有效的檢查。回傳 false 時只丟棄本次通知，場地照一般規則同步。
     * @param qualifiedConnections 交付當下對原來源獨立合格的連線，例如仍在原位置可見範圍內或仍有互動資格的玩家。場地的位置
     *   索引在清理時可能已移除，因此由平台依清理來源提供，而不是查一般的可見範圍。
     */
    fun requestVenueInvalidation(
        id: Uuid,
        capturedConnections: Set<ObserverConnection>,
        requestId: Uuid,
        isStillValid: () -> Boolean,
        qualifiedConnections: () -> Set<ObserverConnection>,
    ) {
        while (true) {
            val current = pendingInvalidations.load()
            val previous = current[id]
            val next = current + (
                id to PendingInvalidation(
                    requestId = requestId,
                    connections = ledgerConnectionsSnapshot.load()[id].orEmpty() + capturedConnections + previous?.connections.orEmpty(),
                    isStillValid = isStillValid,
                    qualifiedConnections = qualifiedConnections,
                )
                )
            if (pendingInvalidations.compareAndSet(current, next)) break
        }
        signal()
    }

    /** 權威狀態每次改變、以及每次登記要求後跑一輪。連續的變更可能合併成一輪。這個函式只在呼叫端的協程被取消時結束。 */
    suspend fun run() {
        merge(store.published, requestSignal).collect { replicate() }
    }

    /** 跑一輪同步。同一時間只有一輪在進行，其餘呼叫依序等待。 */
    suspend fun replicate() = mutex.withLock {
        deliverInvalidations()
        replicateViews()
    }

    /** 清除所有同步狀態。換伺服器工作階段時呼叫；之後的連線都要重新初始化。 */
    suspend fun clearAll() = mutex.withLock {
        connections.clear()
        seenLoadGeneration = null
        ledgerConnectionsSnapshot.store(emptyMap())
        pendingInitializations.store(emptyList())
        pendingRefreshes.store(emptySet())
        pendingInteractions.store(emptyList())
        pendingInvalidations.store(emptyMap())
    }

    /** 通知 [run] 有新的要求。 */
    private fun signal() {
        requestSignal.value += 1
    }

    /** 比對並送出所有連線的視圖。從這裡開始到結束都不掛起。 */
    private fun replicateViews() {
        val published = store.published.value
        val previousGeneration = seenLoadGeneration
        if (previousGeneration != null && previousGeneration != published.loadGeneration) {
            connections.values.toList().forEach { state -> connections[state.connection.observerId] = ConnectionState(state.connection, nextEpoch++) }
        }
        seenLoadGeneration = published.loadGeneration
        connections.entries.removeAll { (observerId, state) -> audience.currentConnection(observerId) !== state.connection }
        pendingInitializations.takeList().forEach(::initialize)
        connections.values.forEach { state ->
            if (!state.announced) state.announced = sender.beginEpoch(state.connection, state.epoch)
        }
        pendingRefreshes.takeSet().forEach { venueId ->
            connections.values.forEach { state -> if (venueId in state.ledger) state.forcedVenueIds += venueId }
        }
        val snapshot = published.snapshot
        val interactions = pendingInteractions.takeList().filter { interaction ->
            audience.currentConnection(interaction.connection.observerId) === interaction.connection && interaction.reply.isStillWanted(snapshot)
        }

        val excludedVenueIds = pendingInvalidations.load().keys
        val trackingVenueIdsByObserver = audience.trackingObserversById().invert()
        val interactingVenueIdsByObserver = audience.interactingObserversById().invert()
        val participantVenueIds = participantVenueIdsByObserver(snapshot)
        val syncedByObserver = mutableMapOf<Uuid, Set<Uuid>>()
        connections.values.filter { it.announced }.forEach { state ->
            val observerId = state.connection.observerId
            val trackingVenueIds = trackingVenueIdsByObserver[observerId].orEmpty()
            val interactingVenueIds = interactingVenueIdsByObserver[observerId].orEmpty()
            val interactionVenueIds = interactions.filter { it.connection === state.connection }.map { it.venueId }
            val activeVenueIds = trackingVenueIds + interactingVenueIds + participantVenueIds[observerId].orEmpty() + interactionVenueIds
            val venueIds = (activeVenueIds + state.ledger.keys) - excludedVenueIds
            syncedByObserver[observerId] = venueIds.filterTo(mutableSetOf()) { venueId ->
                replicateVenue(
                    state = state,
                    venueId = venueId,
                    published = published,
                    isTracking = venueId in trackingVenueIds,
                    isInteracting = venueId in interactingVenueIds,
                )
            }
            state.forcedVenueIds.retainAll(venueIds)
        }
        interactions.forEach { interaction -> deliverInteraction(interaction, syncedByObserver, published) }
        publishLedgerConnections()
    }

    /**
     * 比對並送出單一連線在單一場地的視圖。
     *
     * @return 客戶端已持有目前視圖時為 true。授權複查不通過或送出失敗時為 false。
     */
    private fun replicateVenue(
        state: ConnectionState,
        venueId: Uuid,
        published: PublishedAuthoritativeState,
        isTracking: Boolean,
        isInteracting: Boolean,
    ): Boolean {
        val observerId = state.connection.observerId
        val venue: Any? = published.snapshot.games[venueId] ?: published.snapshot.rooms[venueId]
        val role = ObserverRole.roleOf(venue, observerId, isTracking, isInteracting)
        val sent = state.ledger[venueId]
        val forced = venueId in state.forcedVenueIds
        if (!forced && sent != null && sent.venue === venue && sent.role == role) return true
        val view = projector.project(venue, published.snapshot.gameRevisions[venueId], observerId, role)
        if (!forced && view == (sent?.view ?: ObserverView.HIDDEN)) {
            record(state, venueId, SentView(venue, role, view))
            return true
        }
        if (!isStillAuthorized(state, venueId, venue, role, published.loadGeneration)) return false
        if (!sender.send(state.connection, venueId, state.epoch, view, venue)) {
            // 送出器可能因附帶資料過時而整份不送；新樣本的投影即使與帳本相同，也必須再送一次。
            state.forcedVenueIds += venueId
            return false
        }
        record(state, venueId, SentView(venue, role, view))
        state.forcedVenueIds -= venueId
        return true
    }

    /** 記下客戶端目前持有的視圖。[ObserverView.HIDDEN] 以刪除紀錄表示。 */
    private fun record(state: ConnectionState, venueId: Uuid, sent: SentView) {
        if (sent.view == ObserverView.HIDDEN) state.ledger.remove(venueId) else state.ledger[venueId] = sent
    }

    /**
     * 送出前的複查：計算視圖所依據的來源都還是目前的來源。
     *
     * 先驗不依賴權威狀態的連線、可見範圍與互動資格，最後才讀權威樣本，查詢期間的提交因此一定會被看到。
     */
    private fun isStillAuthorized(
        state: ConnectionState,
        venueId: Uuid,
        venue: Any?,
        role: ObserverRole,
        generation: Long,
    ): Boolean {
        val observerId = state.connection.observerId
        if (audience.currentConnection(observerId) !== state.connection) return false
        val isTracking = audience.isTracking(venueId, observerId)
        val isInteracting = audience.isInteracting(venueId, observerId)
        val current = store.published.value
        if (current.loadGeneration != generation) return false
        if ((current.snapshot.games[venueId] ?: current.snapshot.rooms[venueId]) !== venue) return false
        return ObserverRole.roleOf(venue, observerId, isTracking, isInteracting) == role
    }

    /**
     * 場地視圖已同步時，複查授權後送出互動回覆。
     *
     * - 連線已不是玩家目前的連線，或回覆已不再需要：在本輪開始時丟棄。
     * - 視圖已同步，但帳本沒有這個場地（玩家看不到任何內容）：丟棄。
     * - 視圖尚未同步、複查不通過或回覆暫時送不出：放回下一輪。
     */
    private fun deliverInteraction(
        interaction: PendingInteraction,
        syncedByObserver: Map<Uuid, Set<Uuid>>,
        published: PublishedAuthoritativeState,
    ) {
        val observerId = interaction.connection.observerId
        val state = connections[observerId]?.takeIf { it.connection === interaction.connection } ?: return
        val venueId = interaction.venueId
        val venue: Any? = published.snapshot.games[venueId] ?: published.snapshot.rooms[venueId]
        val isSynced = venueId in syncedByObserver[observerId].orEmpty()
        if (isSynced && venueId !in state.ledger) return
        val role = ObserverRole.roleOf(
            venue = venue,
            observerId = observerId,
            isTracking = audience.isTracking(venueId, observerId),
            isInteracting = audience.isInteracting(venueId, observerId),
        )
        val ready = isSynced && isStillAuthorized(state, venueId, venue, role, published.loadGeneration)
        if (ready && interaction.reply.send(interaction.connection, venueId, published.snapshot) != ObserverInteractionReply.Result.RETRY) return
        // 本輪期間若已有取代它的新互動入列，舊互動不放回。
        pendingInteractions.update { pending -> if (pending.any(interaction::isSupersededBy)) pending else listOf(interaction) + pending }
    }

    /** 處理一個初始化要求：同一條連線只強制重送已送過的場地，新連線開始新的同步輪次。 */
    private fun initialize(connection: ObserverConnection) {
        if (audience.currentConnection(connection.observerId) !== connection) return
        val existing = connections[connection.observerId]
        if (existing != null && existing.connection === connection) {
            existing.forcedVenueIds += existing.ledger.keys
        } else {
            connections[connection.observerId] = ConnectionState(connection, nextEpoch++)
        }
    }

    /** 依權威狀態取得每位真人目前在場或所屬的場地。 */
    private fun participantVenueIdsByObserver(snapshot: AuthoritativeStateSnapshot): Map<Uuid, Set<Uuid>> {
        val result = mutableMapOf<Uuid, MutableSet<Uuid>>()
        snapshot.games.forEach { (venueId, game) ->
            game.humanPlayerIds.forEach { playerId -> result.getOrPut(playerId) { mutableSetOf() } += venueId }
        }
        snapshot.rooms.forEach { (venueId, room) ->
            room.humanPlayerIds.forEach { playerId -> result.getOrPut(playerId) { mutableSetOf() } += venueId }
        }
        return result
    }

    /**
     * 在鎖內交付所有待處理的失效通知。
     *
     * 收件連線：登記時捕捉的連線、鎖內帳本中有該場地的連線，以及交付當下對原來源獨立合格的連線，以連線身分去重。只送給仍是玩家
     * 目前連線的對象。平台送出後刪除所有連線中該場地的帳本紀錄與強制旗標；交付期間不送任何視圖，帳本不會出現同場地新來源的紀錄。
     * 平台在最後確認拒送時保留帳本，場地照一般規則同步。不論送出與否，請求都會結束。
     */
    private suspend fun deliverInvalidations() {
        pendingInvalidations.load().forEach { (venueId, request) ->
            try {
                if (!request.isStillValid()) return@forEach
                val recipients = buildSet {
                    addAll(request.connections)
                    connections.values.forEach { state -> if (venueId in state.ledger) add(state.connection) }
                    addAll(request.qualifiedConnections())
                }.filter { connection -> audience.currentConnection(connection.observerId) === connection }
                if (!sender.invalidateVenue(recipients.toSet(), venueId, request.requestId)) return@forEach
                connections.values.forEach { state ->
                    state.ledger.remove(venueId)
                    state.forcedVenueIds -= venueId
                }
                publishLedgerConnections()
            } finally {
                pendingInvalidations.update { current ->
                    if (current[venueId]?.requestId == request.requestId) current - venueId else current
                }
            }
        }
    }

    /** 把以場地索引的玩家集合轉成以玩家索引的場地集合。 */
    private fun Map<Uuid, Set<Uuid>>.invert(): Map<Uuid, Set<Uuid>> {
        val result = mutableMapOf<Uuid, MutableSet<Uuid>>()
        forEach { (venueId, observerIds) -> observerIds.forEach { observerId -> result.getOrPut(observerId) { mutableSetOf() } += venueId } }
        return result
    }

    /** 發布各場地在帳本中有紀錄的連線。 */
    private fun publishLedgerConnections() {
        val result = mutableMapOf<Uuid, MutableSet<ObserverConnection>>()
        connections.values.forEach { state ->
            state.ledger.keys.forEach { venueId -> result.getOrPut(venueId) { mutableSetOf() } += state.connection }
        }
        ledgerConnectionsSnapshot.store(result)
    }

    /** 以 [transform] 原子替換目前的值。 */
    private inline fun <T> AtomicReference<T>.update(transform: (T) -> T) {
        while (true) {
            val current = load()
            if (compareAndSet(current, transform(current))) return
        }
    }

    /** 原子取走目前的集合並換成空集合。 */
    private fun <T> AtomicReference<List<T>>.takeList(): List<T> {
        while (true) {
            val current = load()
            if (compareAndSet(current, emptyList())) return current
        }
    }

    /** 原子取走目前的集合並換成空集合。 */
    private fun <T> AtomicReference<Set<T>>.takeSet(): Set<T> {
        while (true) {
            val current = load()
            if (compareAndSet(current, emptySet())) return current
        }
    }
}
