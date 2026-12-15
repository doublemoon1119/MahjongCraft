package com.doublemoon1119.mahjongcraft.flow.server.game.usecase

import com.doublemoon1119.mahjongcraft.flow.common.error.internal.ExtensionFailurePolicy
import com.doublemoon1119.mahjongcraft.flow.common.game.history.HistoryEventDraft
import com.doublemoon1119.mahjongcraft.flow.common.game.history.HistoryFact
import com.doublemoon1119.mahjongcraft.flow.common.game.model.Game
import com.doublemoon1119.mahjongcraft.flow.common.game.service.GamePresentationPublisher
import com.doublemoon1119.mahjongcraft.flow.common.room.model.internal.Room
import com.doublemoon1119.mahjongcraft.flow.server.game.orchestration.abortDiagnostic
import com.doublemoon1119.mahjongcraft.flow.server.game.orchestration.fallbackAbortDiagnostic
import com.doublemoon1119.mahjongcraft.flow.server.game.repository.GameReading
import com.doublemoon1119.mahjongcraft.flow.server.game.repository.ProgressionChain
import com.doublemoon1119.mahjongcraft.flow.server.game.repository.checkGameplayAdmission
import com.doublemoon1119.mahjongcraft.flow.server.game.repository.progressionChainFor
import com.doublemoon1119.mahjongcraft.flow.server.game.repository.withProgressionChain
import com.doublemoon1119.mahjongcraft.flow.server.game.service.AbortNotAdoptedReason
import com.doublemoon1119.mahjongcraft.flow.server.game.service.CleanupStepRunner
import com.doublemoon1119.mahjongcraft.flow.server.game.service.CleanupSteps
import com.doublemoon1119.mahjongcraft.flow.server.game.service.GameAbortEffects
import com.doublemoon1119.mahjongcraft.flow.server.game.service.GameAbortHandler
import com.doublemoon1119.mahjongcraft.flow.server.game.service.GameFailureDiagnosticsReporter
import com.doublemoon1119.mahjongcraft.flow.server.game.service.WinPresentationHandoff
import com.doublemoon1119.mahjongcraft.flow.server.state.AuthoritativeStateSnapshot
import com.doublemoon1119.mahjongcraft.flow.server.state.AuthoritativeStateStore
import com.doublemoon1119.mahjongcraft.flow.server.state.AuthoritativeStateUpdate
import com.doublemoon1119.mahjongcraft.flow.server.state.MatchOrigin
import com.doublemoon1119.mahjongcraft.flow.server.state.TransactionVersions
import com.doublemoon1119.mahjongcraft.flow.server.state.UnavailableVenueWrite
import com.doublemoon1119.mahjongcraft.flow.server.state.VenueWriteProof
import com.doublemoon1119.mahjongcraft.flow.server.state.VersionedGame
import com.doublemoon1119.mahjongcraft.flow.server.state.deferringCommitFailures
import com.doublemoon1119.mahjongcraft.logic.module.MahjongModuleRegistry
import kotlinx.coroutines.NonCancellable
import kotlinx.coroutines.withContext
import kotlin.uuid.Uuid

/**
 * 對局無法安全繼續時，原子地中止本場並還原房間，不改分數或補造正常終局。
 *
 * - 只在中止的依據仍是場地目前的狀態時提交，重複呼叫或舊背景結果不能移除後來的新場次。
 *   - 公開入口 [abort]、[abortAfterFailure] 在交易內比對對局的值。
 *   - 流程內部的 [abortIfCurrent] 在交易內比對對局的版本，同值的後續寫入也不會被誤認為原本的狀態。
 * - 沒有被採用時，依 [AbortNotAdoptedReason] 的順序判定原因，連同原本的診斷交給 [GameFailureDiagnosticsReporter.onAbortNotAdopted]。
 * - 權威資料先完成轉移，再處理診斷、呈現與通知。被移除的場次在交易採用時、仍持有場地寫入中交出（見 [RemovedMatchClear]），
 *   比計時退休與診斷早；結果在收尾的原步驟位置重放。
 * - 提交後的收尾逐步執行，見 [CleanupSteps]。一步失敗或呼叫端被取消都不會跳過其餘收尾，也不改變已提交的結果。
 * - 管理診斷在其他收尾之前回報。
 * - 按場地進行的清理與通知只在場地沒有對局時執行，不清掉後來的新場次。
 * - 不移除場地，也不釋放仍屬於該房間的參與關係。
 * - 提交通知與收尾丟出的嚴重錯誤在本場的收尾完成後才丟出，見 [deferringCommitFailures]。每次呼叫只涵蓋這一場。
 *
 * @property store 房間與對局共用的權威交易來源。
 * @property presentation 清除舊牌張與呈現。
 * @property winHandoff 丟棄尚未交付的和牌呈現。
 * @property effects 執行環境的額外清理與通知。
 * @property moduleRegistry 解析中止對局的規則模組，供診斷使用。
 * @property diagnostics 接收中止診斷、未採用的中止與收尾失敗。
 * @property failurePolicy 判斷收尾失敗能否隔離。
 */
