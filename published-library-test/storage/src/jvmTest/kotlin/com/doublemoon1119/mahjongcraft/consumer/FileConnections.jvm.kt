package com.doublemoon1119.mahjongcraft.consumer

import com.doublemoon1119.mahjongcraft.storage.history.sqlite.JdbcHistoryConnections
import com.doublemoon1119.mahjongcraft.storage.history.sqlite.SqliteHistoryConnections
import kotlin.io.path.Path

internal actual fun fileConnections(path: String): SqliteHistoryConnections = JdbcHistoryConnections(Path(path))
