package com.doublemoon1119.mahjongcraft.flow.server.game.declaration

import com.doublemoon1119.mahjongcraft.flow.api.extension.v0.TableStep
import com.doublemoon1119.mahjongcraft.flow.api.extension.v0.TableStepEvent
import com.doublemoon1119.mahjongcraft.flow.common.game.history.HistoryEventDraft
import com.doublemoon1119.mahjongcraft.flow.common.game.history.HistoryFact
import com.doublemoon1119.mahjongcraft.flow.common.game.model.GameError
import com.doublemoon1119.mahjongcraft.flow.common.game.model.WinCelebrationRequest
import com.doublemoon1119.mahjongcraft.flow.common.game.model.WinCelebrationWinner
import com.doublemoon1119.mahjongcraft.flow.common.game.model.WinSettlementPresentationRequest
import com.doublemoon1119.mahjongcraft.flow.common.game.model.internal.SettledWinPresentation
import com.doublemoon1119.mahjongcraft.flow.common.game.model.platform.BuiltInRoundOutcomeIds
import com.doublemoon1119.mahjongcraft.flow.common.game.model.platform.GameAbortReasonIds
import com.doublemoon1119.mahjongcraft.flow.common.game.service.GamePresentationPublisher
import com.doublemoon1119.mahjongcraft.flow.common.game.service.WinCelebrationCueResolverRegistry
import com.doublemoon1119.mahjongcraft.flow.common.result.Outcome
import com.doublemoon1119.mahjongcraft.flow.server.api.extension.v0.RuleContractViolationException
import com.doublemoon1119.mahjongcraft.flow.server.api.extension.v0.isOwnTurnWindowOpenFor
import com.doublemoon1119.mahjongcraft.flow.server.api.settlement.v0.SettlementExtrasResolver
import com.doublemoon1119.mahjongcraft.flow.server.api.settlement.v0.WinSettlementScores
import com.doublemoon1119.mahjongcraft.flow.server.game.history.acceptedActionHistoryDraft
import com.doublemoon1119.mahjongcraft.flow.server.game.history.winSettlementHistoryDetails
import com.doublemoon1119.mahjongcraft.flow.server.game.history.winSettlementWinningTileId
import com.doublemoon1119.mahjongcraft.flow.server.game.presentation.WinPresentationHandoff
import com.doublemoon1119.mahjongcraft.flow.server.game.presentation.WinSettlementDetailResolverRegistry
import com.doublemoon1119.mahjongcraft.flow.server.game.presentation.WinSettlementPresentationRequestFactory
import com.doublemoon1119.mahjongcraft.flow.server.game.repository.GameRepository
import com.doublemoon1119.mahjongcraft.flow.server.game.repository.updateTableStateWithBasis
import com.doublemoon1119.mahjongcraft.flow.server.game.step.WallRevealDecisionApplier
import com.doublemoon1119.mahjongcraft.flow.server.game.step.publishAdoptedSteps
import com.doublemoon1119.mahjongcraft.logic.base.GameAction
import com.doublemoon1119.mahjongcraft.logic.judgment.LegalActionContext
import com.doublemoon1119.mahjongcraft.logic.module.MahjongRuleModule
import com.doublemoon1119.mahjongcraft.logic.module.SettlementExtrasOccasion
import com.doublemoon1119.mahjongcraft.logic.module.WinResolutionResult
import com.doublemoon1119.mahjongcraft.logic.registry.ComponentRegistry
import com.doublemoon1119.mahjongcraft.logic.registry.MahjongModuleRegistry
import com.doublemoon1119.mahjongcraft.logic.table.RoundConclusion
import com.doublemoon1119.mahjongcraft.logic.table.TableState
import com.doublemoon1119.mahjongcraft.logic.table.TurnPhase
import com.doublemoon1119.mahjongcraft.logic.table.WallRevealCheckpoint
import kotlin.uuid.Uuid

/**
 * 驗證並結算玩家宣告的自摸，同步結果及啟動胡牌呈現。
 *
 * 1. 依目前權威桌況檢查操作時機與自摸資格。自摸資格由規則的合法動作判定器決定。
 * 2. 由規則提供結算、供託歸屬及連莊加分。付款由 [MahjongRuleModule.declareTsumo] 提供。
 * 3. 寫入成功後發布自摸結果及呈現要求。
 *
 * - 已允許自摸卻無法取得結算時，回報規則契約錯誤，不把這次和牌當成零分結果。
 * - 本局結束後是否連莊、換莊或開新局，由後續流程處理。
 *
 * @property gameRepository 權威對局數據倉庫。
 * @property moduleRegistry 麻將規則模組註冊中心，用於解析當前對局的合法動作判定器與點數結算邏輯。
 * @property presentationPublisher 對局 in-process 呈現觸發器，用於觸發胡牌慶祝演出。
 * @property winPresentationHandoff 胡牌呈現 request 的交易後交接點。
 * @property winCelebrationCueResolverRegistry 胡牌慶祝 cue 解析器 registry。
 * @property winSettlementDetailResolverRegistry 胡牌詳情解析器 registry。
 * @property componentRegistry 正式組件定義與純效果來源。
 */
