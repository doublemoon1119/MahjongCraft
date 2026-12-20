package com.doublemoon1119.mahjongcraft.flow.server.game.round

import com.doublemoon1119.mahjongcraft.flow.common.error.platform.ExtensionFailurePolicy
import com.doublemoon1119.mahjongcraft.flow.common.game.history.HistoryEventDraft
import com.doublemoon1119.mahjongcraft.flow.common.game.history.HistoryFact
import com.doublemoon1119.mahjongcraft.flow.common.game.history.HistoryWinDetails
import com.doublemoon1119.mahjongcraft.flow.common.game.model.Game
import com.doublemoon1119.mahjongcraft.flow.common.game.model.PendingGameTransition
import com.doublemoon1119.mahjongcraft.flow.common.game.model.ResolvedRoundOutcome
import com.doublemoon1119.mahjongcraft.flow.common.game.model.RoundOutcomePresentationClassification
import com.doublemoon1119.mahjongcraft.flow.common.game.model.WinSettlementPresentationRequest
import com.doublemoon1119.mahjongcraft.flow.common.game.model.platform.GameAbortReasonIds
import com.doublemoon1119.mahjongcraft.flow.server.api.extension.v0.RuleContractViolationException
import com.doublemoon1119.mahjongcraft.flow.server.game.abort.GameAbortHandler
import com.doublemoon1119.mahjongcraft.flow.server.game.abort.abortIfCurrent
import com.doublemoon1119.mahjongcraft.flow.server.game.accounting.RoundAccountingRecording
import com.doublemoon1119.mahjongcraft.flow.server.game.conclusion.RoundConclusionCredential
import com.doublemoon1119.mahjongcraft.flow.server.game.conclusion.RoundConclusionRegistration
import com.doublemoon1119.mahjongcraft.flow.server.game.conclusion.RoundConclusionWriteSource
import com.doublemoon1119.mahjongcraft.flow.server.game.presentation.WinSettlementDetailResolverRegistry
import com.doublemoon1119.mahjongcraft.flow.server.game.presentation.WinSettlementPresentationRequestFactory
import com.doublemoon1119.mahjongcraft.flow.server.game.repository.GameRepository
import com.doublemoon1119.mahjongcraft.flow.server.game.repository.RuleFailureLedger
import com.doublemoon1119.mahjongcraft.flow.server.game.rulecall.contractCall
import com.doublemoon1119.mahjongcraft.logic.registry.MahjongModuleRegistry
import com.doublemoon1119.mahjongcraft.logic.table.RoundCompletionClassification
import com.doublemoon1119.mahjongcraft.logic.table.RoundCompletionSummary
import com.doublemoon1119.mahjongcraft.logic.table.TableState
import com.doublemoon1119.mahjongcraft.logic.table.TurnPhase

/**
 * 在最後捨牌反應已完成、普通荒牌流局之前，判定並套用第一個成立的特殊 round outcome。
 *
 * @property gameRepository 權威對局狀態的交易來源。
 * @property moduleRegistry 目前對局規則模組的解析來源。
 * @property resolverRegistry 反應裁定後特殊結果的解析器。
 * @property winSettlementDetailResolverRegistry 胡牌等價特殊結果的公開詳情解析器。
 * @property abortGameHandler 規則違反契約時，以交易讀到的對局版本為條件中止它。
 * @property failurePolicy 判斷規則的特殊結果解析器丟出的失敗能否當成規則違反契約處理。
 */
