package com.doublemoon1119.mahjongcraft.flow.server.game.start

import com.doublemoon1119.mahjongcraft.flow.common.error.platform.ExtensionFailurePolicy
import com.doublemoon1119.mahjongcraft.flow.common.game.history.HistoryEventDraft
import com.doublemoon1119.mahjongcraft.flow.common.game.history.HistoryFact
import com.doublemoon1119.mahjongcraft.flow.common.game.model.Game
import com.doublemoon1119.mahjongcraft.flow.common.game.model.GameError
import com.doublemoon1119.mahjongcraft.flow.common.game.model.PendingGameTransition
import com.doublemoon1119.mahjongcraft.flow.common.game.service.GamePresentationPublisher
import com.doublemoon1119.mahjongcraft.flow.common.result.Outcome
import com.doublemoon1119.mahjongcraft.flow.common.room.model.platform.Room
import com.doublemoon1119.mahjongcraft.flow.server.game.cleanup.CleanupStepRunner
import com.doublemoon1119.mahjongcraft.flow.server.game.cleanup.CleanupSteps
import com.doublemoon1119.mahjongcraft.flow.server.game.cleanup.GameFailureDiagnosticsReporter
import com.doublemoon1119.mahjongcraft.flow.server.game.cleanup.GameRoomRestoration
import com.doublemoon1119.mahjongcraft.flow.server.game.cleanup.RemovedMatchClear
import com.doublemoon1119.mahjongcraft.flow.server.game.repository.checkPresentationIdle
import com.doublemoon1119.mahjongcraft.flow.server.game.repository.checkVenueScopes
import com.doublemoon1119.mahjongcraft.flow.server.game.repository.withExpectedMatch
import com.doublemoon1119.mahjongcraft.flow.server.game.round.AdvanceRoundUseCase
import com.doublemoon1119.mahjongcraft.flow.server.state.AuthoritativeStateSnapshot
import com.doublemoon1119.mahjongcraft.flow.server.state.AuthoritativeStateStore
import com.doublemoon1119.mahjongcraft.flow.server.state.AuthoritativeStateUpdate
import com.doublemoon1119.mahjongcraft.flow.server.state.TransactionVersions
import com.doublemoon1119.mahjongcraft.flow.server.state.deferringCommitFailures
import kotlin.uuid.Uuid

/**
 * 對局結束後把場地從 Game 轉回 Room 的實例化用例。
 *
 * - 這是 [StartGameUseCase] 的反向操作。在 [AuthoritativeStateStore] 的單次交易內把識別碼從 Game 移回 Room，
 *   讓玩家能重新使用房間階段的操作（加入／準備／開新局／離開）。
 * - 呼叫前必須確認 [Game.isMatchOver] 已成立。這裡只負責狀態轉移，對局是否結束由 [AdvanceRoundUseCase] 判斷。
 *
 * 還原後的 [Room]：
 *
 * - `playerIds` 沿用開局前房間的成員順序（[Game.roomPlayerIds]），不是座位順序。
 * - `aiPlayerStrategyKeys` 沿用 [Game.aiPlayerStrategyKeys]。
 * - `hostId` 沿用開局時記錄在 [Game.hostId] 的原房主。
 * - `readyPlayerIds` 只清空真人玩家，新的一局要他們重新準備。AI 玩家維持準備完成，和 `AddAiPlayerUseCase` 加入時一樣。
 *   AI 無法自己切換準備狀態，清空後 `Room.canStart` 會永遠不成立。
 *
 * 轉移提交後的收尾：
 *
 * - 被移除的場次在交易採用時、仍持有場地寫入中交出，見 [RemovedMatchClear]；結果在收尾的原步驟位置重放。
 * - 清除與通知逐步執行，見 [CleanupSteps]。一步失敗或呼叫端被取消都不會跳過其餘步驟，也不改變已提交的結果。
 * - 提交通知與收尾丟出的嚴重錯誤在收尾完成後才丟出，見 [deferringCommitFailures]。
 *
 * @property authoritativeStateStore Room 與 Game 共用的權威狀態儲存。
 * @property presentationPublisher 平台呈現層觸發介面，用來清除本局牌牆用牌。
 * @property diagnostics 接收收尾步驟的失敗。
 * @property failurePolicy 判斷收尾失敗能否隔離。
 */
