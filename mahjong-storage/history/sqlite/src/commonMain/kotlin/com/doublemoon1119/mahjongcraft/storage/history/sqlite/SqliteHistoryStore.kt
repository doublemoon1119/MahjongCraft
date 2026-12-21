package com.doublemoon1119.mahjongcraft.storage.history.sqlite

import app.cash.sqldelight.async.coroutines.awaitAsList
import app.cash.sqldelight.async.coroutines.awaitAsOne
import app.cash.sqldelight.db.SqlDriver
import com.doublemoon1119.mahjongcraft.flow.api.extension.v0.parseCanonicalUuid
import com.doublemoon1119.mahjongcraft.flow.common.concurrent.internal.synchronizedOn
import com.doublemoon1119.mahjongcraft.flow.common.game.history.platform.HistoryPruningConfirmation
import com.doublemoon1119.mahjongcraft.flow.server.history.storage.HistoryDatabaseStatistics
import com.doublemoon1119.mahjongcraft.flow.server.history.storage.HistoryDiskRecovery
import com.doublemoon1119.mahjongcraft.flow.server.history.storage.HistoryDiskUsage
import com.doublemoon1119.mahjongcraft.flow.server.history.storage.HistoryRetentionCandidate
import com.doublemoon1119.mahjongcraft.flow.server.history.storage.HistoryStore
import com.doublemoon1119.mahjongcraft.flow.server.history.storage.HistoryStoredMatchState
import com.doublemoon1119.mahjongcraft.storage.history.sqlite.db.HistoryDatabase
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.Job
import kotlinx.coroutines.NonCancellable
import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext
import kotlinx.coroutines.withTimeoutOrNull
import kotlinx.io.IOException
import kotlin.coroutines.ContinuationInterceptor
import kotlin.time.Duration

/**
 * 單一伺服器存檔的 SQLite 歷史資料庫邊界。
 *
 * - 資料庫在哪裡、如何連線由 [SqliteHistoryConnections] 決定。
 * - 會暫停的操作自己切換到 [SqliteHistoryConnections.dispatcher]，可從任何執行緒呼叫。
 * - 兩次操作之間留著一條連線重複使用，到 [close] 為止檔案都在使用中；操作失敗或被取消時關閉它用的連線。
 * - 每一次交易與直接連線都先取得使用權；[close] 之後不再給出新的使用權，等正在使用的操作全部結束才算關閉。
 * - 交易由 [leasedTransaction] 自己開始與結束：成功時提交，失敗或被取消時回滾，不重試。同一個協程工作在交易中再次呼叫時加入
 *   原本的交易。
 * - 會寫入的交易以 [leasedWriteTransaction] 一開始就取得寫入鎖，讀到的內容不會在寫入前被其他連線的提交弄舊。
 *
 * @property connections 建立資料庫連線的來源。
 * @property log 接收 SQL 記錄與無法還原的 Replay 等診斷。
 */
