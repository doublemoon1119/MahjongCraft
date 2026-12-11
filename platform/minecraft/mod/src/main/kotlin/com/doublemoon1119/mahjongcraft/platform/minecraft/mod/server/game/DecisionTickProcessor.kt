package com.doublemoon1119.mahjongcraft.platform.minecraft.mod.server.game

import kotlinx.coroutines.Job
import kotlin.uuid.Uuid

/**
 * 決策計時排程每個 tick 的處理，與載入器的 tick 事件和具體服務分開，讓接線可以單獨測試。
 *
 * 每個 tick 依序：
 *
 * 1. 依已發布的狀態列出進行中的對局（不取任何鎖），更新輪轉並前進一個 tick。
 * 2. 為輪到的每張桌啟動它自己的工作（[processTable]）。同一張桌同時最多一個工作：上一個還沒結束時這一輪跳過，不累積補做，
 *    下一次輪到時再啟動。
 * 3. 全域處理（[globalWork]）到期、而且上一次已結束時另外啟動一個工作。
 *
 * 這裡只啟動工作，不等待任何一張桌或全域處理；一張桌卡住時，其他桌與全域處理照常進行。新對局在下一次輪到它的位置處理，
 * 也就是開始後一個週期內。只在伺服器執行緒上呼叫。
 *
 * @property rotation 各對局處理的 tick 位置與待處理標記。
 * @property launch 在目前的 server session 中啟動一個工作。每次啟動時才取用作用域，不保留 session 開始前的作用域。
 * @property listGames 依已發布的狀態列出進行中的對局。
 * @property processTable 一張桌的處理。
 * @property globalWork 全部牌桌共用的處理，例如校正倒數。
 */
internal class DecisionTickProcessor(
    private val rotation: GameAdvanceRotation,
    private val launch: (suspend () -> Unit) -> Job,
    private val listGames: () -> Collection<Uuid>,
    private val processTable: suspend (Uuid) -> Unit,
    private val globalWork: suspend () -> Unit,
) {
    /** 以對局索引、最後一次啟動的工作。只在伺服器執行緒上存取；工作結束時不動這份紀錄，所以舊工作不會刪掉同一 ID 新啟動的工作。 */
    private val tableJobs = HashMap<Uuid, Job>()

    /** 最後一次啟動的全域處理。 */
    private var globalJob: Job? = null

    /** 執行這個 tick 的處理。 */
    fun tick() {
        val gameIds = listGames()
        rotation.syncGames(gameIds)
        rotation.advanceTick()
        // 只清掉已完成而且對局已不存在的紀錄；還沒完成（包括正在收尾取消）的工作保留，避免同一 ID 重建時同時跑兩個。
        tableJobs.entries.removeIf { (gameId, job) -> job.isCompleted && gameId !in gameIds }
        rotation.takeDue().forEach { gameId ->
            if (tableJobs[gameId]?.isCompleted == false) return@forEach
            tableJobs[gameId] = launch { processTable(gameId) }
        }
        if (rotation.globalDue && globalJob?.isCompleted != false) {
            globalJob = launch(globalWork)
            rotation.completeGlobal()
        }
    }
}