class DeclareTsumoUseCase(
    private val gameRepository: GameRepository,
    private val moduleRegistry: MahjongModuleRegistry,
    private val presentationPublisher: GamePresentationPublisher,
    private val winPresentationHandoff: WinPresentationHandoff,
    private val winCelebrationCueResolverRegistry: WinCelebrationCueResolverRegistry,
    private val winSettlementDetailResolverRegistry: WinSettlementDetailResolverRegistry,
    private val componentRegistry: ComponentRegistry,
) {
    /**
     * 執行自摸宣告邏輯。
     *
     * @param gameId 對局 Uuid。
     * @param playerId 發起自摸宣告的玩家 Uuid。
     * @return 宣告結果，成功時為 [Unit]，失敗時為 [GameError]。
     */
    suspend operator fun invoke(gameId: Uuid, playerId: Uuid): Outcome<Unit, GameError> {
        // 1. 以原子方式讀取桌況、驗證業務規則並寫回
        // AI 名單整場對局不變，先取出供結算呈現使用。
        val aiPlayerIds = gameRepository.getGame(gameId)?.aiPlayerIds.orEmpty()
        val (outcome, credential) = gameRepository.updateTableStateWithBasis(
            gameId = gameId,
            history = { before, after, result ->
                if (result is Outcome.Success && before != null && after != null) {
                    val settled = result.value
                    listOf(
                        acceptedActionHistoryDraft(
                            actorPlayerId = playerId,
                            action = GameAction.Tsumo,
                            before = before,
                            after = after,
                            affectedTileIds = listOfNotNull(before.players.first { it.id == playerId }.hand.lastDrawn?.id),
                        ),
                        HistoryEventDraft(
                            actorPlayerId = playerId,
                            fact = HistoryFact.WinSettled(
                                outcomeId = BuiltInRoundOutcomeIds.TSUMO,
                                winDetails = winSettlementHistoryDetails(settled.settlement),
                                winningTileId = winSettlementWinningTileId(settled.settlement),
                                paymentReasonsByPlayerId = settled.settlement.paymentReasonsByPlayerId,
                            ),
                            extensionDataUnavailable = settled.settlement.detailsUnavailable,
                        ),
                    )
                } else {
                    emptyList<HistoryEventDraft>()
                }
            },
            // 宣告自摸的呈現在採用時排入；胡牌演出要等規則決定本局是否結束，見下方暫存。
            afterReleased = presentationPublisher.publishAdoptedSteps(gameId) { value ->
                listOf(TableStep(value.tableState, listOf(TableStepEvent.ActionDeclared(playerId, GameAction.Tsumo))))
            },
            concludedWinSettlement = { it.settlement },
        ) { state, _ ->
            when {
                state == null -> state to Outcome.Error(GameError.GameNotFound(gameId))
                state.players.none { it.id == playerId } ->
                    state to Outcome.Error(GameError.PlayerNotInGame(playerId, gameId))
                state.currentPlayer.id != playerId ->
                    state to Outcome.Error(GameError.NotPlayersTurn(playerId, gameId))
                !state.isOwnTurnWindowOpenFor(playerId) || state.currentPlayer.hand.lastDrawn == null ->
                    state to Outcome.Error(GameError.IllegalAction(playerId, gameId, GameAction.Tsumo))
                else -> {
                    val winningTile = state.currentPlayer.hand.lastDrawn
                        ?: return@updateTableStateWithBasis state to Outcome.Error(GameError.IllegalAction(playerId, gameId, GameAction.Tsumo))

                    val module = moduleRegistry.getModule(state.config)

                    val legalActions = module.createLegalActionValidator().getLegalActions(
                        context = LegalActionContext.ownTurn(state, playerId),
                    )
                    if (legalActions.none { it is GameAction.Tsumo }) {
                        return@updateTableStateWithBasis state to Outcome.Error(GameError.IllegalAction(playerId, gameId, GameAction.Tsumo))
                    }

                    val revealResult = WallRevealDecisionApplier.apply(
                        tableState = state,
                        checkpoint = WallRevealCheckpoint.WIN_CONFIRMED,
                        module = module,
                        actorPlayerId = playerId,
                        sourceAction = GameAction.Tsumo,
                        componentRegistry = componentRegistry,
                    )
                    if (revealResult is WallRevealDecisionApplier.Result.Rejected) {
                        return@updateTableStateWithBasis state to Outcome.Error(
                            error = GameError.UnsupportedAction(gameId, playerId, revealResult.reasonId),
                        )
                    }
                    revealResult as WallRevealDecisionApplier.Result.Applied
                    val stateForSettlement = revealResult.tableState

                    // 已驗證的和牌卻缺少結算是規則矛盾，不能改當一般非法請求或零分和牌。
                    val tsumoResult = module.declareTsumo(stateForSettlement, stateForSettlement.currentPlayer)
                        ?: throw RuleContractViolationException(
                            reasonId = GameAbortReasonIds.MISSING_WIN_SETTLEMENT,
                            diagnostic = "Rule ${module.id} offered tsumo but returned no settlement for $playerId",
                        )

                    // 場上供託與連莊點數的歸屬交給規則決定；自摸時唯一的候選者是和牌者。
                    val extras = SettlementExtrasResolver.resolve(
                        state = stateForSettlement,
                        module = module,
                        occasion = SettlementExtrasOccasion.WIN,
                        candidatePlayerIds = listOf(playerId),
                        resolutions = mapOf(playerId to tsumoResult),
                    )
                    val scores = WinSettlementScores.resolve(
                        ruleId = module.id,
                        players = stateForSettlement.players,
                        settlements = mapOf(playerId to tsumoResult.settlement),
                        extraDeltas = extras.scoreDeltas,
                    )
                    val updatedPlayers = stateForSettlement.players.map { p ->
                        val scored = scores[p.id]?.let { p.copy(score = it) } ?: p
                        if (p.id == playerId) scored.recordAction(GameAction.Tsumo) else scored
                    }
                    val newState = stateForSettlement.copy(
                        players = updatedPlayers,
                        components = extras.components,
                        turnPhase = TurnPhase.RoundOver(RoundConclusion.Win(setOf(playerId))),
                    )

                    val settlement = WinSettlementPresentationRequestFactory.create(
                        previousState = stateForSettlement,
                        currentState = newState,
                        module = module,
                        aiPlayerIds = aiPlayerIds,
                        outcomeId = BuiltInRoundOutcomeIds.TSUMO,
                        isTsumo = true,
                        winningTileId = winningTile.id,
                        responsiblePlayerId = null,
                        resolutions = mapOf(playerId to tsumoResult),
                        extraPaymentReasons = extras.paymentReasons,
                        detailResolverRegistry = winSettlementDetailResolverRegistry,
                    )

                    newState to Outcome.Success(
                        value = TsumoResult(
                            tableState = newState,
                            resolution = tsumoResult,
                            ruleModuleId = module.id,
                            settlement = settlement,
                        ),
                    )
                }
            }
        }

        if (outcome is Outcome.Error) return outcome
        val result = (outcome as Outcome.Success).value
        val newState = result.tableState

        // 建構胡牌演出內容並寫進交接槽——手牌不受這個 use case 影響（只改分數與 actionHistory），
        // 贏家的 lastDrawn 此時仍是自摸那張牌。刻意不直接發布：本局是否就此結束，要等接續本局收尾的流程詢問過規則才知道。
        // 只交給這筆寫入登記的那一次收尾；沒有登記範圍時（例如直接呼叫）不暫存。
        val winnerSeatIndex = newState.players.indexOfFirst { it.id == playerId }
        newState.players[winnerSeatIndex].hand.lastDrawn?.let { winningTile ->
            val presentation = SettledWinPresentation(
                winnerPlayerIds = setOf(playerId),
                celebration = WinCelebrationRequest(
                    winningTileId = winningTile.id,
                    isTsumo = true,
                    revealsWinnerHands = true,
                    winners = listOf(
                        element = WinCelebrationWinner(
                            seatIndex = winnerSeatIndex,
                            cueIds = winCelebrationCueResolverRegistry.resolve(result.ruleModuleId, result.handValueResult),
                        ),
                    ),
                ),
                settlement = result.settlement,
            )
            credential?.let { winPresentationHandoff.stage(it, presentation) }
        }

        return Outcome.Success(Unit)
    }

    /**
     * 將原子更新內取得的算役結果帶到呈現發布階段。
     *
     * @property tableState 自摸結算後的權威桌況。
     * @property resolution 自摸宣告產生的完整算役結果。
     * @property ruleModuleId 執行自摸結算的規則模組識別碼。
     * @property settlement 同一交易建立的胡牌呈現詳情。
     */
    private data class TsumoResult(
        val tableState: TableState,
        val resolution: WinResolutionResult,
        val ruleModuleId: String,
        val settlement: WinSettlementPresentationRequest,
    ) {
        val handValueResult get() = resolution.handValueResult
    }
}
