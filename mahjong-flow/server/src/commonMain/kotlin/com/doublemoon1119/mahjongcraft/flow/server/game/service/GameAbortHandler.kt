package com.doublemoon1119.mahjongcraft.flow.server.game.service

import com.doublemoon1119.mahjongcraft.flow.common.game.model.Game
import com.doublemoon1119.mahjongcraft.flow.server.game.orchestration.GameFlowCoordinator
import com.doublemoon1119.mahjongcraft.flow.server.game.orchestration.abortDiagnostic
import com.doublemoon1119.mahjongcraft.flow.server.game.orchestration.fallbackAbortDiagnostic
import com.doublemoon1119.mahjongcraft.flow.server.game.repository.GameReading
import kotlinx.coroutines.CancellationException

/** 對無法安全繼續的場次執行一次受條件保護的中止與回房。 */
fun interface GameAbortHandler {
    /**
     * 只中止仍符合失敗時權威快照的場次，不補造正常終局或修改分數。
     *
     * @param expectedGame 發現錯誤時的權威對局。
     * @param reasonId 可公開的終止原因識別碼。
     * @param diagnostic 僅提供給管理診斷的說明。
     * @return 本次確實提交中止時為 true。過期或已結束時為 false。
     */
    suspend fun abort(expectedGame: Game, reasonId: String, diagnostic: String): Boolean

    /**
     * 以讀取點為條件中止對局，讀取點見 [GameFlowCoordinator.readGame]。比對範圍：
     *
     * - 預設把讀取點的對局交給 [abort]，依它的值比較條件處理：對局改變後又改回同樣內容，或重新載入同樣的內容時仍可能中止。
     * - 內建實作在中止的交易內比對讀取點的對局版本：讀取之後這一局有任何改變（包括又改回同樣內容），或權威狀態重新載入過，都不中止。
     *
     * @param reading 判斷要中止時的讀取點。
     * @param reasonId 可公開的終止原因識別碼。
     * @param diagnostic 僅提供給管理診斷的說明。
     * @return 本次確實提交中止時為 true。過期或已結束時為 false。
     */
    suspend fun abortIfCurrent(reading: GameReading, reasonId: String, diagnostic: String): Boolean = abort(expectedGame = reading.game, reasonId = reasonId, diagnostic = diagnostic)

    /**
     * 因規則故障中止場次，管理診斷由 [failure] 產生，格式見 [abortDiagnostic]。條件與結果同 [abort]。
     *
     * 預設在呼叫 [abort] 前產生診斷，產生失敗時改用只含兩個失敗類別名稱的備用診斷，中止照常進行：
     *
     * - 一般例外略過。
     * - 取消與錯誤在 [abort] 正常返回後原樣丟出。[abort] 本身丟出失敗時直接傳出該失敗。
     *
     * 實作可改在中止提交後才產生診斷。
     *
     * @param expectedGame 發現錯誤時的權威對局。
     * @param reasonId 可公開的終止原因識別碼。
     * @param failure 造成中止的失敗。
     * @return 本次確實提交中止時為 true。過期或已結束時為 false。
     */
    suspend fun abortAfterFailure(expectedGame: Game, reasonId: String, failure: Throwable): Boolean {
        var formattingFailure: Throwable? = null
        val diagnostic = try {
            abortDiagnostic(failure)
        } catch (cancelled: CancellationException) {
            formattingFailure = cancelled
            fallbackAbortDiagnostic(failure, cancelled)
        } catch (ordinary: Exception) {
            fallbackAbortDiagnostic(failure, ordinary)
        } catch (fatal: Throwable) {
            formattingFailure = fatal
            fallbackAbortDiagnostic(failure, fatal)
        }
        val aborted = abort(expectedGame, reasonId, diagnostic)
        formattingFailure?.let { throw it }
        return aborted
    }
}
