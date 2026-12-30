package com.doublemoon1119.mahjongcraft.platform.minecraft.mod.server.statistics

import com.doublemoon1119.mahjongcraft.flow.api.statistics.v0.PlayerStatisticsTotals
import com.doublemoon1119.mahjongcraft.flow.common.concurrency.CoroutineDispatchers
import com.doublemoon1119.mahjongcraft.flow.common.game.history.platform.CommittedGameFacts
import com.doublemoon1119.mahjongcraft.flow.common.game.model.Game
import com.doublemoon1119.mahjongcraft.flow.common.game.statistics.platform.CompletedMatchStatistics
import com.doublemoon1119.mahjongcraft.flow.common.game.statistics.platform.MatchStatisticsProjector
import com.doublemoon1119.mahjongcraft.flow.common.game.statistics.platform.PlayerStatisticsItemEvaluator
import com.doublemoon1119.mahjongcraft.flow.common.game.statistics.platform.PlayerStatisticsQuery
import com.doublemoon1119.mahjongcraft.flow.common.game.statistics.platform.toTotals
import com.doublemoon1119.mahjongcraft.flow.server.statistics.MatchStatisticsRecorder
import com.doublemoon1119.mahjongcraft.flow.server.statistics.storage.MatchStatisticsStore
import com.doublemoon1119.mahjongcraft.format.persistence.component.platform.ComponentViewPersistenceRegistry
import com.doublemoon1119.mahjongcraft.logic.registry.ComponentRegistry
import com.doublemoon1119.mahjongcraft.logic.registry.MahjongModuleRegistry
import com.doublemoon1119.mahjongcraft.platform.minecraft.mod.logging.mahjongCraftLogger
import com.doublemoon1119.mahjongcraft.storage.common.sqlite.Slf4jStorageLog
import com.doublemoon1119.mahjongcraft.storage.common.sqlite.SqliteConnections
import com.doublemoon1119.mahjongcraft.storage.statistics.sqlite.SqliteMatchStatisticsStore
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.collectLatest
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.flowOf
import kotlinx.coroutines.launch
import kotlin.time.Duration
import kotlin.time.Duration.Companion.seconds
import kotlin.uuid.Uuid

/**
 * 一個存檔的對局數據：開啟時接上資料庫，對局提交時記下內容，關閉前寫完。
 *
 * - 資料庫無法開啟時這次不記錄也不能查詢，對局與牌譜照常進行。
 * - 記錄不依賴牌譜設定，停用牌譜時仍然記錄。
 * - 用過除錯工具的對局不列入。
 *
 * @property moduleRegistry 取得對局規則 ID 的模組 registry。
 * @param componentRegistry 牌面特徵的投影定義。
 * @property componentViews 牌面特徵的保存轉換。
 * @property evaluator 計算登記的統計項目，進行中的對局與補算共用。
 * @property isExcluded 以場次 UUID 判斷對局是否用過除錯工具。
 * @property dispatchers 提供背景寫入使用的 dispatcher。
 * @property isRecording 伺服器目前是否記錄對局數據。
 */
