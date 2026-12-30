package com.doublemoon1119.mahjongcraft.storage.history.sqlite

import com.doublemoon1119.mahjongcraft.flow.common.concurrency.CoroutineDispatchers
import com.doublemoon1119.mahjongcraft.flow.common.error.platform.ExtensionFailurePolicy
import com.doublemoon1119.mahjongcraft.flow.common.game.history.platform.HistoryOutboxEvent
import com.doublemoon1119.mahjongcraft.flow.common.game.history.platform.HistoryTransferResult
import com.doublemoon1119.mahjongcraft.flow.server.game.automation.AiDecisionExecutor
import com.doublemoon1119.mahjongcraft.flow.server.game.history.HistoryTilePresentationResolverImpl
import com.doublemoon1119.mahjongcraft.flow.server.game.history.generation.HeadlessFlowHistoryRuntime
import com.doublemoon1119.mahjongcraft.flow.server.game.history.generation.HeadlessHistoryMatchRunner
import com.doublemoon1119.mahjongcraft.flow.server.game.history.generation.HeadlessHistoryProgress
import com.doublemoon1119.mahjongcraft.flow.server.game.history.generation.HeadlessHistoryRunLimits
import com.doublemoon1119.mahjongcraft.flow.server.game.history.generation.HeadlessHistoryScenario
import com.doublemoon1119.mahjongcraft.flow.server.headless.HeadlessFlowRegistries
import com.doublemoon1119.mahjongcraft.flow.server.history.storage.HistoryManagementResult
import com.doublemoon1119.mahjongcraft.flow.server.history.storage.HistoryRetentionCoordinator
import com.doublemoon1119.mahjongcraft.flow.server.history.storage.HistoryStorageSettings
import com.doublemoon1119.mahjongcraft.flow.server.state.AuthoritativeStateStore
import com.doublemoon1119.mahjongcraft.format.persistence.history.replay.ReplayPresentationNotes
import com.doublemoon1119.mahjongcraft.format.persistence.registry.PersistenceRegistries
import com.doublemoon1119.mahjongcraft.logic.registry.platform.MahjongModuleRegistryImpl
import com.doublemoon1119.mahjongcraft.rules.riichi.logic.config.RiichiGameLength
import com.doublemoon1119.mahjongcraft.rules.riichi.logic.config.RiichiRuleConfig
import com.doublemoon1119.mahjongcraft.rules.taiwan.logic.config.TaiwanGameLength
import com.doublemoon1119.mahjongcraft.rules.taiwan.logic.config.TaiwanRuleConfig
import com.doublemoon1119.mahjongcraft.rules.testing.bundledHeadlessFlowRegistries
import com.doublemoon1119.mahjongcraft.rules.testing.bundledPersistenceRegistries
import com.doublemoon1119.mahjongcraft.rules.testing.registerBundledRuleModules
import com.doublemoon1119.mahjongcraft.rules.testing.seededRandomMoveHeadlessFlowRegistries
import com.doublemoon1119.mahjongcraft.storage.common.sqlite.Slf4jStorageLog
import com.doublemoon1119.mahjongcraft.testing.flow.common.game.testMatchSeed
import com.doublemoon1119.mahjongcraft.testing.flow.time.ManualTimeSource
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.take
import java.nio.file.Path
import java.sql.Connection
import java.sql.DriverManager
import java.util.concurrent.atomic.AtomicLong
import kotlin.time.Clock
import kotlin.time.Duration
import kotlin.time.Duration.Companion.milliseconds
import kotlin.time.Instant
import kotlin.uuid.Uuid

/**
 * 以正式 Flow、內建 AI 策略、正式 writer 與 SQLite 產生歷史記錄的測試工具。
 *
 * 生成的對局不加入線上遊戲與房間狀態。以固定種子開局，初級 AI 遇到相同局面做相同選擇，因此內容每次相同。
 *
 * @property clock 生成來源、live store 與 writer 共用的時鐘。
 */
