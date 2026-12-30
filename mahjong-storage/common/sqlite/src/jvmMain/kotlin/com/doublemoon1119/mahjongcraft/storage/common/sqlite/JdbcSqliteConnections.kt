package com.doublemoon1119.mahjongcraft.storage.common.sqlite

import app.cash.sqldelight.db.SqlDriver
import kotlinx.coroutines.CoroutineDispatcher
import kotlinx.coroutines.Dispatchers
import org.sqlite.SQLiteConfig
import org.sqlite.SQLiteDataSource
import org.sqlite.SQLiteOpenMode
import java.nio.file.Files
import java.nio.file.Path

/**
 * 以 JDBC 連線到一個檔案的 SQLite 資料庫。
 *
 * - JDBC 的操作會占用執行緒，[SqliteDatabase] 在 [dispatcher] 上執行它們。
 * - 連線由 SQLite 自己的 [SQLiteDataSource] 建立，不經 JDBC 的 driver 查找，因為有的載入器把 mod 的函式庫放在 JDBC 查找不到的位置。
 *
 * @param path 資料庫檔案位置。
 * @property dispatcher 執行資料庫操作的 dispatcher。
 */
class JdbcSqliteConnections(
    path: Path,
    override val dispatcher: CoroutineDispatcher = Dispatchers.IO,
) : SqliteConnections {
    /** 正規化後的絕對檔案位置。 */
    private val file: Path = path.toAbsolutePath().normalize()

    /** 檔案不存在時建立的連線來源。 */
    private val creating = dataSource(createIfMissing = true)

    /** 只開啟既有檔案的連線來源。 */
    private val existing = dataSource(createIfMissing = false)

    override val location: String = file.toString()

    override suspend fun prepareLocation(): Boolean {
        val exists = Files.exists(file)
        if (!exists) Files.createDirectories(file.parent)
        return exists
    }

    override suspend fun connect(createIfMissing: Boolean): SqlDriver = JdbcConnectionDriver(
        connection = reportingSqliteFailures { (if (createIfMissing) creating else existing).connection },
    )

    override suspend fun diskUsage(): SqliteDiskUsage = sqliteFileSizes(location)

    /**
     * 建立一個連線來源。
     *
     * @param createIfMissing 檔案不存在時是否建立。
     * @return 連線來源。
     */
    private fun dataSource(createIfMissing: Boolean): SQLiteDataSource {
        val config = SQLiteConfig().apply {
            busyTimeout = SqliteConnections.BUSY_TIMEOUT.inWholeMilliseconds.toInt()
            enforceForeignKeys(false)
            if (!createIfMissing) resetOpenMode(SQLiteOpenMode.CREATE)
        }
        return SQLiteDataSource(config).apply { url = "jdbc:sqlite:$file" }
    }
}
