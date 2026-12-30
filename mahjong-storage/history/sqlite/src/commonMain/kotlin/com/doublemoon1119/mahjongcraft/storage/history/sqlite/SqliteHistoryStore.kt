package com.doublemoon1119.mahjongcraft.storage.history.sqlite

import app.cash.sqldelight.async.coroutines.awaitAsList
import app.cash.sqldelight.async.coroutines.awaitAsOne
import com.doublemoon1119.mahjongcraft.flow.api.extension.v0.parseCanonicalUuid
import com.doublemoon1119.mahjongcraft.flow.common.game.history.platform.HistoryPruningConfirmation
import com.doublemoon1119.mahjongcraft.flow.server.history.storage.HistoryDatabaseStatistics
import com.doublemoon1119.mahjongcraft.flow.server.history.storage.HistoryDiskRecovery
import com.doublemoon1119.mahjongcraft.flow.server.history.storage.HistoryDiskUsage
import com.doublemoon1119.mahjongcraft.flow.server.history.storage.HistoryRetentionCandidate
import com.doublemoon1119.mahjongcraft.flow.server.history.storage.HistoryStore
import com.doublemoon1119.mahjongcraft.flow.server.history.storage.HistoryStoredMatchState
import com.doublemoon1119.mahjongcraft.storage.common.sqlite.SqliteConnections
import com.doublemoon1119.mahjongcraft.storage.common.sqlite.SqliteDatabase
import com.doublemoon1119.mahjongcraft.storage.common.sqlite.SqliteFailureException
import com.doublemoon1119.mahjongcraft.storage.common.sqlite.SqliteSchemaMigrations
import com.doublemoon1119.mahjongcraft.storage.common.sqlite.StorageLog
import com.doublemoon1119.mahjongcraft.storage.common.sqlite.StorageLogger
import com.doublemoon1119.mahjongcraft.storage.common.sqlite.readRows
import com.doublemoon1119.mahjongcraft.storage.history.sqlite.db.HistoryDatabase
import kotlin.time.Duration

/**
 * 單一伺服器存檔的 SQLite 歷史資料庫邊界。連線、交易與關閉的規則見 [SqliteDatabase]。
 *
 * 會暫停的操作自己切換到連線來源的 dispatcher，可從任何執行緒呼叫。
 *
 * @property sqlite 已開啟的資料庫。
 * @param log 接收無法還原的 Replay 等診斷。
 */
class SqliteHistoryStore private constructor(
    private val sqlite: SqliteDatabase<HistoryDatabase>,
    log: StorageLog,
) : HistoryStore {
    /** 記錄無法還原的 Replay 等讀取診斷。 */
    internal val logger = StorageLogger(log, "SqliteHistoryStore")

    /** 資料庫的位置。 */
    val location: String
        get() = sqlite.location

    /** 要求關閉，見 [SqliteDatabase.close]。 */
    fun close() = sqlite.close()

    /** 只拒絕之後的操作，不關閉留著的連線，見 [SqliteDatabase.refuseNewOperations]。 */
    internal fun refuseNewOperations() = sqlite.refuseNewOperations()

    /**
     * 等這個資料庫真正關閉，見 [SqliteDatabase.awaitClosed]。
     *
     * @param timeout 最多等待的時間。
     * @return 在 [timeout] 內關閉時為 `true`；逾時或有連線沒有成功關閉時為 `false`，此時檔案可能仍被占用。
     */
    suspend fun awaitClosed(timeout: Duration): Boolean = sqlite.awaitClosed(timeout)

    /**
     * 執行一次只讀取的交易，見 [SqliteDatabase.transaction]。
     *
     * @param T 結果型別。
     * @param statement 交易內容。
     * @return 交易結果。
     */
    internal suspend fun <T> leasedTransaction(statement: suspend HistoryTransaction.() -> T): T = sqlite.transaction(statement)

    /**
     * 執行一次會寫入的交易，見 [SqliteDatabase.writeTransaction]。
     *
     * @param T 結果型別。
     * @param statement 交易內容。
     * @return 交易結果。
     */
    internal suspend fun <T> leasedWriteTransaction(statement: suspend HistoryTransaction.() -> T): T = sqlite.writeTransaction(statement)

    /**
     * 切換到資料庫的 dispatcher 執行 [action]，見 [SqliteDatabase.onDispatcher]。
     *
     * @param T 結果型別。
     * @param action 會占用執行緒的操作。
     * @return [action] 的結果。
     */
    internal suspend fun <T> onDispatcher(action: suspend () -> T): T = sqlite.onDispatcher(action)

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
    override suspend fun measureDiskUsage(): HistoryDiskUsage = sqlite.withConnection(createIfMissing = false) { connection ->
        check(connection.readRows("PRAGMA main.schema_version") { it.getLong(0) }.isNotEmpty()) { "History database schema version is unavailable" }
        val usage = sqlite.connections.diskUsage()
        HistoryDiskUsage(dbBytes = usage.databaseBytes, walBytes = usage.walBytes, shmBytes = usage.shmBytes)
    }

    /**
     * 先截斷 WAL，再以有界 incremental vacuum 回收一批空頁，最後再截斷一次 WAL 讓主檔縮小。
     *
     * @return 回收是否因資料庫忙碌而延後、是否支援 incremental vacuum，以及這次回收前後的空頁數。
     */
    override suspend fun recoverDiskSpace(): HistoryDiskRecovery = sqlite.withConnection(createIfMissing = true) { connection -> recoverDiskSpace(connection) }

    companion object {
        /** 此 SQLite schema 的版本。與 Replay 文件及權威狀態存檔的版本分離。 */
        const val SCHEMA_VERSION: Int = 1

        /**
         * 開啟既有的歷史資料庫，或在資料庫不存在時建立目前版本的新資料庫，見 [SqliteDatabase.open]。
         *
         * @param connections 資料庫的連線來源。
         * @param log 接收診斷記錄。
         * @return 已驗證並準備交易的資料庫邊界。
         * @throws IllegalStateException 資料庫無法使用時。訊息含資料庫位置與處理方式，原因保留原始例外。
         */
        suspend fun open(connections: SqliteConnections, log: StorageLog): SqliteHistoryStore = open(connections, log, historySchemaMigrations)

        /**
         * 以指定的升級鏈開啟資料庫，其餘行為同 [open]。
         *
         * @param connections 資料庫的連線來源。
         * @param log 接收診斷記錄。
         * @param migrations 資料庫結構的升級鏈；新建的資料庫記錄它的目前版本。
         * @return 已驗證並準備交易的資料庫邊界。
         */
        internal suspend fun open(
            connections: SqliteConnections,
            log: StorageLog,
            migrations: SqliteSchemaMigrations,
        ): SqliteHistoryStore = SqliteHistoryStore(
            sqlite = SqliteDatabase.open(connections = connections, schema = historySchema(migrations), log = log),
            log = log,
        )
    }
}
