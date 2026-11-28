package com.doublemoon1119.mahjongcraft.platform.minecraft.mod.server.history

/**
 * 一次磁碟回收操作的結果。
 *
 * @property busy SQLite 是否因連線佔用而未完成部分回收。
 * @property incrementalSupported 目前資料庫是否支援 incremental vacuum。
 * @property freePagesBefore 這次回收前資料庫內未使用的頁數。
 * @property freePagesAfter 這次回收後資料庫內仍未使用的頁數。沒有回收時等於 [freePagesBefore]。
 */
internal data class HistoryDiskRecovery(
    val busy: Boolean,
    val incrementalSupported: Boolean,
    val freePagesBefore: Long,
    val freePagesAfter: Long,
)
