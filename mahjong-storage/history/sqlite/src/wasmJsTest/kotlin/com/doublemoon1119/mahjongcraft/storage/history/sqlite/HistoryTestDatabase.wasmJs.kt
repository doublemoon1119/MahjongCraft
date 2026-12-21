package com.doublemoon1119.mahjongcraft.storage.history.sqlite

import kotlinx.coroutines.Dispatchers

internal actual fun platformConnections(path: String): SqliteHistoryConnections = NodeHistoryConnections(path = path, dispatcher = Dispatchers.Unconfined)
