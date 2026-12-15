package com.doublemoon1119.mahjongcraft.platform.minecraft.mod.server.history

import com.doublemoon1119.mahjongcraft.flow.server.history.storage.HistoryDiskUsage

/**
 * 指定批次場次的儲存證據，不載入事件或 Replay 內容。
 *
 * @property replayBytes 尚存在完整 Replay 時的存放位元組數（壓縮後）。尚未封存或已清理的場次不列入。
 * @property pruned 是否存在已提交的清理收據。
 * @property unarchivable 資料庫記下不會封存的場次：有遺失的事件、停止記錄，或終點標示沒有完成。
 * @property disk 同一查詢工作取得的實際磁碟大小。
 */
data class HistoryGenerationReceipt(
    val replayBytes: Map<String, Long>,
    val pruned: Set<String>,
    val unarchivable: Set<String>,
    val disk: HistoryDiskUsage,
)
