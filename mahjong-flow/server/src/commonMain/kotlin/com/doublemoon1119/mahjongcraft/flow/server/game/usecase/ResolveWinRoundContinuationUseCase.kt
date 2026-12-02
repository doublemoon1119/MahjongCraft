package com.doublemoon1119.mahjongcraft.flow.server.game.usecase

import com.doublemoon1119.mahjongcraft.flow.common.game.history.HistoryEventDraft
import com.doublemoon1119.mahjongcraft.flow.common.game.history.HistoryFact
import com.doublemoon1119.mahjongcraft.flow.common.game.model.GameError
import com.doublemoon1119.mahjongcraft.flow.common.game.model.RuleDecisionTiming
import com.doublemoon1119.mahjongcraft.flow.common.game.model.RuleDecisionWinOutcome
import com.doublemoon1119.mahjongcraft.flow.common.game.model.WinRoundContinuationContext
import com.doublemoon1119.mahjongcraft.flow.common.game.model.WinRoundDirective
import com.doublemoon1119.mahjongcraft.flow.common.game.model.internal.BuiltInRoundOutcomeIds
import com.doublemoon1119.mahjongcraft.flow.common.game.model.internal.applyTo
import com.doublemoon1119.mahjongcraft.flow.common.result.Outcome
import com.doublemoon1119.mahjongcraft.flow.server.game.orchestration.RuleContractViolationException
import com.doublemoon1119.mahjongcraft.flow.server.game.orchestration.RuleDecisionResolverRegistry
import com.doublemoon1119.mahjongcraft.flow.server.game.orchestration.WinRoundContinuationResolution
import com.doublemoon1119.mahjongcraft.flow.server.game.orchestration.WinRoundContinuationResolverRegistry
import com.doublemoon1119.mahjongcraft.flow.server.game.repository.GameRepository
import com.doublemoon1119.mahjongcraft.flow.server.game.service.GameSnapshotSynchronizer
import com.doublemoon1119.mahjongcraft.logic.base.GameAction
import com.doublemoon1119.mahjongcraft.logic.module.MahjongModuleRegistry
import com.doublemoon1119.mahjongcraft.logic.table.RoundCompletionClassification
import com.doublemoon1119.mahjongcraft.logic.table.RoundCompletionSummary
import com.doublemoon1119.mahjongcraft.logic.table.RoundTransitionContext
import com.doublemoon1119.mahjongcraft.logic.table.TableState
import kotlin.uuid.Uuid

/**
 * 每次和牌即時結算後，以這次所有贏家及結算前後的桌況，判定並套用一次本局後續的權威決策。
 *
 * 只負責本局要不要繼續，不碰任何呈現：
 *
 * - [WinRoundDirective.EndRound]：保留桌況，寫入結算摘要與換局決策。
 * - [WinRoundDirective.ContinueRound]：在同一筆交易套用後續桌況；沒有待處理的規則選擇時，嘗試開啟
 *   [RuleDecisionTiming.WIN_CONTINUES] 的規則選擇。交易成功後同步快照。
 * - 兩個分支都清除規則選擇直接成立的和牌結果，並記錄後續判定。
 * - 呼叫端據此決定是否換局，以及這次和牌要用什麼方式呈現。
 *
 * @property gameRepository 權威對局數據倉庫。
 * @property moduleRegistry 麻將規則模組註冊中心，用於解析當前對局的規則模組。
 * @property resolution 胡牌後續的判定，例如擴充登記的 [WinRoundContinuationResolverRegistry]。
 * @property snapshotSynchronizer 對局快照同步服務。
 * @property ruleDecisionResolverRegistry 取得規則提供的選擇流程。
 */
