package com.doublemoon1119.mahjongcraft.flow.server.game.usecase

import com.doublemoon1119.mahjongcraft.flow.common.game.model.Game
import com.doublemoon1119.mahjongcraft.flow.common.game.model.GameConfig
import com.doublemoon1119.mahjongcraft.flow.common.game.service.GamePresentationPublisher
import com.doublemoon1119.mahjongcraft.flow.common.room.model.internal.Room
import com.doublemoon1119.mahjongcraft.flow.server.game.service.CleanupSteps
import com.doublemoon1119.mahjongcraft.flow.server.state.AuthoritativeStateStore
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
     * 場地目前是否沒有對局。對局移出後場地已開新場時為 false。
     *
     * @param store 權威狀態。
     * @param venueId 場地。
     * @return 場地沒有對局時為 true。
     */
    fun hasNoGame(store: AuthoritativeStateStore, venueId: Uuid): Boolean = venueId !in store.state.value.games

    /**
     * 在權威轉移後清除舊對局的呈現，為收尾的一個步驟。
     *
     * - 場地已開新場時略過，不清掉新場的呈現，見 [hasNoGame]。房間之後的修改（例如有人離開）不影響清桌。
     * - 呈現出口在實際清除時再確認場地沒有對局。
     *
     * @param store 權威狀態，用於確認場地沒有對局。
     * @param venueId 對局所在的場地。
     * @param presentation 清除舊對局呈現的出口。
     * @param steps 本次收尾的步驟執行器。
     */
    suspend fun clearPresentation(
        store: AuthoritativeStateStore,
        venueId: Uuid,
        presentation: GamePresentationPublisher,
        steps: CleanupSteps,
    ) {
        if (hasNoGame(store, venueId)) steps.step("clear-table") { presentation.clearForRoom(venueId) }
    }
}
