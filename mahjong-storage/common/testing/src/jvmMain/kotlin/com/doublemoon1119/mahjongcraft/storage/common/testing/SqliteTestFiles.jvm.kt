package com.doublemoon1119.mahjongcraft.storage.common.testing

import com.doublemoon1119.mahjongcraft.storage.common.sqlite.JdbcSqliteConnections
import com.doublemoon1119.mahjongcraft.storage.common.sqlite.SqliteConnections
import kotlinx.coroutines.Dispatchers
import java.nio.file.Path

actual fun platformConnections(path: String): SqliteConnections = JdbcSqliteConnections(path = Path.of(path), dispatcher = Dispatchers.Unconfined)
