package com.doublemoon1119.mahjongcraft.storage.history.sqlite

import com.doublemoon1119.mahjongcraft.storage.common.sqlite.SqliteSchemaMigrations
import com.doublemoon1119.mahjongcraft.storage.common.testing.SilentStorageLog
import com.doublemoon1119.mahjongcraft.storage.common.testing.fileConnections
import kotlinx.io.files.Path

/**
 * 以正式的連線開啟一個檔案的歷史資料庫，不留下記錄。
 *
 * @param path 資料庫檔案位置。
 * @param migrations 資料庫結構的升級鏈。預設為正式的升級鏈。
 * @return 已開啟的資料庫。
 */
internal suspend fun openHistory(path: Path, migrations: SqliteSchemaMigrations = historySchemaMigrations): SqliteHistoryStore = SqliteHistoryStore.open(
    connections = fileConnections(path.toString()),
    log = SilentStorageLog,
    migrations = migrations,
)

/** 以 [openHistory] 開啟的資料庫檔案位置，供測試以另一條連線檢查內容。 */
internal val SqliteHistoryStore.path: Path
    get() = Path(location)
