package com.doublemoon1119.mahjongcraft.flow.server.observer

import com.doublemoon1119.mahjongcraft.flow.common.game.model.Game
import com.doublemoon1119.mahjongcraft.flow.common.game.model.PlayerDecisionIdentity
import com.doublemoon1119.mahjongcraft.flow.common.observer.model.ObserverDecision
import com.doublemoon1119.mahjongcraft.flow.common.observer.model.ObserverDecisionDelivery
import com.doublemoon1119.mahjongcraft.flow.common.observer.model.ObserverView
import com.doublemoon1119.mahjongcraft.flow.common.observer.model.ObserverViewUpdate
import com.doublemoon1119.mahjongcraft.flow.common.observer.service.ObserverAudienceSource
import com.doublemoon1119.mahjongcraft.flow.common.observer.service.ObserverConnection
import com.doublemoon1119.mahjongcraft.flow.common.observer.service.ObserverVenueSource
import com.doublemoon1119.mahjongcraft.flow.common.observer.service.ObserverViewSender
import com.doublemoon1119.mahjongcraft.flow.common.time.MonotonicClock
import com.doublemoon1119.mahjongcraft.flow.server.game.decision.DecisionTimerKey
import com.doublemoon1119.mahjongcraft.flow.server.game.decision.DecisionTimerSampleSource
import com.doublemoon1119.mahjongcraft.flow.server.game.decision.DecisionTimerSamples
import com.doublemoon1119.mahjongcraft.flow.server.game.decision.ObserverVenueSynchronizer
import com.doublemoon1119.mahjongcraft.flow.server.state.AuthoritativeStateSnapshot
import com.doublemoon1119.mahjongcraft.flow.server.state.AuthoritativeStateStore
import com.doublemoon1119.mahjongcraft.flow.server.state.PublishedAuthoritativeState
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.Deferred
import kotlinx.coroutines.NonCancellable
import kotlinx.coroutines.async
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.merge
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.selects.select
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext
import kotlinx.coroutines.withTimeoutOrNull
import kotlin.concurrent.atomics.AtomicReference
import kotlin.concurrent.atomics.ExperimentalAtomicApi
import kotlin.time.Duration.Companion.seconds
import kotlin.uuid.Uuid

/**
 * 依權威狀態把每個場地目前的觀察者視圖與決策元件送到每條已初始化的客戶端連線。這是唯一送出桌況內容與決策提示的地方。
 *
 * - 每條連線記下客戶端目前持有的視圖（帳本），只記實際送出成功或確認相同的內容。每一輪只送出與帳本不同的內容；送出失敗或略過時
 *   帳本不變，下一輪自然再送。
 * - 收件對象：場地可見範圍內與有互動資格的玩家、目前對局的在場真人、目前房間的真人成員、帳本中仍有紀錄的場地，以及有待回覆互動的
 *   場地。因此玩家離開範圍或場地消失時，仍會收到對應的內容。
 * - 送出前在同一段不中斷的工作中確認：權威狀態樣本的載入代數與場地物件、連線、身分都和計算視圖時相同；任一不同就不送，下一輪重算。
 *   依同一個權威物件算出的內容，在確認當下仍是這位玩家有權看到的。
 * - 連線第一次要求內容、或權威狀態載入替換後，先通知新的同步輪次；通知送達前不送任何視圖，客戶端據此丟掉舊內容與晚到的舊視圖。
 * - 決策元件另有一本帳與獨立的送出，只依這位玩家的決策與計時器決定是否送出；其他人的動作不讓它重送。送出前在同一段不中斷的
 *   工作中確認：計時樣本的鍵、權威狀態中他目前的決策、再一次計時樣本的鍵都和投影時相同，平台捕捉的場地來源也還是同一個。
 *   剩餘時間在送出時以伺服器時間算出。在場真人不論是否在可見範圍內都是收件對象，客戶端持有的決策因此一直跟著校正，
 *   離開再回到範圍不另外重送；只有連線重新要求內容時才強制重送決策。
 * - 對局已在等玩家的下一個決策、計時器還沒換上時（見 [DecisionResolution.Unsettled]），不送新的決策，客戶端維持已顯示的提示。
 *   校正時重送客戶端持有的同一個決策與提示，剩餘時間依它目前的計時器算出，例如世界暫停時讓客戶端的倒數停住。
 * - 場地失效的交付在鎖外等待平台，期間該場地不送任何內容；其他場地照常同步。
 *
 * [replicate]、[synchronize] 與 [correctAll] 由平台在主執行緒呼叫：取得鎖之後到釋放鎖都不掛起，[ObserverAudienceSource]、
 * [ObserverViewSender] 與 [ObserverInteractionReply] 的查詢、複查與送出因此不會和其他主執行緒工作交錯。權威提交與計時交接可在其他
 * 執行緒進行，由送出前的樣本比對處理；比對之後才發生的變更不影響該次送出，下一輪送新的內容。
 *
 * @property store 房間與對局的權威狀態。
 * @property projector 由場地與身分算出視圖。
 * @property decisionProjector 由對局與計時器算出決策元件。
 * @param timerSource 決策計時管理器發布的計時樣本。
 * @property clock 算出送出當下剩餘時間的伺服器單調時鐘，與計時器同一個時間軸。
 * @property audience 平台提供的可見範圍與連線。
 * @property sender 平台提供的送出管道。
 */
