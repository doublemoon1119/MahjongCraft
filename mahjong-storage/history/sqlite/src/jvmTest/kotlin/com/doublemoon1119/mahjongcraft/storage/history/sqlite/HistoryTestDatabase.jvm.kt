package com.doublemoon1119.mahjongcraft.storage.history.sqlite

import java.nio.file.Path

internal actual fun fileConnections(path: String): SqliteHistoryConnections = JdbcHistoryConnections(Path.of(path))
