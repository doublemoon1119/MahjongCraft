package com.doublemoon1119.mahjongcraft.storage.history.sqlite

import app.cash.sqldelight.db.SqlDriver
import com.doublemoon1119.mahjongcraft.flow.api.extension.v0.parseCanonicalUuid
import com.doublemoon1119.mahjongcraft.flow.common.game.history.platform.HistoryPruningConfirmation
import com.doublemoon1119.mahjongcraft.flow.server.history.storage.HistoryDatabaseStatistics
import com.doublemoon1119.mahjongcraft.flow.server.history.storage.HistoryDiskRecovery
import com.doublemoon1119.mahjongcraft.flow.server.history.storage.HistoryDiskUsage
import com.doublemoon1119.mahjongcraft.flow.server.history.storage.HistoryRetentionCandidate
import com.doublemoon1119.mahjongcraft.flow.server.history.storage.HistoryStore
import com.doublemoon1119.mahjongcraft.flow.server.history.storage.HistoryStoredMatchState
import com.doublemoon1119.mahjongcraft.format.persistence.version.ConsecutiveMigrations
import com.doublemoon1119.mahjongcraft.storage.history.sqlite.db.HistoryDatabase
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.withTimeoutOrNull
import kotlinx.io.files.SystemFileSystem
import org.sqlite.SQLiteConfig
import org.sqlite.SQLiteDataSource
import org.sqlite.SQLiteOpenMode
import java.io.IOException
import java.nio.file.Files
import java.nio.file.Path
import java.sql.Connection
import java.sql.SQLException
import javax.sql.DataSource
import kotlin.time.Duration

/**
 * 單一伺服器存檔的 SQLite 歷史資料庫邊界。
 *
 * - 此 adapter 的操作會同步進行 JDBC I/O。呼叫端必須在專用 I/O dispatcher 執行。
 * - 每筆操作自行取得並關閉連線，資料庫物件不持有長期連線或檔案鎖。
 * - 連線一律由 SQLite 自己的 [DataSource] 建立，不經 JDBC 的 driver 查找，因為有的載入器把 mod 的函式庫放在 JDBC 查找不到的位置。
 * - 每一次交易與直接連線都先取得使用權；[close] 之後不再給出新的使用權，等正在使用的操作全部結束才算關閉。
 * - 交易由 [leasedTransaction] 自己開始與結束：成功時提交，失敗時回滾，不重試。同一執行緒在交易中再次呼叫時加入原本的交易。
 * - 會寫入的交易以 [leasedWriteTransaction] 一開始就取得寫入鎖，讀到的內容不會在寫入前被其他連線的提交弄舊。
 *
 * @property path 資料庫檔案的固定位置。
 * @property dataSource 建立資料庫連線的來源。
 * @property measurementDataSource 量測檔案大小時使用的連線來源，只開啟既有資料庫，不建立新檔。
 */
