package com.doublemoon1119.mahjongcraft.consumer

import com.doublemoon1119.mahjongcraft.storage.history.sqlite.SqliteHistoryConnections

/**
 * 這個平台連線到檔案的方式。
 *
 * @param path 資料庫檔案位置。
 * @return 連線來源。
 */
internal expect fun fileConnections(path: String): SqliteHistoryConnections
