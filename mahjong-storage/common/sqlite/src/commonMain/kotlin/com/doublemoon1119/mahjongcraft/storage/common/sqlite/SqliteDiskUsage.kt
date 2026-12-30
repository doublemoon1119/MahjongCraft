package com.doublemoon1119.mahjongcraft.storage.common.sqlite

/**
 * 一個 SQLite 資料庫目前使用的空間。
 *
 * @property databaseBytes 主檔的位元組數。
 * @property walBytes WAL 的位元組數；不存在時為 0。
 * @property shmBytes 共享記憶體檔的位元組數；不存在時為 0。
 */
data class SqliteDiskUsage(val databaseBytes: Long, val walBytes: Long, val shmBytes: Long)
