package com.doublemoon1119.mahjongcraft.flow.server.state

import com.doublemoon1119.mahjongcraft.flow.common.error.platform.ExtensionFailurePolicy
import com.doublemoon1119.mahjongcraft.flow.common.error.platform.isIsolatableInSynchronousCall
import com.doublemoon1119.mahjongcraft.flow.common.game.history.HistoryEventDraft
import com.doublemoon1119.mahjongcraft.flow.common.game.history.HistoryFact
import com.doublemoon1119.mahjongcraft.flow.common.game.history.HistoryTableChange
import com.doublemoon1119.mahjongcraft.flow.common.game.history.HistoryTableResult
import com.doublemoon1119.mahjongcraft.flow.common.game.history.platform.CommittedGameFacts
import com.doublemoon1119.mahjongcraft.flow.common.game.history.platform.EndedMatchEvidence
import com.doublemoon1119.mahjongcraft.flow.common.game.history.platform.HistoryOutboxEvent
import com.doublemoon1119.mahjongcraft.flow.common.game.history.platform.HistoryPruningConfirmation
import com.doublemoon1119.mahjongcraft.flow.common.game.history.platform.HistoryRecordingDecision
import com.doublemoon1119.mahjongcraft.flow.common.game.history.platform.HistoryRecordingPolicy
import com.doublemoon1119.mahjongcraft.flow.common.game.history.platform.HistoryRecordingState
import com.doublemoon1119.mahjongcraft.flow.common.game.history.platform.HistoryRecordingTerminal
import com.doublemoon1119.mahjongcraft.flow.common.game.history.platform.HistoryRecordingTransfer
import com.doublemoon1119.mahjongcraft.flow.common.game.history.platform.HistoryTransferResult
import com.doublemoon1119.mahjongcraft.flow.common.game.model.Game
import com.doublemoon1119.mahjongcraft.flow.common.room.model.platform.Room
import com.doublemoon1119.mahjongcraft.flow.server.game.history.HistoryTilePresentationResolver
import com.doublemoon1119.mahjongcraft.flow.server.state.result.CommittedFactsListener
import com.doublemoon1119.mahjongcraft.flow.server.state.result.DepartedMatch
import com.doublemoon1119.mahjongcraft.flow.server.state.result.DepartedMatchListener
import com.doublemoon1119.mahjongcraft.flow.server.state.result.HistoryRecordingObserver
import com.doublemoon1119.mahjongcraft.flow.server.state.result.MatchOrigin
import com.doublemoon1119.mahjongcraft.flow.server.state.result.MatchResultFact
import com.doublemoon1119.mahjongcraft.flow.server.state.result.MatchResultFactSink
import com.doublemoon1119.mahjongcraft.flow.server.state.result.MatchResultInbox
import com.doublemoon1119.mahjongcraft.flow.server.state.venue.CommitReceiptSink
import com.doublemoon1119.mahjongcraft.flow.server.state.venue.ImmediateVenueWrite
import com.doublemoon1119.mahjongcraft.flow.server.state.venue.RawAuthoritativeWrite
import com.doublemoon1119.mahjongcraft.flow.server.state.venue.TransactionVersions
import com.doublemoon1119.mahjongcraft.flow.server.state.venue.UnavailableVenueWriteScope
import com.doublemoon1119.mahjongcraft.flow.server.state.venue.VenueAvailability
import com.doublemoon1119.mahjongcraft.flow.server.state.venue.VenueCommitReceipt
import com.doublemoon1119.mahjongcraft.flow.server.state.venue.VenueGameVersion
import com.doublemoon1119.mahjongcraft.flow.server.state.venue.VenueUnavailableException
import com.doublemoon1119.mahjongcraft.flow.server.state.venue.VenueWriteAccess
import com.doublemoon1119.mahjongcraft.flow.server.state.venue.VenueWriteKind
import com.doublemoon1119.mahjongcraft.flow.server.state.venue.VenueWriteLease
import com.doublemoon1119.mahjongcraft.flow.server.state.venue.VenueWritePhase
import com.doublemoon1119.mahjongcraft.flow.server.state.venue.VenueWriteProof
import com.doublemoon1119.mahjongcraft.flow.server.state.venue.VenueWriteSequenceClosedException
import com.doublemoon1119.mahjongcraft.flow.server.state.venue.VersionedGame
import com.doublemoon1119.mahjongcraft.flow.server.state.venue.allowingUnavailableVenue
import com.doublemoon1119.mahjongcraft.logic.table.TableState
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlin.concurrent.atomics.AtomicReference
import kotlin.concurrent.atomics.ExperimentalAtomicApi
import kotlin.time.Clock
import kotlin.time.Duration
import kotlin.time.TimeSource
import kotlin.uuid.Uuid

/**
 * 以同一把互斥鎖管理 Room 與 Game 的共用狀態儲存。
 *
 * - 所有變更都透過 [update] 提交，Room → Game 等跨集合操作能在單次交易內完成。
 * - 變更後的狀態同時發布到 [state]，供需要在狀態改變時反應的服務訂閱。
 * - 存檔發布與私有狀態的指派都在場地寫入租約的發布許可內；[state] 與 [published] 在許可結束之後才發出。
 * - 執行階段結束時先撤銷租約（[revokeWrites]），再關閉存檔目標（[closeSaveTarget]）與退休（[retire]），之後的寫入以
 *   [AuthoritativeRuntimeEndedException] 失敗。
 *
 * @param historyRecordingEnabled 建立時的新場記錄預設。正式政策由伺服器組合入口套用，與儲存連線無關。
 * @property historyClock 產生歷史事件 UTC 時間戳的時鐘。事件順序仍由序號決定。
 * @property maxPendingHistoryEvents 待寫佇列的容量上限。超出時只保留序號缺口，不阻塞對局。
 * @property historyRecordingObserver 接收每次交易記錄歷史事件的耗時與事件數，null 時不量測。
 * @property tilePresentationResolver 解算每筆交易提交後的牌張呈現，null 時牌譜不含牌張呈現。
 * @property failureReporter 接收交易中已隔離的牌譜記錄與提交通知失敗。
 * @property failurePolicy 判斷提交通知接收者丟出的失敗能否隔離。不可隔離的失敗在交易提交後原樣往外傳。
 * @property enforcesVenueWriteProofs 是否要求改變對局或房間的交易帶涵蓋這些場地的寫入證明，見 [AuthoritativeStateUpdate.writeProof]。
 *   要求時，整份 [load] 只能在場地寫入初始化期間，或關閉並排空之後。正式執行階段一律要求；不要求只給直接改寫狀態的測試治具。
 * @param startsInitializing 場地寫入是否從初始化階段開始：只有 [initializeVenueWrites] 區塊內能取得場地，[openVenueWrites] 之後才接受一般寫入。
 */
