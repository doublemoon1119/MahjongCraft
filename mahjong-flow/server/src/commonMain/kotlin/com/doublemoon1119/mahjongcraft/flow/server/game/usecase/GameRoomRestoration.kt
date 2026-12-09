package com.doublemoon1119.mahjongcraft.flow.server.game.usecase

import com.doublemoon1119.mahjongcraft.flow.common.game.model.Game
import com.doublemoon1119.mahjongcraft.flow.common.game.model.GameConfig
import com.doublemoon1119.mahjongcraft.flow.common.game.service.GamePresentationPublisher
import com.doublemoon1119.mahjongcraft.flow.common.room.model.internal.Room
import com.doublemoon1119.mahjongcraft.flow.server.game.service.CleanupSteps
import kotlin.uuid.Uuid

/** 正常終局與提前中止共用的房間還原資料與呈現，不決定何時結束對局。 */
internal object GameRoomRestoration {
    /**
     * 依開局時保留的房間資訊還原參與者，真人重新準備、AI 維持就緒。房間記下這一場的場次；正常結束時一併帶上結果，
     * 中止的對局沒有結果。
     *
     * @param game 要返回房間的對局。
     * @return 尚未寫入權威狀態的房間。
     */
    fun roomFor(game: Game): Room = Room(
        id = game.id,
        hostId = game.hostId,
        gameConfig = GameConfig(ruleConfig = game.tableState.config, flowConfig = game.flowConfig),
        playerIds = game.roomPlayerIds,
        readyPlayerIds = game.aiPlayerIds.toList() - game.hostId,
        aiPlayerStrategyKeys = game.aiPlayerStrategyKeys,
        admission = game.roomAdmission,
        lastMatchId = game.matchId,
        lastMatchResult = game.matchResult,
    )

    /**
     * 在權威轉移後清除被移除的那一場的呈現，為收尾的一個步驟。
     *
     * 不論場地之後是否已開新場都交出一次；平台只動這一場的資源，見 [GamePresentationPublisher.clearRemovedMatch]。
     *
     * @param venueId 對局所在的場地。
     * @param matchId 被移除的場次。
     * @param presentation 清除舊對局呈現的出口。
     * @param steps 本次收尾的步驟執行器。
     */
    suspend fun clearPresentation(
        venueId: Uuid,
        matchId: Uuid,
        presentation: GamePresentationPublisher,
        steps: CleanupSteps,
    ) {
        steps.step("clear-removed-match") { presentation.clearRemovedMatch(venueId, matchId) }
    }
}
