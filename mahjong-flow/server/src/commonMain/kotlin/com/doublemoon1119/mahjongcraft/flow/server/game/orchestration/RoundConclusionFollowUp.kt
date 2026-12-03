package com.doublemoon1119.mahjongcraft.flow.server.game.orchestration

import com.doublemoon1119.mahjongcraft.flow.api.extension.WinPresentationRequest
import com.doublemoon1119.mahjongcraft.flow.common.error.internal.ExtensionFailurePolicy
import com.doublemoon1119.mahjongcraft.flow.common.game.model.ContinuingWinSettlementDetail
import com.doublemoon1119.mahjongcraft.flow.common.game.model.Game
import com.doublemoon1119.mahjongcraft.flow.common.game.model.GameError
import com.doublemoon1119.mahjongcraft.flow.common.game.model.PendingGameTransition
import com.doublemoon1119.mahjongcraft.flow.common.game.model.RuleDecisionTiming
import com.doublemoon1119.mahjongcraft.flow.common.game.model.WinRoundDirective
import com.doublemoon1119.mahjongcraft.flow.common.game.model.internal.GameAbortReasonIds
import com.doublemoon1119.mahjongcraft.flow.common.game.model.internal.concludedDrawOutcome
import com.doublemoon1119.mahjongcraft.flow.common.game.service.GamePresentationPublisher
import com.doublemoon1119.mahjongcraft.flow.common.result.Outcome
import com.doublemoon1119.mahjongcraft.flow.server.game.repository.GameRepository
import com.doublemoon1119.mahjongcraft.flow.server.game.service.CleanupStepRunner
import com.doublemoon1119.mahjongcraft.flow.server.game.service.ExhaustiveDrawSettlementPresentationService
import com.doublemoon1119.mahjongcraft.flow.server.game.service.GameFailureDiagnosticsReporter
import com.doublemoon1119.mahjongcraft.flow.server.game.service.WinPresentationHandoff
import com.doublemoon1119.mahjongcraft.flow.server.game.usecase.BeginRuleDecisionUseCase
import com.doublemoon1119.mahjongcraft.flow.server.game.usecase.ConcludeRoundUseCase
import com.doublemoon1119.mahjongcraft.flow.server.game.usecase.DeclareExhaustiveDrawUseCase
import com.doublemoon1119.mahjongcraft.flow.server.game.usecase.ResolvePostReactionRoundOutcomeUseCase
import com.doublemoon1119.mahjongcraft.flow.server.game.usecase.ResolveWinRoundContinuationUseCase
import com.doublemoon1119.mahjongcraft.flow.server.game.usecase.ScheduleRoundConclusionStepUseCase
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
 * - 恢復已排定的一般流局結算時（[settleExhaustiveDraw]）、本局已結束而待補結算摘要時（[concludeRound]），或已結算、
 *   待開啟本局結算後選擇時（[beginRoundEndDecision]）。
 *
 * 一般流局的每一步都只處理呼叫端讀到的同一局，對局已改變時不做任何事。
 *
 * 規則無法履行或後續流程出現契約矛盾時丟出 [RuleContractViolationException]，本類別不自行中止場次：
 *
 * - 命令後與恢復排定的一般流局結算：由協調器按這次操作開始時的場次中止。
 * - 無須玩家輸入的規則選擇收斂後：由協調器按這一步開始時的場次中止，再比較這一步是否有進展。
 * - 可隔離的失敗留下診斷後中止；取消與不可隔離的失敗原樣外傳；交易提交後才發生的嚴重錯誤仍由協調器的外層延後丟出。
 * - 例外：一般流局結算提交後發布結算呈現的可隔離失敗只留下診斷，照常接續，不中止場次。
 * - 開啟一般流局前後的規則選擇時規則違反契約，由用例以交易讀到的對局中止，這裡回報中止結果。
 *
 * 換局只持久化為待完成流程，實際換局由 [GameFlowCoordinator.resumePendingGameTransition] 收斂。
 *
 * @property gameRepository 權威對局數據倉庫。
 * @property moduleRegistry 麻將規則模組註冊中心。
 * @property declareExhaustiveDrawUseCase 一般流局結算用例。
 * @property resolvePostReactionRoundOutcomeUseCase 反應完成後解析規則專屬回合結果的用例。
 * @property resolveWinRoundContinuationUseCase 胡牌即時結算完成後，判定本局後續是否結束的用例。
 *   見 [ResolveWinRoundContinuationUseCase] KDoc。
 * @property beginRuleDecisionUseCase 在摸牌後與其他結束方式的本局結算後開啟規則選擇視窗。
 * @property scheduleRoundConclusionStepUseCase 排定一般流局結算與其後的換局，並開啟對應的規則選擇。
 * @property concludeRoundUseCase 接手本局已結束、待補結算摘要或判定續局的待完成流程。
 * @property exhaustiveDrawSettlementPresentationService 建立並發布流局結算呈現資料的服務。
 * @property winPresentationHandoff 胡牌 use case 建構好的呈現內容交接點，見 [WinPresentationHandoff]。
 * @property presentationPublisher 發布不依賴特定平台的呈現請求。
 * @property diagnostics 接收一般流局結算呈現發布時的可隔離失敗。
 * @property failurePolicy 判斷失敗能否隔離。
 */
