package com.doublemoon1119.mahjongcraft.platform.minecraft.mod.server.history

import com.doublemoon1119.mahjongcraft.flow.server.state.AuthoritativeStateStore
import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.ensureActive
import kotlin.time.Clock

/**
 * 一次維護的實際結果，與 preview 的邏輯刪除量分離。
 *
 * @property removedMatches 實際已提交刪除的場數。
 * @property diskBefore 維護前的三檔實際用量。
 * @property diskAfter 維護結束時的三檔實際用量。連線在維護途中失效時，是同一次維護最近一次成功量測的用量，可能早於結束時點。
 * @property storageAvailable 是否仍可接受新的歷史資料，依 [diskAfter] 與政策的容量上限推算。
 * @property recoveryBusy 是否有 checkpoint 因連線占用而延後。
 * @property incrementalSupported 資料庫目前是否支援有界漸進回收。
 * @property recoveryIncomplete 這次維護用完回收批數上限時仍有空頁可回收且用量超過上限。下一次維護應盡快接續。
 */
internal data class HistoryCleanupResult(
    val removedMatches: Int,
    val diskBefore: HistoryDiskUsage,
    val diskAfter: HistoryDiskUsage,
    val storageAvailable: Boolean,
    val recoveryBusy: Boolean,
    val incrementalSupported: Boolean,
    val recoveryIncomplete: Boolean,
)

/**
 * 在 writer 的 I/O 邊界評估、整場清理與回收空間，不修改遊戲狀態。
 *
 * 用量超過上限時，先回收既有空頁；只有空頁回收完仍超過上限，才刪除下一場最舊的對局。
 *
 * @property store 提供保護名單及歷史 metadata 精確確認的權威邊界。
 * @property clock 清理及到期評估使用的 UTC 時鐘。
 * @property maxRecoveryBatches 一次維護最多執行的回收批數。用完時保留剩下的空頁給下一次維護。
 */