internal class HistoryGenerationFixture(private val clock: Clock = SteppingClock(FIXTURE_EPOCH_MILLIS)) {
    /** 生成來源使用的擴充型別轉換表。 */
    private val headlessRegistries = bundledHeadlessFlowRegistries()

    /**
     * 在同一個正式 writer session 中生成並確認一場隔離對局。
     *
     * @param runtime 隔離的四 AI Flow runtime。
     * @param writer 正式 SQLite outbox writer。
     * @param liveStore writer 使用的獨立 live store。
     * @param path writer 所附加的 SQLite 檔案，只用來開驗證連線。
     * @param session writer session 識別碼。
     * @param maxBatches 最多轉移的批次數。未達結束前停止時，對局留在未完成狀態，已轉移的事件留在待封存列。
     * @param onTransferred 每批事件由 writer 接受後收到那一批事件。
     * @return 已由 writer 寫入並由來源確認的事件數。
     */
    suspend fun generate(
        runtime: HeadlessFlowHistoryRuntime,
        writer: HistoryOutboxWriter,
        liveStore: AuthoritativeStateStore,
        path: Path,
        session: Uuid,
        maxBatches: Int = Int.MAX_VALUE,
        onTransferred: suspend (List<HistoryOutboxEvent>) -> Unit = {},
    ): Int = DriverManager.getConnection("jdbc:sqlite:${path.toAbsolutePath()}").use { connection ->
        var begun = false
        var acknowledged = 0
        // 生成中斷時附上 writer 當下的狀態與最後的錯誤，失敗訊息直接指出寫入端發生了什麼。
        try {
            HeadlessHistoryMatchRunner(
                runtime = runtime,
                limits = HeadlessHistoryRunLimits(maxDuration = Duration.INFINITE, transferWaitTimeout = Duration.INFINITE),
            ).events().take(maxBatches).collect { progress ->
                if (!begun) {
                    val game = checkNotNull(progress.game)
                    val begin = writer.beginGeneration(game, session)
                    val result = checkNotNull(begin as? HistoryManagementResult.Success) { "The writer did not begin the generation: $begin" }
                    check(result.value) { "The live writer store must accept the isolated generation." }
                    begun = true
                }
                val ids = transfer(writer, liveStore, connection, progress, session)
                if (ids.isNotEmpty()) onTransferred(progress.events)
                runtime.store.acknowledgeHistoryEvents(ids)
                acknowledged += ids.size
            }
        } catch (cancelled: CancellationException) {
            throw cancelled
        } catch (error: IllegalStateException) {
            throw IllegalStateException(
                "History generation stopped: ${error.message}; storage available: ${liveStore.isHistoryStorageAvailable}, writer: ${writer.status()}",
                error,
            )
        }
        acknowledged
    }

    /**
     * 建立包含正式 Flow 與內建 AI 策略的隔離四 AI 對局。以固定種子開局，初級 AI 遇到相同局面做相同選擇，因此結果每次相同。
     *
     * @param seed 決定對局種子的數字。同一個測試需要多場不同對局時傳入不同數字。
     * @param scenario 對局規則與場長。預設為日麻東風戰。
     * @param registries 對局使用的規則與 AI。預設為內建 AI。
     * @return 已建立且尚未推進的隔離歷史生成 runtime。
     */
    suspend fun runtime(seed: Int, scenario: HeadlessHistoryScenario = RIICHI_EAST, registries: HeadlessFlowRegistries = headlessRegistries): HeadlessFlowHistoryRuntime = HeadlessFlowHistoryRuntime.create(
        scenario = scenario,
        registries = registries,
        store = AuthoritativeStateStore(
            historyRecordingEnabled = true,
            historyClock = clock,
            tilePresentationResolver = HistoryTilePresentationResolverImpl(registries.moduleRegistry, registries.componentRegistry),
            enforcesVenueWriteProofs = true,
        ),
        decisionExecutor = AiDecisionExecutor.direct(failurePolicy = ExtensionFailurePolicy.Default),
        matchSeed = testMatchSeed(seed),
    )

