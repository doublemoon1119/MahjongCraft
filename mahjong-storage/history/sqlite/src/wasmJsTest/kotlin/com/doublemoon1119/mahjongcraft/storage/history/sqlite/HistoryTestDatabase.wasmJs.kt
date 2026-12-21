package com.doublemoon1119.mahjongcraft.storage.history.sqlite

internal actual fun fileConnections(path: String): SqliteHistoryConnections = NodeHistoryConnections(path)
