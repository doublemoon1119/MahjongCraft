package com.doublemoon1119.mahjongcraft.storage.history.sqlite

import com.doublemoon1119.mahjongcraft.flow.api.extension.parseCanonicalUuid
import com.doublemoon1119.mahjongcraft.flow.common.game.history.platform.HistoryPruningConfirmation
import com.doublemoon1119.mahjongcraft.flow.server.history.storage.HistoryDatabaseStatistics
import com.doublemoon1119.mahjongcraft.flow.server.history.storage.HistoryDiskRecovery
import com.doublemoon1119.mahjongcraft.flow.server.history.storage.HistoryDiskUsage
import com.doublemoon1119.mahjongcraft.flow.server.history.storage.HistoryRetentionCandidate
import com.doublemoon1119.mahjongcraft.flow.server.history.storage.HistoryStore
import com.doublemoon1119.mahjongcraft.flow.server.history.storage.HistoryStoredMatchState
import com.doublemoon1119.mahjongcraft.storage.history.sqlite.maintenance.measureDiskUsage
import com.doublemoon1119.mahjongcraft.storage.history.sqlite.maintenance.recoverDiskSpaceInLease
import com.doublemoon1119.mahjongcraft.storage.history.sqlite.maintenance.retentionCandidatesInTransaction
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.withTimeoutOrNull
import org.jetbrains.exposed.v1.core.DatabaseConfig
import org.jetbrains.exposed.v1.core.and
import org.jetbrains.exposed.v1.core.count
import org.jetbrains.exposed.v1.core.eq
import org.jetbrains.exposed.v1.core.isNotNull
import org.jetbrains.exposed.v1.jdbc.Database
import org.jetbrains.exposed.v1.jdbc.JdbcTransaction
import org.jetbrains.exposed.v1.jdbc.SchemaUtils
import org.jetbrains.exposed.v1.jdbc.deleteWhere
import org.jetbrains.exposed.v1.jdbc.insert
import org.jetbrains.exposed.v1.jdbc.select
import org.jetbrains.exposed.v1.jdbc.selectAll
import org.jetbrains.exposed.v1.jdbc.transactions.TransactionManager
import org.jetbrains.exposed.v1.jdbc.transactions.transaction
import org.sqlite.SQLiteConfig
import org.sqlite.SQLiteDataSource
import org.sqlite.SQLiteOpenMode
import java.nio.file.Files
import java.nio.file.Path
import java.sql.SQLException
import javax.sql.DataSource
import kotlin.time.Duration

/**
 * 單一伺服器存檔的 SQLite 歷史資料庫邊界。
 *
 * - 此 adapter 的操作會同步進行 JDBC I/O。呼叫端必須在專用 I/O dispatcher 執行。
 * - 每筆操作自行取得並關閉連線，資料庫物件不持有長期連線或檔案鎖。
 * - 連線一律由 SQLite 自己的 [DataSource] 建立，不經 JDBC 的 driver 查找，因為有的載入器把 mod 的函式庫放在 JDBC 查找不到的位置。
 * - 開啟時 Exposed 會在程序層登記這個資料庫；不再使用時必須呼叫 [close] 解除，否則每次開啟都在程序中留下一份參照。
 * - 每一次交易與直接連線都先取得使用權；[close] 之後不再給出新的使用權，等正在使用的操作全部結束才解除登記，
 *   不會在交易進行中解除。
 *
 * @property path 資料庫檔案的固定位置。
 * @property database 執行交易的 Exposed 連線設定。
 * @property dataSource 建立資料庫連線的來源。
 * @property measurementDataSource 量測檔案大小時使用的連線來源，只開啟既有資料庫，不建立新檔。
 */
