package com.doublemoon1119.mahjongcraft.storage.history.sqlite

import app.cash.sqldelight.db.SqlCursor
import app.cash.sqldelight.db.SqlDriver
import kotlinx.io.buffered
import kotlinx.io.files.Path
import kotlinx.io.files.SystemFileSystem
import kotlinx.io.files.SystemTemporaryDirectory
import kotlinx.io.readByteArray
import kotlin.uuid.Uuid

/**
 * 這個平台連線到檔案的正式實作，資料庫操作在呼叫端的執行緒上進行，測試因此能控制時間與順序。
 *
 * @param path 資料庫檔案位置。
 * @return 連線來源。
 */
internal expect fun platformConnections(path: String): SqliteHistoryConnections

/**
 * [platformConnections]，但提交時不等資料真的寫到磁碟。
 *
 * 正式的連線每次提交都要等磁碟，占去測試的大部分時間。那個等待只在作業系統當掉或斷電時有差別，測試驗證不到；程式自己結束時，
 * 已提交的內容照樣讀得到。
 *
 * @param path 資料庫檔案位置。
 * @return 連線來源。
 */
internal fun fileConnections(path: String): SqliteHistoryConnections {
    val connections = platformConnections(path)
    return object : SqliteHistoryConnections by connections {
        override suspend fun connect(createIfMissing: Boolean): SqlDriver = connections.connect(createIfMissing).also { it.run("PRAGMA synchronous = OFF") }
    }
}

/** 不留下任何記錄。 */
internal object SilentHistoryLog : HistoryLog {
    override fun isEnabled(source: String, level: HistoryLogLevel): Boolean = false

    override fun log(source: String, level: HistoryLogLevel, message: String, cause: Throwable?) = Unit
}

/**
 * 建立一個新的暫存資料夾。
 *
 * @param prefix 資料夾名稱的開頭。
 * @return 資料夾位置。
 */
internal fun createHistoryDirectory(prefix: String): Path = Path(SystemTemporaryDirectory, prefix + Uuid.random()).also(SystemFileSystem::createDirectories)

/**
 * 取得資料夾內的位置。
 *
 * @param child 資料夾內的相對位置。
 * @return 完整的位置。
 */
internal fun Path.resolve(child: String): Path = Path(this, child)

/**
 * 以正式的連線開啟一個檔案的歷史資料庫，不留下記錄。
 *
 * @param path 資料庫檔案位置。
 * @param migrations 資料庫結構的升級鏈。預設為正式的升級鏈。
 * @return 已開啟的資料庫。
 */
internal suspend fun openHistory(path: Path, migrations: HistorySchemaMigrations = historySchemaMigrations): SqliteHistoryStore = SqliteHistoryStore.open(
    connections = fileConnections(path.toString()),
    log = SilentHistoryLog,
    migrations = migrations,
)

/** 以 [openHistory] 開啟的資料庫檔案位置，供測試以另一條連線檢查內容。 */
internal val SqliteHistoryStore.path: Path
    get() = Path(location)

/**
 * 在資料庫邊界之外開啟一條連線，用完關閉。連線自動提交。
 *
 * @param path 資料庫檔案位置。檔案必須已經存在。
 * @param action 使用連線的操作。
 * @return [action] 的結果。
 */
internal suspend fun <T> withOtherConnection(path: Path, action: suspend (SqlDriver) -> T): T = fileConnections(path.toString()).connect(createIfMissing = false).closing { action(it) }

/**
 * 在資料庫邊界之外的連線上執行一句會寫入的 SQL。
 *
 * @param path 資料庫檔案位置。檔案必須已經存在。
 * @param sql 要執行的語句，以 `?` 表示參數。
 * @param values 依序綁定的參數：文字、整數、是否、位元組或 null。
 * @return 改變的列數。
 */
internal suspend fun executeSql(path: Path, sql: String, vararg values: Any?): Long = withOtherConnection(path) { it.executeSql(sql, *values) }

/**
 * 執行一句會寫入的 SQL。
 *
 * @param sql 要執行的語句，以 `?` 表示參數。
 * @param values 依序綁定的參數：文字、整數、是否、位元組或 null。
 * @return 改變的列數。
 */
internal suspend fun SqlDriver.executeSql(sql: String, vararg values: Any?): Long = execute(identifier = null, sql = sql, parameters = values.size) {
    values.forEachIndexed { index, value ->
        when (value) {
            null -> bindString(index, null)
            is String -> bindString(index, value)
            is Boolean -> bindBoolean(index, value)
            is Int -> bindLong(index, value.toLong())
            is Long -> bindLong(index, value)
            is ByteArray -> bindBytes(index, value)
            else -> error("Unsupported SQL value: $value")
        }
    }
}.await()

/**
 * 在資料庫邊界之外的連線上執行一句查詢。
 *
 * @param path 資料庫檔案位置。檔案必須已經存在。
 * @param sql 查詢，以 `?` 表示參數。
 * @param values 依序綁定的文字參數。
 * @param read 讀出一列的值；欄位以 0 起算。
 * @return 每一列的值。
 */
internal suspend fun <T> querySql(path: Path, sql: String, vararg values: String, read: (SqlCursor) -> T): List<T> = withOtherConnection(path) {
    it.readRows(HistorySqlStatement(sql, values.map(HistorySqlArgument::Text)), read)
}

/**
 * 讀出整個檔案。
 *
 * @param path 檔案位置。
 * @return 內容。
 */
internal fun readFile(path: Path): ByteArray = SystemFileSystem.source(path).buffered().use { it.readByteArray() }

/**
 * 寫入整個檔案。
 *
 * @param path 檔案位置。
 * @param content 內容。
 */
internal fun writeFile(path: Path, content: ByteArray) = SystemFileSystem.sink(path).buffered().use { it.write(content) }
