package com.doublemoon1119.mahjongcraft.flow.server.game.service

import com.doublemoon1119.mahjongcraft.flow.common.game.model.Game
import com.doublemoon1119.mahjongcraft.flow.server.game.orchestration.abortDiagnostic
import com.doublemoon1119.mahjongcraft.flow.server.game.orchestration.fallbackAbortDiagnostic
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
