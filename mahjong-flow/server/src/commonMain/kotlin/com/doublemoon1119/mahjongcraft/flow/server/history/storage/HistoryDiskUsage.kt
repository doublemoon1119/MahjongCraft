package com.doublemoon1119.mahjongcraft.flow.server.history.storage

/**
 * 歷史資料庫及其 SQLite sidecar 的磁碟用量。
 *
 * @property dbBytes 主資料庫檔案大小。
 * @property walBytes WAL sidecar 檔案大小。
 * @property shmBytes shared-memory sidecar 檔案大小。
 */
data class HistoryDiskUsage(
    val dbBytes: Long,
    val walBytes: Long,
    val shmBytes: Long,
) {
    /** 三個檔案大小的安全總和。 */
    val totalBytes: Long get() = addExact(addExact(dbBytes, walBytes), shmBytes)
}

/**
 * 相加兩個大小，溢位時丟出例外而不是繞回負數。
 *
 * @param first 第一個大小。
 * @param second 第二個大小。
 * @return 總和。
 * @throws ArithmeticException 溢位時。
 */
private fun addExact(first: Long, second: Long): Long {
    val sum = first + second
    if ((first xor sum) and (second xor sum) < 0) throw ArithmeticException("Disk usage overflows a Long")
    return sum
}
