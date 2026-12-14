package com.doublemoon1119.mahjongcraft.platform.minecraft.mod.server.history

import com.doublemoon1119.mahjongcraft.flow.common.concurrency.CoroutineDispatchers
import com.doublemoon1119.mahjongcraft.flow.common.game.history.internal.HistoryOutboxEvent
import com.doublemoon1119.mahjongcraft.flow.common.game.history.internal.HistoryRecordingDecision
import com.doublemoon1119.mahjongcraft.flow.common.game.history.internal.HistoryRecordingPolicy
import com.doublemoon1119.mahjongcraft.flow.common.game.history.internal.HistoryRecordingState
import com.doublemoon1119.mahjongcraft.flow.common.game.history.internal.HistoryRecordingTerminal
import com.doublemoon1119.mahjongcraft.flow.common.game.history.internal.HistoryTransferResult
import com.doublemoon1119.mahjongcraft.flow.common.game.history.query.HistoryListRequest
import com.doublemoon1119.mahjongcraft.flow.common.game.history.query.HistoryQueryAccess
import com.doublemoon1119.mahjongcraft.flow.common.game.history.query.HistoryQueryPolicy
import com.doublemoon1119.mahjongcraft.flow.common.game.history.query.HistoryQueryResult
import com.doublemoon1119.mahjongcraft.flow.common.game.history.query.HistoryQueryScope
import com.doublemoon1119.mahjongcraft.flow.common.game.history.query.HistorySummaryRequest
import com.doublemoon1119.mahjongcraft.flow.common.game.history.replay.HistoryRoundEvents
import com.doublemoon1119.mahjongcraft.flow.common.game.history.replay.HistoryRoundPosition
import com.doublemoon1119.mahjongcraft.flow.common.game.history.replay.HistoryRoundState
import com.doublemoon1119.mahjongcraft.flow.common.game.model.Game
import com.doublemoon1119.mahjongcraft.flow.common.game.model.GameConfig
import com.doublemoon1119.mahjongcraft.flow.network.dto.message.HistoryArchiveStatusDto
import com.doublemoon1119.mahjongcraft.flow.persistence.format.core.persistenceJson
import com.doublemoon1119.mahjongcraft.flow.persistence.format.history.HistoryOutboxEventPersistenceDto
import com.doublemoon1119.mahjongcraft.flow.persistence.format.history.HistoryRecordingPersistenceMapper
import com.doublemoon1119.mahjongcraft.flow.persistence.format.history.replay.CompactReplayCodec
import com.doublemoon1119.mahjongcraft.flow.persistence.format.history.replay.CompactReplayRoundReader
import com.doublemoon1119.mahjongcraft.flow.persistence.format.history.replay.ReplayJsonParseLimits
import com.doublemoon1119.mahjongcraft.flow.persistence.format.history.replay.ReplayPresentationNotes
import com.doublemoon1119.mahjongcraft.flow.persistence.format.history.replay.ReplayReadResult
import com.doublemoon1119.mahjongcraft.flow.persistence.format.history.replay.parseBoundedReplayJson
import com.doublemoon1119.mahjongcraft.flow.persistence.format.registry.PersistenceRegistries
import com.doublemoon1119.mahjongcraft.flow.server.state.AuthoritativeStateStore
import com.doublemoon1119.mahjongcraft.logic.module.MahjongModuleRegistry
import com.doublemoon1119.mahjongcraft.platform.minecraft.api.MahjongCraftInternalApi
import com.doublemoon1119.mahjongcraft.platform.minecraft.character.AiCharacterSnapshot
import com.doublemoon1119.mahjongcraft.platform.minecraft.character.AiCharacterSnapshotCodec
import com.doublemoon1119.mahjongcraft.platform.minecraft.config.MinecraftServerConfigState
import com.doublemoon1119.mahjongcraft.platform.minecraft.mod.logging.mahjongCraftLogger
import com.doublemoon1119.mahjongcraft.platform.minecraft.table.TableLocationRegistry
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.CoroutineStart
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancelAndJoin
import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.delay
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.job
import kotlinx.coroutines.launch
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext
import kotlinx.coroutines.withTimeoutOrNull
import kotlinx.serialization.json.JsonObject
import net.minecraft.server.MinecraftServer
import java.nio.file.Path
import java.sql.SQLException
import java.util.concurrent.atomic.AtomicReference
import kotlin.time.Clock
import kotlin.time.Duration
import kotlin.time.Duration.Companion.milliseconds
import kotlin.time.Duration.Companion.minutes
import kotlin.time.Duration.Companion.seconds
import kotlin.time.TimeSource
import kotlin.uuid.Uuid

/**
 * 在獨立 I/O 協程中將權威 outbox 送入 SQLite。只在交易成功後確認已寫入的事件。
 *
 * @property store 權威待寫事件與精確確認的來源。
 * @param registries 歷史事件與 Replay 設定的擴充型別轉換表。
 * @property dispatchers 平台提供的 I/O dispatcher。
 * @param moduleRegistry 解析開局使用的規則模組。只交給封存服務。
 * @param locations 取得牌桌位置摘要。只交給封存服務。
 * @param presentationNotes 為牌譜每份桌況附上擺放附註的來源。只交給封存服務。
 * @property configState 目前有效的不可變設定，供 session 初始化使用。
 * @property retentionCoordinator 將清理與有效政策更新排序的協調邊界。
 * @property observer 接收背景工作各環節耗時與寫入事件數。null 時不量測。
 * @param characterAppearance 從同場保存快照讀取角色描述。未提供的平台沒有角色外觀資料。
 * @property shutdownFlushTimeout [detach] 最後寫入的上限。
 * @property clock 紀錄結束時間與清理判斷使用的時鐘。
 * @property timeSource 判斷維護與儲存統計是否到期、量測各環節耗時使用的時間來源。
 */
