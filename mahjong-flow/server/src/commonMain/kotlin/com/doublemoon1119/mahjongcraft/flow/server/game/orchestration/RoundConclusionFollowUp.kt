package com.doublemoon1119.mahjongcraft.flow.server.game.orchestration

import com.doublemoon1119.mahjongcraft.flow.api.extension.WinPresentationRequest
import com.doublemoon1119.mahjongcraft.flow.common.game.model.ContinuingWinSettlementDetail
import com.doublemoon1119.mahjongcraft.flow.common.game.model.GameError
import com.doublemoon1119.mahjongcraft.flow.common.game.model.PendingGameTransition
import com.doublemoon1119.mahjongcraft.flow.common.game.model.RuleDecisionTiming
import com.doublemoon1119.mahjongcraft.flow.common.game.model.WinRoundDirective
import com.doublemoon1119.mahjongcraft.flow.common.game.model.internal.GameAbortReasonIds
import com.doublemoon1119.mahjongcraft.flow.common.game.model.internal.concludedDrawOutcome
import com.doublemoon1119.mahjongcraft.flow.common.game.service.GamePresentationPublisher
import com.doublemoon1119.mahjongcraft.flow.common.result.Outcome
import com.doublemoon1119.mahjongcraft.flow.server.game.repository.GameRepository
import com.doublemoon1119.mahjongcraft.flow.server.game.service.ExhaustiveDrawSettlementPresentationService
import com.doublemoon1119.mahjongcraft.flow.server.game.service.WinPresentationHandoff
import com.doublemoon1119.mahjongcraft.flow.server.game.usecase.BeginRuleDecisionUseCase
import com.doublemoon1119.mahjongcraft.flow.server.game.usecase.DeclareExhaustiveDrawUseCase
import com.doublemoon1119.mahjongcraft.flow.server.game.usecase.ResolvePostReactionRoundOutcomeUseCase
import com.doublemoon1119.mahjongcraft.flow.server.game.usecase.ResolveWinRoundContinuationUseCase
import com.doublemoon1119.mahjongcraft.logic.base.ExhaustiveDrawReason
import com.doublemoon1119.mahjongcraft.logic.module.MahjongModuleRegistry
import com.doublemoon1119.mahjongcraft.logic.table.RoundCompletionSummary
import com.doublemoon1119.mahjongcraft.logic.table.RoundConclusion
import com.doublemoon1119.mahjongcraft.logic.table.RoundTransitionContext
import com.doublemoon1119.mahjongcraft.logic.table.TableState
import com.doublemoon1119.mahjongcraft.logic.table.TurnPhase
import kotlin.uuid.Uuid

/**
 * 本局結束時的後續處理：流局結算、胡牌後判斷本局是否繼續、發布結算呈現，以及排定換局。
 *
 * 由 [GameFlowCoordinator] 在以下時機呼叫：
 *
 * - 命令執行後：命令因牌山摸完而失敗（[afterWallExhausted]），或命令成功（[afterCommandSucceeded]）。
 * - 無須玩家輸入的規則選擇收斂後（[followUpOnRoundConclusion]）。
 * - 恢復已排定的一般流局結算時（[settleExhaustiveDraw]）。
 *
 * 規則無法履行或後續流程出現契約矛盾時丟出 [RuleContractViolationException]，本類別不自行中止場次：
 *
 * - 命令後與恢復排定的一般流局結算：由協調器按這次操作開始時的場次中止。
 * - 無須玩家輸入的規則選擇收斂後：由協調器按這一步開始時的場次中止，再比較這一步是否有進展。
 * - 可隔離的失敗留下診斷後中止；取消與不可隔離的失敗原樣外傳；交易提交後才發生的嚴重錯誤仍由協調器的外層延後丟出。
 *
 * 換局只持久化為待完成流程，實際換局由 [GameFlowCoordinator.resumePendingGameTransition] 收斂。
 *
 * @property gameRepository 權威對局數據倉庫。
 * @property moduleRegistry 麻將規則模組註冊中心。
 * @property declareExhaustiveDrawUseCase 一般流局結算用例。
 * @property resolvePostReactionRoundOutcomeUseCase 反應完成後解析規則專屬回合結果的用例。
 * @property resolveWinRoundContinuationUseCase 胡牌即時結算完成後，判定本局後續是否結束的用例。
 *   見 [ResolveWinRoundContinuationUseCase] KDoc。
 * @property beginRuleDecisionUseCase 在摸牌後、一般流局結算前與本局結算後開啟規則選擇視窗。
 * @property exhaustiveDrawSettlementPresentationService 建立並發布流局結算呈現資料的服務。
 * @property winPresentationHandoff 胡牌 use case 建構好的呈現內容交接點，見 [WinPresentationHandoff]。
 * @property presentationPublisher 發布不依賴特定平台的呈現請求。
 */
