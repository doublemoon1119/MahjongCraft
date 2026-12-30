package com.doublemoon1119.mahjongcraft.storage.common.testing

import app.cash.sqldelight.db.SqlDriver
import com.doublemoon1119.mahjongcraft.storage.common.sqlite.SqliteConnections
import kotlinx.coroutines.CoroutineDispatcher

/**
 * 在正式的連線外加上測試用的行為。
 *
 * @property connections 正式的連線來源。
 * @property dispatcher 執行資料庫操作的 dispatcher。語句要真的暫停時使用測試排程器，預設的 dispatcher 不會讓出執行。
 * @property wrap 包裝每一條新連線。
 */
class WrappedSqliteConnections(
    private val connections: SqliteConnections,
    override val dispatcher: CoroutineDispatcher = connections.dispatcher,
    private val wrap: (SqlDriver) -> SqlDriver,
) : SqliteConnections by connections {
    override suspend fun connect(createIfMissing: Boolean): SqlDriver = wrap(connections.connect(createIfMissing))
}