class HistoryOutboxWriter(
    private val store: AuthoritativeStateStore,
    registries: PersistenceRegistries,
    private val dispatchers: CoroutineDispatchers,
    moduleRegistry: MahjongModuleRegistry,
    locations: TableLocationRegistry,
    presentationNotes: ReplayPresentationNotes,
    private val configState: MinecraftServerConfigState,
    private val retentionCoordinator: HistoryRetentionCoordinator,
    private val observer: HistoryWriterObserver? = null,
    characterAppearance: (Uuid, Uuid) -> AiCharacterSnapshot? = { _, _ -> null },
    private val shutdownFlushTimeout: Duration = HISTORY_SHUTDOWN_FLUSH_TIMEOUT,
    private val clock: Clock = Clock.System,
    private val timeSource: TimeSource = TimeSource.Monotonic,
) {
    /** 記錄歷史寫入與對帳錯誤的 logger。 */
    private val logger = mahjongCraftLogger(HistoryOutboxWriter::class)

    /** 將權威事件映射成歷史持久化 DTO。 */
    private val mapper = HistoryRecordingPersistenceMapper(registries)

    /** 封存 Replay 的規則設定 persistence registry 快照。 */
    private val replayRegistries: PersistenceRegistries = registries

    /** 對帳待寫事件並建立完整 Replay 的服務。 */
    private val archiveService = HistoryArchiveService(mapper, registries, moduleRegistry, locations, presentationNotes, characterAppearance)

    /** 共用唯讀 preview 與清理政策的 I/O 維護服務。 */
    private val retentionService = HistoryRetentionService(store, clock = clock)

    /** 清理後磁碟用量是否在上限內。每個存檔 session 只在暫停或恢復記錄時記錄 log。 */
    private val diskLimitTracker = HistoryDiskLimitTracker()

    /** 與啟動 log 及管理指令共用的統計組合邊界。 */
    private val storageQueryService = HistoryStorageQueryService(store, clock = clock)

    /** 限制同時只存在一項管理工作，不累積無上限等待佇列。 */
    private val managementMutex = Mutex()

    /** 目前管理工作所屬協程，detach 時取消並等待其停止。 */
    @Volatile private var managementJob: Job? = null

    /**
     * 目前存檔 session 識別碼。重連不改變，切換存檔時失效。
     *
     * - [releaseSession] 不等待 session 鎖就清除它，持有鎖的工作在 I/O 返回後發現 session 已結束，不再發布連線或背景工作。
     * - 為 null 時留下的連線或背景工作都屬於已結束的 session，下一次接上時一併清除。
     */
    @Volatile var currentSessionId: Uuid? = null
        private set

    /** 正式 session 所屬 server。無平台實例的測試為 null。 */
    private var attachedServer: MinecraftServer? = null

    /**
     * 此 session 最後一份成功統計。失敗回覆須明示舊快照。
     *
     * 和以下三項統計狀態一樣，只在發布鎖內、核對 session 後寫入；attach、detach 接管與撤銷在交接的同一個發布區段一起清除四項。
     */
    @Volatile private var cachedStorageSnapshot: HistoryStorageSnapshot? = null

    /** 上一次清理用完回收批數上限時仍有空頁待回收。背景工作在下一輪接續清理，不等待維護間隔。 */
    @Volatile private var recoveryPending = false

    /** 最近一次統計嘗試的政策，失敗也記錄以避免每個 tick 重試。 */
    private var attemptedStoragePolicy: HistoryRetentionPolicy? = null

    /** 最近一次統計嘗試的單調時刻。 */
    private var storageRefreshMark = timeSource.markNow()

    /** 每 session 最多一次成功的啟動用量摘要。 */
    private var startupStorageLogged = false

    /** 保護資料庫連線與背景 worker 的 session 鎖。 */
    private val sessionMutex = Mutex()

    /** 最近一次非預期寫入錯誤的安全摘要。資料庫無法開啟時說明原因。 */
    @Volatile var lastError: String? = null
        private set

    /** 最近一次對帳已知的序號缺口。 */
    @Volatile private var knownGaps: Map<String, Long> = emptyMap()

    /**
     * 目前是否已建立可用的資料庫 session。
     *
     * - 因錯誤斷線時，先把紀錄儲存標記為不可用，再改為 false，讓看到斷線的呼叫端一定也看到記錄已暫停。
     */
    @Volatile private var connected = false

    /** 此連線已成功同步的設定停止診斷，避免輪詢時重複寫入相同資料。 */
    private var synchronizedStops: Map<String, String> = emptyMap()

    /**
     * 上次與資料庫同步紀錄決定後的權威紀錄狀態。為 null 時下一次寫入前必須重新同步。
     *
     * 同步的結果只取決於權威紀錄狀態與資料庫內容，資料庫只由本 writer 寫入，因此兩者都沒變時不必再查詢資料庫。
     */
    @Volatile private var synchronizedRecording: HistoryRecordingState? = null

    /** 目前 session 的資料庫邊界。 */
    private var database: SqliteHistoryDatabase? = null

    /** 最後一次開啟的資料庫，session 結束後仍保留，供 [detachAndAwaitClosed] 等它真正關閉。 */
    @Volatile private var lastOpenedDatabase: SqliteHistoryDatabase? = null

    /** 目前 session 的背景寫入 worker。 */
    @Volatile private var worker: Job? = null

    /** 保護 session 的開始、連線發布與撤除狀態。 */
    private val publication = Any()

    /** 所屬存檔是否已經撤除。撤除後不再開始或發布 session。只在持有 [publication] 時讀寫。 */
    private var retired = false

    /** 正在由 [detach] 做最後寫入的 session；它的資料庫在最後寫入之後才解除。 */
    @Volatile private var detachingSessionId: Uuid? = null

    /**
     * 目前 session 還沒完成第一次啟動對帳，連線衍生的診斷（封存錯誤、已知缺口）仍可能是前一個 session 的。
     *
     * 接上時與 session 身分一起設定；第一次進到啟動對帳時重設前一個 session 的封存狀態，整套啟動對帳成功後才清除，
     * 開庫或對帳失敗時保留。只在持有 [publication] 時讀寫，並與 session 身分一起核對。
     */
    private var sessionStateResetPending = false

    /**
     * 開啟目前世界的資料庫。連線狀態不改變資格政策，失敗時待寫事件仍由有界佇列保留。
     *
     * @param server 目前執行中的 Minecraft 伺服器。
     * @return 成功開啟並完成對帳時為 true。失敗時暫停記錄，原因見 [lastError]。
     */
    suspend fun attach(server: MinecraftServer): Boolean = attachSession(HistoryDatabasePath.resolve(server), server)

    /**
     * 驗證管理要求仍屬於同一存檔。null 只代表目前未綁定 session。
     *
     * @param id 命令建立時捕捉的 session 識別碼。
     * @return 是否仍屬於目前 session。
     */
    fun isCurrentSession(id: Uuid?): Boolean = id != null && currentSessionId == id

    /**
     * [sessionId] 仍是目前 session 時，在發布鎖內執行 [publish]。用於可能在 session 結束後才返回的工作發布共用欄位，
     * 已結束的 session 不會改到之後接上的 session。[publish] 只做欄位更新，不得執行 I/O、等待鎖或寫 log。
     *
     * @param sessionId 發出工作的 session。
     * @param publish 要發布的欄位更新。
     * @return 有發布時為 [publish] 的結果，只做欄位更新時為 [Unit]；session 已結束時為 null。
     */
    private inline fun <T : Any> publishForSession(sessionId: Uuid, publish: () -> T): T? = synchronized(publication) {
        if (currentSessionId == sessionId) publish() else null
    }

    /**
     * [sessionId] 仍是目前 session 時停用儲存端，條件在權威狀態鎖內確認。
     *
     * @param sessionId 發出要求的 session。
     * @return 有停用時為 `true`。
     */
    private suspend fun disableStorageForSession(sessionId: Uuid): Boolean = store.applyHistoryStorageAvailability(false) { currentSessionId == sessionId }

    /**
     * 發出要求的一方是否仍擁有權威歷史狀態的修改權。在權威狀態鎖內呼叫，作為確認與轉移入口的條件。
     *
     * - 一般工作（背景寫入、管理、生成、重新連線）只在 [sessionId] 仍是目前 session 時擁有。
     * - [detach] 的轉移收尾與最後寫入只在 [sessionId] 仍是正在結束的 session 時擁有。detach 接管之後，同一 session 的其他工作不再擁有。
     * - [releaseSession] 與 [retire] 同時撤銷兩者。
     *
     * @param sessionId 發出要求的 session。
     * @param finalWrite 要求是否來自 [detach] 的收尾。
     * @return 仍擁有修改權時為 `true`。
     */
    private fun owns(sessionId: Uuid, finalWrite: Boolean): Boolean = if (finalWrite) detachingSessionId == sessionId else currentSessionId == sessionId

    /**
     * [sessionId] 仍是目前 session 時撤除連線發布，[opened] 仍是發布中的資料庫時一併撤除。
     *
     * @param sessionId 發出工作的 session。
     * @param opened 工作使用的資料庫。
     * @return 撤除了 [opened] 的發布、應由呼叫端關閉它時為 `true`。
     */
    private fun releaseConnection(sessionId: Uuid, opened: SqliteHistoryDatabase): Boolean = publishForSession(sessionId) {
        connected = false
        (database === opened).also { owned -> if (owned) database = null }
    } ?: false

    /**
     * 把一場完整的事件編碼成與封存相同的 Replay 文件，不讀寫資料庫。開發工具用來從自己看到的事件算出應得的牌譜。
     *
     * @param events 同一場對局依序號排列的完整事件。
     * @return 封存這些事件時寫入的 Replay 文件。
     */
    @MahjongCraftInternalApi
    fun encodeReplay(events: List<HistoryOutboxEvent>): JsonObject = archiveService.encodeReplay(events)

    /** 開發工具的寫入觀察，見 [HistoryWriteProbe]。正式環境為 null。須在接上 session 之前設定。 */
    @MahjongCraftInternalApi
    @Volatile
    var writeProbe: HistoryWriteProbe? = null

    /**
     * 測試用的停點，正式環境不做任何事。背景寫入失敗後、發布之前，在背景工作的執行緒上同步呼叫，帶入失敗與背景工作。
     * 呼叫時保留政策的鎖已釋放，發布鎖與權威狀態鎖都還沒取得。測試須在接上 session 之前設定。
     */
    internal var beforeWorkerFailurePublish: (Throwable, Job) -> Unit = { _, _ -> }

    /**
     * 測試用的停點，正式環境不做任何事。一批事件已提交到資料庫、確認之前，在寫入的執行緒上同步呼叫，帶入發出寫入的 session。
     * 呼叫時可能持有保留政策的鎖，發布鎖與權威狀態鎖都還沒取得。測試須在接上 session 之前設定。
     */
    internal var beforeEventAcknowledgement: (Uuid) -> Unit = {}

    /**
     * 測試用的停點，正式環境不做任何事。同步記錄決策與 metadata 確認之前，在同步的執行緒上同步呼叫，帶入發出同步的 session。
     * 啟動對帳、背景維護與寫入前的同步都會呼叫，呼叫時可能持有保留政策的鎖，發布鎖與權威狀態鎖都還沒取得。測試須在接上 session 之前設定。
     */
    internal var beforeRecordingSynchronization: (Uuid) -> Unit = {}

    /**
     * 測試用的停點，正式環境不做任何事。同步取得這次要寫入資料庫的權威紀錄狀態之後、寫入資料庫之前，在同步的執行緒上同步呼叫，
     * 帶入發出同步的 session。呼叫時可能持有保留政策的鎖，發布鎖與權威狀態鎖都沒有持有。測試須在接上 session 之前設定。
     */
    internal var afterRecordingSample: (Uuid) -> Unit = {}

    /**
     * 測試用的停點，正式環境不做任何事。[status] 每次讀完 session 與權威快照、核對 session 之前，在呼叫端的執行緒上同步呼叫。
     * 呼叫時不持有任何鎖。
     */
    internal var afterStatusSample: () -> Unit = {}

    /**
     * 測試用的停點，正式環境不做任何事。統計讀完、發布到快取之前，在統計的執行緒上同步呼叫，帶入發出統計的 session。
     * 呼叫時可能持有保留政策的鎖，不持有發布鎖。
     */
    internal var afterStatisticsRead: (Uuid) -> Unit = {}

    /**
     * 測試用的停點，正式環境不做任何事。清理完成、更新磁碟用量上限的暫停狀態之前，在清理的執行緒上同步呼叫，帶入發出清理的 session。
     * 呼叫時可能持有保留政策的鎖，不持有發布鎖。
     */
    internal var beforeDiskLimitPublish: (Uuid) -> Unit = {}

    /**
     * 在同一 session 與正式資格政策下建立隔離歷史轉移。
     *
     * @param game 已由隔離 Flow 建立的對局，不加入玩家集合。
     * @param sessionId 生成命令建立時的存檔 session。
     * @return 是否通過記錄資格與容量檢查。
     */
    suspend fun beginGeneration(game: Game, sessionId: Uuid): HistoryManagementResult<Boolean> = manage(sessionId) { _, _ ->
        val config = configState.current.history
        val eligibility = HistoryRecordingPolicy(config.enabled, config.includeAiMatches)
        eligibility.decide(game) == HistoryRecordingDecision.RECORDING && store.beginHistoryTransfer(game) { owns(sessionId, finalWrite = false) }
    }

    /**
     * 接收一批完整來源交易，沿用唯一正式 outbox 而不直接插入資料庫。
     *
     * @param matchId 來源場次 ID。
     * @param events 有界且保持交易邊界的權威事件。
     * @param sessionId 來源工作固定的存檔 session。
     * @return 接收、背壓或安全停止結果。
     */
    suspend fun appendGeneration(matchId: Uuid, events: List<HistoryOutboxEvent>, sessionId: Uuid): HistoryManagementResult<HistoryTransferResult> = manage(sessionId) { activeDatabase, _ ->
        val result = store.appendHistoryTransfer(matchId, events) { owns(sessionId, finalWrite = false) }
        if (result != HistoryTransferResult.STOPPED) flushOneBatch(activeDatabase, sessionId)
        result
    }

    /**
     * 提交已完成或已中止的來源終點，不改變正式封存驗證。
     *
     * @param matchId 來源場次 ID。
     * @param terminal 來源權威終點。
     * @param sessionId 固定的存檔 session。
     * @return session 管理結果。
     */
    suspend fun finishGeneration(matchId: Uuid, terminal: HistoryRecordingTerminal, sessionId: Uuid): HistoryManagementResult<HistoryGenerationReceipt> = manage(sessionId) { activeDatabase, policy ->
        store.finishHistoryTransfer(matchId, terminal) { owns(sessionId, finalWrite = false) }
        synchronizeRecordingDecisions(activeDatabase, sessionId)
        archiveService.archiveReady(activeDatabase, store.snapshot(), scanAllPending = false)
        synchronizeRecordingDecisions(activeDatabase, sessionId)
        val archived = activeDatabase.readGenerationReceipt(setOf(matchId.toString()))
        maintain(activeDatabase, policy, sessionId)
        val maintained = activeDatabase.readGenerationReceipt(setOf(matchId.toString()))
        maintained.copy(replayBytes = archived.replayBytes + maintained.replayBytes)
    }

    /**
     * 查詢生成批次已提交的封存／清理證據及磁碟大小。
     *
     * @param matchIds 此批產生的場次 ID，最多一百筆。
     * @param sessionId 固定的存檔 session。
     * @return 有界儲存證據，不包含 Replay 內容。
     */
    suspend fun generationReceipt(matchIds: Set<Uuid>, sessionId: Uuid): HistoryManagementResult<HistoryGenerationReceipt> = manage(sessionId) { activeDatabase, _ -> activeDatabase.readGenerationReceipt(matchIds.mapTo(mutableSetOf()) { it.toString() }) }

    /**
     * 在來源失敗時提交中止證據。資料庫失聯亦可保存，不修改其他 session。
     *
     * @param matchId 欲中止的來源場次。
     * @param terminal 來源桌子與中止時間。完整旗標在此強制為 false。
     * @param sessionId 開始生成時固定的 session。
     */
    suspend fun abortGeneration(matchId: Uuid, terminal: HistoryRecordingTerminal, sessionId: Uuid) {
        retentionCoordinator.withPolicy {
            store.finishHistoryTransfer(matchId, terminal.copy(completed = false)) { isCurrentSession(sessionId) }
        }
    }

    /**
     * 非同步更新用量。未連線時不重新開庫，已有工作時不加入等待佇列。
     *
     * @param expectedSessionId 原要求所屬 session。
     * @return 新快照或安全的管理狀態。
     */
    internal suspend fun storage(expectedSessionId: Uuid? = currentSessionId): HistoryManagementResult<HistoryStorageSnapshot> = manage(expectedSessionId) { activeDatabase, policy ->
        refreshStorage(activeDatabase, policy, checkNotNull(expectedSessionId) { "A management operation runs only for a session" })
    }

    /**
     * 唯讀預覽目前政策，容量階段只提供追加候選範圍，不保證回收量。
     *
     * @param expectedSessionId 原要求所屬 session。
     * @return 不含逐場 ID 或 payload 的清理預覽。
     */
    internal suspend fun previewCleanup(expectedSessionId: Uuid? = currentSessionId): HistoryManagementResult<HistoryCleanupPreview> = manage(expectedSessionId) { activeDatabase, policy ->
        val plan = retentionService.preview(activeDatabase, policy)
        val disk = activeDatabase.measureDiskUsage()
        val additional = if (disk.totalBytes > policy.maxDiskBytes) plan.remaining else emptyList()
        HistoryCleanupPreview(
            countsByReason = plan.removals.values.groupingBy { it }.eachCount().mapValues { it.value.toLong() },
            logicalBytes = activeDatabase.logicalPayloadBytes(plan.removals.keys),
            disk = disk,
            additionalCandidateCount = additional.size.toLong(),
            additionalLogicalBytes = activeDatabase.logicalPayloadBytes(additional.map { it.matchId }),
            policy = policy,
            evaluatedAt = plan.evaluatedAt,
        )
    }

    /**
     * 手動觸發同一保留政策。部分失敗仍回報已提交的刪除事實。
     *
     * @param expectedSessionId 原要求所屬 session。
     * @return 實際清理結果或附有部分結果的失敗。
     */
    @Suppress("SuspendFunSwallowedCancellation") // 協程被取消時先做收尾，再把取消往外丟，取消沒有被吞掉。
    internal suspend fun runCleanup(expectedSessionId: Uuid? = currentSessionId): HistoryManagementResult<HistoryCleanupReport> = manage(expectedSessionId) { activeDatabase, policy ->
        val sessionId = checkNotNull(expectedSessionId) { "A management operation runs only for a session" }
        var before: HistoryDiskUsage? = null
        var committed = 0L
        try {
            // 清理可能改動資料庫；先作廢同步紀錄，清理中途失敗或取消時下一次寫入也會重新同步。
            synchronizedRecording = null
            before = activeDatabase.measureDiskUsage()
            val result = retentionService.run(
                database = activeDatabase,
                policy = policy,
                onCommitted = { committed = Math.addExact(committed, it.toLong()) },
                isCurrentSession = { currentSessionId == sessionId },
            )
            recoveryPending = result.recoveryIncomplete
            logDiskLimitTransition(result, policy, sessionId)
            replaceBaseline(activeDatabase)
            refreshStorageSafely(activeDatabase, policy, sessionId)
            val report = HistoryCleanupReport(
                removedMatches = committed,
                diskBefore = result.diskBefore,
                diskAfter = result.diskAfter,
                storageAvailable = result.storageAvailable,
                recoveryBusy = result.recoveryBusy,
                recoveryContinuing = result.recoveryIncomplete,
                incrementalSupported = result.incrementalSupported,
                completed = true,
            )
            logger.info(
                "History cleanup completed: removedMatches={}, diskBeforeBytes={}, diskAfterBytes={}, storageAvailable={}, recoveryBusy={}, recoveryContinuing={}",
                report.removedMatches,
                report.diskBefore?.totalBytes,
                report.diskAfter?.totalBytes,
                report.storageAvailable,
                report.recoveryBusy,
                report.recoveryContinuing,
            )
            report
        } catch (cancelled: CancellationException) {
            logger.info("History cleanup cancelled after {} committed match removal(s)", committed)
            throw cancelled
        } catch (error: Exception) {
            disableStorageForSession(sessionId)
            val after = runCatching { activeDatabase.measureDiskUsage() }.getOrNull()
            throw HistoryManagementFailure(
                report = HistoryCleanupReport(
                    removedMatches = committed,
                    diskBefore = before,
                    diskAfter = after,
                    storageAvailable = store.isHistoryStorageAvailable,
                    recoveryBusy = null,
                    recoveryContinuing = null,
                    incrementalSupported = null,
                    completed = false,
                ),
                cause = error,
            )
        }
    }

    /**
     * 查詢伺服器內部摘要，不授予一般玩家查閱權限。
     *
     * @param limit 每頁 1～100 筆，預設 20。
     * @param cursor 上一頁的穩定游標。
     * @param expectedSessionId 原要求所屬 session。
     * @return 不含活動場次與牌面內容的摘要分頁。
     */
    internal suspend fun summaries(
        limit: Int = 20,
        cursor: HistorySummaryCursor? = null,
        expectedSessionId: Uuid? = currentSessionId,
    ): HistoryManagementResult<HistorySummaryPage> = manage(expectedSessionId) { activeDatabase, _ ->
        val snapshot = store.snapshot()
        val active = snapshot.games.values.mapTo(mutableSetOf()) { it.matchId.toString() } +
            snapshot.historyRecordingState.transfersByMatchId.keys.map { it.toString() }
        activeDatabase.readSummaryPage(limit, cursor, active)
    }

    /**
     * 於唯一資料庫 session 內讀取經授權的玩家歷史清單。
     *
     * @param access 由連線提供的可信身分。
     * @param request 已通過 Flow 驗證的要求。
     * @param sessionId 收到要求時捕捉的世界 session。
     * @param participantIds 名稱篩選解析出的玩家 UUID。null 表示不限制名稱。
     * @return 同一政策 lease 下的有界資料庫結果。
     */
    internal suspend fun queryList(
        access: HistoryQueryAccess,
        request: HistoryListRequest,
        sessionId: Uuid?,
        participantIds: Set<String>? = null,
    ): HistoryManagementResult<SqliteHistoryQueryPage> = manage(sessionId) { activeDatabase, _ ->
        activeDatabase.readHistoryQueryPage(request.toSqliteQuery(access, excludedHistoryMatches(), participantIds))
    }

    /**
     * 於唯一資料庫 session 內讀取經授權的單場摘要。
     *
     * @param access 由連線提供的可信身分。
     * @param request 已通過 Flow 驗證的要求。
     * @param sessionId 收到要求時捕捉的世界 session。
     * @return 不存在、未公開或未授權皆為空頁，不揭露原因差異。
     */
    internal suspend fun querySummary(
        access: HistoryQueryAccess,
        request: HistorySummaryRequest,
        sessionId: Uuid?,
    ): HistoryManagementResult<SqliteHistoryQueryPage> = manage(sessionId) { activeDatabase, _ ->
        activeDatabase.readHistoryQueryPage(
            query = HistoryListRequest(scope = request.scope, pageSize = 1)
                .toSqliteQuery(access, excludedHistoryMatches()).copy(matchId = request.matchId.toString()),
        )
    }

    /**
     * 用同一歷史查詢條件重驗場次，取得平台自己的固定角色描述。
     *
     * @param access 可信連線身分。
     * @param request 已驗證摘要要求。
     * @param sessionId 收到要求時的保存 session。
     * @return 未授權、未公開或外觀缺失時為空，不影響正常歷史內容。
     */
    internal suspend fun characterAppearances(
        access: HistoryQueryAccess,
        request: HistorySummaryRequest,
        sessionId: Uuid?,
    ): HistoryManagementResult<Map<String, AiCharacterSnapshot>> = manage(sessionId) { activeDatabase, _ ->
        val query = HistoryListRequest(scope = request.scope, pageSize = 1).toSqliteQuery(access, excludedHistoryMatches()).copy(matchId = request.matchId.toString())
        if (activeDatabase.readHistoryQueryPage(query).entries.none { it.matchId == request.matchId.toString() }) return@manage emptyMap()
        activeDatabase.readCharacterAppearances(request.matchId.toString()).mapNotNull { (player, encoded) ->
            try {
                player to AiCharacterSnapshotCodec().decode(encoded)
            } catch (cancelled: CancellationException) {
                throw cancelled
            } catch (cause: Exception) {
                logger.warn("Historical character appearance is unavailable matchId={} playerId={}", request.matchId, player, cause)
                null
            }
        }.toMap()
    }

    /**
     * 讀取一場已封存的牌譜文件，不解碼內容。
     *
     * @param matchId 欲讀取的對局識別碼。
     * @param maximumBytes 允許載入與解析的牌譜解壓後 UTF-8 位元組上限。
     * @param sessionId 呼叫端捕捉的存檔 session。
     * @return 牌譜文件或讀不到的原因，或受管理邊界限制的失敗結果。
     */
    @MahjongCraftInternalApi
    suspend fun replayDocument(
        matchId: Uuid,
        maximumBytes: Int,
        sessionId: Uuid,
    ): HistoryManagementResult<HistoryReplayDocumentRead> = manage(sessionId) { activeDatabase, _ ->
        when (val read = activeDatabase.readReplayPayload(matchId.toString(), maximumBytes)) {
            HistoryReplayPayloadRead.Missing -> HistoryReplayDocumentRead.Missing
            HistoryReplayPayloadRead.TooLarge -> HistoryReplayDocumentRead.TooLarge
            is HistoryReplayPayloadRead.Unreadable -> HistoryReplayDocumentRead.Unreadable
            is HistoryReplayPayloadRead.Found -> when (val parsed = parseBoundedReplayJson(read.payload, ReplayJsonParseLimits(maximumUtf8Bytes = maximumBytes))) {
                is ReplayReadResult.Success -> HistoryReplayDocumentRead.Found(parsed.value)
                else -> HistoryReplayDocumentRead.Unparseable
            }
        }
    }

    /**
     * 在正式資料庫 session 內解碼 Replay header 的開局設定。
     *
     * @param matchId 欲讀取的對局識別碼。
     * @param maximumBytes 允許載入與解析的 Replay 解壓後 UTF-8 位元組上限。
     * @param sessionId 收到要求時捕捉的世界 session。
     * @return 開局時保存的遊戲設定，或受管理邊界限制的失敗結果。
     */
    internal suspend fun readRuleSettings(
        matchId: Uuid,
        maximumBytes: Int,
        sessionId: Uuid?,
    ): HistoryManagementResult<GameConfig> = manage(sessionId) { activeDatabase, _ ->
        when (val read = activeDatabase.readReplayPayload(matchId.toString(), maximumBytes)) {
            HistoryReplayPayloadRead.Missing -> throw IllegalStateException("History replay is not available")
            HistoryReplayPayloadRead.TooLarge -> throw IllegalStateException("History replay exceeds the query size limit")
            is HistoryReplayPayloadRead.Unreadable -> throw IllegalStateException("History replay cannot be restored")
            is HistoryReplayPayloadRead.Found -> {
                val parsed = parseBoundedReplayJson(read.payload, ReplayJsonParseLimits(maximumUtf8Bytes = maximumBytes))
                val document = (parsed as? ReplayReadResult.Success)?.value
                    ?: error("History replay cannot be parsed within query limits")
                CompactReplayCodec.decodeRuleSettings(document, replayRegistries, matchId)
            }
        }
    }

    /**
     * 在唯一 session 與政策 lease 內讀取一頁已授權交易。
     *
     * @param access 可信連線身分。
     * @param matchId 對局識別碼。
     * @param queryScope 要求範圍。
     * @param roundNumber 保存局序號。
     * @param startIndex 起始交易索引。
     * @param limit 最多交易筆數。
     * @param sessionId 收到要求時的世界 session。
     * @return 有界事件頁或安全錯誤。
     */
    internal suspend fun queryRoundEvents(
        access: HistoryQueryAccess,
        matchId: Uuid,
        queryScope: HistoryQueryScope,
        roundNumber: Int,
        startIndex: Int,
        limit: Int,
        sessionId: Uuid?,
    ): HistoryManagementResult<HistoryQueryResult<HistoryRoundEvents>> = manage(sessionId) { activeDatabase, _ ->
        readAuthorizedHistoryRound(
            database = activeDatabase, access = access, policy = historyQueryPolicy(), matchId = matchId, scope = queryScope, excluded = excludedHistoryMatches(),
            parse = { parseBoundedReplayJson(it) },
            read = { CompactReplayRoundReader(replayRegistries.componentViews).readEvents(it, matchId, roundNumber, startIndex, limit) },
            identity = { it.identity },
        )
    }

    /**
     * 在唯一 session 與政策 lease 內，一次走過重建已授權的連續交易位置。
     *
     * @param access 可信連線身分。
     * @param matchId 對局識別碼。
     * @param queryScope 要求範圍。
     * @param roundNumber 保存局序號。
     * @param position 第一個位置：初始桌況或指定交易後。
     * @param count 最多幾個連續位置。
     * @param sessionId 收到要求時的世界 session。
     * @return 依位置先後排列的完整狀態或安全錯誤。
     */
    internal suspend fun queryRoundStates(
        access: HistoryQueryAccess,
        matchId: Uuid,
        queryScope: HistoryQueryScope,
        roundNumber: Int,
        position: HistoryRoundPosition,
        count: Int,
        sessionId: Uuid?,
    ): HistoryManagementResult<HistoryQueryResult<List<HistoryRoundState>>> = manage(sessionId) { activeDatabase, _ ->
        readAuthorizedHistoryRound(
            database = activeDatabase, access = access, policy = historyQueryPolicy(), matchId = matchId, scope = queryScope, excluded = excludedHistoryMatches(),
            parse = { parseBoundedReplayJson(it) },
            read = { CompactReplayRoundReader(replayRegistries.componentViews).readStates(it, matchId, roundNumber, position, count) },
            identity = { it.first().identity },
        )
    }

    /**
     * 在回覆前重新確認場次仍可公開，不再次讀取 Replay。
     *
     * @param access 目前可信身分。
     * @param matchId 原要求對局。
     * @param queryScope 原要求範圍。
     * @param sessionId 原世界 session。
     * @return 確認結果，不攜帶歷史內容。
     */
    internal suspend fun confirmRoundPublication(
        access: HistoryQueryAccess,
        matchId: Uuid,
        queryScope: HistoryQueryScope,
        sessionId: Uuid?,
    ): HistoryManagementResult<HistoryQueryResult<Unit>> = manage(sessionId) { activeDatabase, _ ->
        when (val result = authorizedHistoryReplay(activeDatabase, access, historyQueryPolicy(), matchId, queryScope, excludedHistoryMatches())) {
            is HistoryQueryResult.Failure -> result
            is HistoryQueryResult.Success -> HistoryQueryResult.Success(Unit)
        }
    }

    /**
     * 取得目前有效查詢政策，不沿用要求開始時的設定。
     *
     * @return 記錄政策以外的獨立查詢政策。
     */
    private fun historyQueryPolicy(): HistoryQueryPolicy = configState.current.history.let { HistoryQueryPolicy(it.queryEnabled, it.allowAdminQuery) }

    /**
     * 依權威記錄狀態與 SQLite 證據判定單場歷史保存狀態。
     *
     * @param access 可信查詢身分。管理員只在目前政策允許時可查詢未參與場次。
     * @param matchId 欲查詢的對局識別碼。
     * @param sessionId 收到要求時捕捉的世界 session。
     * @return 不包含 Replay 內容或資料庫內部診斷的穩定狀態。
     */
    internal suspend fun archiveStatus(
        access: HistoryQueryAccess,
        matchId: Uuid,
        sessionId: Uuid?,
    ): HistoryManagementResult<HistoryArchiveStatusDto> = manage(sessionId) { activeDatabase, _ ->
        val id = matchId.toString()
        val snapshot = store.snapshot()
        val recording = snapshot.historyRecordingState
        val evidence = activeDatabase.readArchiveStatusEvidence(id)
        val queryPolicy = configState.current.history
        val activeGame = snapshot.games.values.firstOrNull { it.matchId == matchId }
        val ended = recording.endedMatches[matchId]
        val activeParticipant = activeGame?.tableState?.players?.any { it.id == access.principalId } == true
        val endedParticipant = access.principalId in (ended?.participantIds ?: emptySet())
        val authorized = access.isAdministrator &&
            queryPolicy.allowAdminQuery ||
            access.principalId.toString() in evidence.participantIds ||
            activeParticipant ||
            endedParticipant
        val pendingOutbox = recording.pendingEvents.any { it.matchId == matchId } ||
            matchId in recording.transfersByMatchId ||
            activeGame != null &&
            recording.decisionsByMatchId[matchId] == HistoryRecordingDecision.RECORDING
        evidence.toDto(
            decision = recording.decisionsByMatchId[matchId] ?: ended?.decision,
            pendingOutbox = pendingOutbox,
            queryEnabled = queryPolicy.queryEnabled,
            authorized = authorized,
            active = activeGame != null || matchId in recording.transfersByMatchId,
        )
    }

    /**
     * 取得目前仍能接續的對局，不因暫時缺少資料庫列而公開。
     *
     * @return 正式遊戲及隔離轉移中場次的識別碼。
     */
    private suspend fun excludedHistoryMatches(): Set<String> {
        val snapshot = store.snapshot()
        return snapshot.games.values.mapTo(mutableSetOf()) { it.matchId.toString() } +
            snapshot.historyRecordingState.transfersByMatchId.keys.map { it.toString() }
    }

    /**
     * 在同一 session、I/O dispatcher 及政策 lease 下執行一項有界管理工作。
     *
     * @param expectedSessionId 原要求捕捉的 session。
     * @param operation 型別化的資料庫管理工作，不得重入此入口。
     * @return 工作結果。例外只寫入內部 log，不傳送原始原因。
     */
    private suspend fun <T> manage(
        expectedSessionId: Uuid?,
        operation: suspend (SqliteHistoryDatabase, HistoryRetentionPolicy) -> T,
    ): HistoryManagementResult<T> {
        // 回覆種類與附帶的快取在同一個發布區段決定，換存檔前後的回覆不會帶到另一個 session 的統計。
        val rejected = synchronized(publication) {
            when {
                expectedSessionId == null && currentSessionId == null -> HistoryManagementResult.Disconnected(cachedSnapshot = null)
                !isCurrentSession(expectedSessionId) -> HistoryManagementResult.SessionChanged
                else -> null
            }
        }
        if (rejected != null) return rejected
        if (!managementMutex.tryLock()) {
            return synchronized(publication) {
                if (isCurrentSession(expectedSessionId)) HistoryManagementResult.Busy(cachedStorageSnapshot) else HistoryManagementResult.SessionChanged
            }
        }
        try {
            return withContext(dispatchers.io) {
                // 登記這項操作自己的工作，撤銷只取消這一次操作，不會取消呼叫端之後發起的其他操作。
                // 登記與 session 失效在同一個發布鎖內，撤銷不會漏掉或取消到其他 session 的管理工作。
                val operationJob = coroutineContext.job
                val registered = synchronized(publication) { isCurrentSession(expectedSessionId).also { current -> if (current) managementJob = operationJob } }
                if (!registered) return@withContext HistoryManagementResult.SessionChanged
                try {
                    retentionCoordinator.withPolicy { policy ->
                        val session = expectedSessionId ?: return@withPolicy HistoryManagementResult.SessionChanged
                        val activeDatabase = synchronized(publication) {
                            if (!isCurrentSession(session)) return@withPolicy HistoryManagementResult.SessionChanged
                            database.takeIf { connected } ?: return@withPolicy HistoryManagementResult.Disconnected(cachedStorageSnapshot)
                        }
                        currentCoroutineContext().ensureActive()
                        val value = operation(activeDatabase, policy)
                        currentCoroutineContext().ensureActive()
                        if (!isCurrentSession(session)) HistoryManagementResult.SessionChanged else HistoryManagementResult.Success(value, session)
                    }
                } finally {
                    synchronized(publication) { if (managementJob === operationJob) managementJob = null }
                }
            }
        } catch (cancelled: CancellationException) {
            throw cancelled
        } catch (error: Exception) {
            val session = expectedSessionId ?: return HistoryManagementResult.SessionChanged
            val failed = publishForSession(session) {
                lastError = error.message ?: error::class.simpleName
                HistoryManagementResult.Failed((error as? HistoryManagementFailure)?.report, cachedStorageSnapshot)
            } ?: return HistoryManagementResult.SessionChanged
            logger.error("History management operation failed", error)
            return failed
        } finally {
            managementMutex.unlock()
        }
    }

    /**
     * 回報連線與權威待寫狀態。原始錯誤只供內部 log 使用。
     *
     * @return 不包含路徑與 payload 的安全狀態摘要。
     */
    suspend fun status(): HistoryWriterStatus {
        // 權威快照在鎖外讀取，前後核對 session；橫跨交接時重讀一次，仍跨交接就只回權威存檔本身的摘要。
        repeat(STATUS_SAMPLE_ATTEMPTS) {
            val sessionId = currentSessionId
            val recording = store.snapshot().historyRecordingState
            afterStatusSample()
            val diagnostics = synchronized(publication) {
                if (currentSessionId != sessionId) return@synchronized null
                when {
                    sessionId == null -> WriterDiagnostics(connected = false, knownGaps = emptySet(), error = null)
                    // 第一次啟動對帳完成之前，封存錯誤與已知缺口可能仍是前一個 session 的；開庫錯誤是這個 session 自己的。
                    sessionStateResetPending -> WriterDiagnostics(connected, emptySet(), lastError)
                    else -> WriterDiagnostics(connected, knownGaps.keys, lastError ?: archiveService.lastArchiveError)
                }
            }
            if (diagnostics != null) return statusOf(recording, diagnostics)
        }
        return statusOf(store.snapshot().historyRecordingState, WriterDiagnostics(connected = false, knownGaps = emptySet(), error = null))
    }

    /**
     * 合成狀態摘要。兩項診斷各自反映同一 session 最近一次更新，不保證來自同一輪對帳。
     *
     * @param recording 權威紀錄狀態。
     * @param diagnostics 同一 session 的寫入端診斷。
     * @return 不包含路徑與 payload 的安全狀態摘要。
     */
    private fun statusOf(recording: HistoryRecordingState, diagnostics: WriterDiagnostics) = HistoryWriterStatus(
        databaseConnected = diagnostics.connected,
        recordingEnabled = store.isHistoryRecordingEnabled,
        pendingEventCount = recording.pendingEvents.size,
        knownGapCount = (diagnostics.knownGaps + recording.firstMissingSequenceByMatchId.keys.map { it.toString() }).size,
        lastError = diagnostics.error,
        storagePaused = !store.isHistoryStorageAvailable,
    )

    /**
     * 同一 session 的寫入端診斷。
     *
     * @property connected 資料庫是否已連線。
     * @property knownGaps 資料庫已知有缺口的場次。
     * @property error 最近一次錯誤的安全摘要。
     */
    private data class WriterDiagnostics(val connected: Boolean, val knownGaps: Set<String>, val error: String?)

    /**
     * 僅在斷線時重新開啟目前存檔的固定資料庫，不建立第二個 worker。
     *
     * @param server 目前執行中的 Minecraft 伺服器。
     * @param expectedSessionId 指令建立時的 session。等待鎖期間切換存檔時拒絕操作。
     * @return 重新連線、已連線或失敗結果。
     */
    suspend fun retry(server: MinecraftServer, expectedSessionId: Uuid? = currentSessionId): HistoryRetryResult = retrySession(server, expectedSessionId) {
        HistoryDatabasePath.resolve(server)
    }

    /**
     * 路徑版本供無 Minecraft server 的整合測試使用，只適用於以路徑接上的 session。
     *
     * @param path 歷史資料庫檔案位置。
     * @param expectedSessionId 要求建立時的 session。
     * @return 重新連線、已連線或失敗結果。
     */
    internal suspend fun retry(path: Path, expectedSessionId: Uuid? = currentSessionId): HistoryRetryResult = retrySession(null, expectedSessionId) { path }

    /**
     * 斷線時重新開啟同一 session 的資料庫。
     *
     * @param server 要求來自的 Minecraft 伺服器。以路徑接上的 session 為 null。
     * @param expectedSessionId 要求建立時的 session。
     * @param path 取得資料庫位置。
     * @return 重新連線、已連線或失敗結果。
     */
    private suspend fun retrySession(server: MinecraftServer?, expectedSessionId: Uuid?, path: () -> Path): HistoryRetryResult = sessionMutex.withLock {
        if (!isCurrentSession(expectedSessionId)) return@withLock HistoryRetryResult.Failed
        val sessionId = expectedSessionId ?: return@withLock HistoryRetryResult.Failed
        if (attachedServer != null && attachedServer !== server) return@withLock HistoryRetryResult.Failed
        if (connected) return@withLock HistoryRetryResult.AlreadyConnected
        // 只收回這個 session 自己的工作與資料庫；等待期間 session 被結束時，欄位已由結束的一方收走。
        val (oldWorker, oldManagement, oldDatabase) = synchronized(publication) {
            if (currentSessionId != sessionId) return@withLock HistoryRetryResult.Failed
            Triple(worker, managementJob, database).also {
                worker = null
                database = null
            }
        }
        try {
            oldWorker?.cancelAndJoin()
            oldManagement?.cancelAndJoin()
        } finally {
            // 等待期間被取消也要關閉：欄位已清空，結束 session 的一方不會再收回這個資料庫。
            oldDatabase?.close()
        }
        retentionCoordinator.withPolicy {
            if (!owns(sessionId, finalWrite = false)) return@withPolicy
            val transfers = store.snapshot().historyRecordingState.transfersByMatchId
            transfers.forEach { (id, transfer) ->
                store.finishHistoryTransfer(id, HistoryRecordingTerminal(clock.now().toEpochMilliseconds(), false, transfer.venueId)) { owns(sessionId, finalWrite = false) }
            }
        }
        publishForSession(sessionId) {
            cachedStorageSnapshot = null
            attemptedStoragePolicy = null
            lastError = null
        } ?: return@withLock HistoryRetryResult.Failed
        if (open(path(), sessionId)) HistoryRetryResult.Reconnected else HistoryRetryResult.Failed
    }

    /**
     * 路徑版本供無 Minecraft server 的整合測試使用。
     *
     * @param path 歷史資料庫檔案位置。
     */
    suspend fun attach(path: Path) = attachSession(path, null)

    /**
     * 初始化固定路徑與 session 身分，不沿用前一存檔的用量或工作。
     *
     * @param path 目前存檔的固定資料庫位置。
     * @param server 正式 session 的平台實例。測試可為 null。
     */
    private suspend fun attachSession(path: Path, server: MinecraftServer?) = sessionMutex.withLock {
        check(currentSessionId == null) { "History writer is already attached" }
        // 接上新 session 前清掉前一個 session 留下的欄位。
        revokeSession(retire = false)
        val sessionId = Uuid.random()
        // 身分、待重設旗標與錯誤摘要一起發布，狀態查詢不會讀到新身分配上前一個 session 的診斷。
        val started = synchronized(publication) {
            (!retired).also { allowed ->
                if (allowed) {
                    currentSessionId = sessionId
                    sessionStateResetPending = true
                    lastError = null
                    clearStatistics()
                }
            }
        }
        if (!started) return@withLock false
        attachedServer = server
        store.applyHistoryStorageAvailability(true) { currentSessionId == sessionId }
        retentionCoordinator.apply(configState.current.history.retentionPolicy())
        open(path, sessionId)
    }

    /**
     * 開啟、驗證並對帳。失敗時保留原資料與有效記錄政策，並暫停記錄新的歷史事件。
     *
     * 每段 I/O 返回後確認 [sessionId] 仍是目前 session。session 已結束時不發布連線與背景工作，背景工作也在 session
     * 結束後停止，不把之後的事件寫進這個資料庫。
     *
     * @param path 歷史資料庫檔案位置。
     * @param sessionId 開啟資料庫的 session。
     * @return 是否成功建立背景寫入 session。
     */
    @Suppress("SuspendFunSwallowedCancellation") // 協程被取消時先做收尾，再把取消往外丟，取消沒有被吞掉。
    private suspend fun open(path: Path, sessionId: Uuid): Boolean {
        // 開好的資料庫先交給這裡，取消時即使結果沒有交回也能收回。
        val pendingOpen = AtomicReference<SqliteHistoryDatabase?>(null)
        val opened = try {
            withContext(dispatchers.io) { SqliteHistoryDatabase.open(path).also(pendingOpen::set) }
        } catch (cancelled: CancellationException) {
            pendingOpen.get()?.close()
            throw cancelled
        } catch (error: Exception) {
            publishForSession(sessionId) { lastError = error.message ?: error::class.simpleName } ?: return false
            logger.error("History database could not be opened; $PAUSED_RECORDING_CONSEQUENCE", error)
            disableStorageForSession(sessionId)
            return false
        }
        val installed = synchronized(publication) {
            (currentSessionId == sessionId).also { current ->
                if (current) {
                    database = opened
                    lastOpenedDatabase = opened
                }
            }
        }
        if (!installed) {
            opened.close()
            return false
        }
        try {
            withContext(dispatchers.io) {
                retentionCoordinator.withPolicy { policy ->
                    // 前一個 session 的工作都在這把鎖內寫入連線衍生狀態，取得鎖之後才重設，舊工作不會在重設之後寫回。
                    // 第一次開庫失敗時留到這個 session 之後的重新連線再重設。
                    val resetPending = synchronized(publication) {
                        check(currentSessionId == sessionId) { "History session ended before startup reconciliation" }
                        sessionStateResetPending
                    }
                    if (resetPending) {
                        archiveService.resetSession()
                        recoveryPending = false
                    }
                    // 每次開庫都以這個資料庫的內容為基線，重新連線到替換過的資料庫時也不沿用舊的缺口與停止原因。
                    archiveService.beginConnection()
                    synchronizedRecording = null
                    val gaps = opened.readGaps()
                    val stops = opened.readRecordingStops()
                    knownGaps = gaps
                    synchronizedStops = stops
                    synchronizeRecordingDecisions(opened, sessionId)
                    val snapshot = store.snapshot()
                    archiveService.reconcile(opened, snapshot.historyRecordingState).also {
                        knownGaps = it
                        archiveService.archiveReady(opened, snapshot, scanAllPending = true)
                    }
                    maintain(opened, policy, sessionId)
                    refreshStorageSafely(opened, policy, sessionId)
                    synchronized(publication) { if (currentSessionId == sessionId) sessionStateResetPending = false }
                }
            }
        } catch (cancelled: CancellationException) {
            releaseConnection(sessionId, opened)
            opened.close()
            throw cancelled
        } catch (error: Exception) {
            // 停用儲存端等鎖時被取消也要撤除發布並關閉這次開啟的資料庫，此時還沒有背景工作可以代為收回。
            try {
                if (publishForSession(sessionId) { lastError = error.message ?: error::class.simpleName } != null) {
                    logger.error("History startup reconciliation failed; $PAUSED_RECORDING_CONSEQUENCE", error)
                    disableStorageForSession(sessionId)
                }
            } finally {
                releaseConnection(sessionId, opened)
                opened.close()
            }
            return false
        }
        val job = CoroutineScope(SupervisorJob() + dispatchers.io).launch(start = CoroutineStart.LAZY) {
            var retryDelay = INITIAL_RETRY_DELAY
            var maintenanceMark = timeSource.markNow()
            var lastPolicy: HistoryRetentionPolicy? = null
            while (currentSessionId == sessionId) {
                try {
                    val wrote = retentionCoordinator.withPolicy { policy ->
                        // 等鎖期間 session 可能已結束，進鎖後先核對，不再替結束的 session 做任何事。
                        if (currentSessionId != sessionId) return@withPolicy false
                        val pressure = measured(HistoryWriterStage.DISK_USAGE) { opened.measureDiskUsage() }.totalBytes > policy.maxDiskBytes
                        val maintenanceDue = lastPolicy != policy || maintenanceMark.elapsedNow() >= MAINTENANCE_INTERVAL || recoveryPending
                        if (maintenanceDue || (pressure && store.isHistoryStorageAvailable)) {
                            measured(HistoryWriterStage.MAINTENANCE) {
                                synchronizeRecordingDecisions(opened, sessionId)
                                val snapshot = store.snapshot()
                                knownGaps = archiveService.reconcile(opened, snapshot.historyRecordingState)
                                archiveService.archiveReady(opened, snapshot, scanAllPending = false)
                                maintain(opened, policy, sessionId)
                            }
                            lastPolicy = policy
                            maintenanceMark = timeSource.markNow()
                        }
                        val refreshDue = publishForSession(sessionId) {
                            attemptedStoragePolicy != policy || storageRefreshMark.elapsedNow() >= STORAGE_REFRESH_INTERVAL
                        } ?: false
                        if (refreshDue) {
                            measured(HistoryWriterStage.STORAGE_STATS) { refreshStorageSafely(opened, policy, sessionId) }
                        }
                        if (!store.isHistoryStorageAvailable) return@withPolicy false
                        val wrote = flushOneBatch(opened, sessionId)
                        if (wrote) {
                            val snapshot = store.snapshot()
                            if (backgroundWritable(snapshot.historyRecordingState.pendingEvents).isEmpty()) {
                                measured(HistoryWriterStage.ARCHIVE) {
                                    knownGaps = archiveService.reconcile(opened, snapshot.historyRecordingState)
                                    if (archiveService.archiveReady(opened, snapshot, scanAllPending = false) > 0) maintain(opened, policy, sessionId)
                                    synchronizedRecording = null
                                }
                            }
                        }
                        wrote
                    }
                    retryDelay = INITIAL_RETRY_DELAY
                    if (!wrote) delay(HISTORY_WRITER_IDLE_POLL_INTERVAL)
                } catch (cancelled: CancellationException) {
                    throw cancelled
                } catch (error: SQLException) {
                    // session 已結束時不發布也不收資料庫，資料庫由結束 session 的一方收回。
                    beforeWorkerFailurePublish(error, coroutineContext.job)
                    publishForSession(sessionId) { lastError = error.message ?: error::class.simpleName } ?: return@launch
                    logger.error("History database connection failed; $PAUSED_RECORDING_CONSEQUENCE", error)
                    disableStorageForSession(sessionId)
                    if (releaseConnection(sessionId, opened)) opened.close()
                    return@launch
                } catch (error: Exception) {
                    beforeWorkerFailurePublish(error, coroutineContext.job)
                    publishForSession(sessionId) { lastError = error.message ?: error::class.simpleName } ?: return@launch
                    logger.error("History outbox write failed; pending events remain in the authoritative save", error)
                    disableStorageForSession(sessionId)
                    lastPolicy = null
                    delay(retryDelay)
                    retryDelay = (retryDelay * 2).coerceAtMost(MAX_RETRY_DELAY)
                }
            }
        }
        // 發布與撤除互斥：session 已失效或寫入器已撤除時不發布，由這裡收掉連線並回報失敗。
        val published = synchronized(publication) {
            (!retired && currentSessionId == sessionId).also { allowed ->
                if (allowed) {
                    connected = true
                    worker = job
                }
            }
        }
        if (!published) {
            job.cancel()
            synchronized(publication) { if (database === opened) database = null }
            opened.close()
            return false
        }
        // 發布後才失效（例如從其他執行緒放棄）時，背景工作一結束就解除資料庫；正在結束的 session 由 detach 收尾。
        job.invokeOnCompletion { if (currentSessionId != sessionId && detachingSessionId != sessionId) opened.close() }
        // 發布到啟動之間被撤除時，工作已被取消、不會啟動：收回自己的發布並回報失敗，不把未啟動的連線當成已接上。
        // 啟動留在鎖外；最後的狀態檢查在發布鎖內，撤除先取得鎖時一定讀到撤除完成後的狀態。
        val started = job.start()
        val stillCurrent = synchronized(publication) { !retired && currentSessionId == sessionId }
        if (!started || !stillCurrent) {
            job.cancel()
            synchronized(publication) {
                if (worker === job) worker = null
                if (database === opened) database = null
            }
            opened.close()
            return false
        }
        return true
    }

    /**
     * 先擷取最後發布的資料庫，再執行 [detach]，最後等所擷取的資料庫真正關閉（最後一個使用者歸還使用權、解除登記成功）。
     * session 已先被放棄或撤除時，資料庫也仍要等它關閉完成。
     *
     * 呼叫端必須避免與開庫或重新接上並行，結果才對應那一個資料庫；已經結束的 session 再呼叫一次時，因為沒有接上的資料庫而回報最後寫入正常。
     *
     * @param timeout 等待關閉完成的上限。
     * @return 最後寫入正常結束，而且從未開啟資料庫或資料庫在 [timeout] 內關閉完成時為 `true`；最後寫入失敗或逾時、關閉逾時或失敗時為 `false`。
     */
    suspend fun detachAndAwaitClosed(timeout: Duration): Boolean {
        val opened = lastOpenedDatabase
        val flushed = detach()
        val closed = opened?.awaitClosed(timeout) ?: true
        return flushed && closed
    }

    /**
     * 停止寫入並嘗試提交最後的待寫事件。
     *
     * - 取得 session 鎖後，取消並等待背景工作，再結束進行中的移轉。
     * - 最後寫入有自己的時限；未確認的事件留在權威存檔的待寫佇列。
     * - 取得鎖之後，不論結果都在離開前清理 session。外部取消向呼叫端傳遞。
     *
     * @return 沒有接上的資料庫，或最後寫入在期限內正常結束（包含因容量或儲存端不可用而停止）時為 `true`；最後寫入失敗或逾時時為 `false`。
     */
    suspend fun detach(): Boolean = sessionMutex.withLock {
        try {
            // 接管與失效在發布鎖內一起完成，背景工作的錯誤處理不會在比對之後才撤除 detach 接管的資料庫。
            // 只收回這個 session 自己的工作；[releaseSession] 或 [retire] 中途撤銷時，之後的轉移收尾與最後寫入都不再確認。
            val (detachingId, oldWorker, oldManagement) = synchronized(publication) {
                val id = currentSessionId
                detachingSessionId = id
                currentSessionId = null
                clearStatistics()
                Triple(id, worker, managementJob)
            }
            attachedServer = null
            oldWorker?.cancelAndJoin()
            oldManagement?.cancelAndJoin()
            synchronized(publication) { if (worker === oldWorker) worker = null }
            if (detachingId == null) return@withLock true
            retentionCoordinator.withPolicy {
                if (!owns(detachingId, finalWrite = true)) return@withPolicy
                val transfers = store.snapshot().historyRecordingState.transfersByMatchId
                transfers.forEach { (id, transfer) ->
                    store.finishHistoryTransfer(id, HistoryRecordingTerminal(clock.now().toEpochMilliseconds(), false, transfer.venueId)) { owns(detachingId, finalWrite = true) }
                }
            }
            val activeDatabase = synchronized(publication) { database.takeIf { detachingSessionId == detachingId } } ?: return@withLock true
            val flushed = withTimeoutOrNull(shutdownFlushTimeout) {
                withContext(dispatchers.io) {
                    try {
                        retentionCoordinator.withPolicy { policy ->
                            if (!owns(detachingId, finalWrite = true)) return@withPolicy
                            while (store.isHistoryStorageAvailable && activeDatabase.measureDiskUsage().totalBytes <= policy.maxDiskBytes && flushOneBatch(activeDatabase, detachingId, finalWrite = true)) {
                                /* 已提交事件逐批確認，容量不足時保持待寫狀態。 */
                            }
                        }
                        true
                    } catch (cancelled: CancellationException) {
                        throw cancelled
                    } catch (error: Exception) {
                        logger.error("History outbox shutdown flush failed; pending events remain in the authoritative save", error)
                        false
                    }
                }
            }
            if (flushed == null) logger.warn("History outbox shutdown flush timed out; pending events remain in the authoritative save")
            flushed == true
        } finally {
            // 中途被取消也要回到未接上的狀態，下一次 attach 才能重新接上。detach 持有 session 鎖，這段期間不會有新 session。
            revokeSession(retire = false)
        }
    }

    /**
     * 不做最後寫入，直接結束目前 session 並回到未接上的狀態。關服收尾逾時後與存檔清理時使用，不等待 session 鎖，可從任何執行緒呼叫。
     *
     * - 尚未寫入資料庫的事件仍留在權威存檔的待寫佇列，下次接上時繼續寫入。
     * - 一律取消背景工作並要求關閉資料庫，不等待工作結束；資料庫等使用中的操作結束才解除登記。
     * - 其他工作持有 session 鎖（例如卡在資料庫 I/O 或正在 [detach]）時也立即生效。那項工作之後的確認與發布都不再生效，
     *   也不會取消或關閉之後接上的 session 的工作與資料庫。
     */
    fun releaseSession() {
        revokeSession(retire = false)
    }

    /**
     * 使目前 session（包含正由 [detach] 做最後寫入的 session）失效，並在同一個發布鎖內取走它的背景工作、管理工作與資料庫，
     * 清除連線狀態、儲存統計快取與已結束場次的證據。鎖外只取消取走的工作、要求關閉取走的資料庫，之後接上的 session 的工作與資料庫不受影響。
     *
     * @param retire 是否同時撤除所屬存檔，之後不再開始 session。
     */
    private fun revokeSession(retire: Boolean) {
        val (revokedWorker, revokedManagement, revokedDatabase) = synchronized(publication) {
            if (retire) retired = true
            connected = false
            currentSessionId = null
            detachingSessionId = null
            attachedServer = null
            clearStatistics()
            Triple(worker, managementJob, database).also {
                worker = null
                managementJob = null
                database = null
            }
        }
        revokedWorker?.cancel()
        revokedManagement?.cancel()
        revokedDatabase?.close()
    }

    /**
     * 所屬存檔撤除時呼叫：與 [releaseSession] 相同地結束目前 session，而且不可逆，之後不再開始 session，也不發布進行中的開庫結果。
     * 與 session 的開始與發布互斥，可從任何執行緒呼叫，可重複呼叫。
     */
    fun retire() {
        // 撤除、連線狀態與 session 失效在同一個臨界區完成，進行中的開庫在啟動後的檢查一定會看到 session 已失效。
        revokeSession(retire = true)
    }

    /**
     * 套用清理政策後重新讀取診斷，避免已刪除場次仍留在狀態統計中。實際刪除對局時記錄場數與前後用量。
     *
     * @param activeDatabase 同一 session 的資料庫。
     * @param policy 協調邊界固定的有效政策。
     * @param sessionId 發出工作的 session。停用儲存端與套用可用性只在它仍是目前 session 時生效。
     */
    private suspend fun maintain(activeDatabase: SqliteHistoryDatabase, policy: HistoryRetentionPolicy, sessionId: Uuid) {
        publishForSession(sessionId) { attemptedStoragePolicy = null }
        // 清理可能改動資料庫；先作廢同步紀錄，清理中途失敗或取消時下一次寫入也會重新同步。
        synchronizedRecording = null
        val result = try {
            retentionService.run(activeDatabase, policy, isCurrentSession = { currentSessionId == sessionId })
        } catch (cancelled: CancellationException) {
            throw cancelled
        } catch (error: Exception) {
            disableStorageForSession(sessionId)
            throw error
        }
        recoveryPending = result.recoveryIncomplete
        if (result.removedMatches > 0) {
            logger.info(
                "Automatic history cleanup removed {} match(es); diskBeforeBytes={}, diskAfterBytes={}",
                result.removedMatches,
                result.diskBefore.totalBytes,
                result.diskAfter.totalBytes,
            )
        }
        logDiskLimitTransition(result, policy, sessionId)
        replaceBaseline(activeDatabase)
    }

    /**
     * 從資料庫重新讀取已知缺口與已同步的停止原因。兩份都讀到才一起換上，讀取失敗時保留原本的一組。
     *
     * @param activeDatabase 同一 session 的資料庫。
     */
    private fun replaceBaseline(activeDatabase: SqliteHistoryDatabase) {
        val gaps = activeDatabase.readGaps()
        val stops = activeDatabase.readRecordingStops()
        knownGaps = gaps
        synchronizedStops = stops
    }

    /**
     * 清理後歷史記錄因磁碟用量上限而暫停或恢復時記錄。[sessionId] 仍是目前 session 時，每次暫停或恢復的狀態變化各記錄一次。
     *
     * 暫停狀態只在 [sessionId] 仍是目前 session 時更新；發布時原 session 已失效就不改動也不記錄。認領之後才撤銷的 session，記錄仍屬於原 session。
     *
     * @param result 清理後的可用狀態與磁碟用量。
     * @param policy 這次清理使用的有效保留政策。
     * @param sessionId 發出清理的 session。
     */
    private fun logDiskLimitTransition(result: HistoryCleanupResult, policy: HistoryRetentionPolicy, sessionId: Uuid) {
        beforeDiskLimitPublish(sessionId)
        val transition = synchronized(publication) {
            if (currentSessionId == sessionId) diskLimitTracker.update(sessionId, result.storageAvailable) else null
        }
        when (transition) {
            HistoryDiskLimitTransition.PAUSED -> logger.warn(
                "History recording paused: disk usage {} bytes exceeds the limit of {} bytes after cleanup; active matches are marked incomplete (session {})",
                result.diskAfter.totalBytes,
                policy.maxDiskBytes,
                sessionId,
            )
            HistoryDiskLimitTransition.RESUMED -> logger.info(
                "History recording resumed: disk usage {} bytes is within the limit of {} bytes (session {})",
                result.diskAfter.totalBytes,
                policy.maxDiskBytes,
                sessionId,
            )
            null -> Unit
        }
    }

    /**
     * 統計目前用量，[sessionId] 仍是目前 session 時發布到快取。這個 session 的第一份成功統計另外輸出一次啟動摘要。
     *
     * - 快取、統計政策、統計時刻與啟動摘要的認領在同一個發布區段內寫入；發布時原 session 已失效就都不寫，也不輸出摘要。
     * - 認領之後才撤銷的 session，摘要仍屬於原 session。
     *
     * @param activeDatabase 同一 session 的已驗證資料庫。
     * @param policy 查詢時固定的有效政策。
     * @param sessionId 發出統計的 session。
     * @return 新的用量快照。統計與取消檢查都已完成、但發布時原 session 已失效時照樣回傳，不發布。
     */
    private suspend fun refreshStorage(activeDatabase: SqliteHistoryDatabase, policy: HistoryRetentionPolicy, sessionId: Uuid): HistoryStorageSnapshot {
        val snapshot = storageQueryService.read(activeDatabase, policy)
        currentCoroutineContext().ensureActive()
        afterStatisticsRead(sessionId)
        val firstForSession = publishForSession(sessionId) {
            cachedStorageSnapshot = snapshot
            attemptedStoragePolicy = policy
            storageRefreshMark = timeSource.markNow()
            (!startupStorageLogged).also { startupStorageLogged = true }
        } ?: return snapshot
        if (firstForSession) {
            if (snapshot.unknownMatchCount > 0) {
                logger.info(
                    "The history database keeps {} match(es) whose recording cannot be confirmed as complete or ended; " +
                        "/mahjongcraft history storage shows the details (session {})",
                    snapshot.unknownMatchCount,
                    sessionId,
                )
            }
            logger.debug(
                "History storage initialized: session={}, completedMatches={}, activeMatches={}, partialMatches={}, unknownMatches={}, pendingSqlEvents={}, pendingOutboxEvents={}, dbBytes={}, walBytes={}, shmBytes={}, maxDiskBytes={}, maxMatches={}, retentionDuration={}, includeInterrupted={}",
                sessionId, snapshot.completedMatchCount, snapshot.activeMatchCount, snapshot.partialMatchCount, snapshot.unknownMatchCount,
                snapshot.pendingSqlEventCount, snapshot.pendingOutboxEventCount, snapshot.disk.dbBytes, snapshot.disk.walBytes,
                snapshot.disk.shmBytes, policy.maxDiskBytes, policy.maxMatches, policy.retentionDuration, policy.includeInterruptedMatches,
            )
        }
        return snapshot
    }

    /** 清掉統計快取、統計政策、統計時刻與啟動摘要的認領。只在發布鎖內呼叫。 */
    private fun clearStatistics() {
        cachedStorageSnapshot = null
        attemptedStoragePolicy = null
        storageRefreshMark = timeSource.markNow()
        startupStorageLogged = false
    }

    /**
     * 背景統計失敗只使快照維持舊狀態，不將用量改成零或停止正常寫入。
     *
     * @param activeDatabase 同一 session 的資料庫。
     * @param policy 固定的有效政策。
     * @param sessionId 發出工作的 session。失敗只在它仍是目前 session 時發布。
     */
    private suspend fun refreshStorageSafely(activeDatabase: SqliteHistoryDatabase, policy: HistoryRetentionPolicy, sessionId: Uuid) {
        try {
            refreshStorage(activeDatabase, policy, sessionId)
        } catch (cancelled: CancellationException) {
            throw cancelled
        } catch (error: Exception) {
            publishForSession(sessionId) {
                attemptedStoragePolicy = policy
                storageRefreshMark = timeSource.markNow()
                lastError = error.message ?: error::class.simpleName
            } ?: return
            logger.error("History storage statistics could not be refreshed", error)
        }
    }

    /**
     * 背景寫入這一次可以寫的待寫事件：去掉 [writeProbe] 留下的事件。沒有設定時就是全部。
     *
     * @param pending 待寫事件，依佇列順序。
     * @return 背景寫入可以寫的事件，依佇列順序。
     */
    @OptIn(MahjongCraftInternalApi::class)
    private fun backgroundWritable(pending: List<HistoryOutboxEvent>): List<HistoryOutboxEvent> {
        val probe = writeProbe ?: return pending
        return pending - probe.heldFromBackgroundWrite(pending)
    }

    /**
     * 對一份不可變快照提交最多一批，確認時只移除該批的穩定鍵。
     *
     * - 權威紀錄狀態自上次同步後有變更時先同步診斷。有可嘗試提交的待寫事件時，才在同一次交易讀取這些候選場次中已清理與已有 Replay 的場次。
     * - 已有 Replay 的場次以資料庫為準：存檔中的事件不寫入，直接確認移除；同一場也有墓碑時以墓碑為準，不以 Replay 為由移除。
     * - 背景寫入不寫 [writeProbe] 留下的事件；最後寫入照常寫入，提交後通知 [writeProbe]。
     *
     * @param activeDatabase 目前 session 的固定資料庫。
     * @param sessionId 發出寫入的 session。確認只在發出的一方仍擁有修改權時生效，見 [owns]；已提交但沒有確認的事件留在待寫佇列，
     *   之後由擁有修改權的一方重送。
     * @param finalWrite 寫入是否來自 [detach] 的最後寫入。
     * @return 提交了一批事件或移除了已有 Replay 場次的事件，而且發出的一方仍擁有修改權時為 `true`；
     *   沒有可處理的事件或已失去修改權時為 `false`，呼叫端不再繼續寫入。
     */
    @OptIn(MahjongCraftInternalApi::class)
    private suspend fun flushOneBatch(activeDatabase: SqliteHistoryDatabase, sessionId: Uuid, finalWrite: Boolean = false): Boolean {
        if (!owns(sessionId, finalWrite)) return false
        if (store.snapshot().historyRecordingState != synchronizedRecording) {
            measured(HistoryWriterStage.DECISION_SYNC) { synchronizeRecordingDecisions(activeDatabase, sessionId, finalWrite) }
        }
        val pending = store.snapshot().historyRecordingState.pendingEvents
            .filterNot { it.matchId.toString() in archiveService.blockedMatchIds }
        val candidates = if (finalWrite) pending else backgroundWritable(pending)
        if (candidates.isEmpty()) return false
        val (pruned, archived) = measured(HistoryWriterStage.TOMBSTONES) {
            activeDatabase.classifyPendingMatches(candidates.mapTo(mutableSetOf()) { it.matchId.toString() })
        }
        val superseded = candidates.filter { it.matchId.toString() !in pruned && it.matchId.toString() in archived }
        if (superseded.isNotEmpty()) {
            store.acknowledgeHistoryEvents(superseded.map { it.matchId to it.sequence }.toSet()) { owns(sessionId, finalWrite) }
        }
        val batch = candidates.filterNot { it.matchId.toString() in pruned || it.matchId.toString() in archived }.take(HISTORY_WRITE_BATCH_SIZE)
        // 只移除了已有 Replay 場次的事件時也算處理過，呼叫端會接著檢查封存並再呼叫一次。
        if (batch.isEmpty()) return superseded.isNotEmpty() && owns(sessionId, finalWrite)
        val records = measured(HistoryWriterStage.ENCODE) { batch.map { event -> mapper.encodePendingRecord(event) } }
        measured(HistoryWriterStage.BATCH_WRITE) { activeDatabase.appendPendingBatch(records) }
        if (finalWrite) writeProbe?.onFinalWriteCommitted(batch)
        beforeEventAcknowledgement(sessionId)
        store.acknowledgeHistoryEvents(batch.map { it.matchId to it.sequence }.toSet()) { owns(sessionId, finalWrite) }
        observer?.onEventsWritten(batch.size)
        return owns(sessionId, finalWrite)
    }

    /**
     * 執行 [block]，並在有 [observer] 時回報 [stage] 的耗時。
     *
     * @param stage 要記錄的背景工作階段。
     * @param block 要計時執行的操作。
     * @return [block] 傳回的值。
     */
    private inline fun <T> measured(stage: HistoryWriterStage, block: () -> T): T {
        val currentObserver = observer ?: return block()
        val mark = timeSource.markNow()
        return block().also { currentObserver.onStage(stage, mark.elapsedNow()) }
    }

    /**
     * 將終點、停止原因與缺口冪等同步至資料庫，再確認已離開權威狀態的診斷。
     *
     * - 資料庫已有 Replay 的場次以資料庫為準：只補寫資料庫還沒有的終點，不寫停止原因與缺口，
     *   存檔中與資料庫不同的資料與待寫事件記一次警告後照常確認移除（事件由寫入批次移除）。
     * - 確認只移除取樣之後沒有再變動的項目；之後的變動留到下一次實際寫入前的同步。
     *
     * @param activeDatabase 目前 session 的固定資料庫。
     * @param sessionId 發出同步的 session。各項確認只在發出的一方仍擁有修改權時生效，見 [owns]。
     * @param finalWrite 同步是否來自 [detach] 的最後寫入。
     */
    private suspend fun synchronizeRecordingDecisions(activeDatabase: SqliteHistoryDatabase, sessionId: Uuid, finalWrite: Boolean = false) {
        beforeRecordingSynchronization(sessionId)
        // 同步途中被拒絕或取消時，先前留下的同步紀錄可能和目前狀態相同；先清掉，只有完整走完且仍擁有修改權時才記下。
        synchronizedRecording = null
        store.acknowledgePrunedHistory(activeDatabase.readPruningConfirmations()) { owns(sessionId, finalWrite) }
        val recording = store.snapshot().historyRecordingState
        afterRecordingSample(sessionId)
        // 已有 Replay 的場次以資料庫為準：只補寫資料庫還沒有的終點，不寫停止原因與缺口。
        val archived = activeDatabase.readReplayIds()
        val terminals = recording.terminalByMatchId.map { (id, terminal) ->
            HistoryTerminalRecord(id.toString(), terminal.venueId.toString(), terminal.endedAtEpochMillis, terminal.completed)
        }
        val storedTerminals = activeDatabase.readTerminals(terminals.map { it.matchId }.filter { it in archived })
        activeDatabase.recordTerminals(terminals = terminals.filter { it.matchId !in storedTerminals })
        val superseded = terminals.filter { storedTerminals[it.matchId]?.contains(it) == false }.mapTo(mutableSetOf()) { it.matchId }
        val stopped = recording.decisionsByMatchId.filterValues {
            it == HistoryRecordingDecision.STOPPED_CONFIG_DISABLED ||
                it == HistoryRecordingDecision.STOPPED_STORAGE_UNAVAILABLE ||
                it == HistoryRecordingDecision.STOPPED_TRANSFER_INTERRUPTED ||
                it == HistoryRecordingDecision.STOPPED_EXTERNALLY_MODIFIED
        }
        val stops = stopped.mapKeys { it.key.toString() }.mapValues { (_, decision) ->
            when (decision) {
                HistoryRecordingDecision.STOPPED_CONFIG_DISABLED -> PARTIAL_CONFIG_DISABLED
                HistoryRecordingDecision.STOPPED_TRANSFER_INTERRUPTED -> PARTIAL_TRANSFER_INTERRUPTED
                HistoryRecordingDecision.STOPPED_EXTERNALLY_MODIFIED -> PARTIAL_EXTERNALLY_MODIFIED
                else -> PARTIAL_STORAGE_UNAVAILABLE
            }
        }
        superseded += stops.keys.filter { it in archived }
        val unsynchronized = stops.filter { (matchId, reason) -> matchId !in archived && synchronizedStops[matchId] != reason }
        if (unsynchronized.isNotEmpty()) {
            activeDatabase.recordRecordingStops(unsynchronized)
            synchronizedStops = synchronizedStops + unsynchronized
        }
        val recordedGaps = recording.firstMissingSequenceByMatchId.mapKeys { it.key.toString() }
        superseded += recordedGaps.keys.filter { it in archived }
        superseded += recording.pendingEvents.map { it.matchId.toString() }.filter { it in archived }
        archiveService.reportSupersededByReplay(superseded)
        val gaps = recordedGaps
            .filter { (matchId, sequence) -> matchId !in archived && sequence < (knownGaps[matchId] ?: Long.MAX_VALUE) }
        if (gaps.isNotEmpty()) {
            activeDatabase.recordGaps(gaps)
            knownGaps = knownGaps + gaps
        }
        val completed = buildSet {
            addAll(recording.decisionsByMatchId.keys)
            addAll(recording.terminalByMatchId.keys)
            addAll(recording.nextSequenceByMatchId.keys)
            addAll(recording.firstMissingSequenceByMatchId.keys)
        }
            .filterTo(mutableSetOf()) { it.toString() in archived }
        // 部分紀錄只從取樣的終點中找；沒有終點時不必查詢。
        val persistedPartial = if (recording.terminalByMatchId.isEmpty()) emptySet() else activeDatabase.readTerminalPartialIds()
        val partial = recording.terminalByMatchId.keys.filterTo(mutableSetOf()) { it.toString() in persistedPartial }
        store.acknowledgeSynchronizedHistory(recording, decisionIds = completed + stopped.keys, metadataIds = completed + partial) { owns(sessionId, finalWrite) }
        // 只記下實際寫入資料庫的那份狀態。取樣之後才出現的變動，以及確認本身造成的變動，都會讓下一次寫入前重新同步。
        // 確認可能因失去修改權而被拒絕，這時不記下同步紀錄，接手的一方寫入時會重新確認。
        synchronizedRecording = recording.takeIf { owns(sessionId, finalWrite) }
    }

    internal companion object {
        /** 狀態查詢遇到 session 交接時讀取權威快照的次數上限。 */
        const val STATUS_SAMPLE_ATTEMPTS = 2

        /** 隔離權威來源未完成或無法繼續的部分紀錄診斷。 */
        const val PARTIAL_TRANSFER_INTERRUPTED: String = "PARTIAL_TRANSFER_INTERRUPTED"

        /** 設定停止的穩定資料庫診斷名稱，不代表完整 Replay。 */
        const val PARTIAL_CONFIG_DISABLED: String = "PARTIAL_CONFIG_DISABLED"

        /** 容量不足造成的部分紀錄診斷，不代表管理員停用總開關。 */
        const val PARTIAL_STORAGE_UNAVAILABLE: String = "PARTIAL_STORAGE_UNAVAILABLE"

        /** 對局被正常流程以外的方式修改後停止的部分紀錄診斷，之後的事件不對應正常的對局過程。 */
        const val PARTIAL_EXTERNALLY_MODIFIED: String = "PARTIAL_EXTERNALLY_MODIFIED"

        /** 資料庫無法使用而暫停記錄時，log 中說明對進行中場次與既有待寫事件的影響。 */
        const val PAUSED_RECORDING_CONSEQUENCE: String =
            "history recording is paused and active matches are marked incomplete; " +
                "already pending events stay in the world save until the database opens again"

        /** 背景 worker 初次重試等待時間。 */
        val INITIAL_RETRY_DELAY = 1.seconds

        /** 背景 worker 重試等待時間上限。 */
        val MAX_RETRY_DELAY = 16.seconds

        /** 用量統計的最大背景更新頻率，不每次事件提交重建快照。 */
        val STORAGE_REFRESH_INTERVAL = 30.seconds

        /** 即使沒有新事件，也定期評估到期政策及可回收空間。 */
        val MAINTENANCE_INTERVAL = 1.minutes
    }
}

