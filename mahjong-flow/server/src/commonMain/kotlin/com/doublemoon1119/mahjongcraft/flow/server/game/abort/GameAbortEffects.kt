package com.doublemoon1119.mahjongcraft.flow.server.game.abort

import com.doublemoon1119.mahjongcraft.flow.common.game.model.Game
import com.doublemoon1119.mahjongcraft.flow.common.game.service.GamePresentationPublisher
import com.doublemoon1119.mahjongcraft.flow.common.room.model.platform.Room
import com.doublemoon1119.mahjongcraft.flow.server.game.cleanup.CleanupSteps
import com.doublemoon1119.mahjongcraft.flow.server.game.cleanup.GameFailureDiagnosticsReporter
import com.doublemoon1119.mahjongcraft.flow.server.state.AuthoritativeStateStore
import com.doublemoon1119.mahjongcraft.flow.server.state.result.MatchOrigin

/**
 * 權威中止完成後，由執行環境通知參與者。被移除那一場的呈現清理已先交給
 * [GamePresentationPublisher.clearRemovedMatch]，通知不等它執行；管理診斷由流程另外回報，見
 * [GameFailureDiagnosticsReporter.onMatchAborted]。
 */
fun interface GameAbortEffects {
    /**
     * 處理已中止的場次。不得再修改權威對局，也不得取消正在收尾的呼叫端。
     *
     * - 每項工作經 [steps] 執行，一項失敗或呼叫端被取消都不會跳過其餘工作，失敗的回報與往外傳遞由 [steps] 處理。
     * - 每次已提交的中止呼叫一次，呼叫時或之後的掛起與排程期間場地可能已開新場、房間可能已修改、狀態可能已重新載入；
     *   依場地現況生效的工作要在生效的那一刻確認狀態仍出自 [origin]、場地沒有對局且房間仍是 [room]。
     *
     * @param game 被移除的對局快照。
     * @param room 與中止同筆交易建立的房間。
     * @param origin 中止提交時的發行者，見 [AuthoritativeStateStore.publishedFrom]。
     * @param reasonId 可公開的終止原因識別碼。
     * @param steps 本次中止收尾的步驟執行器。
     */
    suspend fun apply(
        game: Game,
        room: Room,
        origin: MatchOrigin,
        reasonId: String,
        steps: CleanupSteps,
    )

    /** 不需要外部呈現的執行環境可明確使用此空實作。 */
    companion object {
        /** 不做外部副作用，權威中止仍由用例執行。 */
        val NONE = GameAbortEffects { _, _, _, _, _ -> }
    }
}
