package com.doublemoon1119.mahjongcraft.flow.server.game.round

import com.doublemoon1119.mahjongcraft.flow.common.error.platform.ExtensionFailurePolicy
import com.doublemoon1119.mahjongcraft.flow.common.game.history.HistoryEventDraft
import com.doublemoon1119.mahjongcraft.flow.common.game.model.Game
import com.doublemoon1119.mahjongcraft.flow.common.game.model.GameError
import com.doublemoon1119.mahjongcraft.flow.common.game.model.PendingGameTransition
import com.doublemoon1119.mahjongcraft.flow.common.game.model.platform.GameAbortReasonIds
import com.doublemoon1119.mahjongcraft.flow.common.result.Outcome
import com.doublemoon1119.mahjongcraft.flow.server.api.extension.v0.RuleContractViolationException
import com.doublemoon1119.mahjongcraft.flow.server.api.settlement.v0.ScoreChanges
import com.doublemoon1119.mahjongcraft.flow.server.api.settlement.v0.SettlementExtrasResolver
import com.doublemoon1119.mahjongcraft.flow.server.game.abort.GameAbortHandler
import com.doublemoon1119.mahjongcraft.flow.server.game.abort.abortIfCurrent
import com.doublemoon1119.mahjongcraft.flow.server.game.accounting.RoundAccountingRecording
import com.doublemoon1119.mahjongcraft.flow.server.game.declaration.DeclareTsumoUseCase
import com.doublemoon1119.mahjongcraft.flow.server.game.history.acceptedActionHistoryDraft
import com.doublemoon1119.mahjongcraft.flow.server.game.repository.GameRepository
import com.doublemoon1119.mahjongcraft.flow.server.game.repository.RuleFailureLedger
import com.doublemoon1119.mahjongcraft.flow.server.game.rulecall.contractCall
import com.doublemoon1119.mahjongcraft.flow.server.game.step.isSameRoundAs
import com.doublemoon1119.mahjongcraft.flow.server.game.step.revealHandsOf
import com.doublemoon1119.mahjongcraft.flow.server.game.turn.DrawTileUseCase
import com.doublemoon1119.mahjongcraft.logic.base.GameAction
import com.doublemoon1119.mahjongcraft.logic.module.ExhaustiveDrawSettlementResult
import com.doublemoon1119.mahjongcraft.logic.module.MahjongRuleModule
import com.doublemoon1119.mahjongcraft.logic.module.SettlementExtrasOccasion
import com.doublemoon1119.mahjongcraft.logic.registry.MahjongModuleRegistry
import com.doublemoon1119.mahjongcraft.logic.table.RoundCompletionSummary
import com.doublemoon1119.mahjongcraft.logic.table.RoundConclusion
import com.doublemoon1119.mahjongcraft.logic.table.RoundTransitionContext
import com.doublemoon1119.mahjongcraft.logic.table.RoundTransitionDirective
import com.doublemoon1119.mahjongcraft.logic.table.TableState
import com.doublemoon1119.mahjongcraft.logic.table.TurnPhase
import com.doublemoon1119.mahjongcraft.logic.table.wallExhaustionClassification

/**
 * 宣告一般流局（牌山摸盡）的實例化用例。
 *
 * 處理牌山摸盡觸發的一般流局結算，例如聽牌／不聽罰符。途中流局（例如九種九牌、四風連打）共用同一套機制。
 *
 * - 由系統觸發，沒有 `playerId` 參數。一般流局不是玩家主動發起的操作，理由與 [AdvanceRoundUseCase] 相同。
 * - 只消費排定的 [PendingGameTransition.SettleExhaustiveDraw]。由誰、在什麼時機排定由伺服器流程編排決定，例如
 *   [DrawTileUseCase] 回傳 [GameError.WallExhausted] 後排定。
 * - 聽牌判定與不聽罰符拆分等規則相關的計算交給 [MahjongRuleModule.declareExhaustiveDraw]。
 *   這裡不轉型成任何規則專屬的具體型別，理由與 [DeclareTsumoUseCase] 相同。
 * - 只把 [GameAction.ExhaustiveDraw] 記錄進聽牌玩家的 `actionHistory`，不聽的玩家不記錄。
 *   後續事件與呈現流程以此保留這次流局的玩家狀態。
 * - 連莊與否明確寫入局結束摘要的 [RoundTransitionDirective]，不從動作紀錄反向推定。
 * - 結算的同一筆寫入以 [PendingGameTransition.BeginRoundEndDecision] 取代排定的結算，實例編號取這筆寫入提交後的決策修訂。
 *   結算提交後中斷時，恢復流程能接著開啟本局結算後的規則選擇並換局，不會再結算一次。
 *
 * @property gameRepository 權威對局數據倉庫。
 * @property moduleRegistry 麻將規則模組註冊中心，用於解析當前對局的規則模組。
 * @property abortGameHandler 規則違反契約時，以交易讀到的對局版本為條件中止它。
 * @property failurePolicy 判斷規則計算丟出的失敗能否當成規則違反契約處理。
 */
