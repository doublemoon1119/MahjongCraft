package com.doublemoon1119.mahjongcraft.flow.server.game.usecase

import com.doublemoon1119.mahjongcraft.flow.common.game.history.HistoryEventDraft
import com.doublemoon1119.mahjongcraft.flow.common.game.history.HistoryFact
import com.doublemoon1119.mahjongcraft.flow.common.game.history.HistoryWinDetails
import com.doublemoon1119.mahjongcraft.flow.common.game.model.GameError
import com.doublemoon1119.mahjongcraft.flow.common.game.model.ResolvedRoundOutcome
import com.doublemoon1119.mahjongcraft.flow.common.game.model.RoundOutcomePresentationClassification
import com.doublemoon1119.mahjongcraft.flow.common.game.model.WinSettlementPresentationRequest
import com.doublemoon1119.mahjongcraft.flow.common.game.model.internal.GameAbortReasonIds
import com.doublemoon1119.mahjongcraft.flow.common.result.Outcome
import com.doublemoon1119.mahjongcraft.flow.server.game.orchestration.PostReactionRoundOutcomeResolverRegistry
import com.doublemoon1119.mahjongcraft.flow.server.game.orchestration.RuleContractViolationException
import com.doublemoon1119.mahjongcraft.flow.server.game.repository.GameRepository
import com.doublemoon1119.mahjongcraft.flow.server.game.service.GameSnapshotSynchronizer
import com.doublemoon1119.mahjongcraft.flow.server.game.service.WinSettlementDetailResolverRegistry
import com.doublemoon1119.mahjongcraft.flow.server.game.service.WinSettlementPresentationRequestFactory
import com.doublemoon1119.mahjongcraft.logic.module.MahjongModuleRegistry
import com.doublemoon1119.mahjongcraft.logic.table.RoundCompletionClassification
import com.doublemoon1119.mahjongcraft.logic.table.RoundCompletionSummary
import com.doublemoon1119.mahjongcraft.logic.table.TableState
import kotlin.uuid.Uuid

/**
 * 在最後捨牌反應已完成、普通荒牌流局之前，判定並套用第一個成立的特殊 round outcome。
 *
 * @property gameRepository 權威對局狀態的交易來源。
 * @property moduleRegistry 目前對局規則模組的解析來源。
 * @property resolverRegistry 反應裁定後特殊結果的解析器。
 * @property snapshotSynchronizer 已提交結果的快照同步服務。
 * @property winSettlementDetailResolverRegistry 胡牌等價特殊結果的公開詳情解析器。
 */
class ResolvePostReactionRoundOutcomeUseCase(
    private val gameRepository: GameRepository,
    private val moduleRegistry: MahjongModuleRegistry,
    private val resolverRegistry: PostReactionRoundOutcomeResolverRegistry,
    private val snapshotSynchronizer: GameSnapshotSynchronizer,
    private val winSettlementDetailResolverRegistry: WinSettlementDetailResolverRegistry,
) {
    /**
     * 原子判定並寫回特殊結果。沒有 resolver 成立時成功回傳 `null`，呼叫端應繼續普通流局。
     *
     * 胡牌等價結果的結算呈現在交易內建立一次，規則詳情只解析一次，牌譜與畫面共用。
     *
     * @param gameId 欲推進的對局識別碼。
     * @return 已套用的特殊結果、無成立結果或對局不存在錯誤。
     * @throws RuleContractViolationException 特殊結果宣告的分數變化與套用前後的分數不符，包含分數溢位。
     */
    suspend operator fun invoke(gameId: Uuid): Outcome<Result?, GameError> {
        val result = gameRepository.updateGame(
            gameId = gameId,
            history = { previous, next, outcome ->
                val resolved = (outcome as? Outcome.Success)?.value
                if (previous == null || next == null || resolved == null) {
                    emptyList()
                } else {
                    val settlement = resolved.winSettlement
                    listOf(
                        element = HistoryEventDraft(
                            actorPlayerId = null,
                            fact = HistoryFact.RuleEffectResolved(
                                reasonId = resolved.outcome.id,
                                roundCompletion = next.roundCompletion,
                                winDetails = settlement?.winners?.map { winner -> HistoryWinDetails(winner.playerId, winner.detailFields) }.orEmpty(),
                            ),
                            extensionDataUnavailable = settlement?.detailsUnavailable == true,
                        ),
                    )
                }
            },
        ) { game ->
            if (game == null) return@updateGame game to Outcome.Error(GameError.GameNotFound(gameId))
            val state = game.tableState
            val module = moduleRegistry.getModule(state.config)
            val resolved = resolverRegistry.resolve(state, module)
                ?: return@updateGame game to Outcome.Success(null)
            require(resolved.settledTableState.id == state.id) { "Resolved outcome must preserve the table id" }
            requireConsistentScores(state, resolved)
            val winSettlement = if (resolved.presentationClassification == RoundOutcomePresentationClassification.WIN_EQUIVALENT) {
                WinSettlementPresentationRequestFactory.createSpecialOutcome(
                    previousState = state,
                    outcome = resolved,
                    module = module,
                    aiPlayerIds = game.aiPlayerIds,
                    detailResolverRegistry = winSettlementDetailResolverRegistry,
                    revealsWinnerHands = true,
                )
            } else {
                null
            }
            game.copy(
                tableState = resolved.settledTableState,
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
                ),
            ) to Outcome.Success(Result(resolved, winSettlement))
        }
        if (result is Outcome.Success && result.value != null) snapshotSynchronizer.syncAll(gameId)
        return result
    }

    /**
     * 確認特殊結果宣告的分數變化與套用前後的分數一致。以 [Long] 計算，分數溢位時前後差額不會與宣告相符。
     *
     * @param state 套用前的桌況。
     * @param resolved 規則算出的特殊結果。
     * @throws RuleContractViolationException 任一玩家的分數變化與宣告不符時。
     */
    private fun requireConsistentScores(state: TableState, resolved: ResolvedRoundOutcome) {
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

    /**
     * 已套用的特殊結果。
     *
     * @property outcome 規則判定的特殊回合結果。
     * @property winSettlement 胡牌等價結果的結算呈現，與牌譜共用同一次詳情解析。其他結果為 null。
     */
    data class Result(
        val outcome: ResolvedRoundOutcome,
        val winSettlement: WinSettlementPresentationRequest?,
    )
}