class ResolveWinRoundContinuationUseCase(
    private val gameRepository: GameRepository,
    private val moduleRegistry: MahjongModuleRegistry,
    private val resolution: WinRoundContinuationResolution,
    private val snapshotSynchronizer: GameSnapshotSynchronizer,
    private val ruleDecisionResolverRegistry: RuleDecisionResolverRegistry,
) {
    /**
     * 原子判定並（若 [WinRoundDirective.ContinueRound]）套用本局後續決策。
     *
     * @param gameId 對局 Uuid。
     * @param previousTableState 這次和牌指令送出前的桌況，提供反應的來源玩家。
     * @param winnerPlayerIds 這次一起成立的所有贏家 Uuid。已有規則選擇直接成立的和牌結果時，必須與該結果的贏家相同。
     * @return 這次判定出的權威決策，找不到對局時為 [GameError]。
     * @throws RuleContractViolationException 規則在胡牌後需要玩家選擇但沒有時間設定時。
     */
    suspend operator fun invoke(
        gameId: Uuid,
        previousTableState: TableState,
        winnerPlayerIds: Set<Uuid>,
    ): Outcome<WinRoundDirective, GameError> {
        val result = gameRepository.updateGame(
            gameId = gameId,
            history = { previous, next, outcome ->
                if (previous == null || next == null || outcome !is Outcome.Success) {
                    emptyList()
                } else {
                    val resolved = HistoryEventDraft(
                        actorPlayerId = null,
                        fact = HistoryFact.WinContinuationResolved(
                            directive = outcome.value,
                        ),
                    )
                    val started = next.pendingRuleDecision?.takeIf { previous.pendingRuleDecision == null }?.let { decision ->
                        HistoryEventDraft(
                            actorPlayerId = null,
                            fact = HistoryFact.RuleDecisionStarted(decision.timing, decision.stepId, decision.stepIndex),
                        )
                    }
                    listOfNotNull(resolved, started)
                }
            },
        ) { game ->
            if (game == null) return@updateGame game to Outcome.Error(GameError.GameNotFound(gameId))
            val settledTableState = game.tableState
            val ruleDecisionWin = game.ruleDecisionWin
            check(ruleDecisionWin == null || ruleDecisionWin.winnerPlayerIds == winnerPlayerIds) {
                "Rule decision win winners must match the recorded winners"
            }
            val module = moduleRegistry.getModule(settledTableState.config)
            val context = buildContext(previousTableState, settledTableState, winnerPlayerIds, ruleDecisionWin)
            val directive = resolution.resolve(context, module)
            when (directive) {
                WinRoundDirective.EndRound -> {
                    val resolvedResponsiblePlayerIds = ruleDecisionWin?.responsiblePlayerIds
                        ?: (previousTableState.pendingReaction?.discarderId ?: previousTableState.pendingRobbingReaction?.declarerId)
                            ?.takeIf { id -> settledTableState.players.any { it.id == id } }
                            ?.let(::setOf)
                            .orEmpty()
                    val outcomeId = ruleDecisionWin?.outcomeId ?: if (resolvedResponsiblePlayerIds.isEmpty()) {
                        BuiltInRoundOutcomeIds.TSUMO
                    } else {
                        BuiltInRoundOutcomeIds.RON
                    }
                    val transitionDirective = module.resolveRoundTransition(
                        context = RoundTransitionContext(
                            tableState = settledTableState,
                            outcomeId = outcomeId,
                            classification = RoundCompletionClassification.WIN,
                            beneficiaryPlayerIds = winnerPlayerIds,
                            responsiblePlayerIds = resolvedResponsiblePlayerIds,
                        ),
                    )
                    game.copy(
                        roundCompletion = RoundCompletionSummary(
                            outcomeId = outcomeId,
                            classification = RoundCompletionClassification.WIN,
                            beneficiaryPlayerIds = winnerPlayerIds,
                            responsiblePlayerIds = resolvedResponsiblePlayerIds,
                            transitionDirective = transitionDirective,
                            settledScoresByPlayerId = settledTableState.players.associate { it.id to it.score },
                        ),
                        ruleDecisionWin = null,
                    ) to Outcome.Success(directive)
                }

                is WinRoundDirective.ContinueRound -> {
                    val continued = game.copy(tableState = directive.applyTo(settledTableState), ruleDecisionWin = null)
                    val withDecision = if (continued.pendingRuleDecision == null) {
                        RuleDecisionWindows.open(continued, RuleDecisionTiming.WIN_CONTINUES, module, ruleDecisionResolverRegistry).game
                    } else {
                        continued
                    }
                    withDecision to Outcome.Success(directive)
                }
            }
        }
        if (result is Outcome.Success && result.value is WinRoundDirective.ContinueRound) {
            snapshotSynchronizer.syncAll(gameId)
        }
        return result
    }

    /**
     * 從結算前後的桌況建立 [WinRoundContinuationContext]。
     *
     * - 有規則選擇直接成立的和牌結果時：和牌張取自該結果，反應來源玩家留空。
     * - 其餘情況：和牌張取桌況中第一位贏家最後一筆 [GameAction.Ron] 的牌，沒有時取該贏家最後摸入的牌；
     *   反應來源玩家取自 [previousTableState] 待處理的反應。
     *
     * @param previousTableState 胡牌指令送出前的桌況。
     * @param settledTableState 胡牌結算後的桌況。
     * @param winnerPlayerIds 本次胡牌的贏家識別碼集合。
     * @param ruleDecisionWin 規則選擇流程直接成立的和牌。一般自摸與榮和時為 null。
     * @return 提供給後續決策解析器的胡牌情境。
     */
    private fun buildContext(
        previousTableState: TableState,
        settledTableState: TableState,
        winnerPlayerIds: Set<Uuid>,
        ruleDecisionWin: RuleDecisionWinOutcome?,
    ): WinRoundContinuationContext {
        val anyWinner = settledTableState.players.first { it.id in winnerPlayerIds }
        val ronAction = anyWinner.actionHistory.lastOrNull { it is GameAction.Ron } as? GameAction.Ron
        val winningTileId = ruleDecisionWin?.winningTileId
            ?: ronAction?.tileId
            ?: checkNotNull(anyWinner.hand.lastDrawn?.id) { "Tsumo winner must still hold the winning tile as lastDrawn" }
        return WinRoundContinuationContext(
            previousTableState = previousTableState,
            settledTableState = settledTableState,
            winnerPlayerIds = winnerPlayerIds,
            ronDiscarderId = if (ruleDecisionWin == null) {
                previousTableState.pendingReaction?.discarderId ?: previousTableState.pendingRobbingReaction?.declarerId
            } else {
                null
            },
            winningTileId = winningTileId,
        )
    }
}