class SqliteHistoryStore private constructor(
    internal val connections: SqliteHistoryConnections,
    private val log: HistoryLog,
) : HistoryStore {
    /** 記錄無法還原的 Replay 等讀取診斷。 */
    internal val logger = HistoryLogger(log, "SqliteHistoryStore")

    /** 資料庫的位置。 */
    val location: String
        get() = connections.location

    /** 保護使用權計數與關閉狀態。 */
    private val lease = Any()

    /** 目前持有使用權的操作數。只在持有 [lease] 時讀寫。 */
    private var users = 0

    /** 是否已經要求關閉。只在持有 [lease] 時讀寫。 */
    private var closing = false

    /** 是否已經開始收尾。只在持有 [lease] 時讀寫，讓收尾只做一次。 */
    private var finishing = false

    /**
     * 上一次操作留下、可以直接重複使用的連線。只在持有 [lease] 時讀寫。
     *
     * 關閉最後一條連線時，SQLite 會把 WAL 寫回主檔並刪除 sidecar，下一次操作又要重建。留著一條連線可以省去每次操作的這些成本。
     */
    private var idle: SqlDriver? = null

    /** 第一個沒有成功關閉的連線的失敗。只在持有 [lease] 時讀寫。 */
    private var closeFailure: Throwable? = null

    /** 最後一個使用權歸還、連線都關閉時完成；有連線沒有成功關閉時以那個失敗結束。 */
    private val closedSignal = CompletableDeferred<Unit>()

    /** 這個資料庫進行中的交易在協程環境中的鍵。 */
    private val transactionKey = RunningHistoryTransaction.Key()

    /**
     * 要求關閉：之後新的使用權請求拋出 [IllegalStateException]；已取得使用權的操作全部結束後才算關閉。可重複呼叫，可從任何執行緒呼叫。
     *
     * 沒有使用者時在呼叫端的執行緒關閉留著的連線，可能要等磁碟。
     */
    fun close() {
        refuseNewOperations()
        finishIfUnused()
    }

    /**
     * 只讓之後新的使用權請求拋出 [IllegalStateException]，不關閉留著的連線。
     *
     * 關閉連線可能要把 WAL 寫回主檔。不能等待磁碟的執行緒先呼叫這裡，再以 [onDispatcher] 呼叫 [close]。
     */
    internal fun refuseNewOperations() {
        synchronizedOn(lease) { closing = true }
    }

    /** 已要求關閉而且沒有使用者時，關閉留著的連線並完成關閉。 */
    private fun finishIfUnused() {
        val unused = synchronizedOn(lease) {
            if (!closing || users > 0 || finishing) return
            finishing = true
            idle.also { idle = null }
        }
        unused?.let(::closeConnection)
        val failure = synchronizedOn(lease) { closeFailure }
        if (failure == null) closedSignal.complete(Unit) else closedSignal.completeExceptionally(failure)
    }

    /**
     * 關閉一條不再使用的連線。失敗時記錄警告並記住失敗，使用它的操作已經完成，不受影響。
     *
     * @param connection 要關閉的連線。
     */
    private fun closeConnection(connection: SqlDriver) {
        try {
            connection.close()
        } catch (failure: Exception) {
            logger.warn("History database $location could not close its connection", failure)
            rememberCloseFailure(failure)
        }
    }

    /**
     * 記住第一個沒有成功關閉的連線的失敗，等待關閉的一方會得知檔案可能仍被占用。
     *
     * @param failure 關閉連線時的失敗。
     */
    private fun rememberCloseFailure(failure: Throwable) {
        synchronizedOn(lease) { if (closeFailure == null) closeFailure = failure }
    }

    /**
     * 在使用權內執行一次交易。
     *
     * - 取得一條連線，以 `BEGIN DEFERRED` 開始交易後執行 [statement]：正常結束時提交，拋出任何例外時回滾再原樣拋出。
     * - 提交之前被取消時回滾；已經開始的提交與回滾會執行到結束。
     * - 回滾本身失敗時，那個失敗附在原本的例外上。
     * - 同一個協程工作已在這個資料庫的交易中時，直接在原本的交易裡執行：內層的例外若被呼叫端接住，不影響外層提交；外層失敗時
     *   內層的寫入一併回滾。
     * - [statement] 只能為了執行自己的語句而暫停，不等待其他工作。其他工作若也要寫入，會一直等到這次交易結束。
     *
     * @param T 結果型別。
     * @param statement 交易內容。
     * @return 交易結果。
     * @throws IllegalStateException 已經要求關閉，或在交易內容另外啟動的協程中呼叫時。
     */
    internal suspend fun <T> leasedTransaction(statement: suspend HistoryTransaction.() -> T): T = joinOrBegin(writes = false, statement = statement)

    /**
     * 在使用權內執行一次會寫入的交易，其餘行為同 [leasedTransaction]。
     *
     * - 交易以 [SqliteHistoryConnections.beginWrite] 開始，一開始就取得寫入鎖；另一條連線（例如外部的 SQLite 工具）正在寫入時，
     *   等它結束，逾時才失敗。
     * - 先讀後寫的交易因此不會在讀取之後、第一次寫入之前被別的連線提交搶先，以致無法寫入。
     * - 已在會寫入的交易中時加入原本的交易。已在只讀取的交易中時失敗，因為它沒有寫入鎖。
     *
     * @param T 結果型別。
     * @param statement 交易內容。
     * @return 交易結果。
     */
    internal suspend fun <T> leasedWriteTransaction(statement: suspend HistoryTransaction.() -> T): T = joinOrBegin(writes = true, statement = statement)

    /**
     * 加入目前的交易，不在交易中時開始一次新的交易。
     *
     * @param T 結果型別。
     * @param writes 是否會寫入。
     * @param statement 交易內容。
     * @return 交易結果。
     */
    private suspend fun <T> joinOrBegin(writes: Boolean, statement: suspend HistoryTransaction.() -> T): T {
        val context = currentCoroutineContext()
        val running = context[transactionKey]
        if (running != null) {
            check(running.owner === context[Job]) { "A history transaction can only be joined by the coroutine that runs it" }
            check(running.writes || !writes) { "A history transaction that only reads cannot be joined by a write" }
            return running.transaction.statement()
        }
        // 取得使用權時已切換 dispatcher。交易開始後不能再切換，切換會換成新的工作，內層就認不出外層的交易。
        return withConnection(createIfMissing = true) { connection ->
            connection.inTransaction(begin = if (writes) connections.beginWrite else "BEGIN DEFERRED") {
                val driver = StoreConnectionDriver(connection, log)
                val element = RunningHistoryTransaction(key = transactionKey, transaction = HistoryTransaction(driver), writes = writes)
                try {
                    withContext(element) {
                        element.owner = currentCoroutineContext()[Job]
                        element.transaction.statement()
                    }
                } finally {
                    driver.invalidate()
                }
            }
        }
    }

    /**
     * 取得使用權與一條連線後執行 [action]，結束時歸還使用權。
     *
     * - 有留著的連線時直接使用，否則開新的連線。
     * - 成功之後留著一條連線給下一次使用，多出來的關閉。失敗或被取消時關閉連線，不留下狀態不明的連線。
     *
     * @param T 結果型別。
     * @param createIfMissing 開新的連線時，資料庫不存在是否建立。
     * @param action 使用連線的操作。
     * @return [action] 的結果。
     */
    @Suppress("SuspendFunSwallowedCancellation") // 失敗或被取消時先關閉連線，再原樣拋出。
    private suspend fun <T> withConnection(createIfMissing: Boolean, action: suspend (SqlDriver) -> T): T = withLease {
        val connection = synchronizedOn(lease) { idle.also { idle = null } } ?: connections.connect(createIfMissing)
        val result = try {
            action(connection)
        } catch (failure: Throwable) {
            try {
                connection.close()
            } catch (closeFailure: Throwable) {
                failure.addSuppressed(closeFailure)
                rememberCloseFailure(closeFailure)
            }
            throw failure
        }
        val kept = synchronizedOn(lease) { (idle == null && !closing).also { if (it) idle = connection } }
        if (!kept) closeConnection(connection)
        result
    }

    /**
     * 切換到 [SqliteHistoryConnections.dispatcher] 執行 [action]。已經在那裡時直接執行。
     *
     * @param T 結果型別。
     * @param action 會占用執行緒的操作。
     * @return [action] 的結果。
     */
    internal suspend fun <T> onDispatcher(action: suspend () -> T): T = connections.onDispatcher(action)

    /**
     * 在資料庫的 dispatcher 上取得使用權後執行 [action]，結束時歸還；歸還最後一個使用權時若已要求關閉，就完成關閉。
     *
     * @param T 結果型別。
     * @param action 使用資料庫的操作。
     * @return [action] 的結果。
     * @throws IllegalStateException 已經要求關閉時拋出。
     */
    private suspend fun <T> withLease(action: suspend () -> T): T = onDispatcher {
        synchronizedOn(lease) {
            check(!closing) { "History database $location is closed" }
            users++
        }
        try {
            action()
        } finally {
            synchronizedOn(lease) { users-- }
            finishIfUnused()
        }
    }

    /**
     * 等這個資料庫真正關閉：已要求關閉，而且最後一個使用者已歸還使用權。[close] 只提出要求，仍有使用者時會先返回。
     *
     * @param timeout 最多等待的時間。
     * @return 在 [timeout] 內關閉時為 `true`；逾時或有連線沒有成功關閉時為 `false`，此時檔案可能仍被占用。取消向呼叫端傳遞。
     */
    suspend fun awaitClosed(timeout: Duration): Boolean = try {
        withTimeoutOrNull(timeout) { closedSignal.await() } != null
    } catch (cancelled: CancellationException) {
        throw cancelled
    } catch (_: Throwable) {
        false
    }

    /**
     * 以資料表識別欄位讀取保存分類與列數，不載入任何事件或 Replay 內容。
     *
     * @return 單一交易內取得的資料庫統計。
     */
    override suspend fun readStatistics(): HistoryDatabaseStatistics = leasedTransaction {
        val tombstones = database.historyTombstoneQueries.matchIds().awaitAsList().toSet()
        val ids = mutableSetOf<String>().apply {
            addAll(database.historyMatchQueries.matchIds().awaitAsList())
            addAll(database.historyReplayQueries.matchIds().awaitAsList())
            addAll(database.historyPendingEventQueries.distinctMatchIds().awaitAsList())
            addAll(database.historyGapQueries.matchIds().awaitAsList())
            addAll(database.historyRecordingStopQueries.matchIds().awaitAsList())
            addAll(database.historyTerminalQueries.matchIds().awaitAsList())
            addAll(database.historyParticipantQueries.distinctMatchIds().awaitAsList())
            addAll(database.historyRoundQueries.distinctMatchIds().awaitAsList())
        }
        val complete = database.historyMatchQueries.completedMatchIds().awaitAsList().toSet()
        val replay = database.historyReplayQueries.matchIds().awaitAsList().toSet()
        val interrupted = database.historyTerminalQueries.incompleteMatchIds().awaitAsList().toSet()
        val terminalIds = database.historyTerminalQueries.matchIds().awaitAsList().toSet()
        val diagnosed = (database.historyGapQueries.matchIds().awaitAsList() + database.historyRecordingStopQueries.matchIds().awaitAsList()).toSet()
        val states = ids.filterNot { it in tombstones }.associateWith { matchId ->
            when {
                matchId in complete && matchId in replay -> HistoryStoredMatchState.COMPLETED
                matchId in interrupted || (matchId in terminalIds && matchId in diagnosed) -> HistoryStoredMatchState.PARTIAL
                else -> HistoryStoredMatchState.UNKNOWN
            }
        }
        HistoryDatabaseStatistics(
            matchStates = states,
            pendingEventCount = database.historyPendingEventQueries.countAll().awaitAsOne(),
            tombstoneCount = database.historyTombstoneQueries.countAll().awaitAsOne(),
        )
    }

    /**
     * 讀取可供權威 outbox 對帳的清理確認。墓碑 ID 格式錯誤時拒絕啟動對帳。
     *
     * @return 已提交的清理確認清單。
     */
    override suspend fun readPruningConfirmations(): List<HistoryPruningConfirmation> = leasedTransaction {
        database.historyTombstoneQueries.selectAll().awaitAsList().map { row ->
            HistoryPruningConfirmation(
                matchId = runCatching { parseCanonicalUuid(row.match_id) }
                    .getOrElse { throw IllegalStateException("History tombstone has malformed match ID", it) },
                prunedAtEpochMillis = row.pruned_at_epoch_millis,
                reason = row.reason,
            )
        }
    }

    /**
     * 讀取僅有可證實摘要或終端診斷的保留候選。
     *
     * @return 依終局時間排序的保留候選。
     */
    override suspend fun readRetentionCandidates(): List<HistoryRetentionCandidate> = leasedTransaction { retentionCandidatesInTransaction() }

    /**
     * 原子地重新確認可清理條件、刪除場次資料並寫入墓碑。
     *
     * @param reasons 對局 ID 與清理原因名稱的對照。
     * @param prunedAtEpochMillis 清理交易的 UTC 毫秒時間。
     * @return 實際寫入清理墓碑的場次數量。
     */
    override suspend fun pruneMatches(reasons: Map<String, String>, prunedAtEpochMillis: Long): Int = leasedWriteTransaction {
        require(prunedAtEpochMillis >= 0L) { "History prune timestamp must not be negative" }
        val eligible = retentionCandidatesInTransaction().mapTo(mutableSetOf()) { it.matchId }
        var count = 0
        reasons.forEach { (matchId, reason) ->
            require(matchId.isNotBlank()) { "History match ID must not be blank" }
            require(reason.isNotBlank()) { "History prune reason must not be blank" }
            if (isTombstoned(matchId)) return@forEach
            if (matchId !in eligible) return@forEach
            database.historyReplayQueries.deleteForMatch(matchId)
            database.historyParticipantResultQueries.deleteForMatch(matchId)
            database.historyResultProjectionQueries.deleteForMatch(matchId)
            database.historyParticipantQueries.deleteForMatch(matchId)
            database.historyRoundQueries.deleteForMatch(matchId)
            database.historyPendingEventQueries.deleteForMatch(matchId)
            database.historyGapQueries.deleteForMatch(matchId)
            database.historyRecordingStopQueries.deleteForMatch(matchId)
            database.historyTerminalQueries.deleteForMatch(matchId)
            database.historyMatchQueries.deleteForMatch(matchId)
            database.historyTombstoneQueries.insert(match_id = matchId, pruned_at_epoch_millis = prunedAtEpochMillis, reason = reason)
            count++
        }
        count
    }

    /**
     * 取得主資料庫與 SQLite sidecar 檔案的實際大小。
     *
     * - 量測期間開著一條讀過資料庫的連線，其他連線關閉時就不會是最後一條，SQLite 不會在量測途中刪除 sidecar。
     * - 結果包含量測當下存在的 WAL 與 SHM，其中可能有量測連線自己建立或維持的部分。
     * - 三個檔案依序讀取，並行的寫入或 checkpoint 仍可能讓各檔長度來自不同時點。
     * - 讀取時找不到的 WAL 或 SHM 計為零。
     *
     * @return 三個檔案的大小摘要。
     * @throws IllegalStateException 資料庫已關閉時拋出。主檔大小讀不到，或 WAL、SHM 存在但讀不到大小時也拋出，訊息含檔案路徑，
     *   原因保留讀取時的原始例外。
     * @throws SqliteFailureException 量測連線無法開啟或讀取資料庫時拋出，例如主檔已被移除。
     */
    override suspend fun measureDiskUsage(): HistoryDiskUsage = withConnection(createIfMissing = false) { connection ->
        check(connection.readRows("PRAGMA main.schema_version") { it.getLong(0) }.isNotEmpty()) { "History database schema version is unavailable" }
        connections.diskUsage()
    }

    /**
     * 先截斷 WAL，再以有界 incremental vacuum 回收一批空頁，最後再截斷一次 WAL 讓主檔縮小。
     *
     * @return 回收是否因資料庫忙碌而延後、是否支援 incremental vacuum，以及這次回收前後的空頁數。
     */
    override suspend fun recoverDiskSpace(): HistoryDiskRecovery = withConnection(createIfMissing = true) { connection -> recoverDiskSpace(connection) }

    companion object {
        /** 此 SQLite schema 的版本。與 Replay 文件及權威狀態存檔的版本分離。 */
        const val SCHEMA_VERSION: Int = 1

        /** 同一個程序內依序開啟資料庫的鎖：兩次開啟同一個新檔時，只有一次建立結構。 */
        internal val openMutex = Mutex()

        /**
         * 開啟既有資料庫，或在資料庫不存在時建立目前版本的新資料庫。
         *
         * - 既有資料庫先檢查完整性，再讀取版本列，然後才檢查結構或執行會寫入的設定，例如要求 WAL。
         * - 較舊的版本在一個交易中升級到目前版本，見 [upgrade]。升級提交之後的設定（例如要求 WAL）仍可能失敗；此時開啟
         *   回報錯誤，資料庫已是驗證過的目前版本，下次開啟不會重做升級。
         * - 較新的版本、升級鏈缺少一步、損壞或缺少必要結構時，保留原檔並回報失敗，不猜測或自動修復。
         * - 建立新資料庫時，取消要等結構與版本都提交之後才生效，不會留下沒有版本的資料庫。
         * - 同一個程序內的開啟依序進行。
         * - 自己切換到 [SqliteHistoryConnections.dispatcher]，可從任何執行緒呼叫。
         *
         * @param connections 資料庫的連線來源。
         * @param log 接收診斷記錄。
         * @return 已驗證並準備交易的資料庫邊界。
         * @throws IllegalStateException 資料庫無法使用時。SQLite 回報的失敗與準備位置的失敗也轉成含資料庫位置與處理方式的訊息，
         *   原因保留原始例外。
         */
        suspend fun open(connections: SqliteHistoryConnections, log: HistoryLog): SqliteHistoryStore = open(connections, log, historySchemaMigrations)

        /**
         * 以指定的升級鏈開啟資料庫，其餘行為同 [open]。
         *
         * @param connections 資料庫的連線來源。
         * @param log 接收診斷記錄。
         * @param migrations 資料庫結構的升級鏈；新建的資料庫記錄它的目前版本。
         * @return 已驗證並準備交易的資料庫邊界。
         */
        internal suspend fun open(
            connections: SqliteHistoryConnections,
            log: HistoryLog,
            migrations: HistorySchemaMigrations,
        ): SqliteHistoryStore = connections.onDispatcher {
            openMutex.withLock {
                val location = connections.location
                try {
                    if (connections.prepareLocation()) {
                        connections.connect(createIfMissing = true).closing { connection ->
                            connection.openExisting(location, connections.beginWrite, migrations)
                        }
                    } else {
                        withContext(NonCancellable) {
                            connections.connect(createIfMissing = true).closing { connection ->
                                connection.createNew(location, connections.beginWrite, migrations.currentVersion)
                            }
                        }
                    }
                } catch (failure: SqliteFailureException) {
                    throw historyDatabaseOpenFailure(location, failure)
                } catch (failure: IOException) {
                    throw blockedHistoryDatabase(location, "its folder could not be created ($failure)", failure)
                }
                SqliteHistoryStore(connections, log)
            }
        }

        /**
         * 檢查既有資料庫，需要時升級，並要求 WAL。
         *
         * @param location 資料庫位置，寫進錯誤訊息。
         * @param beginWrite 開始寫入交易的語句。
         * @param migrations 資料庫結構的升級鏈。
         */
        private suspend fun SqlDriver.openExisting(location: String, beginWrite: String, migrations: HistorySchemaMigrations) {
            requireIntegrity(location)
            val version = readHistorySchemaVersion(location)
            if (version == null) {
                requireCurrentSchemaShape(location)
                throw unusableHistoryDatabase(location, "has no version information")
            }
            migrations.requireUpgradable(location, version)
            if (version != migrations.currentVersion) migrations.upgrade(this, location, beginWrite)
            requireCurrentSchemaShape(location)
            requireWriteAheadLog(location)
        }

        /**
         * 建立目前版本的結構並記錄版本。
         *
         * @param location 資料庫位置，寫進錯誤訊息。
         * @param beginWrite 開始寫入交易的語句。
         * @param currentVersion 要記錄的版本。
         */
        private suspend fun SqlDriver.createNew(location: String, beginWrite: String, currentVersion: Int) {
            requireIntegrity(location)
            run("PRAGMA auto_vacuum = INCREMENTAL")
            requireWriteAheadLog(location)
            inTransaction(beginWrite) {
                HistoryDatabase.Schema.create(this).await()
                HistoryDatabase(this).historySchemaVersionQueries.insert(currentVersion.toLong())
            }
        }

        /**
         * 執行 SQLite 的完整性檢查。
         *
         * @param location 資料庫位置，寫進錯誤訊息。
         * @throws IllegalStateException 檢查發現問題時。
         */
        private suspend fun SqlDriver.requireIntegrity(location: String) {
            val outcome = readRows("PRAGMA integrity_check") { it.getString(0) }.firstOrNull() ?: "no result"
            if (outcome != "ok") throw unusableHistoryDatabase(location, "failed its integrity check: $outcome")
        }

        /**
         * 要求資料庫使用 WAL。
         *
         * @param location 資料庫位置，寫進錯誤訊息。
         * @throws IllegalStateException 無法使用 WAL 時。
         */
        private suspend fun SqlDriver.requireWriteAheadLog(location: String) {
            val mode = readRows("PRAGMA journal_mode = WAL") { it.getString(0) }.firstOrNull()
            if (!mode.equals("wal", ignoreCase = true)) throw blockedHistoryDatabase(location, "write-ahead logging is not available", cause = null)
        }
    }
}

