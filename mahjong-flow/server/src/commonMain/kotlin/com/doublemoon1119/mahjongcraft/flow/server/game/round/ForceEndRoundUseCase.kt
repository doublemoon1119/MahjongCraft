package com.doublemoon1119.mahjongcraft.flow.server.game.round

import com.doublemoon1119.mahjongcraft.flow.common.error.platform.ExtensionFailurePolicy
import com.doublemoon1119.mahjongcraft.flow.common.game.history.HistoryEventDraft
import com.doublemoon1119.mahjongcraft.flow.common.game.history.HistoryFact
import com.doublemoon1119.mahjongcraft.flow.common.game.model.Game
import com.doublemoon1119.mahjongcraft.flow.common.game.model.PendingGameTransition
import com.doublemoon1119.mahjongcraft.flow.common.game.model.RuleDecisionTiming
import com.doublemoon1119.mahjongcraft.flow.common.game.service.GamePresentationBusyGate
import com.doublemoon1119.mahjongcraft.flow.common.game.service.GamePresentationPublisher
import com.doublemoon1119.mahjongcraft.flow.common.game.service.PresentationReservation
import com.doublemoon1119.mahjongcraft.flow.server.game.accounting.RoundAccountingRecording
import com.doublemoon1119.mahjongcraft.flow.server.game.conclusion.RoundConclusionWriteSource
import com.doublemoon1119.mahjongcraft.flow.server.game.presentation.ExhaustiveDrawSettlementPresentationService
import com.doublemoon1119.mahjongcraft.flow.server.game.repository.GameRepository
import com.doublemoon1119.mahjongcraft.flow.server.game.repository.stoppingWhenSuperseded
import com.doublemoon1119.mahjongcraft.flow.server.game.repository.withExpectedMatch
import com.doublemoon1119.mahjongcraft.flow.server.game.repository.withOwnedPresentationReservation
import com.doublemoon1119.mahjongcraft.flow.server.game.ruledecision.RuleDecisionResolverRegistry
import com.doublemoon1119.mahjongcraft.flow.server.game.ruledecision.continuationTiming
import com.doublemoon1119.mahjongcraft.flow.server.game.step.isSameRoundAs
import com.doublemoon1119.mahjongcraft.logic.module.MahjongRuleModule
import com.doublemoon1119.mahjongcraft.logic.registry.MahjongModuleRegistry
import com.doublemoon1119.mahjongcraft.logic.table.ForcedRoundEndResolution
import com.doublemoon1119.mahjongcraft.logic.table.ForcedRoundEndValue
import com.doublemoon1119.mahjongcraft.logic.table.RoundCompletionClassification
import com.doublemoon1119.mahjongcraft.logic.table.RoundCompletionSummary
import com.doublemoon1119.mahjongcraft.logic.table.RoundConclusion
import com.doublemoon1119.mahjongcraft.logic.table.RoundTransitionDirective
import com.doublemoon1119.mahjongcraft.logic.table.TableState
import com.doublemoon1119.mahjongcraft.logic.table.TurnPhase
import com.doublemoon1119.mahjongcraft.logic.table.invalidValue
import kotlinx.coroutines.CancellationException

/**
 * 以開發指令強制結束本局：不結算點數、不判定聽牌、不公開新的手牌，桌上供託留到下一局，下一局的莊家與本場數由規則換算指令的參數。
 *
 * 一筆寫入直接結束本局並寫入 [RoundCompletionClassification.FORCED_END] 摘要，寫入自己交接結算呈現，之後由一般的局末接續開局末
 * 規則選擇再換局：
 *
 * - 寫入在只屬於呼叫端讀到的那次載入、那一場的範圍內進行；交易內再核對是同一局。中間重新載入、換了一場或換了一局時拒絕。
 * - 交易內只在穩定的摸打階段接受，見 [rejectionOf]；規則換算拒絕參數時也拒絕。拒絕時對局不變。
 * - 規則的選擇流程或換算丟出可以隔離的失敗，或換算出不合法的下一任莊家時，回報 [ForcedRoundEndResult.RuleFailed]，對局不變。
 * - 牌譜記一筆以強制結束本局的結果 ID 為原因、帶著摘要的規則效果，桌況差異照常記在同一筆交易。
 * - 寫入被採用時，在交易鎖釋放後、這個用例返回之前排入結算呈現，原因是強制結束本局的結果 ID，沒有聽牌名單也不公開手牌。
 *   結算呈現的預備在返回時釋放。
 *
 * @property gameRepository 權威對局數據倉庫。
 * @property moduleRegistry 解析這一局的規則。
 * @property resolverRegistry 試算摸牌後的規則選擇。
 * @property presentationPublisher 取得本局結算呈現的預備。
 * @property presentationBusyGate 判斷牌桌呈現是否忙碌。
 * @property drawPresentation 排入結算呈現。
 * @property failurePolicy 判斷規則丟出的失敗能否隔離、改回報為 [ForcedRoundEndResult.RuleFailed]。
 */