class RoundConclusionFollowUp(
    private val gameRepository: GameRepository,
    private val moduleRegistry: MahjongModuleRegistry,
    private val declareExhaustiveDrawUseCase: DeclareExhaustiveDrawUseCase,
    private val resolvePostReactionRoundOutcomeUseCase: ResolvePostReactionRoundOutcomeUseCase,
    private val resolveWinRoundContinuationUseCase: ResolveWinRoundContinuationUseCase,
    private val beginRuleDecisionUseCase: BeginRuleDecisionUseCase,
    private val scheduleRoundConclusionStepUseCase: ScheduleRoundConclusionStepUseCase,
    private val concludeRoundUseCase: ConcludeRoundUseCase,
    private val exhaustiveDrawSettlementPresentationService: ExhaustiveDrawSettlementPresentationService,
    private val winPresentationHandoff: WinPresentationHandoff,
    private val presentationPublisher: GamePresentationPublisher,
    private val diagnostics: GameFailureDiagnosticsReporter,
    private val failurePolicy: ExtensionFailurePolicy,
) {
    /**
     * 命令因牌山摸完而失敗後的處理。
     *
     * - 先解析反應完成後的規則專屬結果。成立時發布它附帶的胡牌結算，再排定換局。
     * - 否則在一筆寫入中排定一般流局結算，並開啟結算前的規則選擇視窗。開啟時暫停，視窗關閉後由恢復流程結算。
     * - 沒有開啟視窗時接著進行一般流局結算。
     * - 排定之前取得本局結算呈現的預備，接著結算時持有到局末接續返回；排定的結算提交後，恢復流程看到呈現忙碌而不搶先結算。
     *
     * @param round 執行命令前讀到的對局，用來辨認同一局。
     * @param previousState 執行命令前的桌況，用於呈現差異。
     * @return 規則選擇違反契約而中止這一場時的錯誤，呼叫端以它取代命令結果。其餘情況為 null。
     * @throws RuleContractViolationException 規則專屬結果解析或一般流局結算失敗時。
     */
    internal suspend fun afterWallExhausted(round: Game, previousState: TableState): Outcome.Error<GameError>? {
        val gameId = round.id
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
            return null
        }
        // 排定的結算一旦提交，恢復流程就看得到；先取得結算呈現的預備，這次工作接著結算時不會被搶先。
        // 規則要在一般流局結算前請玩家選擇時先暫停並釋放預備；視窗關閉後由恢復流程結算。
        val reservation = presentationPublisher.reserveRoundConclusion(gameId)
        try {
            return when (val scheduled = scheduleRoundConclusionStepUseCase(round, ScheduleRoundConclusionStepUseCase.Step.ExhaustiveDrawSettlement)) {
                ScheduleRoundConclusionStepUseCase.Result.Scheduled -> settleReservedExhaustiveDraw(round, previousState) as? Outcome.Error
                ScheduleRoundConclusionStepUseCase.Result.Opened, ScheduleRoundConclusionStepUseCase.Result.NotApplicable -> null
                is ScheduleRoundConclusionStepUseCase.Result.Aborted -> Outcome.Error(GameError.MatchAborted(gameId, scheduled.reasonId))
            }
        } finally {
            reservation.release()
        }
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
     * - 只在 [previousState] 尚未結束、讀到的對局已是「本局已結束」且沒有待完成流程時處理。
     * - 讀到的對局已掛著待完成流程時，本局的結束已由排定的流程接手（例如恢復流程已完成排定的一般流局結算），這裡不處理。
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
        val current = gameRepository.getGame(gameId) ?: return
        if (current.pendingTransition != null) return
        val currentState = current.tableState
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
     * 恢復排定的一般流局結算：結算、發布結算呈現，再開啟本局結算後的規則選擇並排定換局。
     *
     * - 結算之前取得本局結算呈現的預備，持有到接續返回才釋放；結算提交後、呈現排入前，恢復流程看到呈現忙碌而不搶先接續。
     * - 結算與 [PendingGameTransition.BeginRoundEndDecision] 在同一筆寫入。結算提交後中斷或重新載入時，只要這個待完成流程
     *   仍在，恢復流程就從它接著換局，不會再結算一次。
     * - 結算呈現發布的可隔離失敗只交給 [diagnostics]，照常接續。
     *
     * @param round 決定結算時讀到的對局，用來辨認同一局。
     * @param previousState 結算前的桌況，用於呈現差異。
     * @return 成功。對局已不是待結算的同一局時不做任何事，同樣回傳成功。本局結算後的規則選擇違反契約而中止這一場時為
     *   [GameError.MatchAborted]。
     * @throws RuleContractViolationException 一般流局結算失敗時。
     */
    internal suspend fun settleExhaustiveDraw(round: Game, previousState: TableState): Outcome<Unit, GameError> {
        val reservation = presentationPublisher.reserveRoundConclusion(round.id)
        try {
            return settleReservedExhaustiveDraw(round, previousState)
        } finally {
            reservation.release()
        }
    }

    /**
     * 在呼叫端持有本局結算呈現的預備時結算排定的一般流局，見 [settleExhaustiveDraw]。
     *
     * @param round 決定結算時讀到的對局，用來辨認同一局。
     * @param previousState 結算前的桌況，用於呈現差異。
     * @return 同 [settleExhaustiveDraw]。
     * @throws RuleContractViolationException 一般流局結算失敗時。
     */
    private suspend fun settleReservedExhaustiveDraw(round: Game, previousState: TableState): Outcome<Unit, GameError> {
        val gameId = round.id
        val exhaustiveDraw = declareExhaustiveDrawUseCase(round)
        if (exhaustiveDraw is Outcome.Error) {
            if (exhaustiveDraw.error is GameError.GameNotFound) return Outcome.Success(Unit)
            throw RuleContractViolationException(
                reasonId = GameAbortReasonIds.MISSING_DRAW_SETTLEMENT,
                diagnostic = "Exhaustive draw settlement failed: ${exhaustiveDraw.error::class.simpleName}",
            )
        }
        exhaustiveDraw as Outcome.Success
        val settled = exhaustiveDraw.value.game
        val settlement = exhaustiveDraw.value.settlement
        val steps = CleanupStepRunner.create(venueId = gameId, reporter = diagnostics, failurePolicy = failurePolicy)
        steps.runSynchronously(EXHAUSTIVE_DRAW_PRESENTATION_STEP) {
            exhaustiveDrawSettlementPresentationService.publish(
                gameId = gameId,
                previousState = previousState,
                currentState = settled.tableState,
                module = moduleRegistry.getModule(previousState.config),
                aiPlayerIds = settled.aiPlayerIds,
                reason = settlement.reason,
                tenpaiPlayerIds = settlement.tenpaiPlayerIds.takeIf { settlement.stickPotCollectorPlayerIds.isEmpty() },
                revealedHands = settlement.revealedHands,
            )
        }
        steps.finish()
        val roundEnd = checkNotNull(settled.pendingTransition as? PendingGameTransition.BeginRoundEndDecision) {
            "Exhaustive draw settlement must schedule the round end decision"
        }
        return beginRoundEndDecision(settled, roundEnd)
    }

    /**
     * 恢復本局已結束、待補結算摘要的待完成流程：補上摘要或判定和牌後續局，不發布結算或和牌呈現。
     *
     * - 補上摘要時，接著以同一次結果帶回的實例開啟本局結算後的規則選擇並排定換局。
     * - 和牌後本局繼續時，續打的規則選擇已在同一筆寫入開啟，不再排定換局。
     * - 另一個接手的工作已完成同一步，或對局已改變時，不做任何事。
     *
     * @param round 讀到 [transition] 時的對局，用來辨認同一局。
     * @param transition 要接手的待完成流程。
     * @return 成功。對局已改變時不做任何事，同樣回傳成功。規則違反契約而中止這一場時為 [GameError.MatchAborted]。
     */
    internal suspend fun concludeRound(
        round: Game,
        transition: PendingGameTransition.ConcludeRound,
    ): Outcome<Unit, GameError> = when (val concluded = concludeRoundUseCase(round, transition)) {
        is ConcludeRoundUseCase.Result.Ended -> beginRoundEndDecision(concluded.game, concluded.roundEnd)
        is ConcludeRoundUseCase.Result.Continued, ConcludeRoundUseCase.Result.Stale -> Outcome.Success(Unit)
        is ConcludeRoundUseCase.Result.Aborted -> Outcome.Error(GameError.MatchAborted(round.id, concluded.reasonId))
    }

    /**
     * 接續已結算的本局：開啟本局結算後的規則選擇並排定換局，不重新發布結算呈現。
     *
     * @param round 讀到 [transition] 時的對局，用來辨認同一局。
     * @param transition 要接手的本局結算後待完成流程。對局已不再掛著這一次登記時不做任何事。
     * @return 成功。對局已改變時不做任何事，同樣回傳成功。規則選擇違反契約而中止這一場時為 [GameError.MatchAborted]。
     */
    internal suspend fun beginRoundEndDecision(
        round: Game,
        transition: PendingGameTransition.BeginRoundEndDecision,
    ): Outcome<Unit, GameError> = when (val scheduled = scheduleRoundConclusionStepUseCase(round, ScheduleRoundConclusionStepUseCase.Step.RoundChange(transition))) {
        is ScheduleRoundConclusionStepUseCase.Result.Aborted -> Outcome.Error(GameError.MatchAborted(round.id, scheduled.reasonId))
        else -> Outcome.Success(Unit)
    }

    /**
     * 持久化「待進入下一局」意圖後立即返回。真正的換局在呈現結束後，由定期巡檢經
     * [GameFlowCoordinator.resumePendingGameTransition] 收斂。正常遊玩與重新載入後的接續走相同的路徑。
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

    /** 收尾步驟名稱。 */
    private companion object {
        /** 一般流局結算後發布結算呈現的步驟。 */
        const val EXHAUSTIVE_DRAW_PRESENTATION_STEP = "exhaustive draw settlement presentation"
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