@OptIn(ExperimentalAtomicApi::class)
class ObserverViewReplicator(
    private val store: AuthoritativeStateStore,
    private val projector: ObserverViewProjector,
    private val decisionProjector: ObserverDecisionProjector,
    timerSource: DecisionTimerSampleSource,
    private val clock: MonotonicClock,
    private val audience: ObserverAudienceSource,
    private val sender: ObserverViewSender,
) : ObserverViewRequester,
    ObserverVenueInvalidations {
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
     * 客戶端在一個場地目前持有的決策元件，以及算出它時的來源。
     *
     * @property game 投影時場地的權威對局。比較時只看物件身分。
     * @property seated 投影時觀察者是不是在場真人。
     * @property timerKey 投影時場地的計時鍵。
     * @property delivered 客戶端目前持有的決策元件。
     * @property holding 是否正等待新的計時器（見 [DecisionResolution.Unsettled]）。等待期間不送新的決策，校正時只重送持有的決策。
     */
    private class SentDecision(
        val game: Game?,
        val seated: Boolean,
        val timerKey: DecisionTimerKey,
        val delivered: ObserverDecision,
        val holding: Boolean,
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

        /** 以場地索引的已送決策元件。沒有紀錄的場地等同客戶端持有 [ObserverDecision.None]。 */
        val decisions = mutableMapOf<Uuid, SentDecision>()

        /** 下一次比對時不論內容是否相同都要送出決策元件的場地。送出成功後逐一移除。 */
        val forcedDecisionVenueIds = mutableSetOf<Uuid>()
    }

    /**
     * 一次互動要求。
     *
     * @property connection 提出互動的連線。
     * @property venueId 互動的場地。
     * @property reply 視圖同步後送出的回覆。
     * @property sequence 登記順序，越晚登記越大。
     */
    private class PendingInteraction(
        val connection: ObserverConnection,
        val venueId: Uuid,
        val reply: ObserverInteractionReply,
        val sequence: Long,
    ) {
        /** 同一條連線對同一個場地的互動共用的鍵。 */
        val key: InteractionKey get() = InteractionKey(connection, venueId)

        /** [later] 是否取代這個互動。 */
        fun isSupersededBy(later: PendingInteraction): Boolean = reply.supersedesPending &&
            later.reply.supersedesPending &&
            later.connection === connection &&
            later.venueId == venueId &&
            later.sequence > sequence
    }

    /**
     * 待辦的互動、取代紀錄與下一個登記順序。三者一起原子更新：登記在同一次更新裡取得順序並入列，因此越晚完成的登記順序越大，
     * 登記、取出與放回都看到一致的取代狀態。
     *
     * @property pending 尚未處理的互動，依處理順序排列。
     * @property latestSuperseding 每條連線對每個場地最後登記、宣告取代的互動的登記順序。不在待辦裡的舊互動（例如暫留後要放回）
     *   也能據此判斷已被取代，即使取代它的新互動已經送出。同一個連線與場地已沒有待辦或暫留的互動、或連線不再是玩家目前的連線時移除。
     * @property nextSequence 下一個登記的順序。
     */
    private class InteractionQueue(val pending: List<PendingInteraction>, val latestSuperseding: Map<InteractionKey, Long>, val nextSequence: Long) {
        /** [interaction] 是否已被登記較晚、宣告取代的互動取代。 */
        fun isSuperseded(interaction: PendingInteraction): Boolean = interaction.reply.supersedesPending &&
            (latestSuperseding[interaction.key] ?: interaction.sequence) > interaction.sequence
    }

    /**
     * 一條連線對一個場地的互動，見 [InteractionQueue.latestSuperseding]。
     *
     * @property connection 提出互動的連線。
     * @property venueId 互動的場地。
     */
    private data class InteractionKey(val connection: ObserverConnection, val venueId: Uuid)

    /**
     * 一次待交付的場地失效請求。
     *
     * @property requestId 本次清理請求的唯一識別碼。
     * @property connections 登記時帳本中有這個場地的連線、清理前捕捉的連線，以及之前取出時找到的收件連線。
     * @property isStillValid 交付前確認來源仍有效的檢查。
     * @property qualifiedConnections 交付當下對原來源獨立合格的連線。
     * @property completion 這筆請求結束時完成，見 [requestVenueInvalidation]。
     */
    private class PendingInvalidation(
        val requestId: Uuid,
        val connections: Set<ObserverConnection>,
        val isStillValid: () -> Boolean,
        val qualifiedConnections: () -> Set<ObserverConnection>,
        val completion: CompletableDeferred<Unit>,
    ) {
        /** 加入 [added] 連線的同一筆請求。 */
        fun withConnections(added: Set<ObserverConnection>) = PendingInvalidation(
            requestId = requestId,
            connections = connections + added,
            isStillValid = isStillValid,
            qualifiedConnections = qualifiedConnections,
            completion = completion,
        )
    }

    /**
     * 已從待辦中取出、正在鎖外交付的失效請求。
     *
     * @property venueId 失效的場地。
     * @property request 請求。
     * @property recipients 收件連線。
     * @property clearCount 取出時的清除次數，見 [clearAll]。
     */
    private class ClaimedInvalidation(
        val venueId: Uuid,
        val request: PendingInvalidation,
        val recipients: Set<ObserverConnection>,
        val clearCount: Long,
    )

    /** 決策計時管理器發布的計時樣本。 */
    private val timerSamples: StateFlow<DecisionTimerSamples> = timerSource.samples

    /** 保護所有同步狀態，並確保同一時間只有一輪在進行。 */
    private val mutex = Mutex()

    /** 以玩家索引的已初始化連線。 */
    private val connections = mutableMapOf<Uuid, ConnectionState>()

    /** 下一個配發的同步輪次。整個實例只會遞增。 */
    private var nextEpoch = 1L

    /** 上一輪看到的權威狀態載入代數。還沒跑過任何一輪時為 `null`。 */
    private var seenLoadGeneration: Long? = null

    /** 每次 [clearAll] 時前進。鎖外交付回來時用它判斷同步狀態是否已被清除。 */
    private var clearCount = 0L

    /**
     * 正在鎖外交付的失效請求，以請求 ID 對應場地。
     *
     * - 不會被重複交付。
     * - 交付收尾前該場地不送任何內容：同場地的待辦被較新的請求取代、甚至已經結束時也一樣，收尾刪帳本時不會刪到之後送出的內容。
     */
    private val inFlightClaims = mutableMapOf<Uuid, Uuid>()

    /** [inFlightClaims] 的場地，供鎖外的 [hasPendingInvalidation] 讀取。每次改動 [inFlightClaims] 後更新。 */
    private val inFlightVenueSnapshot = AtomicReference<Set<Uuid>>(emptySet())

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

    /** 尚未完成的互動要求與取代紀錄，一起原子更新。 */
    private val interactionQueue = AtomicReference(InteractionQueue(pending = emptyList(), latestSuperseding = emptyMap(), nextSequence = 0L))

    /** 各輪因失敗而暫留、等到那一輪結束才放回待辦的互動。 */
    private val heldInteractions = AtomicReference<Set<PendingInteraction>>(emptySet())

    /** 目前留著的取代順序紀錄數，供測試確認紀錄會被回收。 */
    internal val supersedingRecordCount: Int get() = interactionQueue.load().latestSuperseding.size

    /** 不等待鎖的待交付失效請求。 */
    private val pendingInvalidations = AtomicReference<Map<Uuid, PendingInvalidation>>(emptyMap())

    /** 每次登記要求時遞增，讓 [run] 立即排一輪，不等下一次定期檢查。 */
    private val requestSignal = MutableStateFlow(0L)

    /** 每次有已取出但沒有交付的失效放回待辦時遞增，讓 [replicateUntilFinished] 醒來重新交付。 */
    private val claimReleases = MutableStateFlow(0L)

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
        interactionQueue.update { queue ->
            val interaction = PendingInteraction(connection, venueId, reply, queue.nextSequence)
            InteractionQueue(
                pending = queue.pending.filterNot { it.isSupersededBy(interaction) } + interaction,
                latestSuperseding = if (reply.supersedesPending) queue.latestSuperseding + (interaction.key to interaction.sequence) else queue.latestSuperseding,
                nextSequence = queue.nextSequence + 1,
            )
        }
        signal()
    }

    /**
     * 登記一筆場地失效通知並立即返回。下一輪在鎖內取出，鎖外交付；待辦與交付期間這個場地不送任何內容。
     *
     * @param id 即將失效的場地。
     * @param capturedConnections 清理前捕捉的連線，即使可見範圍已移除仍應通知。交付時只送給仍是玩家目前連線的對象。
     * @param requestId 本次清理請求的唯一識別碼。舊請求不得清除同場地的新請求。
     * @param isStillValid 交付前確認清理來源仍有效的檢查。回傳 false 時只丟棄本次通知，場地照一般規則同步。
     * @param qualifiedConnections 交付當下對原來源獨立合格的連線，例如仍在原位置可見範圍內或仍有互動資格的玩家。場地的位置
     *   索引在清理時可能已移除，因此由平台依清理來源提供，而不是查一般的可見範圍。
     * @return 這筆請求結束時完成：交付成功、平台在最後確認拒送、確認來源已無效、被同場地的新請求取代（新請求接手它的連線），
     *   或 [clearAll]。
     */
    fun requestVenueInvalidation(
        id: Uuid,
        capturedConnections: Set<ObserverConnection>,
        requestId: Uuid,
        isStillValid: () -> Boolean,
        qualifiedConnections: () -> Set<ObserverConnection>,
    ): Deferred<Unit> {
        val completion = CompletableDeferred<Unit>()
        while (true) {
            val current = pendingInvalidations.load()
            val previous = current[id]
            val next = current + (
                id to PendingInvalidation(
                    requestId = requestId,
                    connections = ledgerConnectionsSnapshot.load()[id].orEmpty() + capturedConnections + previous?.connections.orEmpty(),
                    isStillValid = isStillValid,
                    qualifiedConnections = qualifiedConnections,
                    completion = completion,
                )
                )
            if (pendingInvalidations.compareAndSet(current, next)) {
                previous?.completion?.complete(Unit)
                break
            }
        }
        signal()
        return completion
    }

    /**
     * 權威狀態、計時樣本每次改變、以及每次登記要求後跑一輪。連續的變更可能合併成一輪。這個函式只在呼叫端的協程被取消時結束。
     *
     * @param onRoundFailure 記錄一輪丟出的取消以外的 [Exception]；之後的變更照常觸發下一輪。
     */
    suspend fun run(onRoundFailure: (Exception) -> Unit) {
        merge(store.published, timerSamples, requestSignal).collect {
            try {
                replicate()
            } catch (cancelled: CancellationException) {
                throw cancelled
            } catch (failure: Exception) {
                onRoundFailure(failure)
            }
        }
    }

    /**
     * 跑一輪同步。同一時間只有一輪持有鎖，其餘呼叫依序等待。
     *
     * - 鎖內先取出待交付的失效，再比對並送出其他場地。
     * - 釋放鎖之後才等待平台交付取出的失效，再重新取得鎖收尾。
     * - 有交付過失效時，最後再比對一次，讓結束交付的場地（例如平台拒送、帳本保留的場地）不必等下一次變更才同步。
     * - 一筆失效在取出或交付時丟出取消以外的 [Exception]，只放回這一筆，其他失效與場地照常同步。比對送出其他場地時失敗，取出的失效
     *   照樣交付。整輪做完後丟出第一個失敗，其餘附在它的 suppressed 裡。
     * - 這一輪被取消時，已取出但還沒交付的失效放回待辦，並排下一輪重新交付。
     */
    suspend fun replicate() {
        val claimed = ArrayDeque<ClaimedInvalidation>()
        val failures = mutableListOf<Exception>()
        val failedInteractions = mutableListOf<PendingInteraction>()
        var clearCountAtStart = 0L
        try {
            mutex.withLock {
                clearCountAtStart = clearCount
                claimInvalidations(into = claimed, failures = failures)
                failures.recordFailure { replicateViews(failures, failedInteractions) }
            }
            if (claimed.isNotEmpty()) {
                while (claimed.isNotEmpty()) {
                    val next = claimed.removeFirst()
                    failures.recordFailure { deliverInvalidation(next) }
                }
                mutex.withLock {
                    // 交付期間被 clearAll 清除時，之後的要求屬於新的狀態，留給下一輪；這一輪只收尾自己的失效。
                    if (clearCount == clearCountAtStart) failures.recordFailure { replicateViews(failures, failedInteractions) } else signal()
                }
            }
        } finally {
            if (failedInteractions.isNotEmpty() || claimed.isNotEmpty()) {
                withContext(NonCancellable) {
                    mutex.withLock {
                        // 這一輪期間被 clearAll 清除時，暫留的互動屬於清除前的狀態，不放回。
                        if (clearCount == clearCountAtStart) requeueInteractions(failedInteractions)
                        heldInteractions.update { held -> held - failedInteractions.toSet() }
                        claimed.forEach(::releaseClaim)
                    }
                }
            }
            if (claimed.isNotEmpty()) {
                signal()
                claimReleases.update { it + 1 }
            }
        }
        failures.firstOrNull()?.let { first ->
            failures.drop(1).forEach(first::addSuppressed)
            throw first
        }
    }

    /**
     * 跑同步直到 [completion] 所屬的失效請求結束。用在需要確定自己的失效已結束的呼叫端，例如移除通知要保留來源到交付完成。
     *
     * - 每次先跑一輪；請求已被另一輪取出、仍在交付時，這一輪不交付它，改等它結束或被放回待辦後再跑。
     * - 一輪丟出取消以外的 [Exception] 時交給 [onRoundFailure]，等 [ROUND_RETRY_DELAY] 過後再試，期間請求結束就直接返回。其他輪放回
     *   待辦不會提早這次重試，背景同步已停止時也會重試。
     * - 呼叫端的協程被取消時照常結束。
     *
     * @param completion [requestVenueInvalidation] 回傳的完成訊號。
     * @param onRoundFailure 記錄一輪的失敗。
     */
    suspend fun replicateUntilFinished(completion: Deferred<Unit>, onRoundFailure: (Exception) -> Unit) {
        while (!completion.isCompleted) {
            val seen = claimReleases.value
            try {
                replicate()
            } catch (cancelled: CancellationException) {
                throw cancelled
            } catch (failure: Exception) {
                onRoundFailure(failure)
                withTimeoutOrNull(ROUND_RETRY_DELAY) { completion.await() }
                continue
            }
            coroutineScope {
                val released = async { claimReleases.first { it != seen } }
                select {
                    completion.onAwait {}
                    released.onAwait {}
                }
                released.cancel()
            }
        }
    }

    /**
     * 同步一個場地所有觀察者的決策元件，見 [ObserverVenueSynchronizer.synchronize]。
     *
     * 對每位觀察者最多投影一次；送出前的確認不成立時保留強制旗標，由觸發那次變更的下一輪送出。送出丟出取消以外的 [Exception] 時
     * 不往外丟，保留強制旗標並排下一輪，由那一輪重送並回報失敗。
     *
     * @param venueId 場地。
     * @param correctDecision 是否重送客戶端仍持有的提示與倒數。
     */
    suspend fun synchronize(venueId: Uuid, correctDecision: Boolean) = mutex.withLock {
        val failures = mutableListOf<Exception>()
        synchronizeDecisions(venueId, correctDecision, failures)
        publishLedgerConnections()
        if (failures.isNotEmpty()) signal()
    }

    /** 以伺服器時間校正所有有計時器、或客戶端仍持有提示與倒數的場地，見 [ObserverVenueSynchronizer.correctAll]。 */
    suspend fun correctAll() = mutex.withLock {
        val timedVenueIds = timerSamples.value.venues.keys
        val heldVenueIds = connections.values.flatMap { state -> state.decisions.filterValues { it.delivered is ObserverDecision.Active }.keys }
        val failures = mutableListOf<Exception>()
        (timedVenueIds + heldVenueIds).forEach { venueId -> synchronizeDecisions(venueId, correctDecision = true, failures = failures) }
        publishLedgerConnections()
        if (failures.isNotEmpty()) signal()
    }

    /** 清除所有同步狀態。換伺服器工作階段時呼叫；之後的連線都要重新初始化。 */
    suspend fun clearAll() = mutex.withLock {
        clearCount++
        connections.clear()
        seenLoadGeneration = null
        inFlightClaims.clear()
        publishInFlightVenues()
        ledgerConnectionsSnapshot.store(emptyMap())
        pendingInitializations.store(emptyList())
        pendingRefreshes.store(emptySet())
        interactionQueue.update { queue -> InteractionQueue(pending = emptyList(), latestSuperseding = emptyMap(), nextSequence = queue.nextSequence) }
        heldInteractions.store(emptySet())
        pendingInvalidations.takeMap().values.forEach { it.completion.complete(Unit) }
    }

    /** 通知 [run] 有新的要求。 */
    private fun signal() {
        requestSignal.value += 1
    }

    /**
     * 比對並送出所有連線的視圖。從這裡開始到結束都不掛起。
     *
     * 單一連線的輪次通知、單一場地的視圖或決策元件丟出取消以外的 [Exception] 時記到 [failures] 並保留強制旗標；單一互動丟出時
     * 記下失敗並放進 [failedInteractions]，這一輪不再處理，由 [replicate] 在這一輪結束時放回待辦。其他項目照常處理。中途因其他
     * 原因結束時，取出但還沒處理的互動放回待辦。
     */
    private fun replicateViews(failures: MutableList<Exception>, failedInteractions: MutableList<PendingInteraction>) {
        val published = store.published.value
        val previousGeneration = seenLoadGeneration
        if (previousGeneration != null && previousGeneration != published.loadGeneration) {
            connections.values.toList().forEach { state -> connections[state.connection.observerId] = ConnectionState(state.connection, nextEpoch++) }
        }
        seenLoadGeneration = published.loadGeneration
        connections.entries.removeAll { (observerId, state) -> audience.currentConnection(observerId) !== state.connection }
        forgetSettledSupersedingRecords()
        pendingInitializations.takeList().forEach(::initialize)
        connections.values.forEach { state ->
            if (!state.announced) failures.recordFailure { state.announced = sender.beginEpoch(state.connection, state.epoch) }
        }
        pendingRefreshes.takeSet().forEach { venueId ->
            connections.values.forEach { state -> if (venueId in state.ledger) state.forcedVenueIds += venueId }
        }
        val snapshot = published.snapshot
        val undelivered = takePendingInteractions().toMutableList()
        try {
            replicateVenues(published, undelivered, failures, failedInteractions)
        } finally {
            requeueInteractions(undelivered)
        }
    }

    /**
     * [replicateViews] 取出互動之後的部分：比對並送出各連線的場地視圖與決策元件，再處理互動。
     *
     * @param published 這一輪讀到的權威狀態。
     * @param undelivered 取出的互動。處理完（送出、丟棄或已放回）的互動從這裡移除，其餘由呼叫端放回待辦。
     * @param failures 收集各項目丟出的失敗，見 [replicateViews]。
     * @param failedInteractions 收集丟出失敗的互動，見 [replicateViews]。
     */
    private fun replicateVenues(
        published: PublishedAuthoritativeState,
        undelivered: MutableList<PendingInteraction>,
        failures: MutableList<Exception>,
        failedInteractions: MutableList<PendingInteraction>,
    ) {
        val snapshot = published.snapshot
        // 確認是否仍想要時失敗的互動不參與這一輪。逐筆移除，中途取消時 undelivered 仍是完整、不重複的待處理清單。
        val checking = undelivered.iterator()
        while (checking.hasNext()) {
            val interaction = checking.next()
            val settled = try {
                audience.currentConnection(interaction.connection.observerId) !== interaction.connection || !interaction.reply.isStillWanted(snapshot)
            } catch (cancelled: CancellationException) {
                throw cancelled
            } catch (failure: Exception) {
                failures += failure
                holdFailed(interaction, failedInteractions)
                true
            }
            if (settled) checking.remove()
        }
        val interactions = undelivered.toList()

        val excludedVenueIds = pendingInvalidations.load().keys + inFlightClaims.values
        val samples = timerSamples.value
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
            val venueIds = (activeVenueIds + state.ledger.keys + state.decisions.keys) - excludedVenueIds
            syncedByObserver[observerId] = venueIds.filterTo(mutableSetOf()) { venueId ->
                try {
                    replicateVenue(
                        state = state,
                        venueId = venueId,
                        published = published,
                        isTracking = venueId in trackingVenueIds,
                        isInteracting = venueId in interactingVenueIds,
                    )
                } catch (cancelled: CancellationException) {
                    throw cancelled
                } catch (failure: Exception) {
                    failures += failure
                    state.forcedVenueIds += venueId
                    false
                }
            }
            venueIds.forEach { venueId -> replicateDecisionRecordingFailure(state, venueId, published, samples, correct = false, failures = failures) }
            state.forcedVenueIds.retainAll(venueIds)
            state.forcedDecisionVenueIds.retainAll(venueIds)
        }
        interactions.forEach { interaction ->
            undelivered.remove(interaction)
            try {
                deliverInteraction(interaction, syncedByObserver, published)
            } catch (cancelled: CancellationException) {
                throw cancelled
            } catch (failure: Exception) {
                failures += failure
                holdFailed(interaction, failedInteractions)
            }
        }
        publishLedgerConnections()
    }

    /**
     * 移除不再需要的取代順序紀錄：連線已不是玩家目前的連線，或同一個連線與場地已沒有待辦或暫留的互動。須持有 [mutex]。
     *
     * 持有鎖時沒有其他輪正在處理取出的互動；其餘可能回到待辦的互動都在待辦或 [heldInteractions]。
     */
    private fun forgetSettledSupersedingRecords() {
        if (interactionQueue.load().latestSuperseding.isEmpty()) return
        val held = heldInteractions.load()
        interactionQueue.update { queue ->
            val live = (queue.pending + held).mapTo(mutableSetOf()) { it.key }
            val needed = queue.latestSuperseding.filterKeys { key -> key in live && audience.currentConnection(key.connection.observerId) === key.connection }
            if (needed.size == queue.latestSuperseding.size) queue else InteractionQueue(queue.pending, needed, queue.nextSequence)
        }
    }

    /** 取出所有待辦的互動，保留取代紀錄。 */
    private fun takePendingInteractions(): List<PendingInteraction> {
        while (true) {
            val current = interactionQueue.load()
            if (interactionQueue.compareAndSet(current, InteractionQueue(pending = emptyList(), latestSuperseding = current.latestSuperseding, nextSequence = current.nextSequence))) return current.pending
        }
    }

    /** 暫留一個失敗的互動到這一輪結束，見 [heldInteractions]。 */
    private fun holdFailed(interaction: PendingInteraction, failedInteractions: MutableList<PendingInteraction>) {
        heldInteractions.update { held -> held + interaction }
        failedInteractions += interaction
    }

    /** 把互動放回待辦最前面。期間已登記取代它的新互動時（不論新互動是否已送出）不放回。 */
    private fun requeueInteractions(interactions: List<PendingInteraction>) {
        if (interactions.isEmpty()) return
        interactionQueue.update { queue ->
            val kept = interactions.filterNot { old -> queue.isSuperseded(old) || queue.pending.any(old::isSupersededBy) }
            InteractionQueue(pending = kept + queue.pending, latestSuperseding = queue.latestSuperseding, nextSequence = queue.nextSequence)
        }
    }

    /** 執行 [replicateDecision]，丟出取消以外的 [Exception] 時記到 [failures] 並保留強制旗標。 */
    private fun replicateDecisionRecordingFailure(
        state: ConnectionState,
        venueId: Uuid,
        published: PublishedAuthoritativeState,
        samples: DecisionTimerSamples,
        correct: Boolean,
        failures: MutableList<Exception>,
    ) {
        try {
            replicateDecision(state, venueId, published, samples, correct)
        } catch (cancelled: CancellationException) {
            throw cancelled
        } catch (failure: Exception) {
            failures += failure
            state.forcedDecisionVenueIds += venueId
        }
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
        val held = sent?.view ?: ObserverView.HIDDEN
        val includesBase = forced || view.base != held.base
        val includesAutomaticControl = includesBase || view.automaticControl != held.automaticControl
        if (!includesAutomaticControl) {
            record(state, venueId, SentView(venue, role, view))
            return true
        }
        if (!isStillAuthorized(state, venueId, venue, role, published.loadGeneration)) return false
        val update = ObserverViewUpdate(view = view, includesBase = includesBase, includesAutomaticControl = includesAutomaticControl)
        if (!sender.send(state.connection, venueId, state.epoch, update, venue)) {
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
     * 同步一個場地所有已宣告輪次連線的決策元件。須持有 [mutex]。
     *
     * 場地有待交付或還在交付的失效，或權威狀態已載入替換而本實例還沒開始新的輪次時不處理，交給一般輪。
     */
    private fun synchronizeDecisions(venueId: Uuid, correctDecision: Boolean, failures: MutableList<Exception>) {
        if (venueId in pendingInvalidations.load() || venueId in inFlightClaims.values) return
        val published = store.published.value
        if (published.loadGeneration != seenLoadGeneration) return
        val samples = timerSamples.value
        val game = published.snapshot.games[venueId]
        connections.values.filter { it.announced }.forEach { state ->
            val seated = game != null && ObserverDecisionProjector.isSeated(game, state.connection.observerId)
            if (seated || venueId in state.decisions) replicateDecisionRecordingFailure(state, venueId, published, samples, correctDecision, failures)
        }
    }

    /**
     * 比對並送出單一連線在單一場地的決策元件。須持有 [mutex]，不掛起。
     *
     * - 客戶端持有提示與倒數時，[correct] 讓它即使內容相同也重送。
     * - 投影為 [DecisionResolution.Unsettled] 時記下等待狀態，不送新的決策；強制重送時重送客戶端持有的同一個決策與提示，
     *   剩餘時間依它目前的計時器算出。
     * - 送出前的確認不成立、平台捕捉不到場地來源或送出失敗時保留強制旗標，帳本不變。
     */
    private fun replicateDecision(
        state: ConnectionState,
        venueId: Uuid,
        published: PublishedAuthoritativeState,
        samples: DecisionTimerSamples,
        correct: Boolean,
    ) {
        val observerId = state.connection.observerId
        val game = published.snapshot.games[venueId]
        val seated = game != null && ObserverDecisionProjector.isSeated(game, observerId)
        val key = samples.keyOf(venueId)
        val sent = state.decisions[venueId]
        val delivered = sent?.delivered ?: ObserverDecision.None
        val forced = venueId in state.forcedDecisionVenueIds || (correct && delivered is ObserverDecision.Active)
        if (!forced && sent == null && !seated) return
        if (!forced && sent != null && sent.game === game && sent.seated == seated && sent.timerKey == key) return
        // 先捕捉來源再投影：來源在投影之後才開始移除時，送出會被平台擋下。
        val source = sender.captureSource(venueId)
        val held = (delivered as? ObserverDecision.Active)?.decision
        val resolution = decisionProjector.resolve(game, observerId, samples.timersOf(venueId), published.loadGeneration, held)
        val next = when (resolution) {
            DecisionResolution.Unsettled -> {
                if (forced && delivered is ObserverDecision.Active) {
                    val current = checkNotNull(samples.timersOf(venueId)[observerId]) { "An unsettled decision keeps its timer" }
                    resendHeld(state, venueId, game, seated, key, delivered.copy(timer = current.timer), source)
                } else {
                    recordDecision(state, venueId, SentDecision(game, seated, key, delivered, holding = true))
                    state.forcedDecisionVenueIds -= venueId
                }
                return
            }

            DecisionResolution.None -> ObserverDecision.None

            is DecisionResolution.Active -> {
                val decision = resolution.timer.decision
                ObserverDecision.Active(decision, resolution.timer.timer, decisionProjector.prompt(checkNotNull(game), observerId, decision))
            }
        }
        if (!forced && next == delivered) {
            recordDecision(state, venueId, SentDecision(game, seated, key, next, holding = false))
            return
        }
        if (source == null || !isDecisionStillCurrent(state, venueId, key, resolution, held)) {
            state.forcedDecisionVenueIds += venueId
            return
        }
        val delivery = when (next) {
            ObserverDecision.None -> ObserverDecisionDelivery.None
            is ObserverDecision.Active -> ObserverDecisionDelivery.Active(next.decision.phase, next.timer.statusAt(clock.now()), next.prompt)
        }
        if (!sender.sendDecision(state.connection, venueId, state.epoch, delivery, source)) {
            state.forcedDecisionVenueIds += venueId
            return
        }
        recordDecision(state, venueId, SentDecision(game, seated, key, next, holding = false))
        state.forcedDecisionVenueIds -= venueId
    }

    /**
     * 重送客戶端持有、正等待新計時器的決策（見 [DecisionResolution.Unsettled]）。須持有 [mutex]，不掛起。
     *
     * 送出前的確認不成立、平台捕捉不到場地來源或送出失敗時保留強制旗標，帳本不變。
     *
     * @param state 連線的同步狀態。
     * @param venueId 場地。
     * @param game 投影時場地的權威對局。
     * @param seated 投影時觀察者是不是在場真人。
     * @param key 投影時場地的計時鍵。
     * @param held 客戶端持有的決策，計時器換成它目前的計時器。
     * @param source 投影前捕捉的場地來源。捕捉不到時為 `null`。
     */
    private fun resendHeld(
        state: ConnectionState,
        venueId: Uuid,
        game: Game?,
        seated: Boolean,
        key: DecisionTimerKey,
        held: ObserverDecision.Active,
        source: ObserverVenueSource?,
    ) {
        if (source == null || !isDecisionStillCurrent(state, venueId, key, DecisionResolution.Unsettled, held.decision)) {
            state.forcedDecisionVenueIds += venueId
            return
        }
        val delivery = ObserverDecisionDelivery.Active(held.decision.phase, held.timer.statusAt(clock.now()), held.prompt)
        if (!sender.sendDecision(state.connection, venueId, state.epoch, delivery, source)) {
            state.forcedDecisionVenueIds += venueId
            return
        }
        recordDecision(state, venueId, SentDecision(game, seated, key, held, holding = true))
        state.forcedDecisionVenueIds -= venueId
    }

    /** 記下客戶端目前持有的決策元件。不是在場真人而且沒有決策時刪除紀錄。 */
    private fun recordDecision(state: ConnectionState, venueId: Uuid, sent: SentDecision) {
        if (!sent.seated && sent.delivered == ObserverDecision.None) state.decisions.remove(venueId) else state.decisions[venueId] = sent
    }

    /**
     * 送出決策元件前的確認：連線仍是目前連線；依序讀計時鍵、權威狀態、再讀計時鍵，兩次計時鍵都等於投影時的鍵，而且以讀到的
     * 權威狀態重新判斷的結果與投影相同。兩次計時鍵相同代表讀權威狀態的那一刻計時樣本也還是投影時的樣本。
     */
    private fun isDecisionStillCurrent(
        state: ConnectionState,
        venueId: Uuid,
        key: DecisionTimerKey,
        resolution: DecisionResolution,
        held: PlayerDecisionIdentity?,
    ): Boolean {
        val observerId = state.connection.observerId
        if (audience.currentConnection(observerId) !== state.connection) return false
        val samples = timerSamples.value
        if (samples.keyOf(venueId) != key) return false
        val current = store.published.value
        val again = decisionProjector.resolve(current.snapshot.games[venueId], observerId, samples.timersOf(venueId), current.loadGeneration, held)
        if (again != resolution) return false
        return timerSamples.value.keyOf(venueId) == key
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
     * - 本輪取出之後，同一連線與場地又登記了取代它的互動：丟棄，由較新的互動送出。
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
        if (interactionQueue.load().isSuperseded(interaction)) return
        if (ready && interaction.reply.send(interaction.connection, venueId, published.snapshot) != ObserverInteractionReply.Result.RETRY) return
        requeueInteractions(listOf(interaction))
    }

    /** 處理一個初始化要求：同一條連線只強制重送已送過的場地，新連線開始新的同步輪次。 */
    private fun initialize(connection: ObserverConnection) {
        if (audience.currentConnection(connection.observerId) !== connection) return
        val existing = connections[connection.observerId]
        if (existing != null && existing.connection === connection) {
            existing.forcedVenueIds += existing.ledger.keys
            existing.forcedDecisionVenueIds += existing.decisions.keys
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
     * 在鎖內取出所有尚未交付的失效請求，交給 [deliverInvalidation] 在鎖外交付。須持有 [mutex]，不掛起。
     *
     * 收件連線：登記時捕捉的連線、鎖內帳本（視圖或決策）中有該場地的連線，以及取出當下對原來源獨立合格的連線，以連線身分去重。
     * 只送給仍是玩家目前連線的對象。來源已無效的請求直接結束。收件連線同時併回場地目前的待辦，這筆沒交付完、或被同場地的新請求取代時，
     * 下一次交付不會漏掉取出當下才找到的連線。
     *
     * 平台確認丟出取消以外的 [Exception] 時記到 [failures]，這一筆留在待辦，繼續取出其他請求。
     *
     * @param into 收集取出的請求。中途丟出取消時，已取出的請求也已在其中，由呼叫端放回待辦。
     * @param failures 收集取出時的失敗。
     */
    private fun claimInvalidations(into: MutableCollection<ClaimedInvalidation>, failures: MutableList<Exception>) = pendingInvalidations.load().forEach { (venueId, request) ->
        if (request.requestId in inFlightClaims) return@forEach
        val recipients = try {
            if (!request.isStillValid()) {
                finishInvalidation(venueId, request)
                return@forEach
            }
            buildSet {
                addAll(request.connections)
                connections.values.forEach { state -> if (venueId in state.ledger || venueId in state.decisions) add(state.connection) }
                addAll(request.qualifiedConnections())
            }.filterTo(mutableSetOf()) { connection -> audience.currentConnection(connection.observerId) === connection }
        } catch (cancelled: CancellationException) {
            throw cancelled
        } catch (failure: Exception) {
            failures += failure
            return@forEach
        }
        inFlightClaims[request.requestId] = venueId
        publishInFlightVenues()
        pendingInvalidations.update { current ->
            val pending = current[venueId]
            if (pending == null) current else current + (venueId to pending.withConnections(recipients))
        }
        into += ClaimedInvalidation(venueId, request, recipients, clearCount)
    }

    /**
     * 在鎖外交付一筆已取出的失效，之後重新取得鎖收尾。
     *
     * 平台送出後刪除所有連線中該場地的兩本帳與強制旗標；交付期間該場地不送任何內容，帳本不會出現同場地新來源的紀錄。平台在最後確認
     * 拒送時保留帳本，場地照一般規則同步。交付期間被 [clearAll] 清除時不寫帳本。協程在交付期間被取消時請求留在待辦，下一輪重新交付。
     */
    private suspend fun deliverInvalidation(claimed: ClaimedInvalidation) {
        val clearCountAtClaim = claimed.clearCount
        var finished = false
        try {
            val delivered = sender.invalidateVenue(claimed.recipients, claimed.venueId, claimed.request.requestId)
            withContext(NonCancellable) {
                mutex.withLock {
                    finished = true
                    if (clearCount != clearCountAtClaim) return@withLock
                    inFlightClaims -= claimed.request.requestId
                    publishInFlightVenues()
                    if (delivered) {
                        connections.values.forEach { state ->
                            state.ledger.remove(claimed.venueId)
                            state.forcedVenueIds -= claimed.venueId
                            state.decisions.remove(claimed.venueId)
                            state.forcedDecisionVenueIds -= claimed.venueId
                        }
                        publishLedgerConnections()
                    }
                    finishInvalidation(claimed.venueId, claimed.request)
                }
            }
        } finally {
            if (!finished) {
                withContext(NonCancellable) {
                    mutex.withLock { releaseClaim(claimed) }
                }
                claimReleases.update { it + 1 }
            }
        }
    }

    /** 執行 [action]，把取消以外的 [Exception] 記下來而不丟出。 */
    private inline fun MutableList<Exception>.recordFailure(action: () -> Unit) {
        try {
            action()
        } catch (cancelled: CancellationException) {
            throw cancelled
        } catch (failure: Exception) {
            add(failure)
        }
    }

    /** 放回一筆沒交付完的失效，下一輪重新交付。取出之後被 [clearAll] 清除時不做任何事。 */
    private fun releaseClaim(claimed: ClaimedInvalidation) {
        if (clearCount == claimed.clearCount) {
            inFlightClaims -= claimed.request.requestId
            publishInFlightVenues()
        }
    }

    /** 把 [inFlightClaims] 目前的場地發布到 [inFlightVenueSnapshot]。 */
    private fun publishInFlightVenues() {
        inFlightVenueSnapshot.store(inFlightClaims.values.toSet())
    }

    override fun hasPendingInvalidation(venueId: Uuid): Boolean = venueId in pendingInvalidations.load() || venueId in inFlightVenueSnapshot.load()

    /** 結束一筆失效請求：仍是同場地的待辦時移除，並完成它的訊號。 */
    private fun finishInvalidation(venueId: Uuid, request: PendingInvalidation) {
        pendingInvalidations.update { current -> if (current[venueId]?.requestId == request.requestId) current - venueId else current }
        request.completion.complete(Unit)
    }

    /** 把以場地索引的玩家集合轉成以玩家索引的場地集合。 */
    private fun Map<Uuid, Set<Uuid>>.invert(): Map<Uuid, Set<Uuid>> {
        val result = mutableMapOf<Uuid, MutableSet<Uuid>>()
        forEach { (venueId, observerIds) -> observerIds.forEach { observerId -> result.getOrPut(observerId) { mutableSetOf() } += venueId } }
        return result
    }

    /** 發布各場地在帳本（視圖或決策）中有紀錄的連線。 */
    private fun publishLedgerConnections() {
        val result = mutableMapOf<Uuid, MutableSet<ObserverConnection>>()
        connections.values.forEach { state ->
            (state.ledger.keys + state.decisions.keys).forEach { venueId -> result.getOrPut(venueId) { mutableSetOf() } += state.connection }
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

    /** 原子取走目前的對照表並換成空表。 */
    private fun <K, V> AtomicReference<Map<K, V>>.takeMap(): Map<K, V> {
        while (true) {
            val current = load()
            if (compareAndSet(current, emptyMap())) return current
        }
    }

    /** 原子取走目前的集合並換成空集合。 */
    private fun <T> AtomicReference<Set<T>>.takeSet(): Set<T> {
        while (true) {
            val current = load()
            if (compareAndSet(current, emptySet())) return current
        }
    }

    internal companion object {
        /** 一輪失敗、也沒有其他輪放回待辦時，等多久再試。 */
        internal val ROUND_RETRY_DELAY = 1.seconds
    }
}