    /**
     * 建立以隨機出牌 AI 打的日麻東風戰，其他同 [runtime]。不關心打法的測試用它省下 AI 思考時間。
     *
     * @param seed 決定對局種子與出牌選擇的數字。
     * @return 已建立且尚未推進的隔離歷史生成 runtime。
     */
    suspend fun randomMoveRuntime(seed: Int): HeadlessFlowHistoryRuntime = runtime(seed, registries = seededRandomMoveHeadlessFlowRegistries(seed))

    /**
     * 建立使用正式 persistence registry 與 SQLite writer 的測試實例。
     *
     * @param store writer 使用的獨立 live store，不包含生成 runtime 的遊戲。
     * @param historyConfig 此測試 session 的歷史資格設定。
     * @param registries writer 使用的 persistence registry。
     * @return 尚未附加 SQLite 檔案的 writer。
     */
    fun writer(
        store: AuthoritativeStateStore,
        historyConfig: HistoryStorageSettings = historySettings(includeAiMatches = true),
        registries: PersistenceRegistries = bundledPersistenceRegistries(),
    ): HistoryOutboxWriter = HistoryOutboxWriter(
        store = store,
        registries = registries,
        dispatchers = TestDispatchers,
        moduleRegistry = MahjongModuleRegistryImpl().also(::registerBundledRuleModules),
        venueDimension = { null },
        presentationNotes = ReplayPresentationNotes.NONE,
        settings = { historyConfig },
        retentionCoordinator = HistoryRetentionCoordinator(historySettings().retention),
        log = Slf4jStorageLog,
        shutdownFlushTimeout = Duration.INFINITE,
        clock = clock,
        timeSource = ManualTimeSource(),
    )

    /**
     * 將 runner 批次交給正式 writer，僅回傳已由 writer 寫入 SQLite 並從 live store 排空的事件識別碼。
     *
     * @param writer 正式歷史 outbox writer。
     * @param liveStore writer 所屬的獨立 live store。
     * @param connection 僅查詢本批穩定序號的驗證連線，不讀取整場 payload。
     * @param progress 生成 runtime 發出的不可變批次。
     * @param session writer session 識別碼。
     * @return 可由來源 runtime 確認移除的事件識別碼。
     */
    private suspend fun transfer(
        writer: HistoryOutboxWriter,
        liveStore: AuthoritativeStateStore,
        connection: Connection,
        progress: HeadlessHistoryProgress,
        session: Uuid,
    ): Set<Pair<Uuid, Long>> {
        if (progress.events.isEmpty()) {
            if (progress.terminal) {
                val terminal = progress.snapshot.historyRecordingState.terminalByMatchId[progress.matchId]
                check(terminal?.completed == true) { "Completed generation must provide terminal proof." }
                val result = writer.finishGeneration(
                    matchId = progress.matchId,
                    terminal = terminal,
                    sessionId = session,
                )
                check(result is HistoryManagementResult.Success) { "Terminal evidence must be durably archived." }
                check(result.value.replayBytes[progress.matchId.toString()] != null) { "Completed replay must be present." }
                check(progress.matchId.toString() !in result.value.pruned) { "Completed replay must not be pruned immediately." }
            }
            return emptySet()
        }
        // 只有忙碌與等待容量會重試，其他結果直接中止生成並附上 writer 狀態。
        while (true) {
            val result = writer.appendGeneration(progress.matchId, progress.events, session)
            val transfer = (result as? HistoryManagementResult.Success)?.value
            when {
                transfer == HistoryTransferResult.ACCEPTED -> break
                transfer == HistoryTransferResult.STOPPED -> return emptySet()
                transfer == HistoryTransferResult.WAITING_FOR_CAPACITY || result is HistoryManagementResult.Busy -> delay(10.milliseconds)
                else -> error("The writer did not accept the batch: $result")
            }
        }
        check(
            liveStore.snapshot().historyRecordingState.pendingEvents.none { event ->
                progress.events.any { it.matchId == event.matchId && it.sequence == event.sequence }
            },
        ) { "Source acknowledgement must follow the writer's durable SQLite commit." }
        connection.prepareStatement("SELECT COUNT(*) FROM history_pending_event WHERE match_id = ? AND sequence BETWEEN ? AND ?").use { statement ->
            statement.setString(1, progress.matchId.toString())
            statement.setLong(2, progress.events.first().sequence)
            statement.setLong(3, progress.events.last().sequence)
            statement.executeQuery().use { rows ->
                check(rows.next() && rows.getInt(1) == progress.events.size) { "Every acknowledged event must have a durable SQLite record." }
            }
        }
        if (progress.terminal) {
            val terminal = progress.snapshot.historyRecordingState.terminalByMatchId[progress.matchId]
            check(terminal?.completed == true) { "Completed generation must provide terminal proof." }
            val finish = writer.finishGeneration(
                matchId = progress.matchId,
                terminal = terminal,
                sessionId = session,
            )
            check(finish is HistoryManagementResult.Success) { "Terminal evidence must be durably archived." }
            check(finish.value.replayBytes[progress.matchId.toString()] != null) { "Completed replay must be present." }
            check(progress.matchId.toString() !in finish.value.pruned) { "Completed replay must not be pruned immediately." }
        }
        return progress.events.map { it.matchId to it.sequence }.toSet()
    }

