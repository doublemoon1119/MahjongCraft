package com.doublemoon1119.mahjongcraft.flow.server.game.usecase

import com.doublemoon1119.mahjongcraft.flow.common.error.internal.ExtensionFailurePolicy
import com.doublemoon1119.mahjongcraft.flow.common.game.history.HistoryEventDraft
import com.doublemoon1119.mahjongcraft.flow.common.game.history.HistoryFact
import com.doublemoon1119.mahjongcraft.flow.common.game.model.Game
import com.doublemoon1119.mahjongcraft.flow.common.game.repository.GameSnapshotRepository
import com.doublemoon1119.mahjongcraft.flow.common.game.service.GamePresentationPublisher
import com.doublemoon1119.mahjongcraft.flow.common.room.model.internal.JoinReason
import com.doublemoon1119.mahjongcraft.flow.common.room.model.internal.Room
import com.doublemoon1119.mahjongcraft.flow.common.room.repository.RoomSnapshotRepository
import com.doublemoon1119.mahjongcraft.flow.common.room.service.RoomEventPublisher
import com.doublemoon1119.mahjongcraft.flow.server.game.orchestration.abortDiagnostic
import com.doublemoon1119.mahjongcraft.flow.server.game.orchestration.fallbackAbortDiagnostic
import com.doublemoon1119.mahjongcraft.flow.server.game.repository.GameReading
import com.doublemoon1119.mahjongcraft.flow.server.game.repository.ProgressionChain
import com.doublemoon1119.mahjongcraft.flow.server.game.repository.progressionChainFor
import com.doublemoon1119.mahjongcraft.flow.server.game.repository.withProgressionChain
import com.doublemoon1119.mahjongcraft.flow.server.game.service.AbortNotAdoptedReason
import com.doublemoon1119.mahjongcraft.flow.server.game.service.CleanupStepRunner
import com.doublemoon1119.mahjongcraft.flow.server.game.service.CleanupSteps
import com.doublemoon1119.mahjongcraft.flow.server.game.service.GameAbortEffects
import com.doublemoon1119.mahjongcraft.flow.server.game.service.GameAbortHandler
import com.doublemoon1119.mahjongcraft.flow.server.game.service.GameDecisionAvailabilityService
import com.doublemoon1119.mahjongcraft.flow.server.game.service.GameFailureDiagnosticsReporter
import com.doublemoon1119.mahjongcraft.flow.server.game.service.WinPresentationHandoff
import com.doublemoon1119.mahjongcraft.flow.server.state.AuthoritativeStateStore
import com.doublemoon1119.mahjongcraft.flow.server.state.AuthoritativeStateUpdate
import com.doublemoon1119.mahjongcraft.flow.server.state.TransactionVersions
import com.doublemoon1119.mahjongcraft.flow.server.state.VersionedGame
import com.doublemoon1119.mahjongcraft.flow.server.state.deferringCommitFailures
import com.doublemoon1119.mahjongcraft.logic.module.MahjongModuleRegistry
import kotlin.uuid.Uuid