class DeclareExhaustiveDrawUseCase(
    private val gameRepository: GameRepository,
    private val moduleRegistry: MahjongModuleRegistry,
    private val abortGameHandler: GameAbortHandler,
    private val failurePolicy: ExtensionFailurePolicy,
) {
    /**
     * 執行一般流局宣告邏輯。
     *
     * 只結算與 [round] 同一局、掛著 [PendingGameTransition.SettleExhaustiveDraw]、沒有開著選擇視窗且本局尚未結束的對局，
     * 其餘情況不呼叫規則也不改變對局。不要求牌山已空，排定者可以提前結束本局。
     *
     * 規則違反契約時（規則沒有產生結算、計算丟出可隔離的失敗，或登記拒絕）不寫入，只在權威對局的版本仍是交易讀到的版本時中止這一場。
     *
     * 結算的寫入被採用時，以採用後的對局、結算交易讀到的桌況與規則結果向 [presentation] 取得排入呈現的動作，在交易鎖釋放後、
     * 這個用例返回之前執行；呼叫端在寫入之後被取消也照常排入。
     *
     * @param round 決定結算時讀到的對局，只用它的場地、場次、局序與開局世代辨認同一局。
     * @param loadGeneration 讀到 [round] 時權威狀態的載入代數。交易讀到的狀態已是另一次載入時不處理，讀檔後重現的相同局面也被拒。
     * @param presentation 依採用的結算建立排入呈現的動作。必須同步、只建立動作，不讀權威狀態、不呼叫規則模組。不排入時回傳 null。
     * @return 執行結果，成功時帶出第一次結算後的對局、結算前的桌況與規則結果。對局不存在、已不是待結算的同一局，或規則違反契約時
     *   讀到的對局已被取代時為 [GameError.GameNotFound]。規則違反契約而中止這一場時為 [GameError.MatchAborted]。
     */
    suspend operator fun invoke(
        round: Game,
        loadGeneration: Long,
        presentation: (DeclaredExhaustiveDraw) -> (() -> Unit)? = { null },
    ): Outcome<DeclaredExhaustiveDraw, GameError> {
        val gameId = round.id
        // 以原子方式讀取桌況、計算流局結算並寫回
        val ruleFailures = RuleFailureLedger.open()
        val outcome = try {
            ruleFailures.track {
                settle(round, loadGeneration, presentation)
            }
        } catch (violation: RuleContractViolationException) {
            val evidence = ruleFailures.claim(violation, gameId) ?: throw violation
            return if (abortGameHandler.abortIfCurrent(evidence, violation.reasonId, violation)) {
                Outcome.Error(GameError.MatchAborted(gameId, violation.reasonId))
            } else {
                Outcome.Error(GameError.GameNotFound(gameId))
            }
        }

        if (outcome is Outcome.Error) return outcome
        val result = (outcome as Outcome.Success).value

        return Outcome.Success(
            value = DeclaredExhaustiveDraw(
                game = result.game,
                previousState = result.previousState,
                settlement = result.settlement,
            ),
        )
    }

    /**
     * 在一筆寫入中結算排定的一般流局。
     *
     * @param round 決定結算時讀到的對局。
     * @param loadGeneration 見 [invoke]。
     * @param presentation 見 [invoke]。
     * @return 結算結果，或不可結算時的錯誤。
     * @throws RuleContractViolationException 規則違反契約時。
     */
    private suspend fun settle(
        round: Game,
        loadGeneration: Long,
        presentation: (DeclaredExhaustiveDraw) -> (() -> Unit)?,
    ): Outcome<ExhaustiveDrawResult, GameError> {
        val gameId = round.id
        return gameRepository.updateGame(
            gameId = gameId,
            history = { before, after, result ->
                if (result is Outcome.Success && before != null && after != null) {
                    listOf(
                        element = acceptedActionHistoryDraft(
                            actorPlayerId = null,
                            action = GameAction.ExhaustiveDraw(result.value.settlement.reason),
                            before = before.tableState,
                            after = after.tableState,
                        ),
                    ) + after.roundCompletion?.let(RoundAccountingRecording::totalHistoryDrafts).orEmpty()
                } else {
                    emptyList<HistoryEventDraft>()
                }
            },
            afterReleased = { adopted, result ->
                if (adopted != null && result is Outcome.Success) {
                    presentation(DeclaredExhaustiveDraw(adopted, result.value.previousState, result.value.settlement))
                } else {
                    null
                }
            },
        ) { game ->
            val state = game?.tableState
            val scheduled = game != null &&
                gameRepository.loadGeneration() == loadGeneration &&
                game.isSameRoundAs(round) &&
                game.pendingTransition == PendingGameTransition.SettleExhaustiveDraw &&
                game.pendingRuleDecision == null &&
                state?.turnPhase !is TurnPhase.RoundOver
            when {
                game == null || state == null || !scheduled -> game to Outcome.Error(GameError.GameNotFound(gameId))
                else -> failurePolicy.contractCall(GameAbortReasonIds.RULE_EXECUTION_FAILED, { "Exhaustive draw settlement failed" }) {
                    val module = moduleRegistry.getModule(state.config)

                    // 規則已提供一般流局能力卻無法產生結算，代表規則契約失效，不能把它當成零分流局繼續。
                    val settlement = module.declareExhaustiveDraw(state)
                        ?: throw RuleContractViolationException(
                            reasonId = GameAbortReasonIds.MISSING_DRAW_SETTLEMENT,
                            diagnostic = "Rule module ${module.id} did not provide an exhaustive draw settlement",
                        )

                    // 這次流局有玩家該收下場上供託時，候選者從莊家起算排列，歸屬交給規則決定。
                    val extras = settlement.stickPotCollectorPlayerIds.takeIf { it.isNotEmpty() }?.let { collectorIds ->
                        SettlementExtrasResolver.resolve(
                            state = state,
                            module = module,
                            occasion = SettlementExtrasOccasion.EXHAUSTIVE_DRAW,
                            candidatePlayerIds = state.playersInTurnOrderFrom(state.dealerPlayerId, collectorIds),
                        )
                    }
                    val scores = ScoreChanges.apply(
                        ruleId = module.id,
                        players = state.players,
                        settlement.scoreDeltas,
                        extras?.scoreDeltas.orEmpty(),
                    )

                    val updatedPlayers = scores.players.map { withScore ->
                        if (withScore.id in settlement.tenpaiPlayerIds) {
                            withScore.recordAction(GameAction.ExhaustiveDraw(settlement.reason))
                        } else {
                            withScore
                        }
                    }
                    val newState = state.copy(
                        players = updatedPlayers,
                        components = extras?.components ?: state.components,
                        revealedHandSettlements = settlement.revealedHands,
                        turnPhase = TurnPhase.RoundOver(RoundConclusion.ExhaustiveDraw(settlement.reason, settlement.tenpaiPlayerIds.toSet())),
                    ).revealHandsOf(settlement.revealedHands.map { it.playerId })

                    val transitionDirective = module.resolveRoundTransition(
                        context = RoundTransitionContext(
                            tableState = newState,
                            outcomeId = settlement.reason.id,
                            classification = newState.wallExhaustionClassification,
                            beneficiaryPlayerIds = settlement.tenpaiPlayerIds,
                            responsiblePlayerIds = emptySet(),
                            exhaustiveDrawReason = settlement.reason,
                        ),
                    )
                    val drawLines = (settlement.paymentReasonsByPlayerId.keys + extras?.paymentReasons.orEmpty().keys).associateWith { playerId ->
                        settlement.paymentReasonsByPlayerId[playerId].orEmpty() + extras?.paymentReasons?.get(playerId).orEmpty()
                    }
                    val settled = game.copy(
                        tableState = newState,
                        // 排定的結算在同一筆寫入中換成局末接續，重複接續也不會再結算一次。
                        pendingTransition = PendingGameTransition.BeginRoundEndDecision(instance = game.nextDecisionRevision()),
                        roundCompletion = RoundCompletionSummary(
                            outcomeId = settlement.reason.id,
                            classification = newState.wallExhaustionClassification,
                            beneficiaryPlayerIds = settlement.tenpaiPlayerIds,
                            transitionDirective = transitionDirective,
                            settledScoresByPlayerId = newState.players.associate { it.id to it.score },
                            nextComboCountOverride = null,
                            settlementStatusIdsByPlayerId = settlement.statusIdsByPlayerId,
                            paymentReasonsByPlayerId = settlement.paymentReasonsByPlayerId,
                            roundTotal = RoundAccountingRecording.totalAfterRoundEnd(
                                game = game.copy(tableState = newState),
                                lines = drawLines,
                                reasonIds = module.settlementPaymentReasonIds,
                                scoresBeforeEnd = state.players.associate { it.id to it.score },
                            ),
                        ),
                    )
                    settled to Outcome.Success(ExhaustiveDrawResult(settled, state, settlement))
                }
            }
        }
    }

    /**
     * 寫入區塊內部使用的中繼結果，讓第一次計算出的 [settlement] 能跟著 [game] 一起帶出
     * 寫入的作用域，供後續同步與呈現使用。不能在外層重新呼叫規則模組計算。
     *
     * @property game 流局結算後寫入的對局。
     * @property previousState 結算交易讀到的桌況。
     * @property settlement 實際成立的流局結算與公開手牌資訊。
     */
    private data class ExhaustiveDrawResult(
        val game: Game,
        val previousState: TableState,
        val settlement: ExhaustiveDrawSettlementResult,
    )
}