class ResolvePostReactionRoundOutcomeUseCase(
    private val gameRepository: GameRepository,
    private val moduleRegistry: MahjongModuleRegistry,
    private val resolverRegistry: PostReactionRoundOutcomeResolverRegistry,
    private val winSettlementDetailResolverRegistry: WinSettlementDetailResolverRegistry,
    private val abortGameHandler: GameAbortHandler,
    private val failurePolicy: ExtensionFailurePolicy,
) {
    /**
     * 只在對局仍掛著 [exhaustedWall] 這一次的牌山已摸完時，原子判定並寫回特殊結果。
     *
     * - 交易讀到的對局必須屬於同一次載入，且仍掛著同一次 [PendingGameTransition.ResolveExhaustedWall]（[RoundConclusionCredential.isHeldBy]），沒有開著的規則選擇、
     *   本局尚無結算摘要，而且本局尚未結束。不符時不呼叫規則，回傳 [Result.Stale]。掛著它時局面不會改變，見 [RoundConclusionRegistration]。
     * - 成立時同一筆寫入寫入結算摘要，並把牌山已摸完換成 [PendingGameTransition.BeginRoundEndDecision]，實例取這筆寫入提交後的決策修訂。
     *   本局的階段照規則給的桌況保存，可能仍在局中，也可能已是「本局已結束」。
     * - 胡牌等價結果的結算呈現在交易內建立一次，規則詳情只解析一次，牌譜與畫面共用。詳情解析丟出可隔離的失敗時
     *   照 [WinSettlementDetailResolverRegistry] 的處理改用空詳情並標記無法取得，結果照常寫入。
     * - 規則違反契約時不寫入，只在權威對局的版本仍是交易讀到的版本時中止這一場；讀到的對局已被取代時中止不採用，回傳 [Result.Stale]。違反契約包括：
     *   - 解析器或結算呈現的排名比較丟出可隔離的失敗。
     *   - 改變場地、局序或玩家名單，或分數變化與宣告不符。
     *   - 登記拒絕這筆寫入。
     * - 解析器與排名比較丟出取消或不可隔離的錯誤時原樣傳出。
     * - 寫入被採用時，以採用後的對局與套用的結果向 [presentation] 取得排入呈現的動作，在交易鎖釋放後、這個用例返回之前執行；
     *   呼叫端在寫入之後被取消也照常排入。
     *
     * @param exhaustedWall 要接手的牌山已摸完。
     * @param presentation 依採用後的對局與套用的結果建立排入呈現的動作。必須同步、只建立動作，不讀權威狀態、不呼叫規則模組。
     *   不排入時回傳 null。
     * @return 這次判定的結果。
     */
    suspend operator fun invoke(
        exhaustedWall: RoundConclusionCredential,
        presentation: (adopted: Game, applied: Result.Applied) -> (() -> Unit)? = { _, _ -> null },
    ): Result {
        val gameId = exhaustedWall.venueId
        val ruleFailures = RuleFailureLedger.open()
        val result = try {
            ruleFailures.track {
                gameRepository.updateGameConcluding(
                    gameId = gameId,
                    source = RoundConclusionWriteSource.SPECIAL_OUTCOME,
                    history = { previous, next, outcome ->
                        val applied = outcome as? Result.Applied
                        if (previous == null || next == null || applied == null) {
                            emptyList()
                        } else {
                            val settlement = applied.winSettlement
                            listOf(
                                element = HistoryEventDraft(
                                    actorPlayerId = null,
                                    fact = HistoryFact.RuleEffectResolved(
                                        reasonId = applied.outcome.id,
                                        roundCompletion = next.roundCompletion,
                                        winDetails = settlement?.winners?.map { winner -> HistoryWinDetails(winner.playerId, winner.detailFields) }.orEmpty(),
                                    ),
                                    extensionDataUnavailable = settlement?.detailsUnavailable == true,
                                ),
                            ) + next.roundCompletion?.let(RoundAccountingRecording::totalHistoryDrafts).orEmpty()
                        }
                    },
                    afterReleased = { adopted, outcome -> if (adopted != null && outcome is Result.Applied) presentation(adopted, outcome) else null },
                ) { game ->
                    if (game == null || !isEligible(game, exhaustedWall)) return@updateGameConcluding game to Result.Stale
                    val applied = resolve(game) ?: return@updateGameConcluding game to Result.NoOutcome
                    applied.game to applied
                }.result
            }
        } catch (violation: RuleContractViolationException) {
            val evidence = ruleFailures.claim(violation, gameId) ?: throw violation
            return if (abortGameHandler.abortIfCurrent(evidence, violation.reasonId, violation)) Result.Aborted(violation.reasonId) else Result.Stale
        }
        return result
    }

    /**
     * 對局是否仍可判定反應後的特殊結果。
     *
     * @param game 交易讀到的對局。
     * @param exhaustedWall 要接手的牌山已摸完。
     * @return 可以判定時為 true。
     */
    private fun isEligible(game: Game, exhaustedWall: RoundConclusionCredential): Boolean = exhaustedWall.isHeldBy(game, gameRepository.loadGeneration()) &&
        exhaustedWall.transition is PendingGameTransition.ResolveExhaustedWall &&
        game.pendingRuleDecision == null &&
        game.roundCompletion == null &&
        game.tableState.turnPhase !is TurnPhase.RoundOver

    /**
     * 詢問規則並組出要寫入的對局。
     *
     * @param game 交易讀到、仍可判定的對局。
     * @return 套用的結果。規則沒有成立的特殊結果時為 null。
     * @throws RuleContractViolationException 規則違反契約時。
     */
    private fun resolve(game: Game): Result.Applied? {
        val state = game.tableState
        val module = moduleRegistry.getModule(state.config)
        val resolved = failurePolicy.contractCall(GameAbortReasonIds.RULE_EXECUTION_FAILED, { "Post-reaction round outcome resolution failed" }) {
            resolverRegistry.resolve(state, module)
        } ?: return null
        requireSameRound(state, resolved)
        requireConsistentScores(state, resolved)
        val winSettlement = if (resolved.presentationClassification == RoundOutcomePresentationClassification.WIN_EQUIVALENT) {
            // 呈現的排名由規則比較，失敗同樣違反契約；詳情解析另有降級為空詳情的處理。
            failurePolicy.contractCall(GameAbortReasonIds.RULE_EXECUTION_FAILED, { "Special outcome settlement presentation failed" }) {
                WinSettlementPresentationRequestFactory.createSpecialOutcome(
                    previousState = state,
                    outcome = resolved,
                    module = module,
                    aiPlayerIds = game.aiPlayerIds,
                    detailResolverRegistry = winSettlementDetailResolverRegistry,
                    revealsWinnerHands = true,
                )
            }
        } else {
            null
        }
        val roundEnd = PendingGameTransition.BeginRoundEndDecision(instance = game.nextDecisionRevision())
        val reasonIds = module.settlementPaymentReasonIds
        val outcomeGame = game.copy(tableState = resolved.settledTableState)
        // 等同胡牌的結果照胡牌結算記下自己的收付；其他結果沒有逐筆收付，還沒記下的分數變化都算成這一筆。
        val roundTotal = winSettlement
            ?.let { RoundAccountingRecording.totalAfterWin(outcomeGame, it, reasonIds) }
            ?: RoundAccountingRecording.totalAfterRoundEnd(outcomeGame, emptyMap(), reasonIds)
        val settled = game.copy(
            tableState = resolved.settledTableState,
            pendingTransition = roundEnd,
            roundCompletion = RoundCompletionSummary(
                outcomeId = resolved.id,
                classification = when (resolved.presentationClassification) {
                    RoundOutcomePresentationClassification.WIN_EQUIVALENT ->
                        RoundCompletionClassification.WIN
                    RoundOutcomePresentationClassification.EXHAUSTIVE_DRAW_EQUIVALENT ->
                        RoundCompletionClassification.EXTENSION
                },
                beneficiaryPlayerIds = resolved.beneficiaryPlayerIds,
                responsiblePlayerIds = resolved.responsiblePlayerIds,
                transitionDirective = resolved.transitionDirective,
                settledScoresByPlayerId = resolved.settledTableState.players.associate { it.id to it.score },
                nextComboCountOverride = null,
                roundTotal = roundTotal,
            ),
        )
        return Result.Applied(resolved, winSettlement, settled, roundEnd)
    }

    /**
     * 確認特殊結果沒有換掉場地或局。
     *
     * @param state 套用前的桌況。
     * @param resolved 規則算出的特殊結果。
     * @throws RuleContractViolationException 場地或局序改變時。
     */
    private fun requireSameRound(state: TableState, resolved: ResolvedRoundOutcome) {
        val settled = resolved.settledTableState
        if (settled.id != state.id || settled.roundSerial != state.roundSerial) {
            throw RuleContractViolationException(
                reasonId = GameAbortReasonIds.RULE_EXECUTION_FAILED,
                diagnostic = "Round outcome ${resolved.id} must keep the table ${state.id} and round ${state.roundSerial}",
            )
        }
    }

    /**
     * 確認特殊結果宣告的分數變化與套用前後的分數一致。以 [Long] 計算，分數溢位時前後差額不會與宣告相符。
     *
     * @param state 套用前的桌況。
     * @param resolved 規則算出的特殊結果。
     * @throws RuleContractViolationException 套用後的玩家名單改變，或任一玩家的分數變化與宣告不符時。
     */
    private fun requireConsistentScores(state: TableState, resolved: ResolvedRoundOutcome) {
        val playerIds = state.players.map { it.id }.toSet()
        if (resolved.settledTableState.players.map { it.id }.toSet() != playerIds) {
            throw RuleContractViolationException(
                reasonId = GameAbortReasonIds.RULE_EXECUTION_FAILED,
                diagnostic = "Round outcome ${resolved.id} must keep the same players",
            )
        }
        state.players.forEach { previousPlayer ->
            val settledScore = resolved.settledTableState.players.first { it.id == previousPlayer.id }.score
            val declared = resolved.scoreDeltas.getValue(previousPlayer.id).toLong()
            if (settledScore.toLong() - previousPlayer.score.toLong() != declared) {
                throw RuleContractViolationException(
                    reasonId = GameAbortReasonIds.RULE_EXECUTION_FAILED,
                    diagnostic = "Round outcome ${resolved.id} changes the score of ${previousPlayer.id} from " +
                        "${previousPlayer.score} to $settledScore, but declares a change of $declared",
                )
            }
        }
    }

    /** 一次判定的結果。 */
    sealed interface Result {
        /**
         * 已套用的特殊結果。
         *
         * @property outcome 規則判定的特殊回合結果。
         * @property winSettlement 胡牌等價結果的結算呈現，與牌譜共用同一次詳情解析。其他結果為 null。
         * @property game 寫入的對局。決策修訂尚未指定，以 [roundEnd] 的實例編號為準。
         * @property roundEnd 同一筆寫入掛上的本局結算後待完成流程。
         */
        data class Applied(
            val outcome: ResolvedRoundOutcome,
            val winSettlement: WinSettlementPresentationRequest?,
            val game: Game,
            val roundEnd: PendingGameTransition.BeginRoundEndDecision,
        ) : Result

        /** 對局仍是依據的局面，但規則沒有成立的特殊結果。沒有寫入，呼叫端接著進行一般流局。 */
        data object NoOutcome : Result

        /**
         * 對局已不是依據的局面，這次判定沒有寫入也沒有中止：
         *
         * - 對局已不存在，或已換局、換場；決策修訂已改變，或已有待完成流程、規則選擇或結算摘要。這些情況不呼叫規則。
         * - 規則違反契約，但讀到的對局已被取代，中止沒有採用。
         */
        data object Stale : Result

        /**
         * 規則違反契約，已中止這一場。
         *
         * @property reasonId 中止原因識別碼。
         */
        data class Aborted(val reasonId: String) : Result
    }
}