/**
 * 切換到 [SqliteHistoryConnections.dispatcher] 執行 [action]。已經在那裡時直接執行，不建立新的工作。
 *
 * @param T 結果型別。
 * @param action 會占用執行緒的操作。
 * @return [action] 的結果。
 */
private suspend fun <T> SqliteHistoryConnections.onDispatcher(action: suspend () -> T): T = if (currentCoroutineContext()[ContinuationInterceptor] === dispatcher) action() else withContext(dispatcher) { action() }

/**
 * 在沒有進行中交易的連線上執行一次交易：正常結束時提交，失敗或被取消時回滾再原樣拋出。
 *
 * 開始、提交與回滾一旦送出就執行到結束，取消不會留下不知道是否已經開始的交易。回滾本身失敗時，那個失敗附在原本的例外上。
 *
 * @param T 結果型別。
 * @param begin 開始交易的語句。
 * @param statement 交易內容。
 * @return 交易結果。
 */
@Suppress("SuspendFunSwallowedCancellation") // 取消也要先回滾；兩個 catch 之後都原樣拋出最初的例外。
internal suspend fun <T> SqlDriver.inTransaction(begin: String, statement: suspend () -> T): T {
    currentCoroutineContext().ensureActive()
    withContext(NonCancellable) { run(begin) }
    try {
        currentCoroutineContext().ensureActive()
        val result = statement()
        currentCoroutineContext().ensureActive()
        withContext(NonCancellable) { run("COMMIT") }
        return result
    } catch (failure: Throwable) {
        try {
            withContext(NonCancellable) { run("ROLLBACK") }
        } catch (rollbackFailure: Throwable) {
            failure.addSuppressed(rollbackFailure)
        }
        throw failure
    }
}

/**
 * 使用連線後關閉。關閉失敗時，操作本身已經失敗就附在原本的例外上，否則直接拋出。
 *
 * @param T 結果型別。
 * @param action 使用連線的操作。
 * @return [action] 的結果。
 */
internal inline fun <T> SqlDriver.closing(action: (SqlDriver) -> T): T = AutoCloseable { close() }.use { action(this) }
