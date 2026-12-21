package com.doublemoon1119.mahjongcraft.storage.history.sqlite

import com.doublemoon1119.mahjongcraft.flow.server.history.storage.HistoryDiskUsage
import kotlinx.io.IOException
import kotlinx.io.files.Path
import kotlinx.io.files.SystemFileSystem

/**
 * 讀取 SQLite 主檔與兩個附屬檔的大小。給資料庫存放在檔案系統的平台使用。
 *
 * @param location 主檔的絕對路徑。
 * @param readSize 讀取檔案位元組數的方式；檔案不存在時回傳 null，其他讀取失敗時拋出 [IOException]。
 * @return 三個檔案的大小。不存在的 WAL 與共享記憶體檔為 0。
 * @throws IllegalStateException 主檔不存在，或任何存在的檔案讀不到大小時。訊息含檔案位置，原因保留讀取時的例外。
 */
internal fun sqliteFileSizes(
    location: String,
    readSize: (Path) -> Long? = { file -> SystemFileSystem.metadataOrNull(file)?.size },
): HistoryDiskUsage {
    fun sizeOf(file: String): Long? = try {
        readSize(Path(file))
    } catch (failure: IOException) {
        throw IllegalStateException("History database size is unavailable: $file", failure)
    }
    return HistoryDiskUsage(
        dbBytes = checkNotNull(sizeOf(location)) { "History database size is unavailable because the file is missing: $location" },
        walBytes = sizeOf("$location-wal") ?: 0L,
        shmBytes = sizeOf("$location-shm") ?: 0L,
    )
}