class ForceEndRoundUseCase(
    private val gameRepository: GameRepository,
    private val moduleRegistry: MahjongModuleRegistry,
    private val resolverRegistry: RuleDecisionResolverRegistry,
    private val presentationPublisher: GamePresentationPublisher,
    private val presentationBusyGate: GamePresentationBusyGate,
    private val drawPresentation: ExhaustiveDrawSettlementPresentationService,
    private val failurePolicy: ExtensionFailurePolicy,
) {
    /**
     * 強制結束 [round] 這一局。
     *
     * @param round 呼叫端以含版本的讀取取得的對局，在解析參數之前讀取。
     * @param loadGeneration 同一次讀取的載入代數。
     * @param values 寫出的參數。沒寫的參數不在其中，由規則照常決定。
     * @return 結果。
     */
    suspend operator fun invoke(round: Game, loadGeneration: Long, values: Map<String, ForcedRoundEndValue>): ForcedRoundEndResult {
        val gameId = round.id
        val reservation = presentationPublisher.reserveRoundConclusion(gameId, round.matchId)
        try {
            return stoppingWhenSuperseded(onSuperseded = { ForcedRoundEndResult.Rejected(SUPERSEDED) }) {
                withOwnedPresentationReservation(gameId, reservation) {
                    withExpectedMatch(gameId, round.matchId, loadGeneration) { forceEnd(round, values, reservation) }
                }
            }
        } finally {
            reservation.release()
        }
    }

    /**
     * 以原子方式檢查、換算並寫入強制結束。
     *
     * @param round 呼叫端讀到的對局。
     * @param values 寫出的參數。
     * @param reservation 這次的結算呈現預備，核對呈現忙碌時不算它。
     * @return 結果。
     */
    private suspend fun forceEnd(round: Game, values: Map<String, ForcedRoundEndValue>, reservation: PresentationReservation): ForcedRoundEndResult = gameRepository.updateGameConcluding<Attempt>(
        gameId = round.id,
        source = RoundConclusionWriteSource.FORCED_END,
        history = { _, _, attempt ->
            if (attempt is Attempt.Ended) {
                listOf(
                    element = HistoryEventDraft(
                        actorPlayerId = null,
                        fact = HistoryFact.RuleEffectResolved(reasonId = RoundConclusion.ForcedEnd.OUTCOME_ID, roundCompletion = attempt.game.roundCompletion),
                    ),
                ) + attempt.game.roundCompletion?.let(RoundAccountingRecording::totalHistoryDrafts).orEmpty()
            } else {
                emptyList()
            }
        },
        afterReleased = { adopted, attempt ->
            if (adopted != null && attempt is Attempt.Ended && adopted.pendingTransition is PendingGameTransition.BeginRoundEndDecision) {
                presentation(adopted, attempt.previousState)
            } else {
                null
            }
        },
    ) { game ->
        when (val attempt = attempt(round, game, values, reservation)) {
            is Attempt.Ended -> attempt.game to attempt
            is Attempt.Rejected, is Attempt.RuleFailed -> game to attempt
        }
    }.result.toResult()

    /**
     * 決定交易讀到的對局要不要強制結束。
     *
     * @param round 呼叫端讀到的對局。
     * @param game 交易讀到的對局。
     * @param values 寫出的參數。
     * @param reservation 這次的結算呈現預備。
     * @return 結束後的對局，或拒絕。
     */
    private fun attempt(round: Game, game: Game?, values: Map<String, ForcedRoundEndValue>, reservation: PresentationReservation): Attempt {
        if (game == null) return Attempt.Rejected("Game not found")
        if (!game.isSameRoundAs(round)) return Attempt.Rejected(SUPERSEDED)
        val module = moduleRegistry.getModule(game.tableState.config)
        rejectionOf(game, module) { timing, state -> resolverRegistry.find(module.id)?.begin(timing, state, module) != null }
            ?.let { return it }
        if (presentationBusyGate.isProgressionBusyFor(game.id, game.matchId, excluding = reservation)) {
            return Attempt.Rejected("The table is still presenting; try again when it is idle")
        }
        val accepted = when (val resolution = resolve(module, game.tableState, values)) {
            is Resolved.Accepted -> resolution.resolution
            is Resolved.Refused -> return resolution.attempt
        }
        val state = game.tableState
        val ended = state.copy(turnPhase = TurnPhase.RoundOver(RoundConclusion.ForcedEnd), revealedHandSettlements = emptyList())
        val summary = RoundCompletionSummary(
            outcomeId = RoundConclusion.ForcedEnd.OUTCOME_ID,
            classification = RoundCompletionClassification.FORCED_END,
            beneficiaryPlayerIds = emptySet(),
            transitionDirective = accepted.transitionDirective,
            settledScoresByPlayerId = ended.players.associate { it.id to it.score },
            nextComboCountOverride = accepted.nextComboCount,
            roundTotal = RoundAccountingRecording.totalAfterRoundEnd(game.copy(tableState = ended), emptyMap(), module.settlementPaymentReasonIds),
        )
        return Attempt.Ended(game.copy(tableState = ended, roundCompletion = summary), state)
    }

    /**
     * 驗證寫出的參數並交給規則換算，再驗證換算結果。
     *
     * - 寫出的參數不被接受，或規則拒絕時，結果是拒絕。
     * - 規則的換算丟出可以隔離的失敗，或換算出不在桌上、或是現任莊家的下一任莊家時，結果是規則失敗。
     *
     * @param module 這一局的規則。
     * @param state 強制結束前的桌況。
     * @param values 寫出的參數。
     * @return 換算結果。
     */
    private fun resolve(module: MahjongRuleModule<*>, state: TableState, values: Map<String, ForcedRoundEndValue>): Resolved {
        val resolution = isolating(onFailure = { message, failure -> return Resolved.Refused(Attempt.RuleFailed("The rule failed to resolve the parameters: $message", failure)) }) {
            val declaration = module.forcedRoundEndDeclaration()
            declaration.invalidValue(values)?.let { ForcedRoundEndResolution.Rejected(it) } ?: declaration.resolve(state, values)
        }
        val accepted = when (resolution) {
            is ForcedRoundEndResolution.Accepted -> resolution
            is ForcedRoundEndResolution.Rejected -> return Resolved.Refused(Attempt.Rejected(resolution.diagnostic))
        }
        val nextDealer = (accepted.transitionDirective as? RoundTransitionDirective.PassTo)?.nextDealerPlayerId ?: return Resolved.Accepted(accepted)
        val invalid = when {
            state.players.none { it.id == nextDealer } -> "The rule passed the deal to a player outside the table"
            nextDealer == state.dealerPlayerId -> "The rule passed the deal to the current dealer"
            else -> return Resolved.Accepted(accepted)
        }
        return Resolved.Refused(Attempt.RuleFailed(invalid, failure = null))
    }

    /**
     * 執行規則的程式碼；失敗可以隔離時改用 [onFailure] 的結果。取消與不能隔離的失敗原樣往外傳。
     *
     * @param T 結果型別。
     * @param onFailure 以失敗說明與失敗本身建立的結果。
     * @param block 規則的程式碼。
     * @return [block] 或 [onFailure] 的結果。
     */
    private inline fun <T> isolating(onFailure: (String, Throwable) -> T, block: () -> T): T = try {
        block()
    } catch (failure: Throwable) {
        if (failure is CancellationException || !failurePolicy.isIsolatable(failure)) throw failure
        onFailure(failure.message ?: failure::class.simpleName.orEmpty(), failure)
    }

    /**
     * 判斷現在能否強制結束本局，見 [forcedRoundEndRejection]。規則的選擇流程丟出可以隔離的失敗時是規則失敗。
     *
     * @param game 交易讀到的對局。
     * @param module 這一局的規則。
     * @param opensWindow 規則在某個時間點會不會開規則選擇視窗。
     * @return 拒絕或規則失敗。可以強制結束時為 null。
     */
    private fun rejectionOf(game: Game, module: MahjongRuleModule<*>, opensWindow: (RuleDecisionTiming, TableState) -> Boolean): Attempt? = isolating(
        onFailure = { message, failure -> Attempt.RuleFailed("The rule failed to check its follow-up decisions: $message", failure) },
    ) {
        forcedRoundEndRejection(game) { timing -> opensWindow(timing, game.tableState) }?.let(Attempt::Rejected)
    }

    /**
     * 排入結算呈現。
     *
     * @param adopted 採用的對局。
     * @param previousState 強制結束前的桌況。
     * @return 排入的動作。
     */
    private fun presentation(adopted: Game, previousState: TableState): () -> Unit = {
        drawPresentation.publish(
            gameId = adopted.id,
            matchId = adopted.matchId,
            openingGeneration = adopted.openingGeneration,
            previousState = previousState,
            currentState = adopted.tableState,
            aiPlayerIds = adopted.aiPlayerIds,
            reasonId = RoundConclusion.ForcedEnd.OUTCOME_ID,
            tenpaiPlayerIds = null,
            revealedHands = emptyList(),
            earlierWinSettlements = adopted.deferredWinSettlements,
            roundTotal = adopted.roundCompletion?.roundTotal,
        )
    }

    /**
     * 交易內的決定。
     */
    private sealed interface Attempt {
        /**
         * 強制結束。
         *
         * @property game 結束後的對局。
         * @property previousState 結束前的桌況。
         */
        data class Ended(val game: Game, val previousState: TableState) : Attempt

        /**
         * 拒絕。
         *
         * @property diagnostic 說明。
         */
        data class Rejected(val diagnostic: String) : Attempt

        /**
         * 規則失敗。
         *
         * @property diagnostic 說明。
         * @property failure 規則丟出的失敗。換算結果不合法時為 null。
         */
        data class RuleFailed(val diagnostic: String, val failure: Throwable?) : Attempt
    }

    /** 規則換算參數的結果。 */
    private sealed interface Resolved {
        /**
         * 接受，換算結果合法。
         *
         * @property resolution 換算結果。
         */
        data class Accepted(val resolution: ForcedRoundEndResolution.Accepted) : Resolved

        /**
         * 不結束本局。
         *
         * @property attempt 拒絕或規則失敗。
         */
        data class Refused(val attempt: Attempt) : Resolved
    }

    /**
     * 轉成對外的結果。
     *
     * @receiver 交易內的決定。
     * @return 結果。
     */
    private fun Attempt.toResult(): ForcedRoundEndResult = when (this) {
        is Attempt.Ended -> ForcedRoundEndResult.Ended
        is Attempt.Rejected -> ForcedRoundEndResult.Rejected(diagnostic)
        is Attempt.RuleFailed -> ForcedRoundEndResult.RuleFailed(diagnostic, failure)
    }

    private companion object {
        /** 讀取之後場地換了一場、一局或重新載入。 */
        const val SUPERSEDED = "The round changed before it could be ended"
    }
}

