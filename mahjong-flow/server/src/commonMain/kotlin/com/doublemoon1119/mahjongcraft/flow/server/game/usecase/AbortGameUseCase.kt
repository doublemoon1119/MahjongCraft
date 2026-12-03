package com.doublemoon1119.mahjongcraft.flow.server.game.usecase

import com.doublemoon1119.mahjongcraft.flow.common.error.internal.ExtensionFailurePolicy
import com.doublemoon1119.mahjongcraft.flow.common.game.history.HistoryEventDraft
import com.doublemoon1119.mahjongcraft.flow.common.game.history.HistoryFact
import com.doublemoon1119.mahjongcraft.flow.common.game.model.Game
import com.doublemoon1119.mahjongcraft.flow.common.game.repository.GameSnapshotRepository
import com.doublemoon1119.mahjongcraft.flow.common.game.service.GamePresentationPublisher
import com.doublemoon1119.mahjongcraft.flow.common.room.model.internal.JoinReason
import com.doublemoon1119.mahjongcraft.flow.common.room.repository.RoomSnapshotRepository
import com.doublemoon1119.mahjongcraft.flow.common.room.service.RoomEventPublisher
import com.doublemoon1119.mahjongcraft.flow.server.game.orchestration.abortDiagnostic
import com.doublemoon1119.mahjongcraft.flow.server.game.orchestration.fallbackAbortDiagnostic
import com.doublemoon1119.mahjongcraft.flow.server.game.service.CleanupStepRunner
import com.doublemoon1119.mahjongcraft.flow.server.game.service.CleanupSteps
import com.doublemoon1119.mahjongcraft.flow.server.game.service.GameAbortEffects
import com.doublemoon1119.mahjongcraft.flow.server.game.service.GameAbortHandler
import com.doublemoon1119.mahjongcraft.flow.server.game.service.GameDecisionAvailabilityService
import com.doublemoon1119.mahjongcraft.flow.server.game.service.GameFailureDiagnosticsReporter
import com.doublemoon1119.mahjongcraft.flow.server.game.service.WinPresentationHandoff
import com.doublemoon1119.mahjongcraft.flow.server.state.AuthoritativeStateStore
import com.doublemoon1119.mahjongcraft.flow.server.state.AuthoritativeStateUpdate
import com.doublemoon1119.mahjongcraft.flow.server.state.deferringCommitFailures
import com.doublemoon1119.mahjongcraft.logic.module.MahjongModuleRegistry

/**
 * 對局無法安全繼續時，原子地中止本場並還原房間，不改分數或補造正常終局。
 *
 * - 只在權威對局仍等於失敗時的快照時提交。重複呼叫或舊背景結果不能移除後來的新場次。
 * - 權威資料先完成轉移，再處理診斷、呈現與通知。
 * - 提交後的收尾逐步執行，見 [CleanupSteps]。一步失敗或呼叫端被取消都不會跳過其餘收尾，也不改變已提交的結果。
 * - 管理診斷在其他收尾之前回報。
 * - 不移除場地，也不釋放仍屬於該房間的參與關係。
 * - 提交通知與收尾丟出的嚴重錯誤在本場的收尾完成後才丟出，見 [deferringCommitFailures]。每次呼叫只涵蓋這一場。
 *
 * @property store 房間與對局共用的權威交易來源。
 * @property gameSnapshots 清除舊場次的觀察者快照。
 * @property roomSnapshots 寫入恢復後的房間快照。
 * @property roomEvents 通知參與者已返回房間。
 * @property presentation 清除舊牌張與呈現。
 * @property availability 清除已不存在對局的決策計時。
 * @property winHandoff 丟棄尚未交付的和牌呈現。
 * @property effects 執行環境的額外清理與通知。
 * @property moduleRegistry 解析中止對局的規則模組，供診斷使用。
 * @property diagnostics 接收中止診斷與收尾失敗。
 * @property failurePolicy 判斷收尾失敗能否隔離。
 */
