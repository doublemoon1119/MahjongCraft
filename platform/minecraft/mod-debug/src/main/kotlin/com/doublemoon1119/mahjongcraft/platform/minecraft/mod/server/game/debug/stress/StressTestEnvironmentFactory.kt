package com.doublemoon1119.mahjongcraft.platform.minecraft.mod.server.game.debug.stress

import com.doublemoon1119.mahjongcraft.flow.common.concurrency.CoroutineDispatchers
import com.doublemoon1119.mahjongcraft.flow.server.game.history.HistoryTilePresentationResolver
import com.doublemoon1119.mahjongcraft.flow.server.game.history.generation.HeadlessStepTimer
import com.doublemoon1119.mahjongcraft.flow.server.history.storage.HistoryRetentionCoordinator
import com.doublemoon1119.mahjongcraft.flow.server.history.storage.HistoryWriterStage
import com.doublemoon1119.mahjongcraft.flow.server.state.AuthoritativeStateFailureReporter
import com.doublemoon1119.mahjongcraft.flow.server.state.AuthoritativeStateStore
import com.doublemoon1119.mahjongcraft.format.persistence.history.HistoryRecordingPersistenceMapper
import com.doublemoon1119.mahjongcraft.format.persistence.history.replay.ReplayPresentationNotes
import com.doublemoon1119.mahjongcraft.format.persistence.registry.PersistenceRegistries
import com.doublemoon1119.mahjongcraft.logic.registry.MahjongModuleRegistry
import com.doublemoon1119.mahjongcraft.platform.minecraft.config.MinecraftHistoryConfig
import com.doublemoon1119.mahjongcraft.platform.minecraft.config.MinecraftSqliteHistoryConfig
import com.doublemoon1119.mahjongcraft.platform.minecraft.mod.debug.time.DebugRealTimeClock
import com.doublemoon1119.mahjongcraft.platform.minecraft.mod.logging.mahjongCraftLogger
import com.doublemoon1119.mahjongcraft.platform.minecraft.mod.server.history.HistoryDatabasePath
import com.doublemoon1119.mahjongcraft.platform.minecraft.mod.server.history.retentionPolicy
import com.doublemoon1119.mahjongcraft.platform.minecraft.mod.server.history.storageSettings
import com.doublemoon1119.mahjongcraft.platform.minecraft.server.game.debug.stress.StressHistoryMode
import com.doublemoon1119.mahjongcraft.platform.minecraft.table.space.TableLocationRegistry
import com.doublemoon1119.mahjongcraft.storage.history.sqlite.HISTORY_SHUTDOWN_FLUSH_TIMEOUT
import com.doublemoon1119.mahjongcraft.storage.history.sqlite.HISTORY_WRITER_IDLE_POLL_INTERVAL
import com.doublemoon1119.mahjongcraft.storage.history.sqlite.HISTORY_WRITE_BATCH_SIZE
import com.doublemoon1119.mahjongcraft.storage.history.sqlite.HistoryOutboxWriter
import com.doublemoon1119.mahjongcraft.storage.history.sqlite.JdbcHistoryConnections
import com.doublemoon1119.mahjongcraft.storage.history.sqlite.Slf4jHistoryLog
import com.doublemoon1119.mahjongcraft.storage.history.sqlite.encodePendingRecord
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import net.minecraft.server.MinecraftServer
import java.io.IOException
import java.nio.file.FileAlreadyExistsException
import java.nio.file.Files
import java.nio.file.Path
import java.time.format.DateTimeFormatter
import java.util.concurrent.atomic.AtomicBoolean
import kotlin.time.Duration
import kotlin.uuid.Uuid

/**
 * 建立 [StressTestEnvironment]。
 *
 * @property registries 歷史持久化映射使用的 registry。
 * @property dispatchers 背景工作使用的 dispatcher。
 * @property moduleRegistry 封存 Replay 時解析規則用。
 * @property locations 封存 Replay 時解析場地用。
 * @property presentationNotes 封存 Replay 時為每份桌況附上擺放附註。
 * @property tilePresentationResolver 解算牌譜保存的牌張呈現。
 * @property failureReporter 接收壓力測試狀態交易中已隔離的牌譜記錄與提交通知失敗。
 */