class SqliteHistoryStore private constructor(
    val path: Path,
    internal val dataSource: DataSource,
    internal val measurementDataSource: DataSource,
) : HistoryStore {
    /** 記錄無法還原的 Replay 等讀取診斷的 logger。 */
    internal val logger = historyLogger(SqliteHistoryStore::class)

    /** 保護使用權計數與關閉狀態。 */
    private val lease = Any()

    /** 目前持有使用權的操作數。只在持有 [lease] 時讀寫。 */
    private var users = 0

    /** 是否已經要求關閉。只在持有 [lease] 時讀寫。 */
    private var closing = false

    /** 最後一個使用權歸還、資料庫關閉時完成。 */
    private val closedSignal = CompletableDeferred<Unit>()

    /** 各執行緒目前在這個資料庫進行中的交易連線。 */
    private val transactionConnection = ThreadLocal<Connection>()

    /** 在目前交易連線上執行 SQLDelight 查詢的 driver。 */
    internal val driver = StoreConnectionDriver(transactionConnection::get)

    /** 這個資料庫的具名查詢；只能在 [leasedTransaction] 之內執行。 */
    internal val historyDatabase = HistoryDatabase(driver)

    /**
     * 要求關閉：之後新的使用權請求拋出 [IllegalStateException]；已取得使用權的操作全部結束後才算關閉。可重複呼叫，可從任何執行緒呼叫。
     */
    fun close() = synchronized(lease) {
        closing = true
        if (users == 0) closedSignal.complete(Unit)
    }

    /**
     * 在使用權內執行一次交易。
     *
     * - 從 [dataSource] 取得一條連線，以 `BEGIN DEFERRED` 開始交易後執行 [statement]：正常結束時提交，拋出任何例外時回滾再原樣拋出，
     *   最後關閉連線。
     * - 回滾本身失敗時，那個失敗附在原本的例外上。
     * - 同一執行緒已在這個資料庫的交易中時，直接在原本的交易裡執行：內層的例外若被呼叫端接住，不影響外層提交；
     *   外層失敗時內層的寫入一併回滾。
     *
     * @param T 結果型別。
     * @param statement 交易內容。
     * @return 交易結果。
     */
    internal fun <T> leasedTransaction(statement: () -> T): T = leasedTransaction(begin = "BEGIN DEFERRED", statement = statement)

    /**
     * 在使用權內執行一次會寫入的交易，其餘行為同 [leasedTransaction]。
     *
     * - 交易以 `BEGIN IMMEDIATE` 開始，一開始就取得寫入鎖；另一條連線（例如外部的 SQLite 工具）正在寫入時，依 SQLite 的忙碌等待
     *   時間等它結束，逾時才失敗。
     * - 先讀後寫的交易因此不會在讀取之後、第一次寫入之前被別的連線提交搶先，以致無法寫入。
     * - 同一執行緒已在交易中時加入原本的交易，不另外取得寫入鎖。
     *
     * @param T 結果型別。
     * @param statement 交易內容。
     * @return 交易結果。
     */
    internal fun <T> leasedWriteTransaction(statement: () -> T): T = leasedTransaction(begin = "BEGIN IMMEDIATE", statement = statement)

    /**
     * 以指定的開始語句在使用權內執行一次交易。
     *
     * 連線保持自動提交，交易由明確的 `BEGIN`、`COMMIT` 與 `ROLLBACK` 開始與結束：JDBC 的 commit 與 rollback 結束後會立刻再開一筆
     * 交易，以 `BEGIN IMMEDIATE` 開始時那一步可能在已經提交之後還要等寫入鎖，甚至逾時失敗。
     *
     * @param T 結果型別。
     * @param begin 開始交易的語句。
     * @param statement 交易內容。
     * @return 交易結果。
     */
    private fun <T> leasedTransaction(begin: String, statement: () -> T): T = withLease {
        if (transactionConnection.get() != null) return@withLease statement()
        dataSource.connection.use { connection ->
            transactionConnection.set(connection)
            try {
                connection.createStatement().use { it.execute(begin) }
                statement().also { connection.createStatement().use { it.execute("COMMIT") } }
            } catch (failure: Throwable) {
                runCatching { connection.createStatement().use { it.execute("ROLLBACK") } }.exceptionOrNull()?.let(failure::addSuppressed)
                throw failure
            } finally {
                transactionConnection.remove()
            }
        }
    }

    /**
     * 取得使用權後執行 [action]，結束時歸還；歸還最後一個使用權時若已要求關閉，就完成關閉。
     *
     * @param T 結果型別。
     * @param action 使用資料庫的操作。
     * @return [action] 的結果。
     * @throws IllegalStateException 已經要求關閉時拋出。
     */
    internal fun <T> withLease(action: () -> T): T {
        synchronized(lease) {
            check(!closing) { "History database $path is closed" }
            users++
        }
        try {
            return action()
        } finally {
            synchronized(lease) {
                users--
                if (closing && users == 0) closedSignal.complete(Unit)
            }
        }
    }

    /**
     * 等這個資料庫真正關閉：已要求關閉，而且最後一個使用者已歸還使用權。[close] 只提出要求，仍有使用者時會先返回。
     *
     * @param timeout 最多等待的時間。
     * @return 在 [timeout] 內關閉時為 `true`；逾時時為 `false`。取消向呼叫端傳遞。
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
    override fun readStatistics(): HistoryDatabaseStatistics = leasedTransaction {
        val database = historyDatabase
        val tombstones = database.historyTombstoneQueries.matchIds().executeAsList().toSet()
        val ids = mutableSetOf<String>().apply {
            addAll(database.historyMatchQueries.matchIds().executeAsList())
            addAll(database.historyReplayQueries.matchIds().executeAsList())
            addAll(database.historyPendingEventQueries.distinctMatchIds().executeAsList())
            addAll(database.historyGapQueries.matchIds().executeAsList())
            addAll(database.historyRecordingStopQueries.matchIds().executeAsList())
            addAll(database.historyTerminalQueries.matchIds().executeAsList())
            addAll(database.historyParticipantQueries.distinctMatchIds().executeAsList())
            addAll(database.historyRoundQueries.distinctMatchIds().executeAsList())
        }
        val complete = database.historyMatchQueries.completedMatchIds().executeAsList().toSet()
        val replay = database.historyReplayQueries.matchIds().executeAsList().toSet()
        val interrupted = database.historyTerminalQueries.incompleteMatchIds().executeAsList().toSet()
        val terminalIds = database.historyTerminalQueries.matchIds().executeAsList().toSet()
        val diagnosed = (database.historyGapQueries.matchIds().executeAsList() + database.historyRecordingStopQueries.matchIds().executeAsList()).toSet()
        val states = ids.filterNot { it in tombstones }.associateWith { matchId ->
            when {
                matchId in complete && matchId in replay -> HistoryStoredMatchState.COMPLETED
                matchId in interrupted || (matchId in terminalIds && matchId in diagnosed) -> HistoryStoredMatchState.PARTIAL
                else -> HistoryStoredMatchState.UNKNOWN
            }
        }
        HistoryDatabaseStatistics(
            matchStates = states,
            pendingEventCount = database.historyPendingEventQueries.countAll().executeAsOne(),
            tombstoneCount = database.historyTombstoneQueries.countAll().executeAsOne(),
        )
    }

    /**
     * 讀取可供權威 outbox 對帳的清理確認。墓碑 ID 格式錯誤時拒絕啟動對帳。
     *
     * @return 已提交的清理確認清單。
     */
    override fun readPruningConfirmations(): List<HistoryPruningConfirmation> = leasedTransaction {
        historyDatabase.historyTombstoneQueries.selectAll().executeAsList().map { row ->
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
    override fun readRetentionCandidates(): List<HistoryRetentionCandidate> = leasedTransaction { retentionCandidatesInTransaction() }

    /**
     * 原子地重新確認可清理條件、刪除場次資料並寫入墓碑。
     *
     * @param reasons 對局 ID 與清理原因名稱的對照。
     * @param prunedAtEpochMillis 清理交易的 UTC 毫秒時間。
     * @return 實際寫入清理墓碑的場次數量。
     */
    override fun pruneMatches(reasons: Map<String, String>, prunedAtEpochMillis: Long): Int = leasedWriteTransaction {
        require(prunedAtEpochMillis >= 0L) { "History prune timestamp must not be negative" }
        val eligible = retentionCandidatesInTransaction().mapTo(mutableSetOf()) { it.matchId }
        var count = 0
        reasons.forEach { (matchId, reason) ->
            require(matchId.isNotBlank()) { "History match ID must not be blank" }
            require(reason.isNotBlank()) { "History prune reason must not be blank" }
            if (isTombstoned(matchId)) return@forEach
            if (matchId !in eligible) return@forEach
            val database = historyDatabase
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
     *
     * - 讀取時找不到的 WAL 或 SHM 計為零。
     *
     * @return 三個檔案的大小摘要。
     * @throws IllegalStateException 資料庫已關閉時拋出。主檔大小讀不到，或 WAL、SHM 存在但讀不到大小時也拋出，訊息含檔案路徑，
     *   原因保留讀取時的原始例外。
     * @throws SQLException 量測連線無法開啟或讀取資料庫時拋出，例如主檔已被移除。
     */
    override fun measureDiskUsage(): HistoryDiskUsage = measureDiskUsage { file -> SystemFileSystem.metadataOrNull(file)?.size }

    /**
     * 先截斷 WAL，再以有界 incremental vacuum 回收一批空頁，最後再截斷一次 WAL 讓主檔縮小。
     *
     * @return 回收是否因資料庫忙碌而延後、是否支援 incremental vacuum，以及這次回收前後的空頁數。
     */
    override fun recoverDiskSpace(): HistoryDiskRecovery = withLease { recoverDiskSpaceInLease() }

    companion object {
        /** 此 SQLite schema 的版本。與 Replay 文件及權威狀態存檔的版本分離。 */
        const val SCHEMA_VERSION: Int = 1

        /** 同一個程序內依序開啟資料庫的鎖：兩次開啟同一個新檔時，只有一次建立結構。 */
        internal val openLock = Any()

        /**
         * 開啟既有資料庫，或在檔案不存在時建立目前版本的新資料庫。
         *
         * - 既有檔案先檢查完整性，再讀取版本列，然後才檢查結構或執行會寫入的設定，例如要求 WAL。
         * - 較舊的版本在一個交易中升級到目前版本，見 [upgrade]。升級提交之後的設定（例如要求 WAL）仍可能失敗；此時開啟
         *   回報錯誤，檔案已是驗證過的目前版本，下次開啟不會重做升級。
         * - 較新的版本、升級鏈缺少一步、損壞或缺少必要結構時，保留原檔並回報失敗，不猜測或自動修復。
         * - 同一個程序內的開啟依序進行。
         *
         * @param path 歷史資料庫檔案位置。
         * @return 已驗證並準備交易的資料庫邊界。
         */
        fun open(path: Path): SqliteHistoryStore = open(path, historySchemaMigrations)

        /**
         * 以指定的升級鏈開啟資料庫，其餘行為同 [open]。
         *
         * @param path 歷史資料庫檔案位置。
         * @param migrations 資料庫結構的升級鏈；新建的資料庫記錄它的目前版本。
         * @return 已驗證並準備交易的資料庫邊界。
         * @throws IllegalStateException 資料庫無法使用時。SQLite 回報的失敗與建立資料夾的失敗也轉成含檔案位置與處理方式的訊息，原因保留原始例外。
         */
        internal fun open(path: Path, migrations: ConsecutiveMigrations<SqlDriver>): SqliteHistoryStore = synchronized(openLock) {
            val normalized = path.toAbsolutePath().normalize()
            try {
                openNormalized(normalized, migrations)
            } catch (failure: SQLException) {
                throw historyDatabaseOpenFailure(normalized, failure)
            } catch (failure: IOException) {
                throw blockedHistoryDatabase(normalized, "its folder could not be created ($failure)", failure)
            }
        }

        /**
         * 開啟並驗證資料庫。呼叫端持有 [openLock]。
         *
         * @param normalized 正規化後的絕對檔案位置。
         * @param migrations 資料庫結構的升級鏈。
         * @return 已驗證並準備交易的資料庫邊界。
         * @throws IOException 無法建立資料庫所在的資料夾時。
         * @throws SQLException SQLite 無法開啟、讀取、升級或設定資料庫時。
         */
        private fun openNormalized(normalized: Path, migrations: ConsecutiveMigrations<SqlDriver>): SqliteHistoryStore {
            val existed = Files.exists(normalized)
            if (!existed) Files.createDirectories(normalized.parent)
            val dataSource = SQLiteDataSource().apply { url = "jdbc:sqlite:$normalized" }
            dataSource.connection.use { connection ->
                connection.createStatement().use { statement ->
                    statement.executeQuery("PRAGMA integrity_check").use { result ->
                        val outcome = if (result.next()) result.getString(1) else "no result"
                        if (outcome != "ok") throw unusableHistoryDatabase(normalized, "failed its integrity check: $outcome")
                    }
                }
                if (existed) {
                    val version = connection.readHistorySchemaVersion(normalized)
                    if (version == null) {
                        connection.requireCurrentSchemaShape(normalized)
                        throw unusableHistoryDatabase(normalized, "has no version information")
                    }
                    migrations.requireUpgradable(normalized, version)
                    if (version != migrations.currentVersion) migrations.upgrade(connection, normalized)
                    connection.requireCurrentSchemaShape(normalized)
                } else {
                    connection.createStatement().use { it.execute("PRAGMA auto_vacuum = INCREMENTAL") }
                }
                connection.createStatement().use { statement ->
                    statement.executeQuery("PRAGMA journal_mode = WAL").use { result ->
                        if (!result.next() || !result.getString(1).equals("wal", ignoreCase = true)) {
                            throw blockedHistoryDatabase(normalized, "write-ahead logging is not available", cause = null)
                        }
                    }
                }
            }
            val measurementDataSource = SQLiteDataSource(SQLiteConfig().apply { resetOpenMode(SQLiteOpenMode.CREATE) }).apply {
                url = "jdbc:sqlite:$normalized"
            }
            val store = SqliteHistoryStore(
                path = normalized,
                dataSource = dataSource,
                measurementDataSource = measurementDataSource,
            )
            try {
                store.validateOrCreateSchema(existed, migrations.currentVersion)
            } catch (failure: Throwable) {
                store.close()
                throw failure
            }
            return store
        }

        /**
         * 新檔建立目前版本的結構並記錄版本，既有檔確認版本已是目前版本。
         *
         * @param existed 開啟前檔案是否已存在。
         * @param currentVersion 目前版本。
         */
        private fun SqliteHistoryStore.validateOrCreateSchema(existed: Boolean, currentVersion: Int) {
            leasedWriteTransaction {
                if (!existed) {
                    HistoryDatabase.Schema.create(driver).value
                    historyDatabase.historySchemaVersionQueries.insert(currentVersion.toLong())
                } else {
                    val versions = historyDatabase.historySchemaVersionQueries.selectAll().executeAsList()
                    check(versions.size == 1 && versions.single().id == 1L) {
                        "History database has invalid schema metadata"
                    }
                    check(versions.single().version == currentVersion.toLong()) {
                        "History database schema version is unsupported"
                    }
                }
            }
        }
    }
}
