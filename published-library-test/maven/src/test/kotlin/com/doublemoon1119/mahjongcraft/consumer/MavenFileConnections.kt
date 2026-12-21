package com.doublemoon1119.mahjongcraft.consumer

import com.doublemoon1119.mahjongcraft.storage.history.sqlite.JdbcHistoryConnections
import com.doublemoon1119.mahjongcraft.storage.history.sqlite.SqliteHistoryConnections
import kotlin.io.path.Path

/**
 * JVM 連線到檔案的方式。`storage` 的共用測試需要它，在那裡是由各平台分別提供的宣告。
 *
 * @param path 資料庫檔案位置。
 * @return 連線來源。
 */
internal fun fileConnections(path: String): SqliteHistoryConnections = JdbcHistoryConnections(Path(path))
