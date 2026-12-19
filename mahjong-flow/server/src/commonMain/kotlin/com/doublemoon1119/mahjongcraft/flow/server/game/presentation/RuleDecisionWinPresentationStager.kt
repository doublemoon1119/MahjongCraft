package com.doublemoon1119.mahjongcraft.flow.server.game.presentation

import com.doublemoon1119.mahjongcraft.flow.common.game.history.HistoryEventDraft
import com.doublemoon1119.mahjongcraft.flow.common.game.history.HistoryFact
import com.doublemoon1119.mahjongcraft.flow.common.game.model.ResolvedRoundOutcome
import com.doublemoon1119.mahjongcraft.flow.common.game.model.RoundOutcomePresentationClassification
import com.doublemoon1119.mahjongcraft.flow.common.game.model.WinCelebrationRequest
import com.doublemoon1119.mahjongcraft.flow.common.game.model.WinCelebrationWinner
import com.doublemoon1119.mahjongcraft.flow.common.game.model.WinSettlementPresentationRequest
import com.doublemoon1119.mahjongcraft.flow.common.game.model.internal.SettledWinPresentation
import com.doublemoon1119.mahjongcraft.flow.server.api.extension.v0.RuleDecisionWin
import com.doublemoon1119.mahjongcraft.flow.server.game.conclusion.RoundConclusionCredential
import com.doublemoon1119.mahjongcraft.flow.server.game.history.winSettlementHistoryDetails
import com.doublemoon1119.mahjongcraft.logic.module.MahjongRuleModule
import com.doublemoon1119.mahjongcraft.logic.table.RoundCompletionClassification
import com.doublemoon1119.mahjongcraft.logic.table.RoundTransitionContext
import com.doublemoon1119.mahjongcraft.logic.table.TableState
import kotlin.uuid.Uuid

/**
 * 將規則選擇步驟直接成立的和牌交給共用胡牌演出與結算呈現。
 *
 * 只準備呈現資料。權威的和牌結果已由規則選擇流程寫入對局狀態。規則詳情在交易內解析一次，牌譜與畫面共用。
 *
 * @property handoff 同一次命令內交給結束本局流程的胡牌呈現。
 * @property detailResolverRegistry 規則提供的結算詳情解析器。
 */
class RuleDecisionWinPresentationStager(
    private val handoff: WinPresentationHandoff,
    private val detailResolverRegistry: WinSettlementDetailResolverRegistry,
) {
    /**
     * 建立共用結算與胡牌演出，交給結束本局那筆寫入登記的收尾流程取用，見 [WinPresentationHandoff.stage]。
     *
     * @param credential 結束本局那筆寫入的憑據。
     * @param currentState 結算後的權威桌況。
     * @param win 規則選擇步驟直接成立的和牌。
     * @param settlement 交易內以 [settlement] 建立的結算呈現。
     */
    suspend fun stage(
        credential: RoundConclusionCredential,
        currentState: TableState,
        win: RuleDecisionWin,
        settlement: WinSettlementPresentationRequest,
    ) {
        val outcome = win.outcome
        handoff.stage(
            credential = credential,
            presentation = SettledWinPresentation(
                winnerPlayerIds = outcome.winnerPlayerIds,
                celebration = WinCelebrationRequest(
                    winningTileId = outcome.winningTileId,
                    isTsumo = outcome.responsiblePlayerIds.isEmpty(),
                    revealsWinnerHands = outcome.revealsWinnerHands,
                    winners = outcome.winnerPlayerIds.map { winnerId ->
                        WinCelebrationWinner(
                            seatIndex = currentState.players.indexOfFirst { it.id == winnerId },
                            cueIds = win.celebrationCueIds[winnerId].orEmpty(),
                        )
                    },
                ),
                settlement = settlement,
                fromRuleDecision = true,
            ),
        )
    }

    /**
     * 建立這次和牌的歷史紀錄，寫法與自摸、榮和相同：贏家的結算詳情，以及規則要求攤牌時的立牌順序與和牌張。
     * 不攤牌的和牌不記錄手牌。
     *
     * @param win 規則選擇步驟直接成立的和牌。
     * @param settlement 交易內以 [settlement] 建立的結算呈現，與畫面共用。
     * @return 和牌的歷史事件草稿。
     */
    fun historyDraft(
        win: RuleDecisionWin,
        settlement: WinSettlementPresentationRequest,
    ): HistoryEventDraft {
        val outcome = win.outcome
        val details = winSettlementHistoryDetails(settlement).map { details ->
            details.copy(hand = details.hand?.takeIf { outcome.revealsWinnerHands }?.copy(winningTileId = outcome.winningTileId))
        }
        return HistoryEventDraft(
            actorPlayerId = null,
            fact = HistoryFact.WinSettled(
                outcomeId = outcome.outcomeId,
                winDetails = details,
                responsiblePlayerIds = outcome.responsiblePlayerIds.toList(),
                winningTileId = outcome.winningTileId,
                paymentReasonsByPlayerId = settlement.paymentReasonsByPlayerId,
            ),
            extensionDataUnavailable = settlement.detailsUnavailable,
        )
    }

    /**
     * 建立這次和牌的共用結算呈現。在權威交易內呼叫一次，結果交給 [historyDraft] 與 [stage] 共用。
     *
     * @param previousState 結算前的權威桌況。
     * @param currentState 結算後的權威桌況。
     * @param module 本局使用的規則模組。
     * @param aiPlayerIds 由 AI 操控的玩家。
     * @param win 規則選擇步驟直接成立的和牌。
     * @return 結算呈現。
     */
    fun settlement(
        previousState: TableState,
        currentState: TableState,
        module: MahjongRuleModule<*>,
        aiPlayerIds: Set<Uuid>,
        win: RuleDecisionWin,
    ): WinSettlementPresentationRequest {
        val outcome = win.outcome
        val transitionDirective = module.resolveRoundTransition(
            context = RoundTransitionContext(
                tableState = currentState,
                outcomeId = outcome.outcomeId,
                classification = RoundCompletionClassification.WIN,
                beneficiaryPlayerIds = outcome.winnerPlayerIds,
                responsiblePlayerIds = outcome.responsiblePlayerIds,
            ),
        )
        val resolvedOutcome = ResolvedRoundOutcome(
            id = outcome.outcomeId,
            settledTableState = currentState,
            beneficiaryPlayerIds = outcome.winnerPlayerIds,
            responsiblePlayerIds = outcome.responsiblePlayerIds,
            scoreDeltas = win.scoreDeltas,
            transitionDirective = transitionDirective,
            presentationClassification = RoundOutcomePresentationClassification.WIN_EQUIVALENT,
            extensionDetail = win.extensionDetail,
        )
        return WinSettlementPresentationRequestFactory.createSpecialOutcome(
            previousState = previousState,
            outcome = resolvedOutcome,
            module = module,
            aiPlayerIds = aiPlayerIds,
            detailResolverRegistry = detailResolverRegistry,
            revealsWinnerHands = outcome.revealsWinnerHands,
        )
    }
}