/**
 * 判斷現在能否強制結束本局。只在穩定的摸打階段接受：
 *
 * - 整場未結束、本局未結束也還沒有結算摘要、沒有待完成流程、沒有開著的規則選擇。
 * - 階段是等待摸牌、等待動作或等待打牌；兩種反應階段拒絕。
 * - 規則在摸牌後或下一次摸牌前不會開選擇視窗（視窗由另一筆寫入開，兩筆寫入之間不能結束本局）。
 *
 * @param game 要結束的對局。
 * @param opensWindow 規則在這個時間點會不會開規則選擇視窗。
 * @return 拒絕的說明。可以強制結束時為 null。
 */
internal fun forcedRoundEndRejection(game: Game, opensWindow: (RuleDecisionTiming) -> Boolean): String? = when {
    game.isMatchOver -> "The match has already ended"
    game.roundCompletion != null || game.tableState.turnPhase is TurnPhase.RoundOver -> "This round has already ended"
    game.pendingTransition != null -> "A transition is already pending"
    game.pendingRuleDecision != null -> "A rule decision is open"
    game.tableState.turnPhase !in STABLE_TURN_PHASES -> "Other players are deciding whether to respond to the last action"
    opensWindow(continuationTiming(game.tableState)) -> "A rule decision is about to open"
    else -> null
}

/** 可以強制結束本局的階段。 */
private val STABLE_TURN_PHASES: Set<TurnPhase> = setOf(TurnPhase.AwaitingDraw, TurnPhase.AwaitingAction, TurnPhase.AwaitingDiscard)
