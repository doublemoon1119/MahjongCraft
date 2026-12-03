package com.doublemoon1119.mahjongcraft.flow.server.game.orchestration

import com.doublemoon1119.mahjongcraft.flow.api.extension.WinPresentationRequest
import com.doublemoon1119.mahjongcraft.flow.common.error.internal.ExtensionFailurePolicy
import com.doublemoon1119.mahjongcraft.flow.common.game.model.ContinuingWinSettlementDetail
import com.doublemoon1119.mahjongcraft.flow.common.game.model.Game
import com.doublemoon1119.mahjongcraft.flow.common.game.model.GameCommand
import com.doublemoon1119.mahjongcraft.flow.common.game.model.GameError
import com.doublemoon1119.mahjongcraft.flow.common.game.model.PendingGameTransition
import com.doublemoon1119.mahjongcraft.flow.common.game.model.RuleDecisionTiming
import com.doublemoon1119.mahjongcraft.flow.common.game.model.WinRoundDirective
import com.doublemoon1119.mahjongcraft.flow.common.game.model.internal.GameAbortReasonIds
import com.doublemoon1119.mahjongcraft.flow.common.game.model.internal.concludedDrawOutcome
import com.doublemoon1119.mahjongcraft.flow.common.game.service.GamePresentationBusyGate
import com.doublemoon1119.mahjongcraft.flow.common.game.service.GamePresentationPublisher
import com.doublemoon1119.mahjongcraft.flow.common.result.Outcome
import com.doublemoon1119.mahjongcraft.flow.server.game.repository.ExpectedGameResult
import com.doublemoon1119.mahjongcraft.flow.server.game.repository.ExpectedGameWrittenTwiceException
import com.doublemoon1119.mahjongcraft.flow.server.game.repository.GameRepository
import com.doublemoon1119.mahjongcraft.flow.server.game.service.ExhaustiveDrawSettlementPresentationService
import com.doublemoon1119.mahjongcraft.flow.server.game.service.GameAbortHandler
import com.doublemoon1119.mahjongcraft.flow.server.game.service.GameDecisionAvailabilityService
import com.doublemoon1119.mahjongcraft.flow.server.game.service.WinPresentationHandoff
import com.doublemoon1119.mahjongcraft.flow.server.game.usecase.AdvanceAutomaticRuleDecisionUseCase
import com.doublemoon1119.mahjongcraft.flow.server.game.usecase.AdvanceRoundUseCase
import com.doublemoon1119.mahjongcraft.flow.server.game.usecase.BeginRuleDecisionUseCase
import com.doublemoon1119.mahjongcraft.flow.server.game.usecase.DeclareExhaustiveDrawUseCase
import com.doublemoon1119.mahjongcraft.flow.server.game.usecase.ResolvePostReactionRoundOutcomeUseCase
import com.doublemoon1119.mahjongcraft.flow.server.game.usecase.ResolveWinRoundContinuationUseCase
import com.doublemoon1119.mahjongcraft.flow.server.game.usecase.ReturnToRoomUseCase
import com.doublemoon1119.mahjongcraft.flow.server.state.deferringCommitFailures
import com.doublemoon1119.mahjongcraft.logic.base.ExhaustiveDrawReason
import com.doublemoon1119.mahjongcraft.logic.module.MahjongModuleRegistry
import com.doublemoon1119.mahjongcraft.logic.table.RoundCompletionSummary
import com.doublemoon1119.mahjongcraft.logic.table.RoundConclusion
import com.doublemoon1119.mahjongcraft.logic.table.RoundTransitionContext
import com.doublemoon1119.mahjongcraft.logic.table.TableState
import com.doublemoon1119.mahjongcraft.logic.table.TurnPhase
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.sync.Mutex
import kotlin.uuid.Uuid