class AbortGameUseCase(
    private val store: AuthoritativeStateStore,
    private val presentation: GamePresentationPublisher,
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
        val chain = progressionChainFor(basis.id)
        val adopted = store.writeVenue(basis.id) { proof -> adoptWithin(proof, basis, reasonId, chain, isBasis) }
        return finishAdoption(adopted, basis, reasonId, diagnostic, failure, chain)
    }

    /**
     * 持有 [gameId] 的寫入一次，對局仍符合 [eligible] 時中止，例如世界上的 AI 參與者已不在。
     *
     * - 持有期間讀對局：沒有對局、已結束或不符合 [eligible] 時不中止。符合時在同一次持有內提交中止，交易內以交易讀到的對局
     *   再判斷一次（見 [abortHeld]）。判斷與中止之間同一個場地沒有其他寫入；不比對版本，同桌無關的寫入不會擋下中止。
     * - [eligible] 在持有期間與權威交易內呼叫：須快、不可掛起，與呼叫端在同一個執行緒上執行。
     * - 中止的收尾在放開寫入之後進行；提交之後的通知失敗延到收尾完成之後才丟出，見 [deferringCommitFailures]。
     * - 不經推進鏈。
     *
     * @param gameId 場地。
     * @param reasonId 終止原因識別碼。
     * @param diagnostic 由持有期間讀到的對局產生僅提供給管理診斷的說明。
     * @param eligible 仍要中止的條件。
     * @return 本次確實提交中止時為 true。
     */
    suspend fun abortWhile(gameId: Uuid, reasonId: String, diagnostic: (Game) -> String, eligible: (Game) -> Boolean): Boolean = deferringCommitFailures {
        var pending: HeldAbort? = null
        try {
            store.writeVenue(gameId) { proof ->
                val game = store.getGame(gameId)?.takeUnless { it.isMatchOver || !eligible(it) } ?: return@writeVenue
                pending = abortHeld(held = proof, basis = game, reasonId = reasonId, diagnostic = diagnostic(game), eligible = eligible)
            }
        } finally {
            // 已判定的中止，即使之後失敗或取消也要完成收尾。
            pending?.let { held -> withContext(NonCancellable) { held.finish() } }
        }
        pending?.adopted == true
    }

    /**
     * 在呼叫端已持有的場地寫入內，只在交易讀到的對局與 [basis] 同一局、未結束而且符合 [eligible] 時中止，例如離線暫停逾時。
     *
     * - [eligible] 在權威交易內以交易讀到的對局呼叫：須快、不可掛起、不得丟錯，只讀已發布的狀態。
     * - 不經推進鏈，也不檢查遊戲推進的守門；需要時由 [eligible] 判斷。
     * - 中止的收尾（回報或清理）由回傳的 [HeldAbort.finish] 執行，須在放開場地寫入之後呼叫。
     *
     * @param held 呼叫端持有的這個場地的寫入證明。
     * @param basis 判斷時讀到的對局。
     * @param reasonId 終止原因識別碼。
     * @param diagnostic 僅提供給管理診斷的說明。
     * @param eligible 交易內最後一次確認可以中止。
     * @return 待放開寫入之後完成的中止。
     */
    internal suspend fun abortHeld(held: VenueWriteProof, basis: Game, reasonId: String, diagnostic: String, eligible: (Game) -> Boolean): HeldAbort {
        val adopted = adoptWithin(proof = held, basis = basis, reasonId = reasonId, chain = null, isBasis = { current, _ -> eligible(current) })
        return HeldAbort(adopted.adoption is AbortAdoption.Adopted) {
            finishAdoption(adopted, basis, reasonId, { diagnostic }, failure = null, chain = null)
        }
    }

    /**
     * 在持有的場地寫入內判定是否採用中止，見 [abortWithin]。
     *
     * @param proof 持有的寫入證明。
     * @param basis 中止依據的對局。
     * @param reasonId 終止原因識別碼。
     * @param chain 目前協程在這個場地的推進鏈。沒有時為 null。
     * @param isBasis 在交易內判斷同一局、未結束的目前對局是否仍是中止依據的狀態。
     * @return 判定的結果與採用時的清除。
     */
    private suspend fun adoptWithin(
        proof: VenueWriteProof,
        basis: Game,
        reasonId: String,
        chain: ProgressionChain?,
        isBasis: (current: Game, versions: TransactionVersions) -> Boolean,
    ): AdoptionWithClear {
        val gameId = basis.id
        var clear: RemovedMatchClear? = null
        val adoption = store.updateVersioned(held = proof) { state, versions ->
            // 推進對局的流程因失敗、步數上限或離線暫停逾時中止時，同樣要在准許遊戲推進時寫入。
            checkGameplayAdmission()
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
            adoptionUpdate<AbortAdoption>(state = state, current = current, reasonId = reasonId, onClear = { clear = it }, result = { it })
        }
        return AdoptionWithClear(adoption, clear)
    }

    /**
     * 放開場地寫入之後完成中止：沒有採用時回報診斷，採用時完成本場的收尾。
     *
     * @param adopted 判定的結果。
     * @param basis 中止依據的對局。
     * @param reasonId 終止原因識別碼。
     * @param diagnostic 產生管理診斷。
     * @param failure 造成中止的失敗。沒有時為 null。
     * @param chain 目前協程在這個場地的推進鏈。沒有時為 null。
     * @return 本次確實提交中止時為 true。
     */
    private suspend fun finishAdoption(
        adopted: AdoptionWithClear,
        basis: Game,
        reasonId: String,
        diagnostic: (CleanupStepRunner) -> String,
        failure: Throwable?,
        chain: ProgressionChain?,
    ): Boolean = when (val adoption = adopted.adoption) {
        is AbortAdoption.NotAdopted -> {
            chain?.markStale()
            reportNotAdopted(
                gameId = basis.id,
                basis = basis,
                reasonId = reasonId,
                diagnostic = diagnostic,
                failure = failure,
                notAdoptedReason = adoption.reason,
            )
            false
        }

        is AbortAdoption.Adopted -> {
            cleanUpAdopted(adoption = adoption, clear = checkNotNull(adopted.clear), reasonId = reasonId, diagnostic = diagnostic)
            true
        }
    }

    /**
     * [adoptWithin] 的結果。
     *
     * @property adoption 判定的結果。
     * @property clear 採用時的清除。沒有採用時為 null。
     */
    private class AdoptionWithClear(val adoption: AbortAdoption, val clear: RemovedMatchClear?)

    /**
     * 中止場地上的 [matchId] 這一場，不論目前是哪一局，在場地的寫入交易內對照目前的對局判定。給開發工具使用。
     *
     * - 場地的對局是這一場而且還沒結束時中止，收尾同 [abort]。
     * - 這一場已經結束、正在等回到房間時不中止，回傳 [MatchAbortResult.MATCH_OVER]。
     * - 場地沒有對局或是別的場次時不中止，回傳 [MatchAbortResult.NOT_AT_VENUE]。
     * - 沒有中止時不回報診斷，由呼叫端依結果處理。
     * - 不能在推進鏈內呼叫：推進鏈內的中止必須核對鏈讀到的依據，見 [abortIfCurrent]。
     *
     * @param venueId 場地識別碼。
     * @param matchId 要中止的那一場。
     * @param reasonId 終止原因識別碼。
     * @param diagnostic 僅提供給管理診斷的說明。
     * @return 判定的結果。
     * @throws IllegalStateException 在推進鏈內呼叫時。
     */
    suspend fun abortMatch(venueId: Uuid, matchId: Uuid, reasonId: String, diagnostic: String): MatchAbortResult = deferringCommitFailures {
        check(progressionChainFor(venueId) == null) { "abortMatch must not run inside a progression chain" }
        var clear: RemovedMatchClear? = null
        val decision = store.writeVenue(venueId) { proof ->
            store.updateVersioned(held = proof) { state, _ ->
                val current = state.games[venueId]
                when {
                    current == null || current.matchId != matchId -> AuthoritativeStateUpdate<MatchAbortDecision>(state, MatchAbortDecision.Kept(MatchAbortResult.NOT_AT_VENUE))
                    current.isMatchOver -> AuthoritativeStateUpdate(state, MatchAbortDecision.Kept(MatchAbortResult.MATCH_OVER))
                    else -> adoptionUpdate<MatchAbortDecision>(
                        state = state,
                        current = current,
                        reasonId = reasonId,
                        onClear = { clear = it },
                        result = { MatchAbortDecision.Aborted(it) },
                    )
                }
            }
        }
        when (decision) {
            is MatchAbortDecision.Kept -> decision.result
            is MatchAbortDecision.Aborted -> {
                cleanUpAdopted(adoption = decision.adoption, clear = checkNotNull(clear), reasonId = reasonId, diagnostic = { diagnostic })
                MatchAbortResult.ABORTED
            }
        }
    }

    /**
     * 採用中止的交易內容：移除對局、還原房間、記下中止的牌譜事件，交出場地前執行清桌。
     *
     * @param state 交易內的權威狀態。
     * @param current 要移除的對局。
     * @param reasonId 終止原因識別碼。
     * @param onClear 收到清桌，供提交後在原步驟位置重放。
     * @param result 由提交的中止產生交易結果。
     * @return 交易的更新。
     */
    private fun <T> adoptionUpdate(
        state: AuthoritativeStateSnapshot,
        current: Game,
        reasonId: String,
        onClear: (RemovedMatchClear) -> Unit,
        result: (AbortAdoption.Adopted) -> T,
    ): AuthoritativeStateUpdate<T> {
        val gameId = current.id
        val restored = GameRoomRestoration.roomFor(current)
        val removedMatchClear = RemovedMatchClear(presentation, gameId, current.matchId).also(onClear)
        return AuthoritativeStateUpdate(
            state = state.copy(games = state.games - gameId, rooms = state.rooms + (gameId to restored)),
            result = result(AbortAdoption.Adopted(game = current, room = restored, origin = store.originInTransaction())),
            historyDraftsByVenueId = mapOf(
                pair = gameId to listOf(HistoryEventDraft(actorPlayerId = null, fact = HistoryFact.MatchAborted(reasonId))),
            ),
            afterReleased = removedMatchClear.afterReleased(),
            unavailableVenueWrite = UnavailableVenueWrite.ABORT,
        )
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
     * 完成已提交中止的收尾，依序：診斷、和牌暫存丟棄、計時退休、重放清桌的結果、中止通知。
     * 通知不等清理執行，與桌面沒有依賴。
     *
     * @param adoption 已提交的中止。
     * @param clear 交易採用時已執行的清桌，在原本的步驟位置重放結果。
     * @param reasonId 終止原因識別碼。
     * @param diagnostic 產生管理診斷。
     */
    private suspend fun cleanUpAdopted(
        adoption: AbortAdoption.Adopted,
        clear: RemovedMatchClear,
        reasonId: String,
        diagnostic: (CleanupStepRunner) -> String,
    ) {
        val game = adoption.game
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
        steps.step("discard-win-handoff") { winHandoff.discard(gameId, game.matchId) }
        clear.replay(steps)
        steps.step("abort-effects") {
            effects.apply(
                game = game,
                room = adoption.room,
                origin = adoption.origin,
                reasonId = reasonId,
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
         * @property origin 中止提交時的發行者。
         */
        data class Adopted(val game: Game, val room: Room, val origin: MatchOrigin) : AbortAdoption

        /**
         * 沒有採用。
         *
         * @property reason 沒有被採用的原因。
         */
        data class NotAdopted(val reason: AbortNotAdoptedReason) : AbortAdoption
    }

    /** [abortMatch] 交易的結果。 */
    private sealed interface MatchAbortDecision {
        /**
         * 已提交中止。
         *
         * @property adoption 提交的中止。
         */
        data class Aborted(val adoption: AbortAdoption.Adopted) : MatchAbortDecision

        /**
         * 沒有中止。
         *
         * @property result 沒有中止的原因。
         */
        data class Kept(val result: MatchAbortResult) : MatchAbortDecision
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
