package com.doublemoon1119.mahjongcraft.storage.common.sqlite

import app.cash.sqldelight.db.SqlDriver
import com.doublemoon1119.mahjongcraft.flow.common.concurrent.internal.synchronizedOn
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.Job
import kotlinx.coroutines.NonCancellable
import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext
import kotlinx.coroutines.withTimeoutOrNull
import kotlinx.io.IOException
import kotlin.time.Duration

/**
 * 一個已開啟的 SQLite 資料庫。存放的內容由 [SqliteSchema] 決定，這裡只管連線、交易與關閉。
 *
 * - 資料庫在哪裡、如何連線由 [SqliteConnections] 決定。
 * - 會暫停的操作自己切換到 [SqliteConnections.dispatcher]，可從任何執行緒呼叫。
 * - 兩次操作之間留著一條連線重複使用，到 [close] 為止檔案都在使用中；操作失敗或被取消時關閉它用的連線。
 * - 每一次交易與直接連線都先取得使用權；[close] 之後不再給出新的使用權，等正在使用的操作全部結束才算關閉。
 * - 交易由 [transaction] 自己開始與結束：成功時提交，失敗或被取消時回滾，不重試。同一個協程工作在交易中再次呼叫時加入
 *   原本的交易。
 * - 會寫入的交易以 [writeTransaction] 一開始就取得寫入鎖，讀到的內容不會在寫入前被其他連線的提交弄舊。
 *
 * @param D 具名查詢的型別。
 * @property connections 建立資料庫連線的來源。
 * @property schema 資料庫的結構。
 * @property log 接收 SQL 記錄與關閉連線時的警告。
 */