/**
 * 對局無法安全繼續時，原子地中止本場並還原房間，不改分數或補造正常終局。
 *
 * - 只在中止的依據仍是場地目前的狀態時提交，重複呼叫或舊背景結果不能移除後來的新場次。
 *   - 公開入口 [abort]、[abortAfterFailure] 在交易內比對對局的值。
 *   - 流程內部的 [abortIfCurrent] 在交易內比對對局的版本，同值的後續寫入也不會被誤認為原本的狀態。
 * - 沒有被採用時，依 [AbortNotAdoptedReason] 的順序判定原因，連同原本的診斷交給 [GameFailureDiagnosticsReporter.onAbortNotAdopted]。
 * - 權威資料先完成轉移，再處理診斷、呈現與通知。
 * - 提交後的收尾逐步執行，見 [CleanupSteps]。一步失敗或呼叫端被取消都不會跳過其餘收尾，也不改變已提交的結果。
 * - 管理診斷在其他收尾之前回報。
 * - 觀察者在提交之後取得，取得失敗時只通知交易讀到的對局的房間玩家。
 * - 按場地進行的清理與通知只在提交的房間仍是場地目前的狀態時執行，不清掉後來的新場次。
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
 * @property diagnostics 接收中止診斷、未採用的中止與收尾失敗。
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
     * 中止仍等於 [expectedGame] 的場次，只記錄一次提前終止。
     *
     * @param expectedGame 發現錯誤時的權威對局。
     * @param reasonId 終止原因識別碼。
     * @param diagnostic 僅提供給管理診斷的說明。
     * @return 本次確實提交中止時為 true，收尾步驟的可隔離失敗只回報、不改變結果。已移除、已正常結束或狀態過期時為 false。
     *   呼叫端被取消、回報器或收尾步驟丟出取消，或收尾出現不可隔離的錯誤時，收尾完成後丟出，
     *   見 [CleanupSteps]。
     */
    override suspend fun abort(expectedGame: Game, reasonId: String, diagnostic: String): Boolean = deferringCommitFailures {
        abortWithin(
            basis = expectedGame,
            reasonId = reasonId,
            diagnostic = { diagnostic },
            failure = null,
            isBasis = { current, _ -> current == expectedGame },
        )
    }

    /**
     * 因規則故障中止仍等於 [expectedGame] 的場次。診斷由 [failure] 產生，見 [failureDiagnostic]。
     *
     * @param expectedGame 發現錯誤時的權威對局。
     * @param reasonId 終止原因識別碼。
     * @param failure 造成中止的失敗。
     * @return 同 [abort]。
     */
    override suspend fun abortAfterFailure(expectedGame: Game, reasonId: String, failure: Throwable): Boolean = deferringCommitFailures {
        abortWithin(
            basis = expectedGame,
            reasonId = reasonId,
            diagnostic = failureDiagnostic(failure),
            failure = failure,
            isBasis = { current, _ -> current == expectedGame },
        )
    }

    /**
     * 只在場地的對局版本仍是 [reading] 讀到的版本時中止，見 [abortIfCurrent]。
     *
     * @param reading 判斷要中止時的讀取點。
     * @param reasonId 終止原因識別碼。
     * @param diagnostic 僅提供給管理診斷的說明。
     * @return 同 [abort]。
     */
    override suspend fun abortIfCurrent(reading: GameReading, reasonId: String, diagnostic: String): Boolean = abortIfCurrent(basis = reading.versioned, reasonId = reasonId, diagnostic = diagnostic)

    /**
     * 只在場地的對局版本仍是 [basis] 的版本時中止。
     *
     * 版本在場地的對局每次實際改變時更新，依據之後同一場地任何改變對局的採用寫入（包括之後又改回同樣內容）都會讓中止不被採用；
     * 權威狀態重新載入也一樣。只改牌譜或內容相同的寫入不換版本。
     *
     * @param basis 中止依據的對局與版本。
     * @param reasonId 終止原因識別碼。
     * @param failure 造成中止的失敗，診斷見 [failureDiagnostic]。
     * @return 同 [abort]。
     */
    internal suspend fun abortIfCurrent(basis: VersionedGame, reasonId: String, failure: Throwable): Boolean = abortIfCurrent(basis = basis, reasonId = reasonId, diagnostic = failureDiagnostic(failure), failure = failure)

    /**
     * 同 [abortIfCurrent]，使用固定的管理診斷。
     *
     * @param basis 中止依據的對局與版本。
     * @param reasonId 終止原因識別碼。
     * @param diagnostic 僅提供給管理診斷的說明。
     * @return 同 [abort]。
     */
    internal suspend fun abortIfCurrent(basis: VersionedGame, reasonId: String, diagnostic: String): Boolean = abortIfCurrent(basis = basis, reasonId = reasonId, diagnostic = { diagnostic }, failure = null)

    /**
     * [abortIfCurrent] 的共用本體。
     *
     * @param basis 中止依據的對局與版本。
     * @param reasonId 終止原因識別碼。
     * @param diagnostic 產生管理診斷。產生時的失敗交給傳入的收尾步驟處理。
     * @param failure 造成中止的失敗。沒有時為 null。
     * @return 同 [abort]。
     */
    private suspend fun abortIfCurrent(
        basis: VersionedGame,
        reasonId: String,
        diagnostic: (CleanupStepRunner) -> String,
        failure: Throwable?,
    ): Boolean = deferringCommitFailures {
        val basisGame = basis.game
        if (basisGame == null) {
            // 先記下推進鏈過期，診斷丟出例外時鏈仍知道這次中止沒有被採用。
            progressionChainFor(basis.venueId)?.markStale()
            reportNotAdopted(
                gameId = basis.venueId,
                basis = null,
                reasonId = reasonId,
                diagnostic = diagnostic,
                failure = failure,
                notAdoptedReason = AbortNotAdoptedReason.REMOVED,
            )
            return@deferringCommitFailures false
        }
        abortWithin(
            basis = basisGame,
            reasonId = reasonId,
            diagnostic = diagnostic,
            failure = failure,
            isBasis = { _, versions -> versions.versionOf(basisGame.id) == basis.version },
        )
    }

    /**
     * 由 [failure] 產生管理診斷，見 [abortDiagnostic]。產生失敗時改用只含類別名稱的備用診斷，不影響中止與其他收尾。
     *
     * @param failure 造成中止的失敗。
     * @return 在收尾步驟中產生診斷的函式。
     */
    private fun failureDiagnostic(failure: Throwable): (CleanupStepRunner) -> String = { steps ->
        var formatted = fallbackAbortDiagnostic(failure)
        steps.runSynchronously("format-diagnostic") { formatted = abortDiagnostic(failure) }
        formatted
    }

    /**
     * 在交易內判定是否採用中止，提交後完成本場的收尾。結果見 [abort]。
     *
     * @param basis 中止依據的對局。
     * @param reasonId 終止原因識別碼。
     * @param diagnostic 產生管理診斷。產生時的失敗交給傳入的收尾步驟處理。
     * @param failure 造成中止的失敗。沒有時為 null。
     * @param isBasis 在交易內判斷同一局、未結束的目前對局是否仍是中止依據的狀態。
     * @return 本次確實提交中止時為 true。
     *   - 目前協程在這個場地的推進鏈（見 [withProgressionChain]）已關閉、已斷或已知過期時不採用。
     *   - 在推進鏈內沒有被採用時，回報診斷之前推進鏈先記下過期（見 [ProgressionChain.markStale]），這一輪不當成完成。
     */
    private suspend fun abortWithin(
        basis: Game,
        reasonId: String,
        diagnostic: (CleanupStepRunner) -> String,
        failure: Throwable?,
        isBasis: (current: Game, versions: TransactionVersions) -> Boolean,
    ): Boolean {
        val gameId = basis.id
        val chain = progressionChainFor(gameId)
        val adoption = store.updateVersioned { state, versions ->
            val current = state.games[gameId]
            val notAdopted = when {
                current == null -> AbortNotAdoptedReason.REMOVED
                !current.isSameRoundAs(basis) -> AbortNotAdoptedReason.REPLACED
                current.isMatchOver -> AbortNotAdoptedReason.MATCH_OVER
                // 開鏈的推進已結束、已斷或已知過期時，不能以鏈內較早核對過的依據中止。
                chain != null && !chain.isIntact -> AbortNotAdoptedReason.SUPERSEDED
                !isBasis(current, versions) -> AbortNotAdoptedReason.SUPERSEDED
                else -> null
            }
            if (current == null || notAdopted != null) {
                return@updateVersioned AuthoritativeStateUpdate(state, AbortAdoption.NotAdopted(notAdopted ?: AbortNotAdoptedReason.REMOVED))
            }
            val restored = GameRoomRestoration.roomFor(current)
            AuthoritativeStateUpdate(
                state = state.copy(games = state.games - gameId, rooms = state.rooms + (gameId to restored)),
                result = AbortAdoption.Adopted(game = current, room = restored),
                historyDraftsByVenueId = mapOf(
                    pair = gameId to listOf(HistoryEventDraft(actorPlayerId = null, fact = HistoryFact.MatchAborted(reasonId))),
                ),
            )
        }
        when (adoption) {
            is AbortAdoption.NotAdopted -> {
                chain?.markStale()
                reportNotAdopted(
                    gameId = gameId,
                    basis = basis,
                    reasonId = reasonId,
                    diagnostic = diagnostic,
                    failure = failure,
                    notAdoptedReason = adoption.reason,
                )
                return false
            }

            is AbortAdoption.Adopted -> {
                cleanUpAdopted(game = adoption.game, room = adoption.room, reasonId = reasonId, diagnostic = diagnostic)
                return true
            }
        }
    }

    /**
     * 回報沒有被採用的中止，保留原本的診斷。
     *
     * @param gameId 要中止的場地。
     * @param basis 中止依據的對局。依據裡沒有對局時為 null。
     * @param reasonId 原本要使用的終止原因識別碼。
     * @param diagnostic 產生管理診斷。
     * @param failure 造成中止的失敗。沒有時為 null。
     * @param notAdoptedReason 沒有被採用的原因。
     */
    private suspend fun reportNotAdopted(
        gameId: Uuid,
        basis: Game?,
        reasonId: String,
        diagnostic: (CleanupStepRunner) -> String,
        failure: Throwable?,
        notAdoptedReason: AbortNotAdoptedReason,
    ) {
        val steps = CleanupStepRunner.create(venueId = gameId, reporter = diagnostics, failurePolicy = failurePolicy)
        val ruleModuleId = basis?.let { resolveRuleModuleId(it, steps) }
        val diagnosticText = diagnostic(steps)
        steps.runReporter {
            diagnostics.onAbortNotAdopted(
                gameId = gameId,
                basis = basis,
                ruleModuleId = ruleModuleId,
                reasonId = reasonId,
                notAdoptedReason = notAdoptedReason,
                diagnostic = diagnosticText,
                failure = failure,
            )
        }
        steps.finish()
    }

    /**
     * 解析對局的規則模組，供診斷使用。
     *
     * @param game 對局。
     * @param steps 收尾步驟。
     * @return 規則模組識別碼。無法解析時為 null。
     */
    private fun resolveRuleModuleId(game: Game, steps: CleanupStepRunner): String? {
        var ruleModuleId: String? = null
        steps.runSynchronously("resolve-rule-module") { ruleModuleId = moduleRegistry.getModule(game.tableState.config).id }
        return ruleModuleId
    }

    /**
     * 完成已提交中止的收尾。
     *
     * @param game 交易移除的對局。
     * @param room 交易建立的房間。
     * @param reasonId 終止原因識別碼。
     * @param diagnostic 產生管理診斷。
     */
    private suspend fun cleanUpAdopted(game: Game, room: Room, reasonId: String, diagnostic: (CleanupStepRunner) -> String) {
        val gameId = game.id
        val steps = CleanupStepRunner.create(venueId = gameId, reporter = diagnostics, failurePolicy = failurePolicy)
        val ruleModuleId = resolveRuleModuleId(game, steps)
        val diagnosticText = diagnostic(steps)
        steps.runReporter {
            diagnostics.onMatchAborted(
                gameId = gameId,
                matchId = game.matchId,
                ruleModuleId = ruleModuleId,
                reasonId = reasonId,
                diagnostic = diagnosticText,
            )
        }
        var observers = game.roomPlayerIds.toSet()
        steps.step("collect-observers") { observers = gameSnapshots.getAllObservers(gameId) + game.roomPlayerIds }
        steps.step("discard-win-handoff") { winHandoff.discard(gameId, game.matchId) }
        steps.step("retire-decisions") { availability.retireRemovedMatch(gameId, game.matchId) }
        val isCurrent = { GameRoomRestoration.isCurrent(store, room) }
        if (isCurrent()) {
            steps.step("abort-effects") {
                effects.apply(
                    game = game,
                    room = room,
                    observerIds = observers,
                    reasonId = reasonId,
                    steps = steps,
                )
            }
        }
        observers.forEach { observerId ->
            steps.step("remove-game-snapshot", observerId) { gameSnapshots.removeSnapshotIf(gameId, observerId, isCurrent) }
        }
        if (isCurrent()) {
            GameRoomRestoration.publish(
                store = store,
                room = room,
                reason = JoinReason.MatchAborted,
                snapshots = roomSnapshots,
                events = roomEvents,
                presentation = presentation,
                steps = steps,
            )
        }
        steps.finish()
    }

    /** 中止交易的結果。 */
    private sealed interface AbortAdoption {
        /**
         * 已提交中止。
         *
         * @property game 交易移除的對局。
         * @property room 交易建立的房間。
         */
        data class Adopted(val game: Game, val room: Room) : AbortAdoption

        /**
         * 沒有採用。
         *
         * @property reason 沒有被採用的原因。
         */
        data class NotAdopted(val reason: AbortNotAdoptedReason) : AbortAdoption
    }
}