/**
 * 在 [GameActionRouter] 之上，自動銜接系統觸發 use case（[DeclareExhaustiveDrawUseCase]、[AdvanceRoundUseCase]）的呼叫時機。
 * 呼叫端只需要送出玩家的 [GameCommand]，不需要自己判斷本局是否已經結束、該推進到下一局。
 *
 * 外部整合層應該呼叫這裡，不直接呼叫 [GameActionRouter]。後者只做單純分派，不含這裡的自動銜接邏輯。
 *
 * 銜接時機：
 * 1. **最終反應後 outcome／一般流局**：任一命令的結果為 [GameError.WallExhausted] 時，先呼叫
 *    [resolvePostReactionRoundOutcomeUseCase]。沒有 extension outcome 成立才呼叫 [declareExhaustiveDrawUseCase]。
 * 2. **連莊/過莊**：任何造成本局結束的操作完成後，先將 [PendingGameTransition.AdvanceRound]
 *    寫入權威狀態。待呈現結束後，再由 [resumePendingGameTransition] 呼叫 [advanceRoundUseCase]。
 *    任一命令成功後，統一從權威桌況的 `actionHistory` 判斷是否已留下胡牌或流局記錄，不依命令型別
 *    猜測規則結果，因此第三方 extension command 也能沿用相同收斂流程。
 *
 * 失敗處理：
 *
 * - 正常命令拒絕保留原本結果。
 * - 規則提供的能力無法履行，或後續流程出現契約矛盾時，中止該場並留下診斷，不以重試、跳過或虛構結算掩蓋失敗。
 *
 * 自動操作：
 *
 * - [driveAutomatedPlayers] 透過 [aiTurnDriver] 等驅動自動操作。輪到自己、或有資格回應且尚未回應的 AI 玩家依序自動行動，
 *   直到沒有任何 AI 需要行動。AI 背後沒有真人送出命令，這一步讓 AI 玩家能在牌局裡自動出手。
 * - 它只供 [AutomatedAdvanceManager] 使用，確保同一局同一時間只有一個推進。
 * - 其他呼叫端分派命令後向管理器請求推進。
 *
 * @property gameActionRouter 玩家發起命令的路由入口。
 * @property gameRepository 權威對局數據倉庫，用於判斷是否需要銜接。
 * @property moduleRegistry 麻將規則模組註冊中心。
 * @property declareExhaustiveDrawUseCase 一般流局結算用例。
 * @property resolvePostReactionRoundOutcomeUseCase 反應完成後解析規則專屬回合結果的用例。
 * @property resolveWinRoundContinuationUseCase 胡牌即時結算完成後，判定本局後續是否結束的用例。
 *   見 [ResolveWinRoundContinuationUseCase] KDoc。
 * @property advanceRoundUseCase 連莊/過莊/開下一局用例。
 * @property returnToRoomUseCase 對局結束後把場地轉回房間用例。[advanceRoundUseCase] 判定對局結束時
 *   會先持久化 [PendingGameTransition.ReturnToRoom]，再於同一次待完成流程收斂中呼叫此用例。
 * @property aiTurnDriver 擷取下一個該行動的 AI 玩家需要的資料，並據此決定命令。
 * @property forcedAutoPlayDriver 找出下一個必須由伺服器固定操作的真人玩家與命令。
 * @property automaticDecisionDriver 找出下一個由真人玩家本局自動設定立即執行的命令。
 * @property decisionAvailabilityService 在呈現忙碌時暫停玩家決策，閒置時恢復或調整計時並立即同步。
 * @property exhaustiveDrawSettlementPresentationService 建立並發布流局結算呈現資料的服務。
 * @property winPresentationHandoff 胡牌 use case 建構好的呈現內容交接點，見 [WinPresentationHandoff]。
 * @property presentationPublisher 發布不依賴特定平台的呈現請求。
 * @property presentationBusyGate 查詢平台是否仍在呈現需要等待的內容。[driveAutomatedPlayers] 與
 *   [resumePendingGameTransition] 都會在推進權威流程前檢查，忙碌時直接返回並留待後續心跳重試。
 *   實作由平台層提供，理由見 [GamePresentationBusyGate] KDoc。
 * @property abortGameUseCase 無法安全繼續時中止原場次並還原房間。
 * @property automaticCommandResolver 從同一份權威桌況取得安全代打命令。
 * @property failurePolicy 判斷流程中擴充失敗是否能隔離。取消與致命錯誤原樣外傳。
 * @property ruleDecisionAiDriver 選出下一位由伺服器代為提交規則選擇的參與者，並決定提交內容。
 * @property advanceAutomaticRuleDecisionUseCase 收斂無須玩家輸入的規則選擇步驟。
 * @property beginRuleDecisionUseCase 在一般流局結算前與本局結算後開啟規則選擇視窗。
 */