class ReturnToRoomUseCase(
    private val authoritativeStateStore: AuthoritativeStateStore,
    private val presentationPublisher: GamePresentationPublisher,
    private val diagnostics: GameFailureDiagnosticsReporter,
    private val failurePolicy: ExtensionFailurePolicy,
) {
    /**
     * 執行 Game → Room 的狀態轉移。
     *
     * - 在預期場次的範圍內（見 [withExpectedMatch]）只轉移那一場。
     * - [pendingOnly] 為 true 時只在對局仍掛著 [PendingGameTransition.ReturnToRoom] 時轉移，否則視為對局已不是讀到的局面，
     *   回傳 [GameError.GameNotFound]。
     *
     * @param gameId 欲轉回房間的對局 Uuid（轉回後同時作為房間的 Uuid）。
     * @param pendingOnly 只轉移排定回房的對局，例如恢復待完成流程時。
     * @return 轉移結果，成功時包含還原後的 [Room]，收尾步驟的可隔離失敗只回報、不改變結果。無法轉移時為 [GameError]。
     *   呼叫端被取消、回報器或收尾步驟丟出取消，或收尾出現不可隔離的錯誤時，收尾完成後丟出。
     */
    suspend operator fun invoke(gameId: Uuid, pendingOnly: Boolean = false): Outcome<Room, GameError> = deferringCommitFailures { returnWithin(gameId, pendingOnly) }

    /**
     * [invoke] 的本體。交易提交後才發生的嚴重錯誤由 [invoke] 在收尾完成後丟出。
     *
     * @param gameId 欲轉回房間的對局 Uuid。
     * @param pendingOnly 只轉移排定回房的對局。
     * @return 轉移結果。
     */
    private suspend fun returnWithin(gameId: Uuid, pendingOnly: Boolean): Outcome<Room, GameError> {
        // 1. 驗證對局狀態、移除 Game 與新增 Room 都在同一次 store 交易內完成；採用時在持有場地寫入中清桌。
        var clear: RemovedMatchClear? = null
        val outcome = authoritativeStateStore.writeVenue(gameId) { proof ->
            authoritativeStateStore.updateVersioned(held = proof) { state, versions -> transition(state, versions, gameId, pendingOnly) { clear = it } }
        }

        if (outcome is Outcome.Error) return outcome
        val newRoom = (outcome as Outcome.Success).value

        val steps = CleanupStepRunner.create(venueId = gameId, reporter = diagnostics, failurePolicy = failurePolicy)
        clear?.replay(steps)
        steps.finish()

        return Outcome.Success(newRoom)
    }

    /**
     * 回房交易的內容：驗證對局狀態，移除 Game、新增 Room，採用時清桌。
     *
     * @param state 交易內的狀態。
     * @param versions 交易前的場地版本。
     * @param gameId 欲轉回房間的對局。
     * @param pendingOnly 只轉移排定回房的對局。
     * @param onClear 收到採用時要執行的清桌。
     * @return 交易結果。
     */
    private suspend fun transition(
        state: AuthoritativeStateSnapshot,
        versions: TransactionVersions,
        gameId: Uuid,
        pendingOnly: Boolean,
        onClear: (RemovedMatchClear) -> Unit,
    ): AuthoritativeStateUpdate<Outcome<Room, GameError>> {
        val game = state.games[gameId]
        checkVenueScopes(versions.versioned(state, gameId))
        checkPresentationIdle(gameId, game)
        return when {
            game == null -> AuthoritativeStateUpdate(state, Outcome.Error(GameError.GameNotFound(gameId)))
            pendingOnly && game.pendingTransition != PendingGameTransition.ReturnToRoom ->
                AuthoritativeStateUpdate(state, Outcome.Error(GameError.GameNotFound(gameId)))
            !game.isMatchOver -> AuthoritativeStateUpdate(state, Outcome.Error(GameError.MatchNotOver(gameId)))
            else -> {
                val newRoom = GameRoomRestoration.roomFor(game)
                val clear = RemovedMatchClear(presentationPublisher, gameId, game.matchId).also(onClear)
                AuthoritativeStateUpdate(
                    state = state.copy(
                        games = state.games - gameId,
                        rooms = state.rooms + (gameId to newRoom),
                    ),
                    result = Outcome.Success(newRoom),
                    historyDraftsByVenueId = mapOf(
                        pair = gameId to listOf(HistoryEventDraft(null, HistoryFact.ReturnedToRoom)),
                    ),
                    afterReleased = clear.afterReleased(),
                )
            }
        }
    }
}
