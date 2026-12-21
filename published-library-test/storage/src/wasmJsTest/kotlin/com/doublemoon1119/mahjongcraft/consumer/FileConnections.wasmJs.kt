package com.doublemoon1119.mahjongcraft.consumer

import com.doublemoon1119.mahjongcraft.storage.history.sqlite.NodeHistoryConnections
import com.doublemoon1119.mahjongcraft.storage.history.sqlite.SqliteHistoryConnections

internal actual fun fileConnections(path: String): SqliteHistoryConnections = NodeHistoryConnections(path)