@OptIn(ExperimentalAtomicApi::class)
class AuthoritativeStateStore(
    historyRecordingEnabled: Boolean = false,
    private val historyClock: Clock = Clock.System,
    val maxPendingHistoryEvents: Int = 256,
    private val historyRecordingObserver: HistoryRecordingObserver? = null,
    private val tilePresentationResolver: HistoryTilePresentationResolver? = null,
    private val failureReporter: AuthoritativeStateFailureReporter = AuthoritativeStateFailureReporter.NONE,
    private val failurePolicy: ExtensionFailurePolicy = ExtensionFailurePolicy.Default,
    private val enforcesVenueWriteProofs: Boolean = false,
    startsInitializing: Boolean = false,
) {
    /** 這個執行階段的場地寫入租約。 */
    internal val writeLease: VenueWriteLease = VenueWriteLease()

    /** 這個執行階段取得場地寫入的入口。寫入對局或房間的流程都經它取得證明。 */
    internal val venueWrites: VenueWriteAccess = VenueWriteAccess(writeLease, if (startsInitializing) VenueWritePhase.INITIALIZING else VenueWritePhase.OPEN)

    /**
     * 以初始化憑證執行 [block]：載入與載入後的還原在這裡進行，區塊內（包括子協程）在初始化階段也能取得場地。
     *
     * @param T 結果型別。
     * @param block 初始化工作。
     * @return [block] 的結果。
     * @throws IllegalStateException 場地寫入不在初始化階段。
     */
    suspend fun <T> initializeVenueWrites(block: suspend () -> T): T = venueWrites.initialize(block)

    /**
     * 結束初始化，開始接受一般場地寫入；初始化期間排隊的寫入依登記順序取得。
     *
     * @throws IllegalStateException 場地寫入不在初始化階段。
     */
    fun openVenueWrites() {
        venueWrites.open()
    }

    /** 停止接受新的場地寫入，排隊中尚未取得的寫入失敗；持有中的寫入照常完成。可重複呼叫。 */
    fun closeVenueWrites() {
        venueWrites.close()
    }

    /** 同 [closeVenueWrites]，並放棄等待持有中的寫入：之後 [venueWritesClosedAndDrained] 不再為 true。可重複呼叫。 */
    fun abortVenueWrites() {
        venueWrites.abort()
    }

    /** 場地寫入已關閉（不是中止），而且沒有持有中或排隊中的寫入。停止流程據此決定能不能清除衍生的 session 狀態。 */
    val venueWritesClosedAndDrained: Boolean
        get() = venueWrites.isClosedAndDrained

    /**
     * 等待關閉後所有持有中的場地寫入結束。
     *
     * @param timeout 最長等待時間。
     * @return 全部結束時為 true，逾時為 false。
     * @throws IllegalStateException 場地寫入仍在初始化或開放中，或目前的協程持有場地寫入。
     */
    suspend fun awaitVenueWritesDrained(timeout: Duration): Boolean = venueWrites.awaitDrained(timeout)

    /**
     * 持有 [venueId] 的寫入執行 [block]，直接寫入對局或房間的流程用它取得證明，交給 [update] 的 `held`。
     *
     * - 區塊只包條件讀取、交易與同步排入；交易之後的清理、通知與會再寫入的處理在返回之後進行。
     * - 證明只在 [block] 的協程中、執行期間可用；目前協程已持有 [venueId] 時立即失敗。
     *
     * @param T 結果型別。
     * @param venueId 要寫入的場地。
     * @param block 持有寫入時執行的動作。
     * @return [block] 的結果。
     */
    @RawAuthoritativeWrite
    suspend fun <T> writeVenue(venueId: Uuid, block: suspend (VenueWriteProof) -> T): T = venueWrites.write(venueId, block)

    /**
     * 不等待地持有 [venueId] 的寫入執行 [block]，例如在伺服器主執行緒上重建場地的呈現：持有期間沒有其他寫入，也沒有其他寫入
     * 排入的呈現。
     *
     * @param T 結果型別。
     * @param venueId 場地。
     * @param block 持有寫入時執行的動作。
     * @return [block] 的結果。場地正被持有、已有登記的等待者、仍在初始化或寫入入口已關閉時為 null，不執行 [block]。
     */
    @RawAuthoritativeWrite
    suspend fun <T : Any> tryWriteVenue(venueId: Uuid, block: suspend (VenueWriteProof) -> T): T? = (venueWrites.tryWrite(venueId, block) as? ImmediateVenueWrite.Acquired)?.value

    /**
     * 不等待地持有 [venueId] 的寫入執行 [block]，例如在伺服器主執行緒上重建場地的呈現：持有期間沒有其他寫入，也沒有其他寫入
     * 排入的呈現。[block] 拿不到寫入證明，不能在持有內寫入權威狀態，見 [tryWriteVenue]。
     *
     * @param T 結果型別。
     * @param venueId 場地。
     * @param block 持有寫入時執行的動作。
     * @return [block] 的結果。場地正被持有、已有登記的等待者、仍在初始化或寫入入口已關閉時為 null，不執行 [block]。
     */
    suspend fun <T : Any> tryHoldVenue(venueId: Uuid, block: suspend () -> T): T? = tryWriteVenue(venueId) { block() }

    /**
     * 同 [writeVenue]；[immediate] 為 true 時不等待：場地正被持有或已有登記的等待者時立即拒絕，不執行 [block]。
     *
     * @param T 結果型別。
     * @param venueId 要寫入的場地。
     * @param immediate 是否只允許立即取得。
     * @param block 持有寫入時執行的動作。
     * @return [block] 的結果。
     * @throws AuthoritativeStateBusyException [immediate] 為 true 且場地忙碌時。
     * @throws VenueWriteSequenceClosedException 寫入入口已關閉時。
     */
    internal suspend fun <T> writeVenueFor(venueId: Uuid, immediate: Boolean, block: suspend (VenueWriteProof) -> T): T {
        if (!immediate) return venueWrites.write(venueId, block)
        return when (val attempt = venueWrites.tryWrite(venueId, block)) {
            is ImmediateVenueWrite.Acquired -> attempt.value
            ImmediateVenueWrite.Contended -> throw AuthoritativeStateBusyException()
            ImmediateVenueWrite.Closed -> throw VenueWriteSequenceClosedException()
        }
    }

    init {
        require(maxPendingHistoryEvents >= 0) { "Pending history capacity must not be negative" }
    }

    /** 目前新場資格政策。變更及權威交易皆由同一 mutex 排序。 */
    @Volatile private var recordingPolicy = HistoryRecordingPolicy(enabled = historyRecordingEnabled)

    /** 歷史儲存端目前是否可接受新的事件。 */
    @Volatile var isHistoryStorageAvailable: Boolean = true
        private set

    /** 目前 session 的權威資料是否可用。執行階段已退休（[retire]）時為 false，寫入拋出 [AuthoritativeRuntimeEndedException]，不會恢復。 */
    val isAvailable: Boolean
        get() = !retired

    /** 是否已退休，見 [retire]。退休不能撤回。 */
    @Volatile private var retired: Boolean = false

    /** 目前是否記錄歷史事件。 */
    val isHistoryRecordingEnabled: Boolean get() = recordingPolicy.enabled

    /** 保護狀態與 dirty flag 的交易鎖。 */
    private val mutex = Mutex()

    /** 寫入端的目前狀態。只在鎖內讀寫，只在發布許可內指派，見 [publishInPermit]。 */
    private var liveState = AuthoritativeStateSnapshot()

    /**
     * 對外發布的來源，[state] 與 [published] 都由它投影。發布端在鎖內、發布許可之後以參照比較交換，只有 [retire] 在鎖外寫入。
     */
    private val publication = MutableStateFlow<AuthoritativePublication>(
        value = AuthoritativePublication.Live(PublishedAuthoritativeState(loadGeneration = 0L, snapshot = liveState, arrivalSequences = emptyMap())),
    )

    /**
     * 目前狀態，並在每次實際變更後發出新值。退休之後為空狀態。分開讀 [state] 與 [published] 可能跨過一次發布，需要一致的配對時讀 [published]。
     *
     * 訂閱者取得的是已提交的狀態。發出時機在 [update] 的交易內、發布許可之後，因此不會觀察到中間狀態。
     */
    val state: StateFlow<AuthoritativeStateSnapshot> = ProjectedStateFlow(publication) { it.publishedState().snapshot }

    /**
     * 目前狀態與它所屬的載入代數，並在每次實際變更或載入後發出新值。
     *
     * 與 [state] 在同一個寫入點替換，讀一次就得到一致的配對。依權威狀態對外送出內容、需要判斷計算後是否發生過載入替換的一方使用這個值。
     */
    val published: StateFlow<PublishedAuthoritativeState> = ProjectedStateFlow(publication) { it.publishedState() }

    /** 離開場地的場次的接收者，依登記順序，見 [addDepartedMatchListener]。整份以原子方式替換。 */
    private val departedMatchListeners = AtomicReference(emptyList<DepartedMatchListener>())

    /** 已提交事實的接收者。同一交易的提交與釋放通知使用同一個接收者快照。 */
    @Volatile private var committedFactsListener: CommittedFactsListener = CommittedFactsListener.NONE

    /** store 生命週期內下一筆含有效事實交易的通知序號。 */
    private var nextCommittedFactsSequence: Long = 1L

    /** 下一次對局出現或共同內容的來源變動時指定的版本。整個 store 共用，只會遞增。 */
    private var nextGameRevision: Long = 1L

    /** 這個 store 配發的 [VenueGameVersion] 的身分，與其他 store 配發的版本區分。 */
    private val versionOwner = Any()

    /** 目前的載入代數。每次 [load] 加一，之前配發的版本全部不再相等。只在鎖內寫入。 */
    private var versionEpoch: Long = 0L

    /** 下一個配發給場地的版本序號。整個 store 共用，只會遞增。只在鎖內讀寫。 */
    private var nextVenueVersion: Long = 1L

    /** 這一代中對局改變過的場地與目前的版本序號。從未改變過的場地為 0。只在鎖內讀寫。 */
    private val venueVersions = mutableMapOf<Uuid, Long>()

    /** 這一代已離開權威狀態的場次，見 [checkMatchArrivals]。只在採用新狀態時登記，[load] 清空。只在鎖內讀寫。 */
    private val retiredMatchIds = mutableSetOf<Uuid>()

    /** 每個場地目前對局的場次與到場序號，見 [PublishedAuthoritativeState.arrivalSequences]。只在鎖內讀寫。 */
    private var matchArrivals: Map<Uuid, MatchArrival> = emptyMap()

    /** 下一個配發的到場序號。整個 store 共用，只會遞增。只在鎖內讀寫。 */
    private var nextArrivalSequence: Long = 1L

    /** 終局事實的接收者。同一次提交的擷取與喚醒使用同一個接收者快照。 */
    @Volatile private var matchResultFactSink: MatchResultFactSink = MatchResultFactSink.NONE

    /** 下一筆終局事實的序號。store 生命週期內遞增，[load] 不重設。只在鎖內讀寫。 */
    private var nextMatchResultSequence: Long = 1L

    /** 尚未確認的終局事實。 */
    private val matchResultInbox = MatchResultInbox()

    /**
     * 目前在權威狀態中、已經有過終局結果的場次。不論有沒有設定接收者都維護，同一場在這一代至多登記一筆事實，即使結果被清掉
     * 又寫回。場次離開權威狀態後不能再出現（見 [checkMatchArrivals]），所以一併移除。[load] 以讀到的狀態重建。只在鎖內讀寫。
     */
    private val matchResultsSeen = mutableSetOf<Uuid>()

    /** 目前狀態的內部存取捷徑。退休之後為空狀態。指派見 [publishInPermit]。 */
    private val currentState: AuthoritativeStateSnapshot
        get() = if (retired) RETIRED_PUBLISHED_STATE.snapshot else liveState

    /**
     * 一次採用預先算好的版本、到場序號與下一個配發值。在發布許可之前計算，許可內才以 [apply] 寫回，被拒絕的寫入不消耗任何序號。
     *
     * @property snapshot 帶有對局版本的狀態。
     * @property arrivals 採用後每個場地的場次與到場序號。
     * @property venueVersions 對局改變的場地與它們的新版本。
     * @property nextGameRevision 採用後的下一個對局版本。
     * @property nextArrivalSequence 採用後的下一個到場序號。
     * @property nextVenueVersion 採用後的下一個場地版本序號。
     */
    private class StagedAdoption(
        val snapshot: AuthoritativeStateSnapshot,
        val arrivals: Map<Uuid, MatchArrival>,
        val venueVersions: Map<Uuid, Long>,
        val nextGameRevision: Long,
        val nextArrivalSequence: Long,
        val nextVenueVersion: Long,
    )

    /**
     * 預先算好採用 [next] 時的版本與序號，不改變任何欄位。
     *
     * 對局新出現，或 [hasSamePublicContent] 判斷共同內容的來源改變時取得新的對局版本，其餘沿用原本的版本。判斷看的是共同內容的來源，
     * 不是裁切後的結果，因此偏保守；只改不屬於這些來源的資料（例如尚未收齊的規則選擇）時版本不變，其他觀察者不會從版本推測出別人做了什麼。
     *
     * @param previous 目前的狀態。
     * @param next 即將採用的狀態。
     * @param currentArrivals 沿用到場序號的依據；載入時為空。
     * @return 預先算好的採用內容。
     */
    private fun stage(previous: AuthoritativeStateSnapshot, next: AuthoritativeStateSnapshot, currentArrivals: Map<Uuid, MatchArrival>): StagedAdoption {
        var revision = nextGameRevision
        val revisions = next.games.mapValues { (id, game) ->
            val before = previous.games[id]
            previous.gameRevisions[id]?.takeIf { before != null && before.hasSamePublicContent(game) } ?: revision++
        }
        var arrival = nextArrivalSequence
        val arrivals = next.games.mapValues { (venueId, game) ->
            currentArrivals[venueId]?.takeIf { it.matchId == game.matchId } ?: MatchArrival(matchId = game.matchId, sequence = arrival++)
        }
        var version = nextVenueVersion
        val versions = changedVenues(previous, next).associateWith { version++ }
        return StagedAdoption(
            snapshot = if (revisions == next.gameRevisions) next else next.copy(gameRevisions = revisions),
            arrivals = arrivals,
            venueVersions = versions,
            nextGameRevision = revision,
            nextArrivalSequence = arrival,
            nextVenueVersion = version,
        )
    }

    /**
     * 寫回 [staged]：私有狀態、到場序號、場地版本與下一個配發值。只在發布許可內呼叫。
     *
     * @param staged 預先算好的採用內容。
     */
    private fun apply(staged: StagedAdoption) {
        liveState = staged.snapshot
        matchArrivals = staged.arrivals
        venueVersions.putAll(staged.venueVersions)
        nextGameRevision = staged.nextGameRevision
        nextArrivalSequence = staged.nextArrivalSequence
        nextVenueVersion = staged.nextVenueVersion
    }

    /**
     * 在發布許可內採用新狀態，許可之後更新 [state] 與 [published]。
     *
     * - 許可之前不改變任何可見的東西：發布已退休或租約已撤銷時拋出 [AuthoritativeRuntimeEndedException]。
     * - 許可內只做兩件不掛起、不呼叫任意回呼的事：[prepared] 的發布，以及 [apply] 的私有指派。存檔容器已凍結時不指派，
     *   回傳 [AuthoritativeSavePublication.FROZEN]，由呼叫端在許可之外回報並拒絕寫入。
     * - 許可之後以參照比較交換發布來源：期間已退休時交換失敗，不覆蓋退休。
     *
     * @param published 採用後對外的狀態與載入代數。
     * @param prepared 已準備好的存檔內容。沒有存檔目標或準備失敗時為 null。
     * @param apply 指派私有狀態。
     * @return 存檔發布的結果。沒有存檔內容時為 null；[AuthoritativeSavePublication.FROZEN] 時沒有指派也沒有發出。
     */
    private inline fun publishInPermit(
        published: PublishedAuthoritativeState,
        prepared: PreparedAuthoritativeSave?,
        apply: () -> Unit,
    ): AuthoritativeSavePublication? {
        val expected = publication.value as? AuthoritativePublication.Live ?: throw AuthoritativeRuntimeEndedException()
        if (!writeLease.tryBeginPublish()) throw AuthoritativeRuntimeEndedException()
        val saved = try {
            val saved = prepared?.publish()
            if (saved != AuthoritativeSavePublication.FROZEN) apply()
            saved
        } finally {
            writeLease.endPublish()
        }
        if (saved != AuthoritativeSavePublication.FROZEN) publication.compareAndSet(expected, AuthoritativePublication.Live(published))
        return saved
    }

    /**
     * 確認可以寫入。
     *
     * @throws AuthoritativeRuntimeEndedException 已退休或租約已撤銷。
     */
    private fun checkWritable() {
        if (retired || writeLease.isRevoked) throw AuthoritativeRuntimeEndedException()
    }

    /**
     * 找出兩個狀態之間對局改變的場地，包括對局出現與移除。
     *
     * @param previous 原本的狀態。
     * @param next 新的狀態。
     * @return 對局改變的場地。
     */
    private fun changedVenues(previous: AuthoritativeStateSnapshot, next: AuthoritativeStateSnapshot): Set<Uuid> = (previous.games.keys + next.games.keys).filterTo(mutableSetOf()) { venueId -> previous.games[venueId] != next.games[venueId] }

    /**
     * 目前交易的發行者。只在交易的 block 內呼叫，例如記下中止提交時的發行者。
     *
     * @return 這個 store 與目前的載入代數。
     */
    internal fun originInTransaction(): MatchOrigin = MatchOrigin(owner = versionOwner, loadGeneration = versionEpoch)

    /**
     * 目前載入的發行者。等候進行中的交易或載入結束後讀取。
     *
     * @return 這個 store 與目前的載入代數。
     */
    suspend fun currentOrigin(): MatchOrigin = mutex.withLock { originInTransaction() }

    /**
     * 讀一次目前的 [published]，只在它出自 [origin] 記下的發行者（這個 store、同一次載入）時回傳。
     *
     * @param origin 交易提交時記下的發行者。
     * @return 目前的發布狀態；[origin] 屬於別的 store 或之後已重新載入時為 null。
     */
    fun publishedFrom(origin: MatchOrigin): PublishedAuthoritativeState? = published.value.takeIf { origin.owner === versionOwner && origin.loadGeneration == it.loadGeneration }

    /**
     * 場地目前的版本。只在鎖內呼叫。
     *
     * @param venueId 場地。
     * @return 版本。
     */
    private fun versionOf(venueId: Uuid): VenueGameVersion = VenueGameVersion(
        store = versionOwner,
        epoch = versionEpoch,
        venueId = venueId,
        value = venueVersions[venueId] ?: 0L,
    )

    /**
     * 判斷兩個對局狀態給所有觀察者的共同內容的來源是否相同。
     *
     * 來源包含：
     * - 場次（[Game.matchId]）。
     * - 桌況（[Game.tableState]，以實例比較），觀察者看到的牌面由它裁切。
     * - AI 操控的玩家（[Game.aiPlayerIds]）。
     * - 對局設定（[Game.flowConfig]），其中的旁觀政策會改變裁切結果。
     * - 本局結算摘要（[Game.roundCompletion]）與整場是否結束（[Game.isMatchOver]），兩者決定手牌分析是否還能提供。
     *
     * @param other 要比較的對局狀態。
     * @return 來源都相同時為 true。
     */
    private fun Game.hasSamePublicContent(other: Game): Boolean = this === other ||
        (
            matchId == other.matchId &&
                tableState === other.tableState &&
                aiPlayerIds == other.aiPlayerIds &&
                flowConfig == other.flowConfig &&
                roundCompletion == other.roundCompletion &&
                isMatchOver == other.isMatchOver
            )

    /** 目前狀態是否包含尚未由平台保存的變更。 */
    private var dirty = false

    /** 存檔目標。[installSaveTarget] 安裝，[closeSaveTarget] 關閉後不能再安裝。 */
    private val saveTargetSlot = AtomicReference<SaveTargetSlot>(SaveTargetSlot.Empty)

    /** 取得目前完整狀態的不可變快照。 */
    suspend fun snapshot(): AuthoritativeStateSnapshot = mutex.withLock { currentState }

    /** 取得指定 Room。純讀取不會改變 dirty 狀態。 */
    suspend fun getRoom(id: Uuid): Room? = mutex.withLock { currentState.rooms[id] }

    /** 取得指定 Game。純讀取不會改變 dirty 狀態。 */
    suspend fun getGame(id: Uuid): Game? = mutex.withLock { currentState.games[id] }

    /**
     * 在同一刻讀出場地的對局與它的版本。純讀取不會改變 dirty 狀態。
     *
     * @param venueId 場地。
     * @return 對局與版本。沒有對局時對局為 null，仍有版本。
     */
    internal suspend fun getGameVersioned(venueId: Uuid): VersionedGame = mutex.withLock { VersionedGame(currentState.games[venueId], versionOf(venueId)) }

    /** 目前是否存在尚未保存的狀態變更。 */
    suspend fun isDirty(): Boolean = mutex.withLock { dirty }

    /** 平台完成保存後清除 dirty flag。 */
    suspend fun markClean() = mutex.withLock { dirty = false }

    /**
     * 安裝這個執行階段的存檔目標。目前狀態有尚未保存的變更（例如開檔還原的調整）時，先在發布許可內交給它。
     *
     * 準備在許可之外；發布成功後才讓之後的交易看到這個目標。之後每次採用新狀態都先交給它，見 [update]。
     *
     * @param target 存檔目標。
     * @throws IllegalStateException 已經安裝過。
     * @throws AuthoritativeRuntimeEndedException 租約已撤銷、目標已關閉或容器已凍結；目標沒有安裝。
     */
    suspend fun installSaveTarget(target: AuthoritativeStateSaveTarget) = mutex.withLock {
        val slot = saveTargetSlot.load()
        if (slot == SaveTargetSlot.Closed) throw AuthoritativeRuntimeEndedException()
        check(slot === SaveTargetSlot.Empty) { "A save target is already installed" }
        val prepared = if (dirty) target.prepare(currentState) else null
        if (!writeLease.tryBeginPublish()) throw AuthoritativeRuntimeEndedException()
        try {
            if (prepared != null && prepared.publish() != AuthoritativeSavePublication.PUBLISHED) throw AuthoritativeRuntimeEndedException()
            if (!saveTargetSlot.compareAndSet(SaveTargetSlot.Empty, SaveTargetSlot.Installed(target))) throw AuthoritativeRuntimeEndedException()
        } finally {
            writeLease.endPublish()
        }
    }

    /** 關閉存檔目標，之後的交易不再交出存檔，也不能再安裝。不取交易鎖，可在任何執行緒呼叫；可重複呼叫。 */
    fun closeSaveTarget() {
        saveTargetSlot.exchange(SaveTargetSlot.Closed)
    }

    /**
     * 在發布許可內執行 [block]，例如不經交易採用處、直接寫入存檔容器的發布。[block] 不得掛起或呼叫 store。
     *
     * @param T 結果型別。
     * @param block 許可內的發布。
     * @return [block] 的結果；租約已撤銷時為 null，不執行 [block]。
     */
    fun <T> withinPublishPermit(block: () -> T): T? {
        if (!writeLease.tryBeginPublish()) return null
        try {
            return block()
        } finally {
            writeLease.endPublish()
        }
    }

    /**
     * 撤銷這個執行階段的寫入租約，並有上限地等待進行中的發布許可結束。之後採用、載入與存檔發布一律以
     * [AuthoritativeRuntimeEndedException] 失敗。不取交易鎖：卡在候選計算中的交易不會擋住撤銷。可重複呼叫。
     *
     * @param timeout 最長等待時間，以呼叫端協程情境的時間計算；停機以真實時間的派送器呼叫。
     * @return 進行中的許可都已結束時為 true。逾時為 false：之後醒來的持有者可能仍完成它已開始的發布，存檔可能遺失，由呼叫端回報。
     */
    suspend fun revokeWrites(timeout: Duration): Boolean = writeLease.revoke(timeout)

    /**
     * 撤銷寫入租約但不等待：之後不再發出發布許可，採用、載入與存檔發布以 [AuthoritativeRuntimeEndedException] 失敗；已在許可內的
     * 發布照常完成。不發出狀態、不取任何鎖，可在任何執行緒呼叫，可重複呼叫。
     */
    fun revokeWritesWithoutWaiting() {
        writeLease.beginRevoke()
    }

    /**
     * 退休這個執行階段：撤銷租約（不等待），之後讀到空狀態、[isAvailable] 為 false，[state] 與 [published] 換成空狀態且不再發布。
     *
     * 不取任何鎖，也不等待已經在執行的訂閱者；退休勝過之後任何發布。退休本身的發出可能在呼叫端的執行緒上直接恢復
     * 不需派送的訂閱者，所以伺服器執行緒上的訂閱者應從別的執行緒退休，讓它們的恢復經派送進行。
     * 可重複呼叫。
     */
    fun retire() {
        writeLease.beginRevoke()
        retired = true
        publication.value = AuthoritativePublication.Retired
    }

    /**
     * 登記已提交事實的接收者，取代先前登記的接收者。
     *
     * 接收者在提交後於鎖內收到事實，解鎖後收到釋放通知。store 只保留最新登記的接收者，不補發先前交易。若交易已經
     * 捕捉到舊接收者，該交易的 [CommittedFactsListener.onReleased] 仍會交給同一個接收者。
     *
     * @param listener 接收者。傳入 [CommittedFactsListener.NONE] 即可停止接收。
     */
    fun setCommittedFactsListener(listener: CommittedFactsListener) {
        committedFactsListener = listener
    }

    /**
     * 加入離開場地的場次的接收者，排在先前登記的接收者之後。不補發先前的交易。
     *
     * @param listener 接收者。
     */
    fun addDepartedMatchListener(listener: DepartedMatchListener) {
        while (true) {
            val current = departedMatchListeners.load()
            if (departedMatchListeners.compareAndSet(current, current + listener)) return
        }
    }

    /**
     * 設定終局事實的接收者，取代先前設定的接收者。
     *
     * 設定了接收者（不是 [MatchResultFactSink.NONE]）時，一場對局第一次以帶有終局結果的狀態提交，就登記一筆
     * [MatchResultFact]：
     * - 對局以新的場次出現時已有結果，或同一場的結果從 null 變成有值，都算第一次。
     * - 同一場在同一個載入代數內至多一筆：結果被清掉又寫回、或沒有接收者時已經有過結果，都不再登記。
     * - 採用之前在交易鎖內呼叫 [MatchResultFactSink.capture]，採用之後、[AuthoritativeStateUpdate.afterAdopted] 之前把完整的
     *   事實加入收件匣，鎖釋放後呼叫 [MatchResultFactSink.available]。新狀態沒有被採用時不登記。
     * - 同一個載入代數內，任何露出同一場地較晚一場的發布都在較早一場的事實登記之後；在那之後、下一次 [load] 清空收件匣
     *   之前讀收件匣，一定看得到它（已確認的除外）。
     * - [load] 不經過提交，讀到的已結束對局不登記，並清空收件匣。
     *
     * @param sink 接收者。傳入 [MatchResultFactSink.NONE] 即停止登記，已登記的事實保留。
     */
    fun setMatchResultFactSink(sink: MatchResultFactSink) {
        matchResultFactSink = sink
    }

    /** 場地能不能接受寫入，見 [setVenueAvailability]。 */
    @Volatile private var venueAvailability: VenueAvailability = VenueAvailability.ALWAYS

    /**
     * 設定判斷場地可不可用的來源，取代先前設定的來源。
     *
     * 交易改變了某個場地的房間或對局，而那個場地不可用時，除非交易標明 [AuthoritativeStateUpdate.unavailableVenueWrite]，
     * 或在 [allowingUnavailableVenue] 之內，整筆交易以 [VenueUnavailableException] 拒絕，不寫入任何變更，也不執行任何提交後通知。
     *
     * @param availability 來源。傳入 [VenueAvailability.ALWAYS] 即不再拒絕。
     */
    fun setVenueAvailability(availability: VenueAvailability) {
        venueAvailability = availability
    }

    /**
     * 取出待處理的終局事實：每個場地只取序號最小的一筆，場地輪流，取到的場地排到最後，前面的場地一直沒有確認也不會讓後面的
     * 場地取不到。不會移除事實。
     *
     * @param limit 最多取幾個場地，每個場地一筆。必須大於 0。
     * @return 事實。
     */
    fun pendingMatchResultFacts(limit: Int): List<MatchResultFact> = matchResultInbox.pending(limit)

    /**
     * @param venueId 場地。
     * @return 這個場地序號最小的未確認終局事實。沒有時為 null。
     */
    fun oldestPendingMatchResult(venueId: Uuid): MatchResultFact? = matchResultInbox.oldest(venueId)

    /**
     * @param venueId 場地。
     * @param matchId 場次。
     * @return 這一場的終局事實是否還沒確認。
     */
    fun hasPendingMatchResult(venueId: Uuid, matchId: Uuid): Boolean = matchResultInbox.has(venueId, matchId)

    /**
     * 確認一筆終局事實，只移除序號完全相同的那一筆。
     *
     * @param sequence 事實的序號。
     * @return 有移除時為 true。
     */
    fun acknowledgeMatchResult(sequence: Long): Boolean = matchResultInbox.acknowledge(sequence)

    /** @return 已登記的終局事實的最大序號。沒有登記過時為 0。 */
    fun matchResultWatermark(): Long = matchResultInbox.watermark()

    /**
     * 更新新場資格政策。關閉後不恢復已停止場次。
     *
     * 取得鎖之後、套用之前呼叫 [shouldApply]；回傳 `false` 時什麼都不改。呼叫端用它在等待鎖的期間情況改變時放棄這次套用。
     *
     * @param policy 新場資格政策。
     * @param shouldApply 在鎖內確認仍要套用。不得重入 store 或執行 I/O。
     * @return 有套用時為 `true`；[shouldApply] 回傳 `false` 時為 `false`。
     */
    suspend fun applyHistoryRecordingPolicy(
        policy: HistoryRecordingPolicy,
        shouldApply: () -> Boolean = { true },
    ): Boolean = committing { failures ->
        if (!shouldApply()) return@committing false
        var recording = restoreDecisions(currentState)
        if (!policy.enabled) {
            recording.transfersByMatchId.keys.forEach { id ->
                recording = stopTransfer(recording, id, HistoryRecordingDecision.STOPPED_CONFIG_DISABLED)
            }
            currentState.games.values.forEach { game ->
                if (!game.isMatchOver && recording.decisionsByMatchId[game.matchId] == HistoryRecordingDecision.RECORDING) {
                    recording = recording.recordMissing(game).copy(
                        decisionsByMatchId = recording.decisionsByMatchId + (game.matchId to HistoryRecordingDecision.STOPPED_CONFIG_DISABLED),
                    )
                }
            }
        }
        recordingPolicy = policy
        commit(nextState = currentState.copy(historyRecordingState = recording), failures = failures)
        true
    }

    /**
     * 更新歷史儲存端容量旗標。不可用期間仍保留權威交易，但不建立待寫事件。
     *
     * 取得鎖之後、任何變更之前呼叫 [shouldApply]；回傳 `false` 時什麼都不改。呼叫端用它確認發出要求的儲存端連線仍然有效，
     * 已結束的連線晚到的結果不會改到新連線的狀態。
     *
     * @param available 儲存端是否可接受新的歷史事件。
     * @param shouldApply 在鎖內確認仍要套用。不得重入 store 或執行 I/O。
     * @return 有套用時為 `true`；[shouldApply] 回傳 `false` 時為 `false`。
     */
    suspend fun applyHistoryStorageAvailability(
        available: Boolean,
        shouldApply: () -> Boolean = { true },
    ): Boolean = committing { failures ->
        if (!shouldApply()) return@committing false
        isHistoryStorageAvailable = available
        if (available) return@committing true
        var recording = restoreDecisions(currentState)
        recording.transfersByMatchId.keys.forEach { id ->
            recording = stopTransfer(recording, id, HistoryRecordingDecision.STOPPED_STORAGE_UNAVAILABLE)
        }
        currentState.games.values.forEach { game ->
            if (recording.decisionsByMatchId[game.matchId] == HistoryRecordingDecision.RECORDING) {
                recording = recording.recordMissing(game).copy(
                    decisionsByMatchId = recording.decisionsByMatchId +
                        (game.matchId to HistoryRecordingDecision.STOPPED_STORAGE_UNAVAILABLE),
                )
            }
        }
        commit(nextState = currentState.copy(historyRecordingState = recording), failures = failures)
        true
    }

    /**
     * 永久停止仍在記錄中的 [matchId]，保留缺口。對局被正常流程以外的方式修改（例如開發用指令）時使用。
     *
     * 該場不在權威狀態中或沒有在記錄時不做任何事。
     *
     * @param matchId 欲停止記錄的場次。
     */
    suspend fun stopHistoryRecording(matchId: Uuid): Unit = committing { failures ->
        val recording = restoreDecisions(currentState)
        val game = currentState.games.values.firstOrNull { it.matchId == matchId } ?: return@committing
        if (recording.decisionsByMatchId[matchId] != HistoryRecordingDecision.RECORDING) return@committing
        commit(
            failures = failures,
            nextState = currentState.copy(
                historyRecordingState = recording.recordMissing(game).copy(
                    decisionsByMatchId = recording.decisionsByMatchId + (matchId to HistoryRecordingDecision.STOPPED_EXTERNALLY_MODIFIED),
                ),
            ),
        )
    }

    /**
     * 確認儲存端已同步的紀錄診斷與場次 metadata，只移除同步之後沒有再變動的項目。
     *
     * 在鎖內以同一份確認前的狀態判定，兩類候選重疊時不會因為其中一類先移除而影響另一類：
     * - 仍有對局、待寫事件或進行中轉移的場次不移除。
     * - 決策候選：目前的記錄決策與 [synced] 相同（包含兩邊都沒有）時，移除決策。
     * - metadata 候選：下一序號、最早缺口、記錄決策與終點四項都與 [synced] 相同（包含兩邊都沒有）時，四項一起移除。
     *
     * 同步之後才出現的變動留在權威狀態，等下一次實際寫入儲存端前的同步再處理；儲存端拒絕寫入時照樣保留。
     *
     * @param synced 這次同步取樣、用來寫入儲存端與比對的權威紀錄狀態。
     * @param decisionIds 儲存端已接收診斷或完整封存，可以移除記錄決策的場次。
     * @param metadataIds 儲存端已確認，可以移除全部 metadata 的場次。
     * @param shouldApply 在鎖內、任何變更之前確認仍要套用；回傳 `false` 時什麼都不改。不得重入 store 或執行 I/O。
     */
    suspend fun acknowledgeSynchronizedHistory(
        synced: HistoryRecordingState,
        decisionIds: Set<Uuid>,
        metadataIds: Set<Uuid>,
        shouldApply: () -> Boolean = { true },
    ): Unit = committing { failures ->
        if (!shouldApply()) return@committing
        val recording = currentState.historyRecordingState
        val protected = buildSet {
            currentState.games.values.mapTo(this) { it.matchId }
            recording.pendingEvents.mapTo(this) { it.matchId }
            addAll(recording.transfersByMatchId.keys)
        }
        val removableDecisions = (decisionIds - protected).filterTo(mutableSetOf()) { id ->
            recording.decisionsByMatchId[id] == synced.decisionsByMatchId[id]
        }
        val removableMetadata = (metadataIds - protected).filterTo(mutableSetOf()) { id ->
            recording.nextSequenceByMatchId[id] == synced.nextSequenceByMatchId[id] &&
                recording.firstMissingSequenceByMatchId[id] == synced.firstMissingSequenceByMatchId[id] &&
                recording.decisionsByMatchId[id] == synced.decisionsByMatchId[id] &&
                recording.terminalByMatchId[id] == synced.terminalByMatchId[id]
        }
        val next = recording.copy(
            nextSequenceByMatchId = recording.nextSequenceByMatchId - removableMetadata,
            firstMissingSequenceByMatchId = recording.firstMissingSequenceByMatchId - removableMetadata,
            decisionsByMatchId = recording.decisionsByMatchId - removableDecisions - removableMetadata,
            terminalByMatchId = recording.terminalByMatchId - removableMetadata,
        )
        commit(nextState = currentState.copy(historyRecordingState = next), failures = failures)
    }

    /**
     * 確認儲存端已提交的清理收據，避免較舊待寫歷史重新建立已清理紀錄。
     *
     * 只丟棄收據涵蓋且已離開進行中集合的歷史事件。遊戲本身及其他場次不受影響。
     * 可接續的同 ID 對局保留既有待寫資料並停止新增，待真正終止後再確認。
     *
     * @param confirmations 由儲存 adapter 讀取已提交 tombstone 所建立的收據，不得由玩家輸入建立。
     * @param shouldApply 在鎖內、任何變更之前確認仍要套用；回傳 `false` 時什麼都不改。不得重入 store 或執行 I/O。
     */
    suspend fun acknowledgePrunedHistory(
        confirmations: Collection<HistoryPruningConfirmation>,
        shouldApply: () -> Boolean = { true },
    ): Unit = committing { failures ->
        if (!shouldApply()) return@committing
        val confirmed = confirmations.mapTo(mutableSetOf()) { it.matchId }
        if (confirmed.isEmpty()) return@committing
        val active = currentState.games.values.mapTo(mutableSetOf()) { it.matchId } + currentState.historyRecordingState.transfersByMatchId.keys
        val removable = confirmed - active
        val recording = currentState.historyRecordingState
        val decisions = (recording.decisionsByMatchId - removable).toMutableMap()
        (confirmed intersect active).forEach { decisions[it] = HistoryRecordingDecision.STOPPED_PRUNED }
        commit(
            failures = failures,
            nextState = currentState.copy(
                historyRecordingState = recording.copy(
                    pendingEvents = recording.pendingEvents.filterNot { it.matchId in removable },
                    nextSequenceByMatchId = recording.nextSequenceByMatchId - removable,
                    firstMissingSequenceByMatchId = recording.firstMissingSequenceByMatchId - removable,
                    decisionsByMatchId = decisions,
                    terminalByMatchId = recording.terminalByMatchId - removable,
                ),
            ),
        )
    }

    /**
     * 由現存序號辨識原有記錄。缺少開局證據的對局不從中途新增。
     *
     * @param snapshot 待補足每場判定的權威快照。
     * @return 帶固定資格的待寫歷史狀態。
     */
    private fun restoreDecisions(snapshot: AuthoritativeStateSnapshot): HistoryRecordingState {
        val recording = snapshot.historyRecordingState
        val decisions = recording.decisionsByMatchId.toMutableMap()
        snapshot.games.values.forEach { game ->
            if (game.matchId !in decisions) {
                decisions[game.matchId] = if (game.matchId in recording.nextSequenceByMatchId) {
                    HistoryRecordingDecision.RECORDING
                } else {
                    HistoryRecordingDecision.EXCLUDED_NO_OPENING
                }
            }
        }
        return recording.copy(decisionsByMatchId = decisions)
    }

    /**
     * 採用實際變更並依序通知。狀態沒有改變時什麼都不做。
     *
     * 在交易鎖內依序：
     * 1. 擷取終局事實的資料。
     * 2. 準備存檔內容，見 [prepareSave]。
     * 3. 在發布許可內把存檔交給存檔目標、採用新狀態，見 [publishInPermit]。
     * 4. 把離開場地的場次交給 [DepartedMatchListener]。
     * 5. 登記終局事實。
     * 6. 交給 [receiptSink] 每個對局改變的場地的回執。
     * 7. 標記待保存。
     * 8. 執行 [afterAdopted]。
     *
     * 每個通知的失敗依 [notifyCommitCallback] 處理，不會讓之後的通知被跳過。
     *
     * @param nextState 完成交易的不可變快照。
     * @param failures 收集提交後的嚴重錯誤。
     * @param afterAdopted 狀態實際改變時，在通知持久化之前執行，見 [AuthoritativeStateUpdate.afterAdopted]。
     * @param receiptSink 接收這筆交易回執的呼叫端。沒有時不產生回執。
     * @param exhaustedWallVenueIds 這筆交易記下牌山已摸完的場地，回執的種類為 [VenueWriteKind.EXHAUSTED_WALL]，見
     *   [AuthoritativeStateUpdate.exhaustedWallVenueIds]。
     * @return 採用的結果。狀態沒有改變時為 null。
     * @throws AuthoritativeRuntimeEndedException 租約已撤銷或存檔容器已凍結，沒有採用。
     */
    private fun commit(
        nextState: AuthoritativeStateSnapshot,
        failures: CommitFailureDeferral,
        afterAdopted: (() -> Unit)? = null,
        receiptSink: CommitReceiptSink? = null,
        exhaustedWallVenueIds: Set<Uuid> = emptySet(),
    ): Adoption? {
        val previous = currentState
        if (nextState == previous) return null
        val changed = changedVenues(previous, nextState)
        val beforeVersions = changed.associateWith(::versionOf)
        val sink = matchResultFactSink
        val captures = if (sink === MatchResultFactSink.NONE) emptyList() else captureMatchResults(sink, nextState, changed, failures)
        check(nextMatchResultSequence <= Long.MAX_VALUE - captures.size) { "Match result sequence exhausted" }
        checkWritable()
        val staged = stage(previous = previous, next = nextState, currentArrivals = matchArrivals)
        val published = PublishedAuthoritativeState(loadGeneration = versionEpoch, snapshot = staged.snapshot, arrivalSequences = staged.arrivals.mapValues { (_, arrival) -> arrival.sequence })
        val prepared = prepareSave(staged.snapshot, failures)
        when (publishInPermit(published, prepared) { apply(staged) }) {
            AuthoritativeSavePublication.FROZEN -> {
                notifyCommitCallback(failures, CommitCallback.SAVE_HAND_OFF) { throw IllegalStateException("The save container was frozen before this write; the write was not adopted") }
                throw AuthoritativeRuntimeEndedException()
            }
            AuthoritativeSavePublication.PUBLISHED_LATE ->
                notifyCommitCallback(failures, CommitCallback.SAVE_HAND_OFF) { throw IllegalStateException("The save hand-off may have missed the final world save") }
            AuthoritativeSavePublication.PUBLISHED, null -> Unit
        }
        val departed = departedMatchIds(previous, nextState)
        retiredMatchIds += departed
        if (departed.isNotEmpty()) {
            val departures = previous.games.values.filter { it.matchId in departed }.map { old ->
                DepartedMatch(venueId = old.id, matchId = old.matchId, venueHasGame = nextState.games[old.id] != null)
            }
            departedMatchListeners.load().forEach { listener -> notifyCommitCallback(failures, CommitCallback.DEPARTED_MATCHES) { listener.onDeparted(departures) } }
        }
        matchResultsSeen -= departed
        nextState.games.values.filter { it.matchResult != null }.mapTo(matchResultsSeen) { it.matchId }
        val facts = captures.map { (game, attachment) ->
            MatchResultFact(
                sequence = nextMatchResultSequence++,
                loadGeneration = versionEpoch,
                venueId = game.id,
                arrivalSequence = matchArrivals.getValue(game.id).sequence,
                result = checkNotNull(game.matchResult),
                attachment = attachment,
            )
        }
        matchResultInbox.append(facts)
        if (receiptSink != null) {
            changed.forEach { venueId ->
                val receipt = VenueCommitReceipt(
                    venueId = venueId,
                    before = previous.games[venueId],
                    after = staged.snapshot.games[venueId],
                    beforeVersion = beforeVersions.getValue(venueId),
                    afterVersion = versionOf(venueId),
                    kind = if (venueId in exhaustedWallVenueIds) VenueWriteKind.EXHAUSTED_WALL else VenueWriteKind.REGULAR,
                )
                notifyCommitCallback(failures, CommitCallback.RECEIPT) { receiptSink.onCommitted(receipt) }
            }
        }
        dirty = true
        if (afterAdopted != null) notifyCommitCallback(failures, CommitCallback.AFTER_ADOPTED, afterAdopted)
        return Adoption(matchResultSink = sink.takeIf { facts.isNotEmpty() })
    }

    /**
     * 為即將採用的狀態準備存檔內容。可隔離的失敗回報後照常採用、不交出存檔，狀態維持待保存，由之後成功的交接補上；
     * 其他失敗在採用之前往外丟。
     *
     * @param snapshot 即將採用的狀態。
     * @param failures 收集回報器本身不可隔離的失敗。
     * @return 準備好的存檔內容。沒有存檔目標或準備失敗時為 null。
     */
    private fun prepareSave(snapshot: AuthoritativeStateSnapshot, failures: CommitFailureDeferral): PreparedAuthoritativeSave? {
        val target = (saveTargetSlot.load() as? SaveTargetSlot.Installed)?.target ?: return null
        return try {
            target.prepare(snapshot)
        } catch (failure: Throwable) {
            if (!failurePolicy.isIsolatableInSynchronousCall(failure)) throw failure
            notifyCommitCallback(failures, CommitCallback.SAVE_HAND_OFF) { throw failure }
            null
        }
    }

    /**
     * 找出這次提交第一次帶有終局結果的場次（不在 [matchResultsSeen] 中），在採用之前擷取每一筆的資料。擷取丟錯時資料為 null，
     * 失敗依 [notifyCommitCallback] 處理：可以隔離的回報，其他依提交後失敗的規則延後丟出。
     *
     * @param sink 這次提交使用的接收者。
     * @param next 即將採用的狀態。
     * @param changed 對局改變的場地。
     * @param failures 收集提交後的嚴重錯誤。
     * @return 結束的對局與擷取的資料，依場地在 [next] 中的順序。
     */
    private fun captureMatchResults(
        sink: MatchResultFactSink,
        next: AuthoritativeStateSnapshot,
        changed: Set<Uuid>,
        failures: CommitFailureDeferral,
    ): List<Pair<Game, Any?>> = next.games.values
        .filter { game -> game.id in changed && game.matchResult != null && game.matchId !in matchResultsSeen }
        .map { game ->
            var attachment: Any? = null
            notifyCommitCallback(failures, CommitCallback.MATCH_RESULT_CAPTURE) { attachment = sink.capture(game.id, game) }
            game to attachment
        }

    /**
     * 執行會提交狀態的 [block]，讓提交後的嚴重錯誤在 [block] 完成後才丟出。
     *
     * - 協程情境中有 [CommitFailureDeferral] 時直接交給它，由呼叫端在收尾後丟出。
     * - 沒有時在這裡收集，[block] 結束後依 [CommitFailureDeferral.settle] 決定丟出的錯誤，規則與 [deferringCommitFailures] 相同，
     *   包含呼叫端已被取消時取消優先。
     * - [block] 正常結束且沒有收集到錯誤時照常回傳結果，即使呼叫端已被取消，取消也留給呼叫端下一次掛起時處理。
     *
     * @param T [block] 的結果型別。
     * @param block 取得收集容器後執行的工作，包含取得鎖與鎖釋放後的通知。
     * @return [block] 的結果。
     */
    private suspend inline fun <T> withCommitFailures(block: (CommitFailureDeferral) -> T): T {
        val outer = currentCoroutineContext()[CommitFailureDeferral]
        val local = if (outer == null) CommitFailureDeferral() else null
        val result = try {
            block(outer ?: checkNotNull(local))
        } catch (cancelled: CancellationException) {
            throw local?.attachTo(cancelled) ?: cancelled
        } catch (failure: Throwable) {
            local?.settle(primary = failure)
            throw failure
        }
        local?.settle()
        return result
    }

    /**
     * 取得交易鎖執行會提交狀態的 [block]，提交後的嚴重錯誤依 [withCommitFailures] 在鎖釋放後才丟出。
     *
     * @param T [block] 的結果型別。
     * @param block 在鎖內執行的工作。
     * @return [block] 的結果。
     */
    private suspend inline fun <T> committing(block: (CommitFailureDeferral) -> T): T = withCommitFailures { failures -> mutex.withLock { block(failures) } }

    /**
     * 僅確認資料庫已提交的事件 ID，保留同時新增的事件、下一序號與缺口。
     *
     * @param ids 已提交事件的場次與序號。
     * @param shouldApply 在鎖內、任何變更之前確認仍要套用；回傳 `false` 時什麼都不改。不得重入 store 或執行 I/O。
     * @return 實際移除的事件數。[shouldApply] 回傳 `false` 時為 0。
     */
    suspend fun acknowledgeHistoryEvents(ids: Set<Pair<Uuid, Long>>, shouldApply: () -> Boolean = { true }): Int = committing { failures ->
        if (!shouldApply()) return@committing 0
        if (ids.isEmpty()) return@committing 0
        val recording = currentState.historyRecordingState
        val remaining = recording.pendingEvents.filterNot { (it.matchId to it.sequence) in ids }
        val acknowledged = recording.pendingEvents.size - remaining.size
        if (acknowledged > 0) commit(nextState = currentState.copy(historyRecordingState = recording.copy(pendingEvents = remaining)), failures = failures)
        acknowledged
    }

    /**
     * 載入已保存的完整狀態。隔離來源不會重啟，未完成轉移固定為中止。
     *
     * 一般載入維持乾淨。轉移恢復產生的新終點標記為待保存，但不呼叫前一 session 的 callback。載入前配發的 [VenueGameVersion] 全部失效，即使載入的對局與原本相同。載入後開始新的一代，
     * 之前離開權威狀態的場次可以再出現。
     *
     * 執行期狀態（決策計時器、計時同步、離線暫停標記等）不在權威狀態內，載入不會清除它們，而且它們以場次識別，跨載入時無法分辨。
     * 呼叫端須依序：
     * - 停止舊 session 會寫入權威狀態或執行期狀態的工作（計時、自動推進、平台代摸與檢查）。
     * - 清除執行期狀態。
     * - 最後才載入。
     *
     * 否則舊工作可能把舊場的狀態套用到載入後的同一場、同一個決策。執行期運作中的載入（例如讀檔指令）另須先關閉並重建
     * 呈現端的執行期狀態（呈現佇列、表演識別碼、債務與實體登記），舊的呈現工作才不會寫進載入後的內容。
     *
     * 準備載入內容失敗時（例如恢復未完成轉移時拋錯）不改任何東西：原狀態、已配發的版本與已離開的場次都維持。
     *
     * 載入清空終局事實收件匣，讀到的對局重新指定到場序號，讀到的已結束對局不登記終局事實，見 [setMatchResultFactSink]。
     *
     * @param state 經 schema migration 與 DTO 驗證後的狀態。
     * @throws IllegalStateException 要求寫入證明，而場地寫入既不在初始化階段，也不是已關閉並排空。
     * @throws AuthoritativeRuntimeEndedException 租約已撤銷或已退休；不改任何東西。
     */
    @RawAuthoritativeWrite
    suspend fun load(state: AuthoritativeStateSnapshot) = mutex.withLock {
        if (enforcesVenueWriteProofs) {
            check(venueWrites.phase == VenueWritePhase.INITIALIZING || venueWrites.isClosedAndDrained) { "Authoritative state may only be loaded while initializing or after a drained close" }
        }
        var recording = state.historyRecordingState
        recording.transfersByMatchId.forEach { (id, transfer) ->
            recording = stopTransfer(recording, id, HistoryRecordingDecision.STOPPED_TRANSFER_INTERRUPTED).copy(
                terminalByMatchId = recording.terminalByMatchId + (id to HistoryRecordingTerminal(historyClock.now().toEpochMilliseconds(), false, transfer.venueId)),
            )
        }
        val loaded = state.copy(historyRecordingState = recording.copy(transfersByMatchId = emptyMap()))
        if (retired || writeLease.isRevoked) throw AuthoritativeRuntimeEndedException()
        val staged = stage(previous = currentState, next = loaded, currentArrivals = emptyMap())
        val epoch = versionEpoch + 1
        val seen = loaded.games.values.filter { it.matchResult != null }.mapTo(mutableSetOf()) { it.matchId }
        val published = PublishedAuthoritativeState(loadGeneration = epoch, snapshot = staged.snapshot, arrivalSequences = staged.arrivals.mapValues { (_, arrival) -> arrival.sequence })
        publishInPermit(published, prepared = null) {
            versionEpoch = epoch
            venueVersions.clear()
            retiredMatchIds.clear()
            matchResultInbox.clear()
            matchResultsSeen.clear()
            matchResultsSeen.addAll(seen)
            apply(staged)
            dirty = loaded != state
        }
    }

    /**
     * 為隔離的權威來源固定記錄資格，不將來源 Room 或 Game 加入目前狀態。
     *
     * @param game 已走正式開局流程的來源對局。
     * @param shouldApply 在鎖內、任何變更之前確認仍要套用；回傳 `false` 時什麼都不改。不得重入 store 或執行 I/O。
     * @return 是否建立可接收事件的轉移。[shouldApply] 回傳 `false` 時為 false。
     */
    suspend fun beginHistoryTransfer(game: Game, shouldApply: () -> Boolean = { true }): Boolean = committing { failures ->
        if (!shouldApply()) return@committing false
        val recording = currentState.historyRecordingState
        require(game.id !in currentState.games && game.id !in currentState.rooms) { "History transfer venue conflicts with a live venue" }
        require(game.matchId !in recording.nextSequenceByMatchId && game.matchId !in recording.decisionsByMatchId && game.matchId !in recording.transfersByMatchId) {
            "History transfer match already exists"
        }
        require(recording.transfersByMatchId.values.none { it.venueId == game.id }) { "History transfer venue already exists" }
        if (!isHistoryStorageAvailable || recordingPolicy.decide(game) != HistoryRecordingDecision.RECORDING) return@committing false
        commit(
            failures = failures,
            nextState = currentState.copy(
                historyRecordingState = recording.copy(
                    nextSequenceByMatchId = recording.nextSequenceByMatchId + (game.matchId to 1L),
                    decisionsByMatchId = recording.decisionsByMatchId + (game.matchId to HistoryRecordingDecision.RECORDING),
                    transfersByMatchId = recording.transfersByMatchId + (game.matchId to HistoryRecordingTransfer(game.id)),
                ),
            ),
        )
        true
    }

    /**
     * 接收完整交易批次並保留正常對局的待寫容量。滿載時不推進序號或產生缺口。
     *
     * @param matchId 已建立轉移的場次。
     * @param events 原始權威事件。最多 64 筆，且不得切斷來源交易。
     * @param shouldApply 在鎖內、任何變更之前確認仍要套用；回傳 `false` 時什麼都不改。不得重入 store 或執行 I/O。
     * @return 接收、等待容量或永久停止的結果。[shouldApply] 回傳 `false` 時為 [HistoryTransferResult.STOPPED]。
     */
    suspend fun appendHistoryTransfer(
        matchId: Uuid,
        events: List<HistoryOutboxEvent>,
        shouldApply: () -> Boolean = { true },
    ): HistoryTransferResult = committing { failures ->
        if (!shouldApply()) return@committing HistoryTransferResult.STOPPED
        require(events.isNotEmpty() && events.size <= MAX_TRANSFER_BATCH) { "History transfer batch size must be between 1 and 64" }
        val recording = currentState.historyRecordingState
        val transfer = recording.transfersByMatchId[matchId] ?: error("History transfer is not active")
        require(events.all { it.matchId == matchId && it.venueId == transfer.venueId }) { "History transfer event identity does not match" }
        if (recording.decisionsByMatchId[matchId] != HistoryRecordingDecision.RECORDING || !recordingPolicy.enabled || !isHistoryStorageAvailable) {
            return@committing HistoryTransferResult.STOPPED
        }
        if (events == transfer.lastAcceptedBatch) return@committing HistoryTransferResult.ACCEPTED
        val next = recording.nextSequenceByMatchId.getValue(matchId)
        require(events.first().sequence == next && events.zipWithNext().all { (a, b) -> a.sequence + 1 == b.sequence }) {
            "History transfer sequence is not contiguous"
        }
        require(events.first().transactionFirstSequence == next && events.all { it.transactionFirstSequence in next..it.sequence }) {
            "History transfer transaction boundary is invalid"
        }
        require(events.groupBy { it.transactionFirstSequence }.all { (first, transaction) -> transaction.first().sequence == first }) {
            "History transfer transaction is incomplete"
        }
        require(events.zipWithNext().all { (a, b) -> a.transactionFirstSequence <= b.transactionFirstSequence }) {
            "History transfer transactions are not ordered"
        }
        require(next != 1L || events.first().fact is HistoryFact.MatchStarted) { "History transfer must start with match opening" }
        require(events.last().sequence < Long.MAX_VALUE) { "History transfer sequence exhausted" }
        val transferCapacity = minOf(MAX_TRANSFER_BATCH * 2, maxPendingHistoryEvents / 2)
        if (recording.pendingEvents.size + events.size > transferCapacity) return@committing HistoryTransferResult.WAITING_FOR_CAPACITY
        commit(
            failures = failures,
            nextState = currentState.copy(
                historyRecordingState = recording.copy(
                    pendingEvents = recording.pendingEvents + events,
                    nextSequenceByMatchId = recording.nextSequenceByMatchId + (matchId to events.last().sequence + 1L),
                    transfersByMatchId = recording.transfersByMatchId + (
                        matchId to transfer.copy(
                            lastAcceptedBatch = events.toList(),
                            matchCompleted = transfer.matchCompleted || events.any { it.fact is HistoryFact.MatchCompleted },
                        )
                        ),
                ),
            ),
        )
        HistoryTransferResult.ACCEPTED
    }

    /**
     * 提交來源終點。完整場次須已接收 MatchCompleted 及 ReturnedToRoom。
     *
     * @param matchId 欲結束的隔離轉移。
     * @param terminal 來源的權威終點證據。正常完成時保留原時間戳。
     * @param shouldApply 在鎖內、任何變更之前確認仍要套用；回傳 `false` 時什麼都不改。不得重入 store 或執行 I/O。
     */
    suspend fun finishHistoryTransfer(
        matchId: Uuid,
        terminal: HistoryRecordingTerminal,
        shouldApply: () -> Boolean = { true },
    ): Unit = committing { failures ->
        if (!shouldApply()) return@committing
        val recording = currentState.historyRecordingState
        val transfer = recording.transfersByMatchId[matchId] ?: return@committing
        require(terminal.venueId == transfer.venueId) { "History transfer terminal venue does not match" }
        val completed = terminal.completed && recording.decisionsByMatchId[matchId] == HistoryRecordingDecision.RECORDING
        require(!completed || (transfer.matchCompleted && transfer.lastAcceptedBatch.lastOrNull()?.fact is HistoryFact.ReturnedToRoom)) {
            "History transfer cannot finish without complete match evidence"
        }
        val stopped = if (completed) recording else stopTransfer(recording, matchId, HistoryRecordingDecision.STOPPED_TRANSFER_INTERRUPTED)
        commit(
            failures = failures,
            nextState = currentState.copy(
                historyRecordingState = stopped.copy(
                    transfersByMatchId = stopped.transfersByMatchId - matchId,
                    terminalByMatchId = stopped.terminalByMatchId + (matchId to terminal.copy(completed = completed)),
                ),
            ),
        )
    }

    /**
     * 永久停止來源並保留第一個缺口，不覆蓋已確認的停止原因。
     *
     * @param recording 欲更新的歷史狀態。
     * @param matchId 欲停止的轉移。
     * @param decision 停止原因。
     * @return 帶缺口與固定原因的新狀態。
     */
    private fun stopTransfer(recording: HistoryRecordingState, matchId: Uuid, decision: HistoryRecordingDecision): HistoryRecordingState {
        if (recording.decisionsByMatchId[matchId] != HistoryRecordingDecision.RECORDING) return recording
        return recording.copy(
            decisionsByMatchId = recording.decisionsByMatchId + (matchId to decision),
            firstMissingSequenceByMatchId = recording.firstMissingSequenceByMatchId + (matchId to (recording.nextSequenceByMatchId[matchId] ?: 1L)),
        )
    }

    private companion object {
        /** 每次可接收的完整交易事件上限，避免隔離來源占滿共用待寫容量。 */
        const val MAX_TRANSFER_BATCH: Int = 64
    }

    /**
     * 場地目前對局的場次與到場序號。
     *
     * @property matchId 場次。
     * @property sequence 到場序號。
     */
    private data class MatchArrival(val matchId: Uuid, val sequence: Long)

    /**
     * 一次實際採用新狀態的結果。
     *
     * @property matchResultSink 這次提交登記了終局事實時，登記時使用的接收者，鎖釋放後喚醒它。沒有登記時為 null。
     */
    private class Adoption(val matchResultSink: MatchResultFactSink?)

    /**
     * 已捕捉的提交通知。用來確保提交與釋放通知使用同一 listener。
     *
     * @property sequence 這筆權威交易的單調遞增序號。
     * @property listener 交易提交時捕捉的 listener。
     * @property factsByVenue 交易中各場地的有效事實，順序與提交輸入一致。
     */
    private data class CommittedFactsNotification(
        val sequence: Long,
        val listener: CommittedFactsListener,
        val factsByVenue: List<CommittedGameFacts>,
    )

    /**
     * 以原子方式讀取並更新完整伺服器權威狀態。
     *
     * - 提交前依同一場地已提交的對局指定每個對局的 [Game.decisionRevision]，見 [assignGameIdentity]。
     *   [block] 帶來的決策修訂一律忽略，因此只改決策修訂的候選不會造成寫入。
     * - 同一次載入期間，場次不重用：已離開權威狀態的場次不能再出現，也不能移到另一個場地，見 [checkMatchArrivals]。
     * - 只有 [AuthoritativeStateUpdate.state] 與目前狀態不同時才會標記 dirty。
     * - 有有效事實的交易才通知接收者。[CommittedFactsListener.onCommitted] 在交易鎖內依序呼叫，
     *   [CommittedFactsListener.onReleased] 在交易鎖釋放後呼叫。
     * - 新場次只有在同一交易提交 [HistoryFact.MatchStarted] 時才依記錄政策決定資格。
     *   沒有開局事實的新場次一律為 [HistoryRecordingDecision.EXCLUDED_NO_OPENING]，不從中途建立歷史。
     * - 協程情境中有 [CommitReceiptSink] 時，新狀態採用、登記終局事實之後，把每個對局改變的場地的回執交給它，再做其他通知。
     * - 採用之前擷取終局事實的資料，見 [setMatchResultFactSink]。
     * - 採用之前準備存檔內容，在發布許可內先交給存檔目標再採用，見 [installSaveTarget]。
     * - 提交後在鎖內依序：登記終局事實、回執、標記待保存、[AuthoritativeStateUpdate.afterAdopted]、逐場地的
     *   [CommittedFactsListener.onCommitted]、以採用的狀態取得 [AuthoritativeStateUpdate.afterReleased] 的動作。
     *   狀態沒有改變時改以目前的狀態取得 [AuthoritativeStateUpdate.afterUnchanged] 的動作。
     * - 鎖釋放後依序：[CommittedFactsListener.onReleased]、取得的動作、
     *   [MatchResultFactSink.available]。這些通知不受呼叫端取消影響。
     * - 任何一個通知丟錯都不會跳過之後的通知，也不改變已提交的狀態與回執。可隔離的錯誤交給 [AuthoritativeStateFailureReporter.onCommitCallbackFailed]。
     * - 不可隔離的錯誤：協程情境中有 [CommitFailureDeferral] 時記下、照常回傳結果，由呼叫端完成收尾後丟出；沒有時在所有通知
     *   （包括鎖釋放後的通知）都試過之後丟出第一個，其餘附在它的 suppressed 中。
     *
     * @param T 交易回傳結果的型別。
     * @param waitForLock 是否等待其他交易。false 時忙碌即拒絕，避免沿用等待前的外部預檢。
     * @param held 呼叫端持有的場地寫入證明，[block] 沒有帶證明時附在交易上，見 [writeVenue]。
     * @param block 在交易鎖內根據目前狀態產生新狀態、事實與結果。
     * @return [block] 產生的交易結果。
     * @throws AuthoritativeStateBusyException 不允許等待且已有其他交易時拋出，尚未執行本次修改。
     * @throws AuthoritativeRuntimeEndedException 租約已撤銷、已退休或存檔容器已凍結時拋出，不寫入任何變更。
     * @throws VenueUnavailableException 改變了不可用的場地，而且交易沒有標明可在不可用時寫入，見 [setVenueAvailability]。不寫入任何變更。
     * @throws IllegalStateException 任一對局的開局世代不符規則、決策修訂需要加一卻已是 [Long] 的最大值，或重用了這一代用過的場次時拋出，
     *   不寫入任何變更。
     */
    @RawAuthoritativeWrite
    suspend fun <T> update(
        waitForLock: Boolean = true,
        held: VenueWriteProof? = null,
        block: suspend (AuthoritativeStateSnapshot) -> AuthoritativeStateUpdate<T>,
    ): T = updateVersioned(waitForLock, held) { state, _ -> block(state) }

    /**
     * 同 [update]，另外讓 [block] 取得交易前各場地的對局版本，與讀到的狀態出自同一把鎖。
     *
     * @param T 交易回傳結果的型別。
     * @param waitForLock 同 [update]。
     * @param held 同 [update]。
     * @param block 在交易鎖內根據目前狀態與其版本產生新狀態、事實與結果。版本查詢只在 [block] 執行期間有效。
     * @return [block] 產生的交易結果。
     */
    internal suspend fun <T> updateVersioned(
        waitForLock: Boolean = true,
        held: VenueWriteProof? = null,
        block: suspend (AuthoritativeStateSnapshot, TransactionVersions) -> AuthoritativeStateUpdate<T>,
    ): T = withCommitFailures { failures ->
        var notification: CommittedFactsNotification? = null
        var adoption: Adoption? = null
        var afterReleased: (() -> Unit)? = null
        val receiptSink = currentCoroutineContext()[CommitReceiptSink]
        val unavailableWriteScope = currentCoroutineContext()[UnavailableVenueWriteScope]?.write
        try {
            withWriteLock(waitForLock) {
                checkWritable()
                // 對局身分在牌譜、發布與提交通知之前指定，三者看到同一份已指定的對局。
                val proposed = block(currentState, TransactionVersions(::versionOf))
                val update = proposed.copy(
                    state = assignGameIdentities(previous = currentState, next = proposed.state),
                    writeProof = proposed.writeProof ?: held,
                )
                checkMatchArrivals(previous = currentState, next = update.state, retiredMatchIds = retiredMatchIds)
                if (enforcesVenueWriteProofs) checkWriteProof(update, previous = currentState)
                if ((update.unavailableVenueWrite ?: unavailableWriteScope) == null) checkVenuesAvailable(previous = currentState, next = update.state)
                var recording = restoreDecisions(update.state)
                update.state.games.values.forEach { game ->
                    if (currentState.games[game.id]?.matchId != game.matchId) {
                        val hasOpening = update.historyDraftsByVenueId[game.id].orEmpty().any { it.fact is HistoryFact.MatchStarted }
                        val decision = if (hasOpening) recordingPolicy.decide(game) else HistoryRecordingDecision.EXCLUDED_NO_OPENING
                        recording = recording.copy(decisionsByMatchId = recording.decisionsByMatchId + (game.matchId to decision))
                    }
                }
                val nextState = if (update.state != currentState) {
                    val timestamp = historyClock.now().toEpochMilliseconds()
                    val previousHistory = currentState.historyRecordingState
                    val removedOrReplaced = currentState.games.values.filter { old ->
                        val replacement = update.state.games[old.id]
                        replacement == null || replacement.matchId != old.matchId
                    }
                    val terminals = removedOrReplaced.filter { old ->
                        old.matchId in previousHistory.nextSequenceByMatchId ||
                            old.matchId in previousHistory.pendingEvents.map { it.matchId } ||
                            old.matchId in previousHistory.firstMissingSequenceByMatchId ||
                            previousHistory.decisionsByMatchId[old.matchId] == HistoryRecordingDecision.RECORDING ||
                            previousHistory.decisionsByMatchId[old.matchId] == HistoryRecordingDecision.STOPPED_CONFIG_DISABLED ||
                            previousHistory.decisionsByMatchId[old.matchId] == HistoryRecordingDecision.STOPPED_STORAGE_UNAVAILABLE ||
                            previousHistory.decisionsByMatchId[old.matchId] == HistoryRecordingDecision.STOPPED_EXTERNALLY_MODIFIED
                    }.associate { old ->
                        old.matchId to HistoryRecordingTerminal(timestamp, old.isMatchOver, old.id)
                    }
                    recording = recording.copy(terminalByMatchId = recording.terminalByMatchId + terminals)
                    if (!isHistoryStorageAvailable) {
                        update.state.games.values.forEach { game ->
                            if (currentState.games[game.id] != game &&
                                recording.decisionsByMatchId[game.matchId] == HistoryRecordingDecision.RECORDING
                            ) {
                                recording = recording.recordMissing(game).copy(
                                    decisionsByMatchId = recording.decisionsByMatchId +
                                        (game.matchId to HistoryRecordingDecision.STOPPED_STORAGE_UNAVAILABLE),
                                )
                            }
                        }
                    }
                    val recordingMark = historyRecordingObserver?.let { TimeSource.Monotonic.markNow() }
                    val withDrafts = update.historyDraftsByVenueId.entries.fold(recording) { recording, entry ->
                        val game = update.state.games[entry.key] ?: currentState.games[entry.key]
                            ?: error("History event references unknown venue ${entry.key}")
                        val completedReturn = game.isMatchOver && entry.value.all { it.fact is HistoryFact.ReturnedToRoom }
                        if (!isHistoryStorageAvailable || (!recordingPolicy.enabled && !completedReturn) || recording.decisionsByMatchId[game.matchId] != HistoryRecordingDecision.RECORDING) return@fold recording
                        val before = currentState.games[entry.key]?.tableState
                        val after = update.state.games[entry.key]?.tableState
                        val hasSnapshot = entry.value.any { it.fact is HistoryFact.MatchStarted || it.fact is HistoryFact.RoundStarted }
                        val resultDraft = if (after != null && before != after && !hasSnapshot) {
                            val change = if (before == null) {
                                null
                            } else {
                                runCatching { HistoryTableChange.between(before, after) }
                                    .onFailure { failureReporter.onHistoryTableChangeUnavailable(game.matchId, it) }
                                    .getOrNull()
                            }
                            HistoryEventDraft(
                                actorPlayerId = null,
                                fact = HistoryFact.TableChanged(
                                    result = change?.let(HistoryTableResult::Change)
                                        ?: HistoryTableResult.Checkpoint("mahjongcraft:unsupported_structural_change", after),
                                ),
                            )
                        } else {
                            null
                        }
                        runCatching {
                            val presentationDraft = tilePresentationDraft(before, after, hasSnapshot)
                            recording.append(game, entry.value + listOfNotNull(presentationDraft, resultDraft), timestamp, maxPendingHistoryEvents)
                        }.getOrElse { failure ->
                            failureReporter.onHistoryRecordingFailed(game.matchId, failure)
                            recording.recordMissing(game)
                        }
                    }
                    if (recordingMark != null && update.historyDraftsByVenueId.isNotEmpty()) {
                        val appended = (withDrafts.pendingEvents.size - recording.pendingEvents.size).coerceAtLeast(0)
                        historyRecordingObserver.onHistoryRecorded(recordingMark.elapsedNow(), appended)
                    }
                    val recordingState = update.historyRecordingFailures.entries.fold(withDrafts) { recording, (venueId, failure) ->
                        val game = update.state.games[venueId] ?: currentState.games[venueId]
                        val skipsRecording = game == null ||
                            (!recordingPolicy.enabled && !game.isMatchOver) ||
                            recording.decisionsByMatchId[game.matchId] != HistoryRecordingDecision.RECORDING
                        if (skipsRecording) {
                            recording
                        } else {
                            failureReporter.onHistoryRecordingFailed(game.matchId, failure)
                            recording.recordMissing(game)
                        }
                    }
                    val active = update.state.games.values.mapTo(mutableSetOf()) { it.matchId } + recordingState.transfersByMatchId.keys
                    update.state.copy(
                        historyRecordingState = recordingState.withEndedMatches(previous = currentState, next = update.state).copy(
                            decisionsByMatchId = recordingState.decisionsByMatchId.filter { (matchId, decision) ->
                                matchId in active ||
                                    decision == HistoryRecordingDecision.RECORDING ||
                                    decision == HistoryRecordingDecision.STOPPED_CONFIG_DISABLED ||
                                    decision == HistoryRecordingDecision.STOPPED_STORAGE_UNAVAILABLE ||
                                    decision == HistoryRecordingDecision.STOPPED_TRANSFER_INTERRUPTED ||
                                    decision == HistoryRecordingDecision.STOPPED_PRUNED ||
                                    decision == HistoryRecordingDecision.STOPPED_EXTERNALLY_MODIFIED
                            },
                        ),
                    )
                } else {
                    update.state
                }
                val previousGames = currentState.games
                adoption = commit(
                    nextState = nextState,
                    failures = failures,
                    afterAdopted = update.afterAdopted,
                    receiptSink = receiptSink,
                    exhaustedWallVenueIds = update.exhaustedWallVenueIds,
                )
                val committedFacts = update.historyDraftsByVenueId.mapNotNull { (venueId, drafts) ->
                    val previousGame = previousGames[venueId]
                    val game = nextState.games[venueId]
                    if (drafts.isEmpty() || (previousGame == null && game == null)) {
                        null
                    } else {
                        CommittedGameFacts(venueId, previousGame, game, drafts)
                    }
                }
                if (committedFacts.isNotEmpty()) {
                    check(nextCommittedFactsSequence < Long.MAX_VALUE) { "Committed facts sequence exhausted" }
                    val pending = CommittedFactsNotification(
                        sequence = nextCommittedFactsSequence++,
                        listener = committedFactsListener,
                        factsByVenue = committedFacts,
                    )
                    notification = pending
                    committedFacts.forEach { facts ->
                        notifyCommitCallback(failures, CommitCallback.COMMITTED_FACTS) { pending.listener.onCommitted(pending.sequence, facts) }
                    }
                }
                val prepare = if (adoption != null) update.afterReleased else update.afterUnchanged
                if (prepare != null) {
                    // 採用之後以採用的狀態準備：之後才退休時讀到的目前狀態已是空的，不代表這筆寫入。
                    val adopted = if (adoption != null) liveState else currentState
                    notifyCommitCallback(failures, CommitCallback.AFTER_RELEASED) { afterReleased = prepare(adopted) }
                }
                update.result
            }
        } finally {
            notification?.let { pending ->
                notifyCommitCallback(failures, CommitCallback.RELEASED) { pending.listener.onReleased(pending.sequence) }
            }
            afterReleased?.let { action -> notifyCommitCallback(failures, CommitCallback.AFTER_RELEASED, action) }
            adoption?.matchResultSink?.let { sink -> notifyCommitCallback(failures, CommitCallback.MATCH_RESULT_AVAILABLE) { sink.available() } }
        }
    }

    /**
     * 確認改變對局或房間的交易帶著這個租約、由目前協程持有、涵蓋所有改變的場地的證明。
     *
     * @param update 要提交的交易。
     * @param previous 交易前的狀態。
     * @throws IllegalStateException 證明缺少、不屬於這個租約、不在持有者協程中，或沒有涵蓋改變的場地。
     */
    private suspend fun checkWriteProof(update: AuthoritativeStateUpdate<*>, previous: AuthoritativeStateSnapshot) {
        val next = update.state
        val changedRooms = (previous.rooms.keys + next.rooms.keys).filterTo(mutableSetOf()) { venueId -> previous.rooms[venueId] != next.rooms[venueId] }
        val changed = changedVenues(previous, next) + changedRooms
        if (changed.isEmpty()) return
        val proof = checkNotNull(update.writeProof) { "Venue write without proof: $changed" }
        check(proof.lease === writeLease) { "Venue write proof belongs to another runtime" }
        changed.forEach { venueId -> proof.checkUsable(venueId) }
    }

    /**
     * 確認交易改變的每個場地（房間或對局）都可用，見 [setVenueAvailability]。
     *
     * @param previous 交易前的狀態。
     * @param next 交易要採用的狀態。
     * @throws VenueUnavailableException 有改變的場地不可用。
     */
    private fun checkVenuesAvailable(previous: AuthoritativeStateSnapshot, next: AuthoritativeStateSnapshot) {
        val availability = venueAvailability
        if (availability === VenueAvailability.ALWAYS) return
        val changedRooms = (previous.rooms.keys + next.rooms.keys).filterTo(mutableSetOf()) { venueId -> previous.rooms[venueId] != next.rooms[venueId] }
        (changedVenues(previous, next) + changedRooms).firstOrNull { venueId -> !availability.isAvailable(venueId) }?.let { throw VenueUnavailableException(it) }
    }

    /**
     * 呼叫一個提交後的通知。可隔離的失敗回報後繼續，其他失敗記進 [failures]，不在這裡往外丟，之後的通知照常進行。
     *
     * 通知與失敗回報器都是同步呼叫，丟出的取消例外不代表交易被取消，與可隔離的失敗一樣處理。回報器本身可隔離的失敗
     * 直接略過，不讓已提交的交易因為回報失敗而往外丟。
     *
     * @param failures 收集不可隔離的錯誤。
     * @param callback 這是哪一個通知，回報失敗時使用。
     * @param notify 呼叫通知。
     */
    private inline fun notifyCommitCallback(failures: CommitFailureDeferral, callback: CommitCallback, notify: () -> Unit) {
        try {
            notify()
        } catch (failure: Throwable) {
            if (!failurePolicy.isIsolatableInSynchronousCall(failure)) {
                failures.record(failure)
                return
            }
            try {
                failureReporter.onCommitCallbackFailed(callback, failure)
            } catch (reportFailure: Throwable) {
                if (!failurePolicy.isIsolatableInSynchronousCall(reportFailure)) failures.record(reportFailure)
            }
        }
    }

    /**
     * 取得寫入鎖。外部預檢需要立即提交時，不在此掛起等待。
     *
     * @param waitForLock 是否允許等待。
     * @param block 已取得執行權的交易。
     * @return 交易結果。
     */
    private suspend fun <T> withWriteLock(waitForLock: Boolean, block: suspend () -> T): T {
        if (waitForLock) return mutex.withLock { block() }
        if (!mutex.tryLock()) throw AuthoritativeStateBusyException()
        return try {
            block()
        } finally {
            mutex.unlock()
        }
    }

    /**
     * 建立牌張呈現變化：開局交易列出所有牌，其他交易只列出呈現改變的牌。
     *
     * @param before 交易前的桌況。新對局為 null。
     * @param after 交易後的桌況。對局移除時為 null。
     * @param hasSnapshot 本交易是否保存開局完整桌況。
     * @return 呈現變化的歷史事件。沒有解算器、沒有桌況或沒有變化時為 null。
     */
    private fun tilePresentationDraft(
        before: TableState?,
        after: TableState?,
        hasSnapshot: Boolean,
    ): HistoryEventDraft? {
        val resolver = tilePresentationResolver ?: return null
        if (after == null || (!hasSnapshot && before == after)) return null
        val current = resolver.resolve(after)
        val previous = if (hasSnapshot || before == null) emptyMap() else resolver.resolve(before)
        val changes = current.filter { (tileId, presentation) -> previous[tileId] != presentation }
        if (changes.isEmpty()) return null
        return HistoryEventDraft(actorPlayerId = null, fact = HistoryFact.TilePresentationChanged(changes))
    }
}