class StressTestEnvironmentFactory(
    private val registries: PersistenceRegistries,
    private val dispatchers: CoroutineDispatchers,
    private val moduleRegistry: MahjongModuleRegistry,
    private val locations: TableLocationRegistry,
    private val presentationNotes: ReplayPresentationNotes,
    private val tilePresentationResolver: HistoryTilePresentationResolver,
    private val failureReporter: AuthoritativeStateFailureReporter,
) {
    private val logger = mahjongCraftLogger(StressTestEnvironmentFactory::class)

    /**
     * 建立環境。[StressHistoryMode.WRITE] 時在 [server] 的存檔資料夾建立這次執行專屬的新壓力測試資料庫。
     *
     * - 無法取得專屬路徑或無法開啟資料庫時，記錄原因並回傳 null（儲存端不可用）。
     * - 取得路徑之後的失敗與取消都保留已建立的檔案並記錄路徑。
     *
     * @param server 用來解析存檔資料夾的伺服器。
     * @param historyMode 歷史處理方式。
     * @return 環境；無法取得路徑或開啟資料庫時為 null。
     */
    @Suppress("SuspendFunSwallowedCancellation") // 取消時先記錄保留的檔案再往外丟，取消沒有被吞掉。
    suspend fun open(server: MinecraftServer, historyMode: StressHistoryMode): StressTestEnvironment? {
        if (historyMode != StressHistoryMode.WRITE) return openAt(HistoryDatabasePath.resolve(server), historyMode)
        // 在建檔的那段工作裡記下路徑：切回呼叫端時才被取消，也知道哪個檔案要保留。
        var reserved: Path? = null
        val path = try {
            reserveDatabasePath(HistoryDatabasePath.resolve(server), onReserved = { reserved = it })
        } catch (cancelled: CancellationException) {
            reserved?.let { logger.info("Kept the stress test history database {} because opening it was cancelled; delete it manually when no longer needed", it) }
            throw cancelled
        } catch (error: IOException) {
            logger.error("Unable to create a stress test history database next to {}", HistoryDatabasePath.resolve(server), error)
            return null
        }
        return try {
            openAt(path, historyMode)
        } catch (cancelled: CancellationException) {
            logger.info("Kept the stress test history database {} because opening it was cancelled; delete it manually when no longer needed", path)
            throw cancelled
        }
    }

    /**
     * 在 [historyDatabase] 旁邊取得這次執行專屬的資料庫路徑。
     *
     * - 先建立所在資料夾。
     * - 依序嘗試 [candidates] 給的檔名：SQLite 附屬檔都不存在，而且主檔以「不存在才建立」建立成功，才佔下這個名稱；否則換下一個。
     * - 同時執行的兩次取得不會拿到同一個路徑；舊執行在背景關檔時，新執行不會開到或刪到它的檔案。
     *
     * @param historyDatabase 正式歷史資料庫路徑，決定放在哪個資料夾。
     * @param candidates 候選檔名；預設為開始時間加隨機尾碼，不會用完。
     * @param onReserved 佔下路徑後、在同一段 I/O 工作裡立即呼叫。
     * @return 已建立空主檔的新路徑。
     * @throws IOException 無法建立資料夾或主檔。
     */
    internal suspend fun reserveDatabasePath(
        historyDatabase: Path,
        candidates: Sequence<String> = generateSequence { databaseFileName() },
        onReserved: (Path) -> Unit = {},
    ): Path = withContext(dispatchers.io) {
        Files.createDirectories(historyDatabase.toAbsolutePath().parent)
        candidates.map(historyDatabase::resolveSibling).first(::tryReserve).also(onReserved)
    }

    /**
     * 嘗試佔下 [path]：SQLite 附屬檔都不存在，而且主檔以「不存在才建立」建立成功。
     *
     * @param path 候選路徑。
     * @return 佔下時為 `true`；撞名時為 `false`。
     */
    private fun tryReserve(path: Path): Boolean {
        if (COMPANION_FILE_SUFFIXES.any { suffix -> Files.exists(path.resolveSibling(path.fileName.toString() + suffix)) }) return false
        return try {
            Files.createFile(path)
            true
        } catch (_: FileAlreadyExistsException) {
            false
        }
    }

    /**
     * 每次執行獨立的資料庫檔名：開始時間加隨機尾碼。
     *
     * @return 檔名。
     */
    private fun databaseFileName(): String = "$DATABASE_FILE_PREFIX${DebugRealTimeClock.localNow().format(FILE_TIMESTAMP)}-${Uuid.random().toHexString().take(RANDOM_SUFFIX_LENGTH)}.sqlite"

    /**
     * 建立環境。[StressHistoryMode.WRITE] 時在 [path] 開啟壓力測試資料庫；[path] 必須是這次執行專屬的路徑（不存在，或是剛佔下的空檔）。
     *
     * @return 環境。資料庫無法開啟時為 null。
     *
     * @param path 壓力測試資料庫所在路徑。
     * @param historyMode 歷史處理方式。
     * @param shutdownFlushTimeout 寫入元件停止時最後寫入的上限。
     * @param closeTimeout 資料庫接收器等停止完成的上限。
     */
    internal suspend fun openAt(
        path: Path,
        historyMode: StressHistoryMode,
        shutdownFlushTimeout: Duration = HISTORY_SHUTDOWN_FLUSH_TIMEOUT,
        closeTimeout: Duration = StressHistorySink.Database.CLOSE_TIMEOUT,
    ): StressTestEnvironment? {
        val historyTimer = HeadlessStepTimer()
        val writerTimer = StressWriterTimer()
        val store = AuthoritativeStateStore(
            historyRecordingEnabled = historyMode != StressHistoryMode.OFF,
            historyRecordingObserver = historyTimer,
            tilePresentationResolver = tilePresentationResolver,
            failureReporter = failureReporter,
            enforcesVenueWriteProofs = true,
        )
        val sink = when (historyMode) {
            StressHistoryMode.WRITE -> openDatabase(store, writerTimer, path, shutdownFlushTimeout, closeTimeout) ?: return null
            StressHistoryMode.ENCODE -> startEncoding(store, writerTimer)
            StressHistoryMode.OFF -> StressHistorySink.Disabled
        }
        return StressTestEnvironment(store, historyMode, historyTimer, writerTimer, sink)
    }

    /**
     * 以正式寫入元件開啟 [path] 的新資料庫。無法開啟時放棄寫入器、保留檔案並記錄路徑，回傳 null。
     *
     * @param store 接收歷史事件的權威狀態來源。
     * @param writerTimer 記錄背景寫入各環節的計時器。
     * @param path 新資料庫的檔案路徑。
     * @param shutdownFlushTimeout 寫入元件停止時最後寫入的上限。
     * @param closeTimeout 接收器等停止完成的上限。
     * @return 可用的資料庫歷史接收器。開啟失敗時為 null。
     */
    @Suppress("SuspendFunSwallowedCancellation") // 取消時先放棄已接上的寫入器，再把取消往外丟，取消沒有被吞掉。
    private suspend fun openDatabase(
        store: AuthoritativeStateStore,
        writerTimer: StressWriterTimer,
        path: Path,
        shutdownFlushTimeout: Duration,
        closeTimeout: Duration,
    ): StressHistorySink.Database? {
        val retention = HistoryRetentionCoordinator(MinecraftHistoryConfig().retentionPolicy()).apply { apply(STRESS_HISTORY_CONFIG.retentionPolicy()) }
        val writer = HistoryOutboxWriter(
            store = store,
            registries = registries,
            dispatchers = dispatchers,
            moduleRegistry = moduleRegistry,
            venueDimension = { venueId -> locations.get(venueId)?.location?.dimensionId },
            presentationNotes = presentationNotes,
            settings = { STRESS_HISTORY_CONFIG.storageSettings() },
            retentionCoordinator = retention,
            log = Slf4jHistoryLog,
            observer = writerTimer,
            shutdownFlushTimeout = shutdownFlushTimeout,
        )
        val sink = StressHistorySink.Database(
            writer = writer,
            databasePath = path,
            closeTimeout = closeTimeout,
            detachAndAwaitClosed = writer::detachAndAwaitClosed,
        )
        // 交出接收器之前由這裡負責它：取消時放棄寫入器，不留下背景工作或資料庫登記。
        val connected = try {
            writer.attach(JdbcHistoryConnections(path))
            writer.status().databaseConnected
        } catch (cancelled: CancellationException) {
            sink.abandon()
            throw cancelled
        }
        return if (connected) sink else null.also { sink.abandon() }
    }

    /**
     * 啟動只編碼不寫入的背景工作。
     *
     * @param store 提供待編碼歷史事件的權威狀態來源。
     * @param writerTimer 記錄背景編碼耗時與事件數的計時器。
     * @return 執行中的編碼接收器。
     */
    private fun startEncoding(store: AuthoritativeStateStore, writerTimer: StressWriterTimer): StressHistorySink.EncodeOnly {
        val mapper = HistoryRecordingPersistenceMapper(registries)
        val failed = AtomicBoolean(false)
        val job = CoroutineScope(SupervisorJob() + dispatchers.io).launch {
            try {
                while (true) {
                    val batch = store.snapshot().historyRecordingState.pendingEvents.take(HISTORY_WRITE_BATCH_SIZE)
                    if (batch.isEmpty()) {
                        delay(HISTORY_WRITER_IDLE_POLL_INTERVAL)
                        continue
                    }
                    val mark = DebugRealTimeClock.elapsed.markNow()
                    batch.forEach { event -> mapper.encodePendingRecord(event) }
                    writerTimer.onStage(HistoryWriterStage.ENCODE, mark.elapsedNow())
                    store.acknowledgeHistoryEvents(batch.mapTo(mutableSetOf()) { it.matchId to it.sequence })
                    writerTimer.onEventsWritten(batch.size)
                    val recording = store.snapshot().historyRecordingState
                    val ended = recording.terminalByMatchId.keys
                    if (ended.isNotEmpty()) store.acknowledgeSynchronizedHistory(recording, decisionIds = emptySet(), metadataIds = ended)
                }
            } catch (cancelled: CancellationException) {
                throw cancelled
            } catch (error: Exception) {
                failed.set(true)
                logger.error("Stress test history encoding failed", error)
            }
        }
        return StressHistorySink.EncodeOnly(job, failed::get)
    }
    private companion object {
        /** 壓力測試資料庫檔名的開頭，與正式歷史資料庫放在同一個資料夾。 */
        const val DATABASE_FILE_PREFIX = "stress-test-history-"

        /** 檔名中的開始時間格式。 */
        val FILE_TIMESTAMP: DateTimeFormatter = DateTimeFormatter.ofPattern("yyyyMMdd-HHmmss")

        /** 檔名中隨機尾碼的長度。 */
        const val RANDOM_SUFFIX_LENGTH = 8

        /** SQLite WAL／SHM 附屬檔的檔名後綴。 */
        val COMPANION_FILE_SUFFIXES: List<String> = listOf("-wal", "-shm")

        /** 記錄全 AI 對局、不清理任何紀錄、磁碟不設實際上限的歷史設定。 */
        val STRESS_HISTORY_CONFIG = MinecraftHistoryConfig(
            enabled = true,
            includeAiMatches = true,
            maxMatches = 0,
            retention = Duration.ZERO,
            sqlite = MinecraftSqliteHistoryConfig(maxDiskMiB = MinecraftSqliteHistoryConfig.MAX_MAX_DISK_MIB),
        )
    }
}