    /** 建立不含任何正式遊戲或房間的有界 live writer store。 */
    fun liveStore(): AuthoritativeStateStore = AuthoritativeStateStore(
        historyRecordingEnabled = true,
        historyClock = clock,
        maxPendingHistoryEvents = 256,
    )

    /** 測試使用的非阻塞 dispatcher 邊界。 */
    private object TestDispatchers : CoroutineDispatchers {
        override val default = Dispatchers.Default
        override val io = Dispatchers.IO
        override val main = Dispatchers.Default
        override val aiDecision = Dispatchers.Default
        override val aiDecisionParallelism = 1
    }

    /**
     * 從 [start] 開始、每次讀取前進一毫秒的時鐘。
     *
     * @param start 第一次讀取回傳的 epoch 毫秒。
     */
    class SteppingClock(start: Long) : Clock {
        /** 下一次讀取回傳的 epoch 毫秒。 */
        private val next = AtomicLong(start)

        override fun now(): Instant = Instant.fromEpochMilliseconds(next.getAndIncrement())
    }

    companion object {
        /** 日麻東風戰。 */
        val RIICHI_EAST: HeadlessHistoryScenario = HeadlessHistoryScenario("test:riichi_east", RiichiRuleConfig(gameLength = RiichiGameLength.East))

        /** 台灣麻將東風圈。補花時一筆交易依序呈現多段桌面。 */
        val TAIWAN_EAST: HeadlessHistoryScenario = HeadlessHistoryScenario("test:taiwan_east", TaiwanRuleConfig(gameLength = TaiwanGameLength.East))

        /** 預設時鐘的起點。 */
        private const val FIXTURE_EPOCH_MILLIS = 1_700_000_000_000L
    }
}

/**
 * 開一個驗證用的資料庫連線執行 [block]，結束後關閉。
 *
 * @param path SQLite 檔案。
 * @param block 讀取資料庫的動作。
 * @return [block] 的結果。
 */
internal suspend inline fun <T> withDatabase(path: Path, block: (SqliteHistoryStore) -> T): T {
    val database = openHistory(path)
    try {
        return block(database)
    } finally {
        database.close()
    }
}