class SqliteHistoryStore private constructor(
    val path: Path,
    internal val database: Database,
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

    /** 是否已經解除 Exposed 的登記。只在持有 [lease] 時讀寫。 */
    private var unregistered = false

    /** 最後一個使用權歸還、解除登記成功時完成；解除登記失敗時以那個例外完成。 */
    private val closedSignal = CompletableDeferred<Unit>()

    /**
     * 要求關閉：之後新的使用權請求拋出 [IllegalStateException]；已取得使用權的操作全部結束後，解除這個資料庫在 Exposed
     * 程序層的登記，不動其他資料庫的登記與全域預設。只解除一次，可從任何執行緒呼叫。
     */
    fun close() = synchronized(lease) {
        closing = true
        if (users == 0) unregister()
    }

    /**
     * 在使用權內執行一次交易。
     *
     * @param T 結果型別。
     * @param statement 交易內容。
     * @return 交易結果。
     */
    internal fun <T> leasedTransaction(statement: JdbcTransaction.() -> T): T = withLease { transaction(database) { statement() } }

    /**
     * 取得使用權後執行 [action]，結束時歸還；歸還最後一個使用權時若已要求關閉，就解除登記。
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
                if (closing && users == 0) unregister()
            }
        }
    }

    /** 解除 Exposed 的登記一次。呼叫端持有 [lease]。 */
    private fun unregister() {
        if (unregistered) return
        unregistered = true
        try {
            TransactionManager.closeAndUnregister(database)
        } catch (failure: Throwable) {
            closedSignal.completeExceptionally(failure)
            throw failure
        }
        closedSignal.complete(Unit)
    }

    /**
     * 等這個資料庫真正關閉：已要求關閉、最後一個使用者已歸還使用權，而且解除登記成功。[close] 只提出要求，仍有使用者時會先返回。
     *
     * @param timeout 最多等待的時間。
     * @return 在 [timeout] 內解除登記成功時為 `true`；逾時或解除登記發生非取消的失敗時為 `false`。取消向呼叫端傳遞。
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
        val tombstones = HistoryTombstoneTable.select(HistoryTombstoneTable.matchId)
            .mapTo(mutableSetOf()) { it[HistoryTombstoneTable.matchId] }
        val ids = mutableSetOf<String>().apply {
            addAll(HistoryMatchTable.select(HistoryMatchTable.matchId).map { it[HistoryMatchTable.matchId] })
            addAll(HistoryReplayTable.select(HistoryReplayTable.matchId).map { it[HistoryReplayTable.matchId] })
            addAll(HistoryPendingEventTable.select(HistoryPendingEventTable.matchId).withDistinct().map { it[HistoryPendingEventTable.matchId] })
            addAll(HistoryGapTable.select(HistoryGapTable.matchId).map { it[HistoryGapTable.matchId] })
            addAll(HistoryRecordingStopTable.select(HistoryRecordingStopTable.matchId).map { it[HistoryRecordingStopTable.matchId] })
            addAll(HistoryTerminalTable.select(HistoryTerminalTable.matchId).map { it[HistoryTerminalTable.matchId] })
            addAll(HistoryParticipantTable.select(HistoryParticipantTable.matchId).withDistinct().map { it[HistoryParticipantTable.matchId] })
            addAll(HistoryRoundTable.select(HistoryRoundTable.matchId).withDistinct().map { it[HistoryRoundTable.matchId] })
        }
        val complete = HistoryMatchTable.select(HistoryMatchTable.matchId).where {
            (HistoryMatchTable.status eq "COMPLETED") and HistoryMatchTable.endedAtEpochMillis.isNotNull()
        }.mapTo(mutableSetOf()) { it[HistoryMatchTable.matchId] }
        val replay = HistoryReplayTable.select(HistoryReplayTable.matchId).mapTo(mutableSetOf()) {
            it[HistoryReplayTable.matchId]
        }
        val interrupted = HistoryTerminalTable.select(HistoryTerminalTable.matchId).where { HistoryTerminalTable.completed eq false }
            .mapTo(mutableSetOf()) { it[HistoryTerminalTable.matchId] }
        val terminalIds = HistoryTerminalTable.select(HistoryTerminalTable.matchId).mapTo(mutableSetOf()) { it[HistoryTerminalTable.matchId] }
        val diagnosed = (
            HistoryGapTable.select(HistoryGapTable.matchId).map { it[HistoryGapTable.matchId] } +
                HistoryRecordingStopTable.select(HistoryRecordingStopTable.matchId).map { it[HistoryRecordingStopTable.matchId] }
            ).toSet()
        val states = ids.filterNot { it in tombstones }.associateWith { matchId ->
            when {
                matchId in complete && matchId in replay -> HistoryStoredMatchState.COMPLETED
                matchId in interrupted || (matchId in terminalIds && matchId in diagnosed) -> HistoryStoredMatchState.PARTIAL
                else -> HistoryStoredMatchState.UNKNOWN
            }
        }
        HistoryDatabaseStatistics(
            matchStates = states,
            pendingEventCount = HistoryPendingEventTable.selectAll().count(),
            tombstoneCount = HistoryTombstoneTable.selectAll().count(),
        )
    }

    /**
     * 讀取可供權威 outbox 對帳的清理確認。墓碑 ID 格式錯誤時拒絕啟動對帳。
     *
     * @return 已提交的清理確認清單。
     */
    override fun readPruningConfirmations(): List<HistoryPruningConfirmation> = leasedTransaction {
        HistoryTombstoneTable.selectAll().map { row ->
            val matchId = row[HistoryTombstoneTable.matchId]
            HistoryPruningConfirmation(
                matchId = runCatching { parseCanonicalUuid(matchId) }
                    .getOrElse { throw IllegalStateException("History tombstone has malformed match ID", it) },
                prunedAtEpochMillis = row[HistoryTombstoneTable.prunedAtEpochMillis],
                reason = row[HistoryTombstoneTable.reason],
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
    override fun pruneMatches(reasons: Map<String, String>, prunedAtEpochMillis: Long): Int = leasedTransaction {
        require(prunedAtEpochMillis >= 0L) { "History prune timestamp must not be negative" }
        val eligible = retentionCandidatesInTransaction().mapTo(mutableSetOf()) { it.matchId }
        var count = 0
        reasons.forEach { (matchId, reason) ->
            require(matchId.isNotBlank()) { "History match ID must not be blank" }
            require(reason.isNotBlank()) { "History prune reason must not be blank" }
            if (HistoryTombstoneTable.selectAll().where { HistoryTombstoneTable.matchId eq matchId }.any()) return@forEach
            if (matchId !in eligible) return@forEach
            HistoryReplayTable.deleteWhere { HistoryReplayTable.matchId eq matchId }
            HistoryParticipantResultTable.deleteWhere { HistoryParticipantResultTable.matchId eq matchId }
            HistoryResultProjectionTable.deleteWhere { HistoryResultProjectionTable.matchId eq matchId }
            HistoryParticipantTable.deleteWhere { HistoryParticipantTable.matchId eq matchId }
            HistoryRoundTable.deleteWhere { HistoryRoundTable.matchId eq matchId }
            HistoryPendingEventTable.deleteWhere { HistoryPendingEventTable.matchId eq matchId }
            HistoryGapTable.deleteWhere { HistoryGapTable.matchId eq matchId }
            HistoryRecordingStopTable.deleteWhere { HistoryRecordingStopTable.matchId eq matchId }
            HistoryTerminalTable.deleteWhere { HistoryTerminalTable.matchId eq matchId }
            HistoryMatchTable.deleteWhere { HistoryMatchTable.matchId eq matchId }
            HistoryTombstoneTable.insert {
                it[HistoryTombstoneTable.matchId] = matchId
                it[HistoryTombstoneTable.prunedAtEpochMillis] = prunedAtEpochMillis
                it[HistoryTombstoneTable.reason] = reason
            }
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
    override fun measureDiskUsage(): HistoryDiskUsage = measureDiskUsage(Files::size)

    /**
     * 先截斷 WAL，再以有界 incremental vacuum 回收一批空頁，最後再截斷一次 WAL 讓主檔縮小。
     *
     * @return 回收是否因資料庫忙碌而延後、是否支援 incremental vacuum，以及這次回收前後的空頁數。
     */
    override fun recoverDiskSpace(): HistoryDiskRecovery = withLease { recoverDiskSpaceInLease() }

    companion object {
        /** 此 SQLite schema 的版本。與 Replay 文件及權威狀態存檔的版本分離。 */
        const val SCHEMA_VERSION: Int = 1

        /**
         * 開啟既有資料庫或建立全新的 schema v1。
         *
         * 既有檔案若損壞、缺少必要結構或版本不符，保留原檔並回報失敗，不猜測或自動修復。
         *
         * @param path 歷史資料庫檔案位置。
         * @return 已驗證並準備交易的資料庫邊界。
         */
        fun open(path: Path): SqliteHistoryStore {
            val normalized = path.toAbsolutePath().normalize()
            val existed = Files.exists(normalized)
            if (!existed) Files.createDirectories(normalized.parent)
            val dataSource = SQLiteDataSource().apply { url = "jdbc:sqlite:$normalized" }
            dataSource.connection.use { connection ->
                connection.createStatement().use { statement ->
                    statement.executeQuery("PRAGMA integrity_check").use { result ->
                        check(result.next() && result.getString(1) == "ok") { "History database integrity check failed" }
                    }
                    if (existed) {
                        val present = mutableSetOf<String>()
                        statement.executeQuery("SELECT name FROM sqlite_master WHERE type = 'table'").use { result ->
                            while (result.next()) present += result.getString(1)
                        }
                        val missingTables = historySchemaV1Tables.map { it.tableName }.filterNot { it in present }.sorted()
                        check(missingTables.isEmpty()) {
                            "History database is missing required schema tables: ${missingTables.joinToString(", ")}"
                        }
                        historySchemaV1Tables.forEach { table ->
                            val columns = mutableSetOf<String>()
                            var dimensionIsNullable = false
                            statement.executeQuery("PRAGMA table_info('${table.tableName}')").use { result ->
                                while (result.next()) {
                                    val name = result.getString("name")
                                    columns += name
                                    if (table == HistoryMatchTable && name == "dimension_id") {
                                        dimensionIsNullable = result.getInt("notnull") == 0
                                    }
                                }
                            }
                            check(columns.containsAll(table.columns.map { it.name })) {
                                "History database is missing required schema columns"
                            }
                            if (table == HistoryMatchTable) {
                                check(dimensionIsNullable) { "History database has an incompatible dimension column" }
                            }
                        }
                    } else {
                        statement.execute("PRAGMA auto_vacuum = INCREMENTAL")
                    }
                    statement.executeQuery("PRAGMA journal_mode = WAL").use { result ->
                        check(result.next() && result.getString(1).equals("wal", ignoreCase = true)) {
                            "History database cannot use write-ahead logging"
                        }
                    }
                }
            }
            val database = Database.connect(datasource = dataSource, databaseConfig = DatabaseConfig { sqlLogger = HistorySqlLogger })
            try {
                validateOrCreateSchema(database, existed)
            } catch (failure: Throwable) {
                TransactionManager.closeAndUnregister(database)
                throw failure
            }
            val measurementDataSource = SQLiteDataSource(SQLiteConfig().apply { resetOpenMode(SQLiteOpenMode.CREATE) }).apply {
                url = "jdbc:sqlite:$normalized"
            }
            return SqliteHistoryStore(
                path = normalized,
                database = database,
                dataSource = dataSource,
                measurementDataSource = measurementDataSource,
            )
        }

        /**
         * 新檔建立 schema v1，既有檔確認 schema 版本。
         *
         * @param database 剛連上的資料庫。
         * @param existed 開啟前檔案是否已存在。
         */
        private fun validateOrCreateSchema(database: Database, existed: Boolean) {
            transaction(database) {
                if (!existed) {
                    SchemaUtils.create(*historySchemaV1Tables)
                    HistorySchemaVersionTable.insert {
                        it[id] = 1
                        it[version] = SCHEMA_VERSION
                    }
                } else {
                    val versions = HistorySchemaVersionTable.selectAll().toList()
                    check(versions.size == 1 && versions.single()[HistorySchemaVersionTable.id] == 1) {
                        "History database has invalid schema metadata"
                    }
                    check(versions.single()[HistorySchemaVersionTable.version] == SCHEMA_VERSION) {
                        "History database schema version is unsupported"
                    }
                }
            }
        }
    }
}
