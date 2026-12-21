@file:OptIn(ExperimentalWasmJsInterop::class)

package com.doublemoon1119.mahjongcraft.storage.history.sqlite

import app.cash.sqldelight.db.SqlDriver
import com.doublemoon1119.mahjongcraft.flow.server.history.storage.HistoryDiskUsage
import kotlinx.coroutines.CoroutineDispatcher
import kotlinx.coroutines.Dispatchers
import kotlinx.io.files.Path
import kotlinx.io.files.SystemFileSystem
import kotlin.js.ExperimentalWasmJsInterop

/**
 * 以 Node 內建的 `node:sqlite` 連線到一個檔案的歷史資料庫。需要 Node 22.16 以上的 22 版，或 24 以上的版本。
 *
 * 所有操作同步進行，執行期間不讓出事件迴圈。
 *
 * @param path 資料庫檔案位置。
 * @property dispatcher 執行資料庫操作的 dispatcher。
 * @throws IllegalStateException 不是在 Node 執行，或 Node 版本不支援時。
 */
class NodeHistoryConnections(
    path: String,
    override val dispatcher: CoroutineDispatcher = Dispatchers.Default,
) : SqliteHistoryConnections {
    override val location: String

    init {
        val version = checkNotNull(nodeVersion()) { "NodeHistoryConnections needs Node.js. Implement SqliteHistoryConnections to use another SQLite." }
        check(isSupportedNodeVersion(version)) { "The history database needs Node.js $MINIMUM_NODE_VERSION or a later 22 release, or Node.js 24 or later. This is Node.js $version." }
        location = resolveNodePath(path)
    }

    override suspend fun prepareLocation(): Boolean {
        val file = Path(location)
        val exists = SystemFileSystem.exists(file)
        if (!exists) file.parent?.let { SystemFileSystem.createDirectories(it) }
        return exists
    }

    override suspend fun connect(createIfMissing: Boolean): SqlDriver = NodeConnectionDriver(
        database = checkNotNull(outcome(openNodeDatabase(location, createIfMissing, SqliteHistoryConnections.BUSY_TIMEOUT.inWholeMilliseconds.toInt()))),
    )

    override suspend fun diskUsage(): HistoryDiskUsage = sqliteFileSizes(location)
}
