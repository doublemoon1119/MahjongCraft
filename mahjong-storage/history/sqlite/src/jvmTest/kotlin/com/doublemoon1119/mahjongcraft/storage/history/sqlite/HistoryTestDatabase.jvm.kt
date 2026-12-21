package com.doublemoon1119.mahjongcraft.storage.history.sqlite

import kotlinx.coroutines.Dispatchers
import java.nio.file.Path

internal actual fun platformConnections(path: String): SqliteHistoryConnections = JdbcHistoryConnections(path = Path.of(path), dispatcher = Dispatchers.Unconfined)
