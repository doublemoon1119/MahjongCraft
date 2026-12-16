package com.doublemoon1119.mahjongcraft.flow.server.game.cleanup

import com.doublemoon1119.mahjongcraft.flow.server.game.abort.GameFailureDiagnosticsReporter
import kotlin.uuid.Uuid

/**
 * 交易提交後依序執行的收尾步驟。每一步各自隔離，一步失敗或呼叫端被取消都不會跳過其後的步驟。
 *
 * - 可隔離的失敗交給 [GameFailureDiagnosticsReporter.onCleanupStepFailed] 後繼續。
 * - 建立時擷取呼叫端的 Job。呼叫端在切換情境（例如改在不可取消的情境）之前建立。
 * - 呼叫端被取消後，尚未開始的步驟（含發現取消時的這一步）改在不可取消的情境中執行，全部結束後才把呼叫端的取消往外丟，
 *   即使步驟或回報器先丟出了別的取消。
 * - 步驟丟出取消而呼叫端仍在進行（例如步驟自己的逾時）或沒有 Job 時，當成這一步可隔離的失敗回報，之後照常繼續；
 *   這個取消只留在診斷中，不附到之後往外丟的例外。回報器丟出這樣的取消時略過。
 * - 不可隔離的錯誤依發生順序保留，全部步驟結束後才往外丟。
 * - 每個步驟的內容至多執行一次，不重試。
 * - 步驟可以巢狀呼叫。內層步驟的可隔離失敗只讓內層步驟結束，取消與不可隔離的錯誤和外層記在同一份狀態中。
 *
 * 由流程模組建立並傳給執行環境，執行環境不自行建立。
 */
interface CleanupSteps {
    /**
     * 執行一個可掛起的收尾步驟。
     *
     * - 步驟內容丟出取消時，呼叫端已被取消才算呼叫端被取消；否則與可隔離的失敗一樣回報。
     * - 步驟失敗或被取消時，失敗前已做的副作用不會復原。
     *
     * @param name 回報失敗時使用的步驟名稱。
     * @param recipientId 步驟針對的玩家。不針對個別玩家時為 null。
     * @param block 步驟內容。
     * @return 步驟內容正常返回時為 true。丟出失敗或取消時為 false。
     */
    suspend fun step(name: String, recipientId: Uuid? = null, block: suspend () -> Unit): Boolean

    /**
     * 執行一個不掛起的收尾步驟。呼叫端在同一段執行緒工作內依序執行多個這樣的步驟時，步驟之間不會有其他工作穿插。
     *
     * 步驟內容丟出取消的處理與 [step] 相同：呼叫端已被取消才算呼叫端被取消，否則與可隔離的失敗一樣回報。
     *
     * @param name 回報失敗時使用的步驟名稱。
     * @param recipientId 步驟針對的玩家。不針對個別玩家時為 null。
     * @param block 步驟內容。
     * @return 步驟內容正常返回時為 true。
     */
    fun runSynchronously(name: String, recipientId: Uuid? = null, block: () -> Unit): Boolean
}