/** 每次提交的最大待寫事件數量。 */
const val HISTORY_WRITE_BATCH_SIZE = 64

/** 正常關機時等待最後批次提交的時間上限。 */
val HISTORY_SHUTDOWN_FLUSH_TIMEOUT = 5.seconds

/** 背景寫入閒置時的輪詢間隔。 */
val HISTORY_WRITER_IDLE_POLL_INTERVAL = 250.milliseconds

/** 待寫事件 payload 的持久化版本。 */
private const val PENDING_PAYLOAD_VERSION = 1

/**
 * 把一筆待寫事件編碼成寫進資料庫的紀錄。
 *
 * @param event 權威待寫佇列中的事件。
 * @return 帶有持久化 payload 的紀錄。
 */
fun HistoryRecordingPersistenceMapper.encodePendingRecord(event: HistoryOutboxEvent): PendingHistoryRecord {
    val dto = encodePendingEvent(event)
    return PendingHistoryRecord(
        matchId = dto.matchId,
        sequence = dto.sequence,
        roundNumber = dto.roundNumber,
        occurredAtEpochMillis = dto.occurredAtEpochMillis,
        payloadVersion = PENDING_PAYLOAD_VERSION,
        payload = persistenceJson.encodeToString(HistoryOutboxEventPersistenceDto.serializer(), dto),
    )
}

/**
 * 保留已提交刪除結果的內部管理失敗，不直接傳送給玩家。
 *
 * @property report 失敗前可證實的部分清理結果。
 * @param cause 原始內部例外，僅供 server log。
 */
private class HistoryManagementFailure(val report: HistoryCleanupReport, cause: Exception) : Exception("History cleanup did not finish", cause)