/**
 * 只在場地的對局版本仍是 [basis] 的版本時中止，見 [AbortGameUseCase.abortIfCurrent]。
 *
 * 流程使用的中止實作不是 [AbortGameUseCase] 時（例如測試替身），改用公開的 [GameAbortHandler.abortAfterFailure]，
 * 依該實作自己的條件判斷；在推進鏈內沒有被採用時，同樣由推進鏈記下過期。
 *
 * @param basis 中止依據的對局與版本。
 * @param reasonId 終止原因識別碼。
 * @param failure 造成中止的失敗。
 * @return 本次確實提交中止時為 true。
 */
internal suspend fun GameAbortHandler.abortIfCurrent(basis: VersionedGame, reasonId: String, failure: Throwable): Boolean = when (this) {
    is AbortGameUseCase -> abortIfCurrent(basis = basis, reasonId = reasonId, failure = failure)
    else -> markingChainWhenNotAdopted(basis) { game -> abortAfterFailure(expectedGame = game, reasonId = reasonId, failure = failure) }
}

/**
 * 同 [abortIfCurrent]，使用固定的管理診斷。
 *
 * @param basis 中止依據的對局與版本。
 * @param reasonId 終止原因識別碼。
 * @param diagnostic 僅提供給管理診斷的說明。
 * @return 本次確實提交中止時為 true。
 */
internal suspend fun GameAbortHandler.abortIfCurrent(basis: VersionedGame, reasonId: String, diagnostic: String): Boolean = when (this) {
    is AbortGameUseCase -> abortIfCurrent(basis = basis, reasonId = reasonId, diagnostic = diagnostic)
    else -> markingChainWhenNotAdopted(basis) { game -> abort(expectedGame = game, reasonId = reasonId, diagnostic = diagnostic) }
}

/**
 * 以 [basis] 的對局執行 [abort]；依據沒有對局或沒有被採用時，由目前協程在這個場地的推進鏈記下過期，與 [AbortGameUseCase] 相同。
 *
 * @param basis 中止依據的對局與版本。
 * @param abort 以依據的對局中止。
 * @return 本次確實提交中止時為 true。
 */
private suspend inline fun markingChainWhenNotAdopted(basis: VersionedGame, abort: (Game) -> Boolean): Boolean {
    val adopted = basis.game?.let { abort(it) } ?: false
    if (!adopted) progressionChainFor(basis.venueId)?.markStale()
    return adopted
}