class RoundConclusionFollowUp(
    private val gameRepository: GameRepository,
    private val moduleRegistry: MahjongModuleRegistry,
    private val declareExhaustiveDrawUseCase: DeclareExhaustiveDrawUseCase,
    private val resolvePostReactionRoundOutcomeUseCase: ResolvePostReactionRoundOutcomeUseCase,
    private val resolveWinRoundContinuationUseCase: ResolveWinRoundContinuationUseCase,
    private val beginRuleDecisionUseCase: BeginRuleDecisionUseCase,
    private val exhaustiveDrawSettlementPresentationService: ExhaustiveDrawSettlementPresentationService,
    private val winPresentationHandoff: WinPresentationHandoff,
    private val presentationPublisher: GamePresentationPublisher,
) {
    /**
     * 命令因牌山摸完而失敗後的處理。
     *
     * - 先解析反應完成後的規則專屬結果。成立時發布它附帶的胡牌結算，再排定換局。
     * - 否則開啟一般流局結算前的規則選擇視窗。開啟時暫停，視窗關閉後由排定的流程結算。
     * - 沒有開啟視窗時立即進行一般流局結算。
     *
     * @param gameId 對局識別碼。
     * @param previousState 執行命令前的桌況，用於呈現差異。
     * @throws RuleContractViolationException 規則專屬結果解析或一般流局結算失敗時。
     */
    internal suspend fun afterWallExhausted(gameId: Uuid, previousState: TableState) {
        val specialOutcome = resolvePostReactionRoundOutcomeUseCase(gameId)
        if (specialOutcome is Outcome.Error) {
            throw RuleContractViolationException(
                reasonId = GameAbortReasonIds.MISSING_DRAW_SETTLEMENT,
                diagnostic = "Special outcome resolution failed after wall exhaustion: ${specialOutcome.error::class.simpleName}",
            )
        }
        if (specialOutcome is Outcome.Success && specialOutcome.value != null) {
            requireNotNull(specialOutcome.value).winSettlement?.let { settlement ->
                presentationPublisher.publishWinSettlement(gameId = gameId, request = settlement)
            }
            chainAdvanceRound(gameId)
            return
        }
        // 規則要在一般流局結算前請玩家選擇時先暫停；視窗關閉後由排定的流程結算。
        val opened = beginRuleDecisionUseCase(gameId, RuleDecisionTiming.BEFORE_EXHAUSTIVE_DRAW)
        if ((opened as? Outcome.Success)?.value != true) settleExhaustiveDraw(gameId, previousState)
    }

    /**
     * 命令成功後的處理：開啟摸牌後的規則選擇視窗；沒有開啟時，若這次命令結束了本局，接續 [followUpOnRoundConclusion]。
     *
     * @param gameId 對局識別碼。
     * @param previousState 執行命令前的桌況。
     */
    internal suspend fun afterCommandSucceeded(gameId: Uuid, previousState: TableState) {
        val opened = beginRuleDecisionUseCase(gameId, RuleDecisionTiming.DRAW_FOLLOW_UP)
        if ((opened as? Outcome.Success)?.value == true) return
        followUpOnRoundConclusion(
            gameId = gameId,
            previousState = previousState,
        )
    }

    /**
     * 若權威桌況從 [previousState] 之後進入「本局已結束」階段，依結束方式銜接後續流程。
     *
     * - 只在階段從其他階段變成「本局已結束」時處理，因此同一次結束不會重複銜接。
     * - 流局：補上權威摘要、發布結算呈現，再排定換局。
     * - 胡牌：先取走胡牌呈現交接內容，再詢問 [resolveWinRoundContinuationUseCase]，之後才發布胡牌呈現。
     *   取得 [WinRoundDirective.EndRound] 或沒有指示（未註冊 resolver 的規則）時排定換局。
     * - 胡牌後繼續本局（[WinRoundDirective.ContinueRound]）：桌況變化（含把階段設回回合中的階段）已由該用例原子套用，
     *   這裡只發布標示本局繼續的胡牌呈現，不排定換局。
     *
     * @param gameId 對局識別碼。
     * @param previousState 執行命令或收斂規則選擇前的桌況。
     * @throws RuleContractViolationException 胡牌續局判定失敗，或流局摘要無法建立時。
     */
    internal suspend fun followUpOnRoundConclusion(
        gameId: Uuid,
        previousState: TableState,
    ) {
        if (previousState.turnPhase is TurnPhase.RoundOver) return
        val currentState = gameRepository.getTableState(gameId) ?: return
        val conclusion = (currentState.turnPhase as? TurnPhase.RoundOver)?.conclusion ?: return

        val drawReason = when (conclusion) {
            is RoundConclusion.ExhaustiveDraw -> conclusion.reason
            is RoundConclusion.AbortiveDraw -> conclusion.reason
            is RoundConclusion.Win -> null
        }
        if (drawReason != null) {
            ensureRecordedDrawCompletion(gameId, currentState)
            publishConcludedDraw(gameId, previousState, currentState, drawReason)
            chainAdvanceRound(gameId)
            return
        }

        val newWinnerPlayerIds = (conclusion as RoundConclusion.Win).winnerPlayerIds

        // 無論後續判定成不成功都先取走交接內容，避免失敗時殘留到下一次胡牌；贏家不符的殘留值會被
        // WinPresentationHandoff.take 自行丟棄並回傳 null。
        val presentation = winPresentationHandoff.take(gameId, newWinnerPlayerIds)
        val result = resolveWinRoundContinuationUseCase(gameId, previousState, newWinnerPlayerIds)
        if (result is Outcome.Error) {
            throw RuleContractViolationException(
                reasonId = GameAbortReasonIds.INVALID_PROGRESSION,
                diagnostic = "Win continuation failed: ${result.error::class.simpleName}",
            )
        }
        val directive = (result as? Outcome.Success)?.value

        if (presentation != null) {
            val continuing = directive as? WinRoundDirective.ContinueRound
            // 「結算提供多少資訊」由 settlementDetail 決定；「是否暫停其他玩家」由 roundContinues 與平台
            // 決定（見 WinPresentationRequest KDoc），兩者互不牽連。
            val detail = continuing?.settlementDetail ?: ContinuingWinSettlementDetail.WINNER_DETAILS
            presentationPublisher.publishWinPresentation(
                gameId = gameId,
                request = WinPresentationRequest(
                    winnerPlayerIds = presentation.winnerPlayerIds,
                    // 胡牌呈現在任何模式下都完整提供（見 ContinuingWinSettlementDetail KDoc）；模式
                    // 只決定結算提供的資訊範圍。
                    celebration = presentation.celebration,
                    settlement = presentation.settlement.copy(
                        includesWinnerDetails = detail == ContinuingWinSettlementDetail.WINNER_DETAILS,
                    ),
                    roundContinues = continuing != null,
                ),
            )
        }

        if (directive == null || directive is WinRoundDirective.EndRound) {
            chainAdvanceRound(gameId)
        }
    }

    /**
     * 進行一般流局結算、發布結算呈現，再排定換局。
     *
     * @param gameId 對局識別碼。
     * @param previousState 結算前的桌況，用於呈現差異。
     * @return 結算成功時為成功。
     * @throws RuleContractViolationException 一般流局結算失敗時。
     */
    internal suspend fun settleExhaustiveDraw(gameId: Uuid, previousState: TableState): Outcome<Unit, GameError> {
        val exhaustiveDraw = declareExhaustiveDrawUseCase(gameId)
        if (exhaustiveDraw is Outcome.Error) {
            throw RuleContractViolationException(
                reasonId = GameAbortReasonIds.MISSING_DRAW_SETTLEMENT,
                diagnostic = "Exhaustive draw settlement failed: ${exhaustiveDraw.error::class.simpleName}",
            )
        }
        exhaustiveDraw as Outcome.Success
        val currentState = exhaustiveDraw.value.tableState
        val module = moduleRegistry.getModule(previousState.config)
        val settlement = exhaustiveDraw.value.settlement
        exhaustiveDrawSettlementPresentationService.publish(
            gameId = gameId,
            previousState = previousState,
            currentState = currentState,
            module = module,
            aiPlayerIds = gameRepository.getGame(gameId)?.aiPlayerIds.orEmpty(),
            reason = settlement.reason,
            tenpaiPlayerIds = settlement.tenpaiPlayerIds.takeIf { settlement.stickPotCollectorPlayerIds.isEmpty() },
            revealedHands = settlement.revealedHands,
        )
        chainAdvanceRound(gameId)
        return Outcome.Success(Unit)
    }

    /**
     * 持久化「待進入下一局」意圖後立即返回。真正的換局由平台心跳在呈現結束後透過
     * [GameFlowCoordinator.resumePendingGameTransition] 收斂。正常遊玩與 server 重啟恢復走完全相同的路徑。
     *
     * @param gameId 欲排定下一局的對局識別碼。
     */
    private suspend fun chainAdvanceRound(gameId: Uuid) {
        // 排定換局與開啟本局結算後的規則選擇在同一筆寫入，視窗關閉後才換局。
        beginRuleDecisionUseCase(gameId, RuleDecisionTiming.ROUND_END, PendingGameTransition.AdvanceRound)
    }

    /**
     * 為這次命令結束本局的流局建立統一回合結算呈現。
     *
     * @param gameId 對局識別碼。
     * @param previousState 執行命令前的桌況。
     * @param currentState 本局以流局結束的桌況。
     * @param reason 流局原因，取自「本局已結束」階段。
     */
    private suspend fun publishConcludedDraw(
        gameId: Uuid,
        previousState: TableState,
        currentState: TableState,
        reason: ExhaustiveDrawReason,
    ) {
        val module = moduleRegistry.getModule(currentState.config)
        exhaustiveDrawSettlementPresentationService.publish(
            gameId = gameId,
            previousState = previousState,
            currentState = currentState,
            module = module,
            aiPlayerIds = gameRepository.getGame(gameId)?.aiPlayerIds.orEmpty(),
            reason = reason,
            tenpaiPlayerIds = null,
            // 公開名單與等待牌都取自產生流局時保存的第一次 resolver 結果；呈現階段不能重算。
            revealedHands = currentState.revealedHandSettlements,
        )
    }

    /**
     * 為由反應 resolver 直接產生的途中流局補上權威摘要。正式流局 use case 已寫入摘要時不覆蓋。
     *
     * @param gameId 對局識別碼。
     * @param state 以流局結束本局的桌況。
     */
    private suspend fun ensureRecordedDrawCompletion(
        gameId: Uuid,
        state: TableState,
    ) {
        gameRepository.updateGame(gameId) { game ->
            if (game == null || game.roundCompletion != null) return@updateGame game to Unit
            val outcome = state.concludedDrawOutcome()
                ?: throw RuleContractViolationException(GameAbortReasonIds.INVALID_PROGRESSION, "The round did not conclude with a draw")
            val module = moduleRegistry.getModule(state.config)
            val directive = module.resolveRoundTransition(
                context = RoundTransitionContext(
                    tableState = state,
                    outcomeId = outcome.outcomeId,
                    classification = outcome.classification,
                    beneficiaryPlayerIds = outcome.beneficiaryPlayerIds,
                    responsiblePlayerIds = outcome.responsiblePlayerIds,
                    exhaustiveDrawReason = outcome.reason,
                ),
            )
            game.copy(
                roundCompletion = RoundCompletionSummary(
                    outcomeId = outcome.outcomeId,
                    classification = outcome.classification,
                    beneficiaryPlayerIds = outcome.beneficiaryPlayerIds,
                    responsiblePlayerIds = outcome.responsiblePlayerIds,
                    transitionDirective = directive,
                    settledScoresByPlayerId = state.players.associate { it.id to it.score },
                ),
            ) to Unit
        }
    }
}