internal class HistoryRetentionService(
    private val store: AuthoritativeStateStore,
    private val clock: Clock = Clock.System,
    private val maxRecoveryBatches: Int = MAX_RECOVERY_BATCHES_PER_RUN,
) {
    init {
        require(maxRecoveryBatches > 0) { "History recovery batch limit must be positive" }
    }

    /**
     * 取得唯讀 preview。不執行 checkpoint 或資料刪除。
     *
     * @param database 已驗證的同一 session 資料庫。
     * @param policy 有效政策快照。
     * @return 以當前保護名單評估的清理計畫。
     */
    suspend fun preview(database: SqliteHistoryDatabase, policy: HistoryRetentionPolicy): HistoryCleanupPlan = evaluateHistoryCleanup(
        candidates = database.readRetentionCandidates(),
        protectedMatchIds = protectedMatchIds(),
        policy = policy,
        now = clock.now(),
    )

    /**
     * 同一政策 lease 下重新評估及執行，不接受未重新驗證的舊 preview。
     *
     * 先刪除到期或超過場數的對局，再回收空頁。用量仍超過上限時：
     * - 還有空頁可回收時繼續回收，不刪除其他對局。
     * - 空頁已回收完時，才依序刪除下一場最舊的對局並再次回收。
     * - 資料庫忙碌、不支援漸進回收、回收沒有進展或用完這次的回收批數時停止，不再刪除對局。
     *
     * @param database 目前 session 的資料庫。
     * @param policy coordinator 固定的有效政策。
     * @param onCommitted 每次 SQL 刪除已提交後的場數通知。不得阻塞或重入儲存端。
     * @param isCurrentSession 確認 [database] 所屬的連線仍然有效：每批刪除與回收開始前檢查，已失效時停止；確認修剪與套用儲存端可用性時
     *   在權威狀態鎖內檢查。
     *   不得阻塞或重入儲存端。
     * @return 實際刪除與磁碟回收結果。
     */
    suspend fun run(
        database: SqliteHistoryDatabase,
        policy: HistoryRetentionPolicy,
        onCommitted: (Int) -> Unit = {},
        isCurrentSession: () -> Boolean = { true },
    ): HistoryCleanupResult {
        val before = database.measureDiskUsage()
        val plan = preview(database, policy)
        var removed = prune(database, plan.removals, onCommitted, isCurrentSession)
        val budget = RecoveryBudget(maxRecoveryBatches)
        var recovery = reclaim(database, policy, budget, before, isCurrentSession)
        for (candidate in plan.remaining) {
            currentCoroutineContext().ensureActive()
            if (recovery.stop != RecoveryStop.FREE_PAGES_EXHAUSTED) break
            removed += prune(database, mapOf(candidate.matchId to HistoryCleanupReason.DISK_LIMIT), onCommitted, isCurrentSession)
            recovery = reclaim(database, policy, budget, recovery.usage, isCurrentSession)
        }
        val after = recovery.usage
        val available = after.totalBytes <= policy.maxDiskBytes
        store.applyHistoryStorageAvailability(available, isCurrentSession)
        return HistoryCleanupResult(
            removedMatches = removed,
            diskBefore = before,
            diskAfter = after,
            storageAvailable = available,
            recoveryBusy = recovery.stop == RecoveryStop.BUSY,
            incrementalSupported = recovery.incrementalSupported,
            recoveryIncomplete = recovery.stop == RecoveryStop.BUDGET_EXHAUSTED,
        )
    }

    /**
     * 分批回收空頁，用量仍超過上限時繼續，直到回到上限內或無法繼續。連線已失效或回收批數已用完時，一批也不回收。
     *
     * @param database 同一維護工作的資料庫。
     * @param policy 這次維護的有效政策。
     * @param budget 這次維護剩下的回收批數。
     * @param lastUsage 同一工作最近一次成功量測的用量。
     * @param isCurrentSession 每批回收前確認 [database] 所屬的連線仍然有效，已失效時不再回收。
     * @return 停止原因與用量。用量是停止時的量測；連線失效而停止時，是同一工作最近一次成功量測的用量。
     */
    private suspend fun reclaim(
        database: SqliteHistoryDatabase,
        policy: HistoryRetentionPolicy,
        budget: RecoveryBudget,
        lastUsage: HistoryDiskUsage,
        isCurrentSession: () -> Boolean,
    ): RecoveryOutcome {
        var latestUsage = lastUsage
        while (true) {
            currentCoroutineContext().ensureActive()
            // 連線失效後資料庫可能已關閉，不再量測，沿用最近一次的用量。
            if (!isCurrentSession()) return RecoveryOutcome(RecoveryStop.SESSION_ENDED, latestUsage, budget.incrementalSupported)
            if (budget.remaining == 0) {
                val usage = database.measureDiskUsage()
                val stop = if (usage.totalBytes <= policy.maxDiskBytes) RecoveryStop.WITHIN_LIMIT else RecoveryStop.BUDGET_EXHAUSTED
                return RecoveryOutcome(stop, usage, budget.incrementalSupported)
            }
            budget.remaining--
            val recovery = database.recoverDiskSpace()
            budget.incrementalSupported = recovery.incrementalSupported
            val usage = database.measureDiskUsage()
            latestUsage = usage
            val stop = when {
                usage.totalBytes <= policy.maxDiskBytes -> RecoveryStop.WITHIN_LIMIT
                recovery.busy -> RecoveryStop.BUSY
                !recovery.incrementalSupported -> RecoveryStop.UNSUPPORTED
                recovery.freePagesAfter == 0L -> RecoveryStop.FREE_PAGES_EXHAUSTED
                recovery.freePagesAfter >= recovery.freePagesBefore -> RecoveryStop.NO_PROGRESS
                else -> null
            }
            if (stop != null) return RecoveryOutcome(stop, usage, recovery.incrementalSupported)
        }
    }

    /**
     * 刪除前再取得保護名單。SQL 提交後才清理可移除的權威 metadata。
     *
     * @param database 同一維護工作的資料庫。
     * @param removals 此批 ID 與清理原因。
     * @param onCommitted SQL 刪除提交後立即回報場數，即使之後對帳或回收失敗也保留事實。
     * @param isCurrentSession 開始刪除前與確認修剪時，確認 [database] 所屬的連線仍然有效。確認在權威狀態鎖內檢查；
     *   連線已失效時不開始刪除，已提交的刪除也不確認，留給下一次對帳。
     * @return SQL 實際移除的場數。
     */
    private suspend fun prune(
        database: SqliteHistoryDatabase,
        removals: Map<String, HistoryCleanupReason>,
        onCommitted: (Int) -> Unit,
        isCurrentSession: () -> Boolean,
    ): Int {
        val protected = protectedMatchIds()
        val allowed = removals.filterKeys { it !in protected }
        if (allowed.isEmpty() || !isCurrentSession()) return 0
        currentCoroutineContext().ensureActive()
        val removed = database.pruneMatches(allowed.mapValues { it.value.name }, clock.now().toEpochMilliseconds())
        onCommitted(removed)
        val committed = database.readPruningConfirmations().filter { it.matchId.toString() in allowed }
        store.acknowledgePrunedHistory(committed, isCurrentSession)
        return removed
    }

    /**
     * 可接續對局與尚待寫事件的聯集。終止證據不會覆蓋此保護。
     *
     * @return 清理時必須保護的對局識別字串。
     */
    private suspend fun protectedMatchIds(): Set<String> {
        val snapshot = store.snapshot()
        return buildSet {
            snapshot.games.values.mapTo(this) { it.matchId.toString() }
            snapshot.historyRecordingState.transfersByMatchId.keys.mapTo(this) { it.toString() }
            snapshot.historyRecordingState.pendingEvents.mapTo(this) { it.matchId.toString() }
        }
    }

    /**
     * 一次維護的回收批數與最後一次回收的結果。
     *
     * @property remaining 還能執行的回收批數。
     * @property incrementalSupported 最後一次回收時資料庫是否支援漸進回收。
     */
    private class RecoveryBudget(var remaining: Int, var incrementalSupported: Boolean = false)

    /**
     * 一輪空頁回收停止時的狀態。
     *
     * @property stop 停止原因。
     * @property usage 停止時的實際用量。因連線失效而停止時，是同一工作最近一次成功量測的用量，可能早於停止時點。
     * @property incrementalSupported 最後一次回收時資料庫是否支援漸進回收。
     */
    private data class RecoveryOutcome(val stop: RecoveryStop, val usage: HistoryDiskUsage, val incrementalSupported: Boolean)

    /** 空頁回收停止的原因。 */
    private enum class RecoveryStop {
        /** 用量已在上限內。 */
        WITHIN_LIMIT,

        /** 空頁已回收完，用量仍超過上限。只有這種情況可以再刪除對局。 */
        FREE_PAGES_EXHAUSTED,

        /** 資料庫被其他連線占用。 */
        BUSY,

        /** 資料庫不支援漸進回收，刪除對局也無法縮小檔案。 */
        UNSUPPORTED,

        /** 回收後空頁沒有減少。 */
        NO_PROGRESS,

        /** 這次維護的回收批數已用完。 */
        BUDGET_EXHAUSTED,

        /** 資料庫所屬的連線已失效，不再替它回收。 */
        SESSION_ENDED,
    }

    private companion object {
        /** 一次維護最多執行的回收批數。以預設 4 KiB 頁面計算約可縮小 64 MiB。 */
        const val MAX_RECOVERY_BATCHES_PER_RUN = 64
    }
}
