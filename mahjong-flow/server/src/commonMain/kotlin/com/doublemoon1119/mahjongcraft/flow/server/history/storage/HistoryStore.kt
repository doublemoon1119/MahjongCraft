package com.doublemoon1119.mahjongcraft.flow.server.history.storage

import com.doublemoon1119.mahjongcraft.flow.common.game.history.platform.HistoryPruningConfirmation

/**
 * 保留清理與儲存用量查詢使用的牌譜儲存操作。
 *
 * - 實作負責自己的連線與交易；每個操作都是完整的一次讀取或寫入。
 * - 儲存已關閉時拋出 [IllegalStateException]。
 */
interface HistoryStore {
    /**
     * 量測儲存目前占用的磁碟空間。
     *
     * @return 儲存檔案的大小摘要。
     */
    suspend fun measureDiskUsage(): HistoryDiskUsage

    /**
     * 讀取已提交的清理確認，供權威狀態對帳。
     *
     * @return 已提交的清理確認清單。
     */
    suspend fun readPruningConfirmations(): List<HistoryPruningConfirmation>

    /**
     * 讀取保留政策要評估的候選場次。
     *
     * @return 依終局時間排序的保留候選。
     */
    suspend fun readRetentionCandidates(): List<HistoryRetentionCandidate>

    /**
     * 原子地重新確認可清理條件、刪除場次資料並留下清理紀錄。
     *
     * @param reasons 對局 ID 與清理原因名稱的對照。
     * @param prunedAtEpochMillis 清理時間，UTC 毫秒。
     * @return 實際清理的場次數量。
     */
    suspend fun pruneMatches(reasons: Map<String, String>, prunedAtEpochMillis: Long): Int

    /**
     * 回收一批刪除資料後留下的空間。
     *
     * @return 回收是否延後、是否支援漸進回收，以及回收前後的空頁數。
     */
    suspend fun recoverDiskSpace(): HistoryDiskRecovery

    /**
     * 讀取保存分類與數量，不載入事件或牌譜內容。
     *
     * @return 一次讀取取得的統計。
     */
    suspend fun readStatistics(): HistoryDatabaseStatistics
}