class GameFlowCoordinator(
    private val gameActionRouter: GameActionRouter,
    private val gameRepository: GameRepository,
    private val moduleRegistry: MahjongModuleRegistry,
    private val declareExhaustiveDrawUseCase: DeclareExhaustiveDrawUseCase,
    private val resolvePostReactionRoundOutcomeUseCase: ResolvePostReactionRoundOutcomeUseCase,
    private val resolveWinRoundContinuationUseCase: ResolveWinRoundContinuationUseCase,
    private val advanceRoundUseCase: AdvanceRoundUseCase,
    private val returnToRoomUseCase: ReturnToRoomUseCase,
    private val aiTurnDriver: AiTurnDriver,
    private val forcedAutoPlayDriver: ForcedAutoPlayDriver,
    private val automaticDecisionDriver: AutomaticDecisionDriver? = null,
    private val decisionAvailabilityService: GameDecisionAvailabilityService,
    private val exhaustiveDrawSettlementPresentationService: ExhaustiveDrawSettlementPresentationService,
    private val winPresentationHandoff: WinPresentationHandoff,
    private val presentationPublisher: GamePresentationPublisher,
    private val presentationBusyGate: GamePresentationBusyGate,
    private val abortGameUseCase: GameAbortHandler,
    private val automaticCommandResolver: AutomaticGameCommandResolver,
    private val failurePolicy: ExtensionFailurePolicy,
    private val ruleDecisionAiDriver: RuleDecisionAiDriver,
    private val advanceAutomaticRuleDecisionUseCase: AdvanceAutomaticRuleDecisionUseCase,
    private val beginRuleDecisionUseCase: BeginRuleDecisionUseCase,
) {
    /** 避免玩家命令與恢復心跳同時重複執行同一個待完成流程。 */
    private val pendingTransitionMutex = Mutex()

    /**
     * 分派 [command] 並自動銜接對應的系統觸發 use case，**不會**接著驅動自動連鎖：呼叫端分派後須向
     * [AutomatedAdvanceManager] 請求推進，AI／強制自動操作玩家才會接著行動。被拒絕的手動命令（例如強制自動操作中的玩家）
     * 視為完全沒發生過，呼叫端可自行決定是否仍要請求推進。
     *
     * 已進入強制自動操作（[Game.forcedAutoPlayPlayerIds]）的玩家一律拒絕。自動操作透過
     * [submitAutomatedDecision] 提交，不經過此真人請求入口。
     *
     * @param gameId 對局 Uuid。
     * @param playerId 發起操作的玩家 Uuid。
     * @param command 欲執行的操作。
     * @param initiatedByPlayer 玩家自己送出時為 true，成功後記成玩家這一局主動操作過，見 [Game.roundActivity]。平台代替玩家送出的
     * 機械動作，例如伺服器替真人自動摸牌，傳 false，不算玩家主動操作。
     * @return 命令結果。規則契約錯誤導致中止時，回傳 [GameError.MatchAborted]。
     * @throws Throwable 交易提交之後通知接收者時發生的不可隔離錯誤。命令的收尾（快照同步、結算呈現交接與局間銜接）
     *   完成後才丟出，見 [deferringCommitFailures]。
     */
    suspend fun dispatch(
        gameId: Uuid,
        playerId: Uuid,
        command: GameCommand,
        initiatedByPlayer: Boolean = true,
    ): Outcome<Unit, GameError> = deferringCommitFailures { dispatchCommand(gameId, playerId, command, initiatedByPlayer) }

    /**
     * [dispatch] 的本體。交易提交後才發生的嚴重錯誤由 [dispatch] 在收尾完成後丟出。
     *
     * @param gameId 對局 Uuid。
     * @param playerId 發起操作的玩家 Uuid。
     * @param command 欲執行的操作。
     * @param initiatedByPlayer 玩家自己送出時為 true。
     * @return 命令結果。
     */
    private suspend fun dispatchCommand(
        gameId: Uuid,
        playerId: Uuid,
        command: GameCommand,
        initiatedByPlayer: Boolean,
    ): Outcome<Unit, GameError> {
        val game = gameRepository.getGame(gameId)
            ?: return Outcome.Error(GameError.GameNotFound(gameId))
        if (!decisionAvailabilityService.reconcile(gameId)) {
            return Outcome.Error(GameError.UnsupportedAction(gameId, playerId, PRESENTATION_BUSY_REASON_ID))
        }
        if (playerId in game.forcedAutoPlayPlayerIds) {
            return Outcome.Error(GameError.ForcedAutoPlayActive(playerId, gameId))
        }
        val result = dispatchAndReconcile(gameId, playerId, command)
        if (result is Outcome.Success && initiatedByPlayer) recordRoundActivity(gameId, playerId, game.tableState.roundSerial, timedOut = false)
        return result
    }

    /**
     * 依序驅動強制自動操作、真人自動設定與 AI，直到目前沒有任何自動決策需要執行。
     *
     * - 每次迭代前後比較權威狀態，沒有可執行操作或進展時便停止。
     * - 本次推進只屬於原場次，同一場地已開新場時不繼續操作。
     * - 超過 [MAX_ITERATIONS] 仍未收斂時中止原場次並記錄診斷。
     * - 開局、逾時與定期檢查都經 [AutomatedAdvanceManager] 呼叫，沒有真人送出命令時仍能推進。
     * - 強制自動操作只鎖住逾時當下那一次決策。命令成功後才解除 [Game.forcedAutoPlayPlayerIds] 的標記，
     *   並校正下一次決策計時。失敗時不提前把操作權交還給玩家。
     * - 每次迭代開始前都用 [presentationBusyGate] 確認目前沒有需要等待的呈現。
     *   連莊／過莊可能在迴圈中途觸發新一局的開局呈現（[advanceRoundUseCase] 銜接呼叫）。
     *   逐次檢查讓迴圈在呈現開始後停下，不在開局呈現結束前驅動新莊家的自動摸牌，等下次心跳或玩家操作再重新呼叫。
     *
     * @param gameId 欲推進的遊戲。
     */
    internal suspend fun driveAutomatedPlayers(gameId: Uuid) = deferringCommitFailures { driveAutomatedPlayersWithin(gameId) }

    /**
     * [driveAutomatedPlayers] 的本體。交易提交後才發生的嚴重錯誤由 [driveAutomatedPlayers] 在收尾完成後丟出。
     *
     * @param gameId 欲驅動的對局。
     */
    private suspend fun driveAutomatedPlayersWithin(gameId: Uuid) {
        val matchId = currentMatchId(gameId) ?: return
        repeat(MAX_ITERATIONS) {
            if (currentMatchId(gameId) != matchId) return
            if (!advanceAutomatedPlayerStep(gameId)) return
            // 已排入下一段轉移或呈現忙碌時維持原本的交接節奏，留待後續恢復入口。
            if (gameRepository.getGame(gameId)?.pendingTransition != null || presentationBusyGate.isBusy(gameId)) return
        }
        val game = gameRepository.getGame(gameId)?.takeIf { it.matchId == matchId } ?: return
        abortGameUseCase.abort(game, GameAbortReasonIds.AUTOMATIC_DECISION_FAILED, "Automatic progression exceeded $MAX_ITERATIONS steps")
    }

    /**
     * 取得場地目前的場次身分，防止舊推進在返回房間後操作新場次。
     *
     * @param gameId 場地識別碼。
     * @return 目前場次識別碼。沒有對局時為 null。
     */
    internal suspend fun currentMatchId(gameId: Uuid): Uuid? = gameRepository.getGame(gameId)?.matchId

    /**
     * 推進一次自動操作鏈中的單一步驟。
     *
     * - 依序處理待完成流程、規則選擇、強制自動操作、真人自動設定與 AI 決策。
     * - 呈現忙碌、沒有可執行決策、自動提交已過期，或命令沒有改變權威 [Game] 時，立即停止。
     * - 不會等待下一步，適合由外部逐次收集自動操作事件並以背壓控制推進速度。
     * - 只經 [AutomatedAdvanceManager.runExclusive] 呼叫。
     *
     * 一步分成三段，只有第一段與第三段讀寫權威狀態，等待 AI 策略時不讀寫：
     * 1. [prepareAutomatedStep]：完成不需要等待的處理；輪到 AI 時只擷取決策需要的資料。
     * 2. [computeAutomatedDecision]：問 AI 策略，只用擷取的資料。
     * 3. [commitAutomatedDecision]：只在權威 [Game] 仍是擷取時的遊戲時提交結果，或以同一個條件中止失敗的場次。
     *
     * @param gameId 欲推進的遊戲。
     * @return 權威 [Game] 或其待完成流程確實改變時為 `true`。沒有可推進的工作、呈現忙碌、自動提交已過期或命令
     *   未造成狀態變更時為 `false`。
     */
    internal suspend fun advanceAutomatedPlayerStep(gameId: Uuid): Boolean = deferringCommitFailures {
        when (val prepared = prepareAutomatedStep(gameId)) {
            is PreparedStep.Done -> prepared.progressed
            is PreparedStep.Compute -> commitAutomatedDecision(prepared, computeAutomatedDecision(prepared.request))
        }
    }

    /**
     * 推進的第一段：依序完成不需要等待的處理；輪到 AI 時擷取決策需要的資料，不問策略。
     *
     * - 擷取前的處理失敗時，依步驟開始時的場次中止，與原本的推進失敗相同。
     * - 擷取失敗時，只在權威 [Game] 仍是擷取時的遊戲時中止，見 [abortCapturedFailure]。
     *
     * @param gameId 欲推進的遊戲。
     * @return 已處理完的結果，或待計算的 AI 請求。
     */
    private suspend fun prepareAutomatedStep(gameId: Uuid): PreparedStep {
        val stepStart = gameRepository.getGame(gameId) ?: return PreparedStep.Done(progressed = false)
        val prepared = try {
            prepareAutomatedStepUnchecked(gameId, stepStart)
        } catch (cancelled: CancellationException) {
            throw cancelled
        } catch (failure: Throwable) {
            if (!failurePolicy.isIsolatable(failure)) throw failure
            abortAfterFailure(stepStart, failure)
            return PreparedStep.Done(progressed = stepStart != gameRepository.getGame(gameId))
        }
        return when (prepared) {
            is CaptureFailed -> PreparedStep.Done(progressed = abortCapturedFailure(prepared.basis, prepared.failure))
            is PreparedStep -> prepared
        }
    }

    /**
     * [prepareAutomatedStep] 的本體。擷取前的處理失敗由外層依場次處理，擷取失敗以 [CaptureFailed] 回傳。
     *
     * @param gameId 要推進的場地。
     * @param stepStart 步驟開始時的場次，處理失敗時的中止依據。
     * @return 這一段的結果。
     */
    private suspend fun prepareAutomatedStepUnchecked(gameId: Uuid, stepStart: Game): PreparationResult {
        if (!decisionAvailabilityService.reconcile(gameId)) return PreparedStep.Done(progressed = false)
        val stepBefore = gameRepository.getGame(gameId) ?: return PreparedStep.Done(progressed = false)

        if (resumePendingGameTransition(gameId)) {
            return PreparedStep.Done(progressed = stepBefore != gameRepository.getGame(gameId))
        }
        if ((beginRuleDecisionUseCase(gameId, RuleDecisionTiming.DRAW_FOLLOW_UP) as? Outcome.Success)?.value == true) {
            return PreparedStep.Done(progressed = stepBefore != gameRepository.getGame(gameId))
        }
        if (advanceAutomaticRuleDecisionUseCase(gameId)) {
            handleHandConclusionIfPresent(
                gameId = gameId,
                previousState = stepBefore.tableState,
            )
            return PreparedStep.Done(progressed = stepBefore != gameRepository.getGame(gameId))
        }

        val ruleGame = gameRepository.getGame(gameId) ?: return PreparedStep.Done(progressed = false)
        val participant = when (val selected = capturing(ruleGame) { ruleDecisionAiDriver.nextParticipant(ruleGame) }) {
            is CaptureResult.Failed -> return CaptureFailed(ruleGame, selected.failure)
            is CaptureResult.Captured -> selected.value
        }
        if (participant != null) {
            // AI 的資料在確認呈現閒置後才備齊；逾時真人的固定提交不受影響。
            if (ruleGame.isAi(participant) && presentationBusyGate.isBusy(gameId)) return PreparedStep.Done(progressed = false)
            return when (val captured = capturing(ruleGame) { ruleDecisionAiDriver.capture(ruleGame, participant) }) {
                is CaptureResult.Failed -> CaptureFailed(ruleGame, captured.failure)

                is CaptureResult.Captured -> when (val capture = captured.value) {
                    // 規則沒有解析器時，選擇視窗維持等待。
                    null -> PreparedStep.Done(progressed = false)
                    is RuleDecisionCapture.Ready -> PreparedStep.Done(progressed = commitRuleDecision(capture.decision, stepBefore) ?: false)
                    is RuleDecisionCapture.Pending -> PreparedStep.Compute(AutomatedDecisionRequest.RuleDecision(capture), stepStart, stepBefore)
                }
            }
        }

        // 規則選擇仍在等待參與者提交時，暫停一般自動決策，直到選擇步驟完成。
        if (ruleGame.pendingRuleDecision != null) return PreparedStep.Done(progressed = false)

        val forcedAction = forcedAutoPlayDriver.resolveNextAction(gameId)
        val automaticAction = if (forcedAction == null) automaticDecisionDriver?.resolveNextAction(gameId) else null
        val humanAction = forcedAction ?: automaticAction
        if (humanAction != null) {
            val (playerId, command) = humanAction
            val result = submitAutomatedDecision(gameId, playerId, command, stepBefore) ?: return PreparedStep.Done(progressed = false)
            if (result is Outcome.Success) {
                recordRoundActivity(gameId, playerId, stepBefore.tableState.roundSerial, timedOut = forcedAction != null)
            }
            if (forcedAction != null && result is Outcome.Success) {
                clearForcedAutoPlay(gameId, playerId)
                decisionAvailabilityService.reconcile(gameId, playerId)
            }
            return PreparedStep.Done(progressed = resumeAfterCommand(gameId, stepBefore))
        }

        if (presentationBusyGate.isBusy(gameId)) return PreparedStep.Done(progressed = false)
        val turnGame = gameRepository.getGame(gameId) ?: return PreparedStep.Done(progressed = false)
        return when (val captured = capturing(turnGame) { aiTurnDriver.capture(turnGame) }) {
            is CaptureResult.Failed -> CaptureFailed(turnGame, captured.failure)
            is CaptureResult.Captured ->
                captured.value
                    ?.let { PreparedStep.Compute(AutomatedDecisionRequest.Turn(it), stepStart, stepBefore) }
                    ?: PreparedStep.Done(progressed = false)
        }
    }

    /**
     * 推進的第二段：問 AI 策略。只用 [request] 內擷取的資料，不讀寫權威狀態。
     *
     * @param request 第一段擷取的請求。
     * @return 決策、沒有決策（這一局已有策略呼叫正在計算），或歸屬擷取時遊戲的失敗。取消與無法隔離的失敗原樣外傳。
     */
    private suspend fun computeAutomatedDecision(request: AutomatedDecisionRequest): ComputedDecision {
        val decided = capturing(request.basis) {
            when (request) {
                is AutomatedDecisionRequest.Turn -> aiTurnDriver.decide(request.request)?.let(ComputedDecision::Turn)
                is AutomatedDecisionRequest.RuleDecision -> ruleDecisionAiDriver.decide(request.pending)?.let(ComputedDecision::RuleDecision)
            }
        }
        return when (decided) {
            is CaptureResult.Captured -> decided.value ?: ComputedDecision.NoDecision
            is CaptureResult.Failed -> ComputedDecision.Failed(request.basis, decided.failure)
        }
    }

    /**
     * 推進的第三段：提交第二段的結果。
     *
     * - 決策只在權威 [Game] 仍是擷取時的遊戲時提交；過期時這一步沒有進展，也不做任何後續銜接。
     * - 計算失敗時，只在權威 [Game] 仍是擷取時的遊戲時中止，見 [abortCapturedFailure]。
     * - 提交途中的失敗依步驟開始時的場次中止，與原本的推進失敗相同。
     *
     * @param prepared 第一段的結果。
     * @param computed 第二段的結果。
     * @return 權威狀態是否前進。
     */
    private suspend fun commitAutomatedDecision(prepared: PreparedStep.Compute, computed: ComputedDecision): Boolean {
        val gameId = prepared.request.basis.id
        return when (computed) {
            ComputedDecision.NoDecision -> false

            is ComputedDecision.Failed -> abortCapturedFailure(computed.basis, computed.failure)

            is ComputedDecision.Turn, is ComputedDecision.RuleDecision -> try {
                when (computed) {
                    is ComputedDecision.Turn -> {
                        val decision = computed.decision
                        submitAutomatedDecision(gameId, decision.playerId, decision.command, decision.basis) ?: return false
                        resumeAfterCommand(gameId, prepared.stepBefore)
                    }

                    is ComputedDecision.RuleDecision -> commitRuleDecision(computed.decision, prepared.stepBefore) ?: false
                }
            } catch (cancelled: CancellationException) {
                throw cancelled
            } catch (failure: Throwable) {
                if (!failurePolicy.isIsolatable(failure)) throw failure
                abortAfterFailure(prepared.stepStart, failure)
                prepared.stepStart != gameRepository.getGame(gameId)
            }
        }
    }

    /**
     * 提交一筆自動規則選擇。參與者在強制自動操作名單內時，提交成功後解除名單、記錄逾時並校正計時；逾時記錄不含 AI。
     *
     * @param decision 要提交的規則選擇。
     * @param stepBefore 這一步的進展比較基準。
     * @return 權威狀態是否前進。提交已過期或呈現忙碌時為 null。
     */
    private suspend fun commitRuleDecision(decision: AutomatedRuleDecision, stepBefore: Game): Boolean? {
        val gameId = decision.basis.id
        val result = submitAutomatedDecision(gameId, decision.playerId, decision.command, decision.basis) ?: return null
        if (decision.clearsForcedAutoPlay && result is Outcome.Success) {
            clearForcedAutoPlay(gameId, decision.playerId)
            recordRoundActivity(gameId, decision.playerId, stepBefore.tableState.roundSerial, timedOut = true)
            decisionAvailabilityService.reconcile(gameId, decision.playerId)
        }
        return stepBefore != gameRepository.getGame(gameId)
    }

    /**
     * 自動命令已套用後，呈現閒置時接續待完成流程。
     *
     * @param gameId 場地識別碼。
     * @param stepBefore 這一步的進展比較基準。
     * @return 權威狀態是否前進。
     */
    private suspend fun resumeAfterCommand(gameId: Uuid, stepBefore: Game): Boolean {
        if (!presentationBusyGate.isBusy(gameId)) resumePendingGameTransition(gameId)
        return stepBefore != gameRepository.getGame(gameId)
    }

    /**
     * 只在權威 [Game] 仍是 [basis] 時，以擷取或計算階段的失敗中止這一場。
     *
     * 不在其他推進失敗的保護範圍內呼叫，中止或收尾丟出的錯誤不會再依場次中止一次。
     *
     * @param basis 擷取時的遊戲。
     * @param failure 擷取或計算的失敗。
     * @return 確實中止時為 true。遊戲已改變、已移除或已正常結束時為 false。
     */
    private suspend fun abortCapturedFailure(basis: Game, failure: Throwable): Boolean {
        val reasonId = (failure as? RuleContractViolationException)?.reasonId ?: GameAbortReasonIds.RULE_EXECUTION_FAILED
        return abortGameUseCase.abortAfterFailure(basis, reasonId, failure)
    }

    /**
     * 執行擷取或計算，把可隔離的失敗轉成結果。取消與無法隔離的失敗原樣外傳。
     *
     * @param T 結果型別。
     * @param basis 失敗所歸屬的遊戲，只用於說明呼叫端的用途。
     * @param block 擷取或計算。
     * @return 結果或可隔離的失敗。
     */
    @Suppress("UNUSED_PARAMETER")
    private suspend fun <T> capturing(basis: Game, block: suspend () -> T): CaptureResult<T> = try {
        CaptureResult.Captured(block())
    } catch (cancelled: CancellationException) {
        throw cancelled
    } catch (failure: Throwable) {
        if (!failurePolicy.isIsolatable(failure)) throw failure
        CaptureResult.Failed(failure)
    }

    /**
     * 收斂權威狀態中尚待完成的遊戲流程。
     *
     * - [Game.pendingTransition] 會持久化，因此正常執行期間與 server 重啟後都可由平台心跳重複呼叫本方法。
     * - 根據明確的 [PendingGameTransition] 補做 [advanceRoundUseCase] 或 [returnToRoomUseCase]，
     *   不從桌況或呈現實作反推權威意圖。
     * - 只在呈現已經閒置時收斂，不會自行掛起等待，適合每次心跳輪詢。
     * - 回傳 `true` 代表偵測到待完成的流程：已執行收斂，或因契約矛盾而中止該場。
     *   呼叫端這一輪不再驅動自動操作，不對無法執行的同一步無限重試。
     *
     * @param gameId 欲收斂待完成流程的對局。
     * @return 是否偵測到待完成的遊戲流程。
     */
    suspend fun resumePendingGameTransition(gameId: Uuid): Boolean = deferringCommitFailures { resumePendingGameTransitionWithin(gameId) }

    /**
     * [resumePendingGameTransition] 的本體。交易提交後才發生的嚴重錯誤由 [resumePendingGameTransition] 在收尾完成後丟出。
     *
     * @param gameId 欲收斂待完成流程的對局。
     * @return 是否偵測到待完成的遊戲流程。
     */
    private suspend fun resumePendingGameTransitionWithin(gameId: Uuid): Boolean {
        if (presentationBusyGate.isBusy(gameId)) return false
        // 中途胡牌的呈現不一定阻塞其他玩家繼續摸打（因此 driveAutomatedPlayers 刻意不查這一項），但本局要等
        // 它結束才真的換局，否則尚未呈現完的結算會被新一局的開局呈現取代。
        if (presentationBusyGate.isPresentingContinuingWin(gameId)) return false
        pendingTransitionMutex.lock()
        try {
            val basis = gameRepository.getGame(gameId) ?: return false
            val transition = basis.pendingTransition ?: return false
            // 排定的流程要等規則選擇視窗關閉後才接續。
            if (basis.pendingRuleDecision != null) return false
            guardProgress(basis) {
                val result = when (transition) {
                    PendingGameTransition.SettleExhaustiveDraw -> settleExhaustiveDraw(gameId, basis.tableState)

                    PendingGameTransition.AdvanceRound -> {
                        when (val result = advanceRoundUseCase(gameId)) {
                            is Outcome.Success -> Outcome.Success(Unit)
                            is Outcome.Error -> result
                        }
                    }

                    PendingGameTransition.ReturnToRoom -> {
                        when (val result = returnToRoomUseCase(gameId)) {
                            is Outcome.Success -> Outcome.Success(Unit)
                            is Outcome.Error -> result
                        }
                    }
                }
                // 換局時規則違反契約，用例已以讀到的對局中止這一場（或這一場已被替換而沒有中止）；不再按場次中止一次。
                if (result is Outcome.Error && result.error !is GameError.GameNotFound && result.error !is GameError.MatchAborted) {
                    throw RuleContractViolationException(
                        reasonId = GameAbortReasonIds.INVALID_PROGRESSION,
                        diagnostic = "Pending transition $transition was rejected: ${result.error::class.simpleName}",
                    )
                }
                result
            }
            return true
        } finally {
            pendingTransitionMutex.unlock()
        }
    }

    /**
     * 無條件分派 [command]、做系統銜接，再調整決策計時器（見 [reconcileAfter]）。
     *
     * @param gameId 對局識別碼。
     * @param playerId 發出命令的玩家識別碼。
     * @param command 欲分派的命令。
     * @return 分派及後續計時調整後的結果。
     */
    private suspend fun dispatchAndReconcile(
        gameId: Uuid,
        playerId: Uuid,
        command: GameCommand,
    ): Outcome<Unit, GameError> {
        val basis = gameRepository.getGame(gameId) ?: return Outcome.Error(GameError.GameNotFound(gameId))
        val result = guardProgress(basis) {
            dispatchAndChain(gameId, playerId, command, expectedGame = null) { gameActionRouter(gameId, playerId, command) }
        }
        return reconcileAfter(gameId, playerId, requireNotNull(result) { "An unconditional dispatch is never stale" })
    }

    /**
     * 送出依 [expectedGame] 決定的自動命令，只在權威遊戲仍是 [expectedGame] 時套用。
     *
     * 呈現忙碌時不送出。命令的那一次權威寫入在交易內比對 [expectedGame]（見 [GameRepository.withExpectedGame]）。
     * 判定過期時，不做系統銜接、後備命令與計時調整，由下一輪推進重新判斷誰該行動：
     *
     * - 交易內比對不符：命令的權威寫入沒有發生。
     * - 命令沒有經過交易內比對就返回，而權威遊戲已改變：命令的結果被捨棄，但命令在返回前做的其他動作不會撤銷。
     *
     * @param gameId 對局 Uuid。
     * @param playerId 由策略或伺服器代操作的玩家。
     * @param command 自動決定的遊戲命令或規則選擇提交。
     * @param expectedGame 決策所依據的權威遊戲。
     * @return 命令或一次合法後備的結果。過期、呈現忙碌時為 null。契約矛盾時為中止錯誤。
     */
    private suspend fun submitAutomatedDecision(
        gameId: Uuid,
        playerId: Uuid,
        command: GameCommand,
        expectedGame: Game,
    ): Outcome<Unit, GameError>? {
        if (presentationBusyGate.isBusy(gameId)) return null
        if (gameRepository.getGame(gameId) != expectedGame) return null
        val result = guardProgress(expectedGame) {
            val first = dispatchExpectedCommand(gameId, playerId, command, expectedGame)
            if (first !is Outcome.Error || gameRepository.getGame(gameId) != expectedGame) return@guardProgress first
            val fallback = automaticCommandResolver.resolve(expectedGame.tableState, playerId)
            if (fallback == null || fallback == command || command is GameCommand.SubmitRuleDecision) {
                throw RuleContractViolationException(
                    reasonId = GameAbortReasonIds.AUTOMATIC_DECISION_FAILED,
                    diagnostic = "Automatic command ${command::class.simpleName} was rejected: ${first.error::class.simpleName}; no safe distinct fallback",
                )
            }
            val retried = dispatchExpectedCommand(gameId, playerId, fallback, expectedGame)
            if (retried is Outcome.Error && gameRepository.getGame(gameId) == expectedGame) {
                throw RuleContractViolationException(
                    reasonId = GameAbortReasonIds.AUTOMATIC_DECISION_FAILED,
                    diagnostic = "Fallback ${fallback::class.simpleName} was rejected: ${retried.error::class.simpleName}",
                )
            }
            retried
        } ?: return null
        return reconcileAfter(gameId, playerId, result)
    }

    /**
     * 只為主要命令建立一次條件式寫入範圍，後備與系統銜接不共用舊範圍。
     *
     * @param gameId 場地識別碼。
     * @param playerId 行動者。
     * @param command 要提交的命令。
     * @param expectedGame 決策依據。
     * @return 套用結果。過期時為 null。
     */
    private suspend fun dispatchExpectedCommand(
        gameId: Uuid,
        playerId: Uuid,
        command: GameCommand,
        expectedGame: Game,
    ): Outcome<Unit, GameError>? = dispatchAndChain(gameId, playerId, command, expectedGame) {
        val conditional = try {
            gameRepository.withExpectedGame(gameId, expectedGame) { gameActionRouter(gameId, playerId, command) }
        } catch (violation: ExpectedGameWrittenTwiceException) {
            throw RuleContractViolationException(
                reasonId = GameAbortReasonIds.AUTOMATIC_DECISION_FAILED,
                diagnostic = "Automated command ${command::class.simpleName} by $playerId attempted a second authoritative write; first write may be committed: ${violation.message}",
                cause = violation,
            )
        }
        when (conditional) {
            is ExpectedGameResult.Applied -> conditional.value
            ExpectedGameResult.Stale -> null
        }
    }

    /**
     * 對同一場次的規則矛盾執行中止。正常拒絕與過期結果保持原語意。
     *
     * @param T 用例成功結果型別。
     * @param basis 這次操作開始時的場次。
     * @param block 要保護的命令或系統銜接。
     * @return 原結果，或已中止錯誤。過期仍為 null。
     */
    private suspend fun <T> guardProgress(basis: Game, block: suspend () -> Outcome<T, GameError>?): Outcome<T, GameError>? = try {
        val result = block()
        val progressionError = (result as? Outcome.Error)?.error as? GameError.InvalidMatchProgression
        if (progressionError != null) {
            abortAfterFailure(
                basis = basis,
                failure = RuleContractViolationException(GameAbortReasonIds.INVALID_PROGRESSION, progressionError.reason),
            )
        } else {
            result
        }
    } catch (cancelled: CancellationException) {
        throw cancelled
    } catch (failure: Throwable) {
        if (!failurePolicy.isIsolatable(failure)) throw failure
        abortAfterFailure(basis, failure)
    }

    /**
     * 只中止仍屬於原場次的最新已提交狀態，不回滾前一個成功步驟。診斷內容見 [abortDiagnostic]。
     *
     * @param basis 失敗操作所屬的原場次。
     * @param failure 原始診斷。
     * @return 中止錯誤。原場次已不存在時為找不到對局。
     */
    private suspend fun abortAfterFailure(basis: Game, failure: Throwable): Outcome.Error<GameError> {
        val current = gameRepository.getGame(basis.id)?.takeIf { it.matchId == basis.matchId }
            ?: return Outcome.Error(GameError.GameNotFound(basis.id))
        val reasonId = (failure as? RuleContractViolationException)?.reasonId ?: GameAbortReasonIds.RULE_EXECUTION_FAILED
        return if (abortGameUseCase.abortAfterFailure(current, reasonId, failure)) {
            Outcome.Error(GameError.MatchAborted(basis.id, reasonId))
        } else {
            Outcome.Error(GameError.GameNotFound(basis.id))
        }
    }

    /**
     * 分派命令與系統銜接完成後，依最終權威桌況調整決策計時器。
     *
     * 成功命令會將 [playerId] 視為完成一次決策，結算舊 timer。失敗命令只進行狀態校正，不重設該玩家
     * 已存在的基本思考時間。機械摸牌成功前沒有 timer，但完成後仍會透過相同流程建立自己回合的新 timer。
     *
     * @param gameId 對局識別碼。
     * @param playerId 發出命令的玩家識別碼。
     * @param result 命令執行結果。
     * @return 原命令執行結果。
     */
    private suspend fun reconcileAfter(
        gameId: Uuid,
        playerId: Uuid,
        result: Outcome<Unit, GameError>,
    ): Outcome<Unit, GameError> {
        decisionAvailabilityService.reconcile(
            gameId = gameId,
            completedPlayerId = playerId.takeIf { result is Outcome.Success },
        )
        return result
    }

    /**
     * 記下真人玩家在這一局怎麼完成了一次決策，見 [Game.roundActivity]。
     *
     * - AI 的決策不記錄。
     * - 命令讓對局進入下一局後才記錄時，不記到新的一局。
     *
     * @param gameId 對局識別碼。
     * @param playerId 完成決策的玩家。
     * @param roundSerial 送出命令時的局序，見 [TableState.roundSerial]。
     * @param timedOut 這次決策是否因逾時由伺服器代打。否則是玩家自己或自己開啟的自動操作完成。
     */
    private suspend fun recordRoundActivity(gameId: Uuid, playerId: Uuid, roundSerial: Int, timedOut: Boolean) {
        gameRepository.updateGame(gameId) { game ->
            if (game == null || game.isAi(playerId) || game.tableState.roundSerial != roundSerial) return@updateGame game to Unit
            val activity = if (timedOut) game.roundActivity.withTimedOut(playerId) else game.roundActivity.withActive(playerId)
            (if (activity == game.roundActivity) game else game.copy(roundActivity = activity)) to Unit
        }
    }

    /**
     * 把 [playerId] 從強制自動操作名單移除，讓他下一次決策恢復由自己（或再次逾時後重新進入名單）
     * 決定，而不是繼續被伺服器代打。
     *
     * @param gameId 對局識別碼。
     * @param playerId 要解除強制自動操作的玩家識別碼。
     */
    private suspend fun clearForcedAutoPlay(gameId: Uuid, playerId: Uuid) {
        gameRepository.updateGame(gameId) { game ->
            (game?.copy(forcedAutoPlayPlayerIds = game.forcedAutoPlayPlayerIds - playerId) ?: game) to Unit
        }
    }

    /**
     * 分派 [command] 並自動銜接對應的系統觸發 use case。抽出成獨立方法讓 [driveAutomatedPlayers] 能
     * 直接呼叫——AI 送出的命令也必須經過同一套系統銜接邏輯，不能繞過去。
     *
     * 規則選擇視窗開著，或已排定 [Game.pendingTransition] 時，除了 [GameCommand.SubmitRuleDecision] 以外一律拒絕。
     *
     * 帶 [expectedGame] 時：
     *
     * - 讀到的權威遊戲不是 [expectedGame] 就不分派，回傳 null。
     * - 上述拒絕判斷與結算前桌況都取自這次讀到的遊戲。
     * - 回傳拒絕前再讀一次權威遊戲，已不是 [expectedGame] 時改回傳 null。
     *
     * @param gameId 對局識別碼。
     * @param playerId 發出命令的玩家識別碼。
     * @param command 欲分派的命令。
     * @param expectedGame 自動決策所依據的遊戲。真人命令為 null。
     * @param dispatchCommand 實際分派 [command] 的方式。回傳 null 代表命令因過期而沒有執行，此時不做任何系統銜接。
     * @return 命令的執行結果。已過期或 [dispatchCommand] 回傳 null 時為 null。
     */
    private suspend fun dispatchAndChain(
        gameId: Uuid,
        playerId: Uuid,
        command: GameCommand,
        expectedGame: Game?,
        dispatchCommand: suspend () -> Outcome<Unit, GameError>?,
    ): Outcome<Unit, GameError>? {
        val current = gameRepository.getGame(gameId)
        if (expectedGame != null && current != expectedGame) return null
        val game = current ?: return Outcome.Error(GameError.GameNotFound(gameId))
        // 規則選擇視窗開著，或本局已排定結算、換局或回到房間時，只接受規則選擇的提交，不再接受摸打。
        if ((game.pendingRuleDecision != null || game.pendingTransition != null) && command !is GameCommand.SubmitRuleDecision) {
            if (expectedGame != null && gameRepository.getGame(gameId) != expectedGame) return null
            return Outcome.Error(GameError.UnsupportedAction(gameId, playerId))
        }
        val previousState = game.tableState
        val result = dispatchCommand() ?: return null

        if (result is Outcome.Error && result.error is GameError.WallExhausted) {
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
                return result
            }
            // 規則要在一般流局結算前請玩家選擇時先暫停；視窗關閉後由排定的流程結算。
            val opened = beginRuleDecisionUseCase(gameId, RuleDecisionTiming.BEFORE_EXHAUSTIVE_DRAW)
            if ((opened as? Outcome.Success)?.value != true) settleExhaustiveDraw(gameId, previousState)
            return result
        }

        if (result is Outcome.Success) {
            val opened = beginRuleDecisionUseCase(gameId, RuleDecisionTiming.DRAW_FOLLOW_UP)
            if ((opened as? Outcome.Success)?.value == true) return result
            handleHandConclusionIfPresent(
                gameId = gameId,
                previousState = previousState,
            )
        }

        return result
    }

    /**
     * 持久化「待進入下一局」意圖後立即返回。真正的 [advanceRoundUseCase] 由平台心跳在呈現結束後
     * 透過 [resumePendingGameTransition] 收斂。三個呼叫點（一般流局、四槓散了、一般結束本局判斷）
     * 共用這個方法，正常遊玩與 server 重啟恢復走完全相同的路徑。
     *
     * @param gameId 欲排定下一局的對局識別碼。
     */
    private suspend fun chainAdvanceRound(gameId: Uuid) {
        // 排定換局與開啟本局結算後的規則選擇在同一筆寫入，視窗關閉後才換局。
        beginRuleDecisionUseCase(gameId, RuleDecisionTiming.ROUND_END, PendingGameTransition.AdvanceRound)
    }

    /**
     * 進行一般流局結算、發布結算呈現，再排定換局。
     *
     * @param gameId 對局識別碼。
     * @param previousState 結算前的桌況，用於呈現差異。
     * @return 結算成功時為成功。規則無法結算時中止對局。
     * @throws RuleContractViolationException 一般流局結算失敗時。
     */
    private suspend fun settleExhaustiveDraw(gameId: Uuid, previousState: TableState): Outcome<Unit, GameError> {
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
     * 命令成功執行後，若這次命令讓本局進入「本局已結束」階段，依結束方式銜接後續流程。
     *
     * 只在階段從其他階段變成「本局已結束」時處理，因此同一次結束不會重複銜接。流局立即結束本局。胡牌才會詢問
     * [resolveWinRoundContinuationUseCase]，只有取得 [WinRoundDirective.EndRound]（含未註冊 resolver 的規則）才銜接
     * [chainAdvanceRound]——[WinRoundDirective.ContinueRound] 的桌況變化（含把階段設回回合中的階段）已經由該用例原子
     * 套用完畢，這裡不需要再做任何事。
     *
     * @param gameId 對局識別碼。
     * @param previousState 執行命令前的桌況。
     */
    private suspend fun handleHandConclusionIfPresent(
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

    private companion object {
        /** 命令因 blocking presentation 暫時不可執行時使用的穩定原因 ID。 */
        const val PRESENTATION_BUSY_REASON_ID = "mahjongcraft:presentation_busy"

        /** [driveAutomatedPlayers] 的最大迭代次數，避免收斂性 bug 讓自動操作鏈路無限跑下去。 */
        const val MAX_ITERATIONS = 5000
    }
}
