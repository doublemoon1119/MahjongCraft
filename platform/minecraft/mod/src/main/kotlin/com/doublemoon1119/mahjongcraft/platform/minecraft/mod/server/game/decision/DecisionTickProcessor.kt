package com.doublemoon1119.mahjongcraft.platform.minecraft.mod.server.game.decision

import com.doublemoon1119.mahjongcraft.platform.minecraft.mod.server.game.GameAdvanceRotation
import kotlinx.coroutines.Job
import kotlin.uuid.Uuid

/**
 * 決策計時排程每個 tick 的處理，與載入器的 tick 事件和具體服務分開，讓接線可以單獨測試。
 *
 * - 各桌的處理（[tickTables]）跟著遊戲時間：
 *   1. 依已發布的狀態列出進行中的對局（不取任何鎖），更新輪轉並前進一個 tick。
 *   2. 為輪到的每張桌啟動它自己的工作（[processTable]）。同一張桌同時最多一個工作：上一個還沒結束時這一輪跳過，不累積補做，
 *      下一次輪到時再啟動。
 * - 全域處理（[tickGlobal]）跟著伺服器 tick：
 *   - 定期處理：距離上次啟動滿一個週期、而且上一次已結束時另外啟動一個工作。
 *   - 校正（[requestCorrection]）：要求之後的第一個 [tickGlobal] 啟動一個校正工作，與定期處理互不等待。上一個校正還沒結束時維持
 *     要求，結束後的第一個 [tickGlobal] 啟動；期間的多次要求合併為一次，校正讀到的是啟動當下的狀態。
 *
 * 這裡只啟動工作，不等待任何一張桌或全域處理；一張桌卡住時，其他桌與全域處理照常進行。新對局在下一次輪到它的位置處理，
 * 也就是開始後一個週期內。只在伺服器執行緒上呼叫。
 *
 * @property rotation 各對局處理的 tick 位置與待處理標記。週期的 tick 數也是全域處理的週期。
 * @property launch 在目前的 server session 中啟動一個工作。每次啟動時才取用作用域，不保留 session 開始前的作用域。
 * @property listGames 依已發布的狀態列出進行中的對局。
 * @property processTable 一張桌的處理。
 * @property globalWork 全部牌桌共用的定期處理，例如清理計時與校正倒數。
 * @property correctionWork 要求時立即進行的校正，例如倒數速率改變時重送倒數。
 */
internal class DecisionTickProcessor(
    private val rotation: GameAdvanceRotation,
    private val launch: (suspend () -> Unit) -> Job,
    private val listGames: () -> Collection<Uuid>,
    private val processTable: suspend (Uuid) -> Unit,
    private val globalWork: suspend () -> Unit,
    private val correctionWork: suspend () -> Unit,
) {
    /** 以對局索引、最後一次啟動的工作。只在伺服器執行緒上存取；工作結束時不動這份紀錄，所以舊工作不會刪掉同一 ID 新啟動的工作。 */
    private val tableJobs = HashMap<Uuid, Job>()

    /** 最後一次啟動的全域處理。 */
    private var globalJob: Job? = null

    /** 距離上次啟動全域處理經過的伺服器 tick 數。 */
    private var ticksSinceGlobal = 0

    /** 最後一次啟動的校正。 */
    private var correctionJob: Job? = null

    /** 是否有還沒啟動的校正要求。 */
    private var correctionRequested = false

    /** 一個遊戲時間 tick 的各桌處理。 */
    fun tickTables() {
        val gameIds = listGames()
        rotation.syncGames(gameIds)
        rotation.advanceTick()
        // 只清掉已完成而且對局已不存在的紀錄；還沒完成（包括正在收尾取消）的工作保留，避免同一 ID 重建時同時跑兩個。
        tableJobs.entries.removeIf { (gameId, job) -> job.isCompleted && gameId !in gameIds }
        rotation.takeDue().forEach { gameId ->
            if (tableJobs[gameId]?.isCompleted == false) return@forEach
            tableJobs[gameId] = launch { processTable(gameId) }
        }
    }

    /** 要求一次校正：下一次 [tickGlobal] 就啟動，上一個校正還沒結束時等它結束。 */
    fun requestCorrection() {
        correctionRequested = true
    }

    /** 一個伺服器 tick 的全域處理：到期的定期處理與要求的校正，各自在上一個同類工作結束後才啟動。 */
    fun tickGlobal() {
        if (correctionRequested && correctionJob?.isCompleted != false) {
            correctionRequested = false
            correctionJob = launch(correctionWork)
        }
        ticksSinceGlobal++
        if (ticksSinceGlobal < rotation.cycleTicks || globalJob?.isCompleted == false) return
        globalJob = launch(globalWork)
        ticksSinceGlobal = 0
    }
}