class SqliteDatabase<D> private constructor(
    val connections: SqliteConnections,
    private val schema: SqliteSchema<D>,
    private val log: StorageLog,
) {
    /** 記錄關閉連線時的警告。 */
    private val logger = StorageLogger(log, "SqliteDatabase")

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
    private val transactionKey = RunningSqliteTransaction.Key<D>()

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
    fun refuseNewOperations() {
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
            logger.warn("${schema.title} $location could not close its connection", failure)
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
    suspend fun <T> transaction(statement: suspend SqliteTransaction<D>.() -> T): T = joinOrBegin(writes = false, statement = statement)

    /**
     * 在使用權內執行一次會寫入的交易，其餘行為同 [transaction]。
     *
     * - 交易以 [SqliteConnections.beginWrite] 開始，一開始就取得寫入鎖；另一條連線（例如外部的 SQLite 工具）正在寫入時，
     *   等它結束，逾時才失敗。
     * - 先讀後寫的交易因此不會在讀取之後、第一次寫入之前被別的連線提交搶先，以致無法寫入。
     * - 已在會寫入的交易中時加入原本的交易。已在只讀取的交易中時失敗，因為它沒有寫入鎖。
     *
     * @param T 結果型別。
     * @param statement 交易內容。
     * @return 交易結果。
     */
    suspend fun <T> writeTransaction(statement: suspend SqliteTransaction<D>.() -> T): T = joinOrBegin(writes = true, statement = statement)

    /**
     * 加入目前的交易，不在交易中時開始一次新的交易。
     *
     * @param T 結果型別。
     * @param writes 是否會寫入。
     * @param statement 交易內容。
     * @return 交易結果。
     */
    private suspend fun <T> joinOrBegin(writes: Boolean, statement: suspend SqliteTransaction<D>.() -> T): T {
        val context = currentCoroutineContext()
        val running = context[transactionKey]
        if (running != null) {
            check(running.owner === context[Job]) { "A transaction can only be joined by the coroutine that runs it" }
            check(running.writes || !writes) { "A transaction that only reads cannot be joined by a write" }
            return running.transaction.statement()
        }
        // 取得使用權時已切換 dispatcher。交易開始後不能再切換，切換會換成新的工作，內層就認不出外層的交易。
        return withConnection(createIfMissing = true) { connection ->
            connection.inTransaction(begin = if (writes) connections.beginWrite else "BEGIN DEFERRED") {
                val driver = TransactionConnectionDriver(connection, log)
                val element = RunningSqliteTransaction(key = transactionKey, transaction = SqliteTransaction(driver, schema.queries(driver)), writes = writes)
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
    suspend fun <T> withConnection(createIfMissing: Boolean, action: suspend (SqlDriver) -> T): T = withLease {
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
     * 切換到 [SqliteConnections.dispatcher] 執行 [action]。已經在那裡時直接執行。
     *
     * @param T 結果型別。
     * @param action 會占用執行緒的操作。
     * @return [action] 的結果。
     */
    suspend fun <T> onDispatcher(action: suspend () -> T): T = connections.onDispatcher(action)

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
            check(!closing) { "${schema.title} $location is closed" }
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

    /** 開啟資料庫。 */
    companion object {
        /** 同一個程序內依序開啟資料庫的鎖：兩次開啟同一個新檔時，只有一次建立結構。 */
        private val openMutex = Mutex()

        /**
         * 開啟既有資料庫，或在資料庫不存在時建立目前版本的新資料庫。
         *
         * - 既有資料庫先檢查完整性，再讀取版本列，然後才檢查結構或執行會寫入的設定，例如要求 WAL。
         * - 較舊的版本在一個交易中升級到目前版本，見 [SqliteSchema.upgrade]。升級提交之後的設定（例如要求 WAL）仍可能失敗；此時開啟
         *   回報錯誤，資料庫已是驗證過的目前版本，下次開啟不會重做升級。
         * - 較新的版本、升級鏈缺少一步、損壞或缺少必要結構時，保留原檔並回報失敗，不猜測或自動修復。
         * - 建立新資料庫時，取消要等結構與版本都提交之後才生效，不會留下沒有版本的資料庫。
         * - 同一個程序內的開啟依序進行。
         * - 自己切換到 [SqliteConnections.dispatcher]，可從任何執行緒呼叫。
         *
         * @param D 具名查詢的型別。
         * @param connections 資料庫的連線來源。
         * @param schema 資料庫的結構。
         * @param log 接收診斷記錄。
         * @return 已驗證並準備交易的資料庫。
         * @throws IllegalStateException 資料庫無法使用時。SQLite 回報的失敗與準備位置的失敗也轉成含資料庫位置與處理方式的訊息，
         *   原因保留原始例外。
         */
        suspend fun <D> open(connections: SqliteConnections, schema: SqliteSchema<D>, log: StorageLog): SqliteDatabase<D> = connections.onDispatcher {
            openMutex.withLock {
                val location = connections.location
                try {
                    if (connections.prepareLocation()) {
                        connections.connect(createIfMissing = true).closing { connection ->
                            openExisting(connection, connections, schema)
                        }
                    } else {
                        withContext(NonCancellable) {
                            connections.connect(createIfMissing = true).closing { connection ->
                                createNew(connection, connections, schema)
                            }
                        }
                    }
                } catch (failure: SqliteFailureException) {
                    throw schema.failures.opening(location, failure)
                } catch (failure: IOException) {
                    throw schema.failures.blocked(location, "its folder could not be created ($failure)", failure)
                }
                SqliteDatabase(connections = connections, schema = schema, log = log)
            }
        }

        /**
         * 檢查既有資料庫，需要時升級，並要求 WAL。
         *
         * @param connection 既有資料庫的連線。
         * @param connections 資料庫的連線來源。
         * @param schema 資料庫的結構。
         */
        private suspend fun openExisting(connection: SqlDriver, connections: SqliteConnections, schema: SqliteSchema<*>) {
            val location = connections.location
            connection.requireIntegrity(location, schema.failures)
            val version = schema.readVersion(connection, location)
            if (version == null) {
                schema.requireCurrentShape(connection, location)
                throw schema.failures.unusable(location, "has no version information")
            }
            schema.requireUpgradable(location, version)
            if (version != schema.migrations.currentVersion) schema.upgrade(connection, location, connections.beginWrite)
            schema.requireCurrentShape(connection, location)
            connection.requireWriteAheadLog(location, schema.failures)
        }

        /**
         * 建立目前版本的結構並記錄版本。
         *
         * @param connection 新資料庫的連線。
         * @param connections 資料庫的連線來源。
         * @param schema 資料庫的結構。
         */
        private suspend fun createNew(connection: SqlDriver, connections: SqliteConnections, schema: SqliteSchema<*>) {
            connection.requireIntegrity(connections.location, schema.failures)
            connection.run("PRAGMA auto_vacuum = INCREMENTAL")
            connection.requireWriteAheadLog(connections.location, schema.failures)
            connection.inTransaction(connections.beginWrite) { schema.createCurrent(connection) }
        }

        /**
         * 執行 SQLite 的完整性檢查。
         *
         * @param location 資料庫位置，寫進錯誤訊息。
         * @param failures 建立錯誤的一方。
         * @throws IllegalStateException 檢查發現問題時。
         */
        private suspend fun SqlDriver.requireIntegrity(location: String, failures: SqliteDatabaseFailures) {
            val outcome = readRows("PRAGMA integrity_check") { it.getString(0) }.firstOrNull() ?: "no result"
            if (outcome != "ok") throw failures.unusable(location, "failed its integrity check: $outcome")
        }

        /**
         * 要求資料庫使用 WAL。
         *
         * @param location 資料庫位置，寫進錯誤訊息。
         * @param failures 建立錯誤的一方。
         * @throws IllegalStateException 無法使用 WAL 時。
         */
        private suspend fun SqlDriver.requireWriteAheadLog(location: String, failures: SqliteDatabaseFailures) {
            val mode = readRows("PRAGMA journal_mode = WAL") { it.getString(0) }.firstOrNull()
            if (!mode.equals("wal", ignoreCase = true)) throw failures.blocked(location, "write-ahead logging is not available", cause = null)
        }
    }
}