class MatchStatisticsService(
    private val moduleRegistry: MahjongModuleRegistry,
    componentRegistry: ComponentRegistry,
    private val componentViews: ComponentViewPersistenceRegistry,
    private val evaluator: PlayerStatisticsItemEvaluator,
    private val isExcluded: (Uuid) -> Boolean,
    private val dispatchers: CoroutineDispatchers,
    private val isRecording: () -> Boolean = { true },
) {
    /** 記錄無法寫入或補算的診斷。 */
    private val logger = mahjongCraftLogger(MatchStatisticsService::class)

    /** 由提交的事實取得對局數據內容。 */
    private val projector = MatchStatisticsProjector(moduleRegistry, evaluator, componentRegistry)

    /** 保護 [session] 的發布與撤除。 */
    private val lifecycleLock = Any()

    /** 目前接上的資料庫與寫入工作。沒有接上時為 null。只在持有 [lifecycleLock] 時寫入。 */
    @Volatile
    private var session: Session? = null

    /** 所屬存檔是否已經撤除。撤除後不再接上資料庫。只在持有 [lifecycleLock] 時讀寫。 */
    private var retired = false

    /** 目前可以查詢的對局數據。沒有接上時為 null。 */
    val store: MatchStatisticsStore? get() = session?.store

    /** 補算已經加入、還沒通知的玩家，以規則模組 ID 索引。只由補算的工作讀寫；補算結束或停止時通知並清空。 */
    private val importedPlayers = mutableMapOf<String, MutableSet<Uuid>>()

    /** 接收對局數據的更新。沒有接收者時為 null。 */
    @Volatile
    private var updateListener: ((StatisticsUpdate) -> Unit)? = null

    /** 是否正在由牌譜補算過去的對局。 */
    @Volatile
    internal var isImporting: Boolean = false
        private set

    /**
     * 開啟資料庫、讓內容與存檔一致，並開始寫入之後提交的內容。必須在對局可以改變之前呼叫。
     *
     * @param connections 對局數據資料庫的連線來源。
     * @param savedRevisions 存檔中全部對局的決策修訂，以場次 UUID 索引。
     * @return 無法使用資料庫時的原因。成功時為 null。
     */
    suspend fun attach(connections: SqliteConnections, savedRevisions: Map<Uuid, Long>): Exception? {
        check(session == null) { "Match statistics are already attached" }
        var opened: SqliteMatchStatisticsStore? = null
        var published = false
        try {
            opened = SqliteMatchStatisticsStore.open(connections, componentViews, Slf4jStorageLog)
            opened.reconcile(savedRevisions)
            published = publish(opened)
            return null
        } catch (cancelled: CancellationException) {
            throw cancelled
        } catch (failure: Exception) {
            logger.error("The player statistics database could not be opened; statistics are paused for this session", failure)
            return failure
        } finally {
            if (!published) opened?.close()
        }
    }

    /**
     * 開始寫入 [store]。存檔已經撤除時不開始。
     *
     * @param store 已開啟的資料庫。
     * @return 已經開始時為 true。
     */
    private fun publish(store: SqliteMatchStatisticsStore): Boolean = synchronized(lifecycleLock) {
        if (retired) return@synchronized false
        val recorder = MatchStatisticsRecorder(
            projector = projector,
            isExcluded = isExcluded,
            onCompleted = { match -> updateListener?.invoke(StatisticsUpdate(matchId = match.matchId, ruleModuleId = match.ruleModuleId, playerIds = match.players.map { it.playerId }.toSet())) },
            isRecording = isRecording,
            onFailure = { failure -> logger.error("Player statistics could not be written to {}; retrying", store.location, failure) },
        )
        val scope = CoroutineScope(SupervisorJob() + dispatchers.io)
        session = Session(store = store, recorder = recorder, scope = scope, writing = scope.launch { recorder.writeAll(store) })
        true
    }

    /**
     * 設定接收對局數據更新的對象，取代之前的對象。在對局或補算的內容寫入之後從背景執行緒呼叫，必須立即返回且不得丟出例外。
     *
     * @param listener 接收更新。null 時不再通知。
     */
    fun setUpdateListener(listener: ((StatisticsUpdate) -> Unit)?) {
        updateListener = listener
    }

    /**
     * 讀取一位玩家在各規則的累計對局數據。
     *
     * @param playerId 玩家 UUID。
     * @return 每個打過的規則一筆，最近打過的在前。沒有接上資料庫時為 null。
     */
    suspend fun readTotals(playerId: Uuid): List<PlayerStatisticsTotals>? {
        val store = store ?: return null
        return store.readPlayedRuleModuleIds(playerId).map { ruleModuleId ->
            store.readStatistics(playerId, PlayerStatisticsQuery(ruleModuleId)).toTotals(playerId, ruleModuleId)
        }
    }

    /**
     * 收下一次權威交易的事實。必須依提交順序呼叫，不等待寫入。沒有接上資料庫時略過。
     *
     * @param facts 已提交的事實。
     */
    fun onCommitted(facts: CommittedGameFacts) {
        session?.recorder?.onCommitted(facts)
    }

    /**
     * 不列入進行中的對局，例如剛使用過除錯工具的對局。在這個場地的寫入持有內呼叫。
     *
     * @param game 目前的對局。
     */
    fun exclude(game: Game) {
        session?.recorder?.exclude(game)
    }

    /**
     * 在背景由牌譜補算還沒列入的對局。沒有接上資料庫時不做事。
     *
     * 每次開啟存檔與恢復記錄時都執行：牌譜可能晚於對局結束才寫完，沒有記錄的對局也要等打完才有完整的牌譜。停止記錄時中斷補算。
     *
     * @param scope 執行補算的作用域。取消時停止，下次開啟存檔接著補算。
     * @param enabled 是否記錄對局數據，每次變為 true 時補算。
     * @param import 以對局數據的儲存、統計項目的計算與規則模組進行補算，全部牌譜都處理完時回傳 true。
     * @return 補算的工作。沒有接上資料庫時為 null。
     */
    fun startImport(scope: CoroutineScope, enabled: Flow<Boolean> = flowOf(true), import: suspend (MatchStatisticsStore, PlayerStatisticsItemEvaluator, MahjongModuleRegistry) -> Boolean): Job? {
        val store = session?.store ?: return null
        return scope.launch {
            enabled.distinctUntilChanged().collectLatest { if (it) importFrom(store, import) }
        }
    }

    /**
     * 執行一次補算。失敗時記錄原因，不影響之後的補算。
     *
     * @param store 對局數據資料庫。
     * @param import 補算的方式。
     */
    private suspend fun importFrom(store: MatchStatisticsStore, import: suspend (MatchStatisticsStore, PlayerStatisticsItemEvaluator, MahjongModuleRegistry) -> Boolean) {
        try {
            isImporting = true
            if (!import(collectingImports(store), evaluator, moduleRegistry)) logger.info("Importing player statistics from the match history stopped early; it continues the next time the world opens")
        } catch (cancelled: CancellationException) {
            throw cancelled
        } catch (failure: Exception) {
            logger.warn("Player statistics of earlier matches could not be imported; it is tried again the next time the world opens", failure)
        } finally {
            isImporting = false
            announceImported()
        }
    }

    /** 通知補算加入的對局，每個規則一次。補算被取消時也通知：已經加入的對局之後不會再補算。 */
    private fun announceImported() {
        val imported = importedPlayers.map { (ruleModuleId, playerIds) -> StatisticsUpdate(matchId = null, ruleModuleId = ruleModuleId, playerIds = playerIds.toSet()) }
        importedPlayers.clear()
        imported.forEach { updateListener?.invoke(it) }
    }

    /**
     * 補算使用的儲存，另外記下有新對局的玩家。
     *
     * @param store 對局數據資料庫。
     * @return 寫入 [store] 的儲存。
     */
    private fun collectingImports(store: MatchStatisticsStore): MatchStatisticsStore = object : MatchStatisticsStore by store {
        override suspend fun importCompleted(matches: List<CompletedMatchStatistics>): Int {
            // 被取消或失敗時無法得知是否已經寫入，仍然記下，避免漏掉通知。
            var mayHaveAdded = true
            try {
                return store.importCompleted(matches).also { mayHaveAdded = it > 0 }
            } finally {
                if (mayHaveAdded) remember(matches)
            }
        }

        /** 記下 [matches] 的玩家。 */
        private fun remember(matches: List<CompletedMatchStatistics>) {
            matches.forEach { match -> importedPlayers.getOrPut(match.ruleModuleId) { mutableSetOf() } += match.players.map { it.playerId } }
        }
    }

    /** 寫完已經收下的內容後關閉資料庫。被取消時不再寫入，直接關閉。沒有接上時不做事。 */
    suspend fun detach() {
        val current = synchronized(lifecycleLock) { session.also { session = null } } ?: return
        try {
            current.recorder.close()
            current.writing.join()
        } finally {
            current.end()
        }
        if (!current.store.awaitClosed(CLOSE_TIMEOUT)) logger.warn("The player statistics database {} was not closed within {}", current.store.location, CLOSE_TIMEOUT)
    }

    /** 所屬存檔撤除時呼叫：不等待寫入，直接停止並關閉資料庫，之後不再接上。可從任何執行緒呼叫，可重複呼叫。 */
    fun retire() {
        synchronized(lifecycleLock) {
            retired = true
            session.also { session = null }
        }?.end()
    }

    /**
     * 一次接上的資料庫與寫入工作。
     *
     * @property store 對局數據資料庫。
     * @property recorder 收下並依序寫入內容。
     * @property scope 寫入工作的作用域。
     * @property writing 寫入工作。
     */
    private class Session(
        val store: SqliteMatchStatisticsStore,
        val recorder: MatchStatisticsRecorder,
        val scope: CoroutineScope,
        val writing: Job,
    ) {
        /** 停止寫入並要求關閉資料庫，不等待。 */
        fun end() {
            recorder.close()
            scope.cancel()
            store.close()
        }
    }

    private companion object {
        /** 等待資料庫關閉的上限。 */
        val CLOSE_TIMEOUT: Duration = 2.seconds
    }
}