class AbortGameUseCase(
    private val store: AuthoritativeStateStore,
    private val gameSnapshots: GameSnapshotRepository,
    private val roomSnapshots: RoomSnapshotRepository,
    private val roomEvents: RoomEventPublisher,
    private val presentation: GamePresentationPublisher,
    private val availability: GameDecisionAvailabilityService,
    private val winHandoff: WinPresentationHandoff,
    private val effects: GameAbortEffects,
    private val moduleRegistry: MahjongModuleRegistry,
    private val diagnostics: GameFailureDiagnosticsReporter,
    private val failurePolicy: ExtensionFailurePolicy,
) : GameAbortHandler {
    /**
     * 中止仍符合 [expectedGame] 的場次，只記錄一次提前終止。
     *
     * @param expectedGame 發現錯誤時的權威對局。
     * @param reasonId 終止原因識別碼。
     * @param diagnostic 僅提供給管理診斷的說明。
     * @return 本次確實提交中止時為 true，收尾步驟的可隔離失敗只回報、不改變結果。已移除、已正常結束或狀態過期時為 false。
     *   呼叫端被取消、回報器或收尾步驟丟出取消，或收尾出現不可隔離的錯誤時，收尾完成後丟出，
     *   見 [CleanupSteps]。
     */
    override suspend fun abort(expectedGame: Game, reasonId: String, diagnostic: String): Boolean = deferringCommitFailures {
        abortWithin(expectedGame = expectedGame, reasonId = reasonId, diagnostic = { diagnostic })
    }

    /**
     * 因規則故障中止場次。診斷在中止提交後才由 [failure] 產生，產生失敗時改用只含類別名稱的備用診斷，不影響中止與其他收尾。
     *
     * @param expectedGame 發現錯誤時的權威對局。
     * @param reasonId 終止原因識別碼。
     * @param failure 造成中止的失敗。
     * @return 同 [abort]。
     */
    override suspend fun abortAfterFailure(expectedGame: Game, reasonId: String, failure: Throwable): Boolean = deferringCommitFailures {
        abortWithin(
            expectedGame = expectedGame,
            reasonId = reasonId,
            diagnostic = { steps ->
                var formatted = fallbackAbortDiagnostic(failure)
                steps.runSynchronously("format-diagnostic") { formatted = abortDiagnostic(failure) }
                formatted
            },
        )
    }

    /**
     * 提交中止並完成本場的收尾。結果見 [abort]。
     *
     * @param expectedGame 發現錯誤時的權威對局。
     * @param reasonId 終止原因識別碼。
     * @param diagnostic 中止提交後產生管理診斷。產生時的失敗交給傳入的收尾步驟處理。
     * @return 本次確實提交中止時為 true。
     */
    private suspend fun abortWithin(expectedGame: Game, reasonId: String, diagnostic: (CleanupStepRunner) -> String): Boolean {
        val gameId = expectedGame.id
        val observers = gameSnapshots.getAllObservers(gameId) + expectedGame.roomPlayerIds
        val room = store.update { state ->
            val current = state.games[gameId]
            if (current == null || current != expectedGame || current.isMatchOver) {
                return@update AuthoritativeStateUpdate(state, null)
            }
            val restored = GameRoomRestoration.roomFor(current)
            AuthoritativeStateUpdate(
                state = state.copy(games = state.games - gameId, rooms = state.rooms + (gameId to restored)),
                result = restored,
                historyDraftsByVenueId = mapOf(
                    pair = gameId to listOf(HistoryEventDraft(actorPlayerId = null, fact = HistoryFact.MatchAborted(reasonId))),
                ),
            )
        } ?: return false

        val steps = CleanupStepRunner.create(venueId = gameId, reporter = diagnostics, failurePolicy = failurePolicy)
        var ruleModuleId: String? = null
        steps.runSynchronously("resolve-rule-module") { ruleModuleId = moduleRegistry.getModule(expectedGame.tableState.config).id }
        val diagnosticText = diagnostic(steps)
        steps.runReporter {
            diagnostics.onMatchAborted(
                gameId = gameId,
                matchId = expectedGame.matchId,
                ruleModuleId = ruleModuleId,
                reasonId = reasonId,
                diagnostic = diagnosticText,
            )
        }
        steps.step("discard-win-handoff") { winHandoff.discard(gameId, expectedGame.matchId) }
        steps.step("reconcile-decisions") { availability.reconcile(gameId) }
        steps.step("abort-effects") {
            effects.apply(
                game = expectedGame,
                room = room,
                observerIds = observers,
                reasonId = reasonId,
                steps = steps,
            )
        }
        val isCurrent = { store.state.value.rooms[gameId] === room && gameId !in store.state.value.games }
        observers.forEach { observerId ->
            steps.step("remove-game-snapshot", observerId) { gameSnapshots.removeSnapshotIf(gameId, observerId, isCurrent) }
        }
        if (isCurrent()) {
            GameRoomRestoration.publish(
                room = room,
                reason = JoinReason.MatchAborted,
                snapshots = roomSnapshots,
                events = roomEvents,
                presentation = presentation,
                steps = steps,
            )
        }
        steps.finish()
        return true
    }
}
