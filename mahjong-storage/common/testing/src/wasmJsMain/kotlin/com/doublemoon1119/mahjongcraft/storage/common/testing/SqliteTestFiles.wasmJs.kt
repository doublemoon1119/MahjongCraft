package com.doublemoon1119.mahjongcraft.storage.common.testing

import com.doublemoon1119.mahjongcraft.storage.common.sqlite.NodeSqliteConnections
import com.doublemoon1119.mahjongcraft.storage.common.sqlite.SqliteConnections
import kotlinx.coroutines.Dispatchers

actual fun platformConnections(path: String): SqliteConnections = NodeSqliteConnections(path = path, dispatcher = Dispatchers.Unconfined)