/**
 * 記下這次提交中正式終局的場次：對局在提交後已結束，提交前不是同一場的已結束狀態。
 *
 * @param previous 提交前的權威狀態。
 * @param next 提交後的權威狀態。
 * @return 加入終局證據後的記錄狀態。
 */
private fun HistoryRecordingState.withEndedMatches(previous: AuthoritativeStateSnapshot, next: AuthoritativeStateSnapshot): HistoryRecordingState = next.games.values
    .filter { game -> game.isMatchOver && previous.games[game.id]?.let { old -> old.matchId == game.matchId && old.isMatchOver } != true }
    .fold(this) { recording, game ->
        recording.recordEndedMatch(
            matchId = game.matchId,
            evidence = EndedMatchEvidence(
                participantIds = game.tableState.players.mapTo(mutableSetOf()) { it.id },
                decision = recording.decisionsByMatchId[game.matchId],
            ),
        )
    }

/** [AuthoritativeStateStore] 的存檔目標狀態。 */
private sealed interface SaveTargetSlot {
    /** 尚未安裝。 */
    data object Empty : SaveTargetSlot

    /**
     * 已安裝。
     *
     * @property target 安裝的目標。
     */
    class Installed(val target: AuthoritativeStateSaveTarget) : SaveTargetSlot

    /** 已關閉，不能再安裝。 */
    data object Closed : SaveTargetSlot
}
