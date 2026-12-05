package com.doublemoon1119.mahjongcraft.flow.server.game.service

import com.doublemoon1119.mahjongcraft.flow.common.game.model.Game
import com.doublemoon1119.mahjongcraft.flow.common.room.model.internal.Room
import kotlin.uuid.Uuid

/** 權威中止完成後，由執行環境清理呈現並通知參與者。管理診斷由流程另外回報，見 [GameFailureDiagnosticsReporter.onMatchAborted]。 */
fun interface GameAbortEffects {
    /**
     * 處理已中止的場次。不得再修改權威對局，也不得取消正在收尾的呼叫端。
     *
     * - 每項清理經 [steps] 執行，一項失敗或呼叫端被取消都不會跳過其餘清理，失敗的回報與往外傳遞由 [steps] 處理。
     * - 只在 [room] 仍是場地目前的狀態時呼叫，但呼叫之後的掛起與排程期間場地可能已開新場。每項按場地生效的清理都要在實際生效的
     *   那一刻再確認仍是同一次啟動、場地仍是 [room] 且沒有對局，不能清掉後來的新場次。
     *
     * @param game 被移除的對局快照。
     * @param room 與中止同筆交易建立的房間，用於拒絕過期清理。
     * @param observerIds 中止時已知的參與者與觀察者。
     * @param reasonId 可公開的終止原因識別碼。
     * @param steps 本次中止收尾的步驟執行器。
     */
    suspend fun apply(
        game: Game,
        room: Room,
        observerIds: Set<Uuid>,
        reasonId: String,
        steps: CleanupSteps,
    )

    /** 不需要外部呈現的執行環境可明確使用此空實作。 */
    companion object {
        /** 不做外部副作用，權威中止仍由用例執行。 */
        val NONE = GameAbortEffects { _, _, _, _, _ -> }
    }
}
