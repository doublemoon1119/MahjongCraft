package com.doublemoon1119.mahjongcraft.flow.server.game.orchestration

import com.doublemoon1119.mahjongcraft.flow.common.error.internal.ExtensionFailurePolicy
import com.doublemoon1119.mahjongcraft.flow.common.game.model.Game
import com.doublemoon1119.mahjongcraft.flow.common.game.model.GameCommand
import com.doublemoon1119.mahjongcraft.flow.common.game.model.GameError
import com.doublemoon1119.mahjongcraft.flow.common.game.model.PendingGameTransition
import com.doublemoon1119.mahjongcraft.flow.common.game.model.RuleDecisionTiming
import com.doublemoon1119.mahjongcraft.flow.common.game.model.internal.GameAbortReasonIds
import com.doublemoon1119.mahjongcraft.flow.common.game.service.GamePresentationBusyGate
import com.doublemoon1119.mahjongcraft.flow.common.result.Outcome
import com.doublemoon1119.mahjongcraft.flow.server.game.conclusion.RoundConclusionClaims
import com.doublemoon1119.mahjongcraft.flow.server.game.repository.CommandWriteGuard
import com.doublemoon1119.mahjongcraft.flow.server.game.repository.ExpectedGameResult
import com.doublemoon1119.mahjongcraft.flow.server.game.repository.ExpectedGameWrittenTwiceException
import com.doublemoon1119.mahjongcraft.flow.server.game.repository.GameRepository
import com.doublemoon1119.mahjongcraft.flow.server.game.repository.GuardedCommandResult
import com.doublemoon1119.mahjongcraft.flow.server.game.repository.acceptsPlayerCommand
import com.doublemoon1119.mahjongcraft.flow.server.game.repository.runGuardedCommand
import com.doublemoon1119.mahjongcraft.flow.server.game.service.GameAbortHandler
import com.doublemoon1119.mahjongcraft.flow.server.game.service.GameDecisionAvailabilityService
import com.doublemoon1119.mahjongcraft.flow.server.game.usecase.AdvanceAutomaticRuleDecisionUseCase
import com.doublemoon1119.mahjongcraft.flow.server.game.usecase.AdvanceRoundUseCase
import com.doublemoon1119.mahjongcraft.flow.server.game.usecase.BeginRuleDecisionUseCase
import com.doublemoon1119.mahjongcraft.flow.server.game.usecase.ReturnToRoomUseCase
import com.doublemoon1119.mahjongcraft.flow.server.game.usecase.isSameRoundAs
import com.doublemoon1119.mahjongcraft.flow.server.state.deferringCommitFailures
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.sync.Mutex
import kotlin.uuid.Uuid

/**
 * 在 [GameActionRouter] 之上，自動銜接系統觸發 use case（一般流局結算、[AdvanceRoundUseCase] 等）的呼叫時機。
 * 呼叫端只需要送出玩家的 [GameCommand]，不需要自己判斷本局是否已經結束、該推進到下一局。
 *
 * 外部整合層應該呼叫這裡，不直接呼叫 [GameActionRouter]。後者只做單純分派，不含這裡的自動銜接邏輯。
 *
 * 銜接時機：
 * 1. **最終反應後 outcome／一般流局**：任一命令的結果為 [GameError.WallExhausted] 時，交給
 *    [RoundConclusionFollowUp.afterWallExhausted] 解析規則專屬結果或進行一般流局結算。
 * 2. **連莊/過莊**：任一命令成功後，交給 [RoundConclusionFollowUp.afterCommandSucceeded]。沒有開啟摸牌後的規則選擇
 *    視窗時，依權威桌況是否從其他階段進入「本局已結束」階段判斷，不依命令型別猜測規則結果，因此第三方 extension
 *    command 也能沿用相同收斂流程。本局結束時，結算呈現發布後把 [PendingGameTransition.AdvanceRound] 寫入權威狀態；
 *    待呈現結束後，再由 [resumePendingGameTransition] 呼叫 [advanceRoundUseCase]。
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
 * @property roundConclusionFollowUp 本局結束的後續處理。命令後、無須玩家輸入的規則選擇收斂後，以及恢復排定的一般流局結算時使用。
 * @property advanceRoundUseCase 連莊/過莊/開下一局用例。
 * @property returnToRoomUseCase 對局結束後把場地轉回房間用例。[advanceRoundUseCase] 判定對局結束時
 *   會先持久化 [PendingGameTransition.ReturnToRoom]，再於同一次待完成流程收斂中呼叫此用例。
 * @property aiTurnDriver 擷取下一個該行動的 AI 玩家需要的資料，並據此決定命令。
 * @property forcedAutoPlayDriver 找出下一個必須由伺服器固定操作的真人玩家與命令。
 * @property automaticDecisionDriver 找出下一個由真人玩家本局自動設定立即執行的命令。
 * @property decisionAvailabilityService 在呈現忙碌時暫停玩家決策，閒置時恢復或調整計時並立即同步。
 * @property presentationBusyGate 查詢平台是否仍在呈現需要等待的內容。[driveAutomatedPlayers] 與
 *   [resumePendingGameTransition] 都會在推進權威流程前檢查，忙碌時直接返回並留待後續心跳重試。
 *   實作由平台層提供，理由見 [GamePresentationBusyGate] KDoc。
 * @property abortGameUseCase 無法安全繼續時中止原場次並還原房間。
 * @property automaticCommandResolver 從同一份權威桌況取得安全代打命令。
 * @property failurePolicy 判斷流程中擴充失敗是否能隔離。取消與致命錯誤原樣外傳。
 * @property ruleDecisionAiDriver 選出下一位由伺服器代為提交規則選擇的參與者，並決定提交內容。
 * @property advanceAutomaticRuleDecisionUseCase 收斂無須玩家輸入的規則選擇步驟。
 * @property beginRuleDecisionUseCase 自動推進前開啟摸牌後的規則選擇視窗。
 * @property claims 一般流程登記的本局收尾。命令與規則選擇收斂在登記範圍內執行，接續自己提交的本局收尾；恢復流程不接手登記中的待完成流程。
 */
class GameFlowCoordinator(
    private val gameActionRouter: GameActionRouter,
    private val gameRepository: GameRepository,
    private val roundConclusionFollowUp: RoundConclusionFollowUp,
    private val advanceRoundUseCase: AdvanceRoundUseCase,
    private val returnToRoomUseCase: ReturnToRoomUseCase,
    private val aiTurnDriver: AiTurnDriver,
    private val forcedAutoPlayDriver: ForcedAutoPlayDriver,
    private val automaticDecisionDriver: AutomaticDecisionDriver? = null,
    private val decisionAvailabilityService: GameDecisionAvailabilityService,
    private val presentationBusyGate: GamePresentationBusyGate,
    private val abortGameUseCase: GameAbortHandler,
    private val automaticCommandResolver: AutomaticGameCommandResolver,
    private val failurePolicy: ExtensionFailurePolicy,
    private val ruleDecisionAiDriver: RuleDecisionAiDriver,
    private val advanceAutomaticRuleDecisionUseCase: AdvanceAutomaticRuleDecisionUseCase,
    private val beginRuleDecisionUseCase: BeginRuleDecisionUseCase,
    private val claims: RoundConclusionClaims,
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
        if (result is Outcome.Success && initiatedByPlayer) recordRoundActivity(gameId, playerId, game, timedOut = false)
        return result
    }

    /**
     * 平台依 [expectedGame] 替真人送出機械動作（例如伺服器替真人自動摸牌），只在權威遊戲仍是 [expectedGame] 時套用。
     *
     * - 與 [dispatch] 一樣做系統銜接並調整計時，不接著驅動自動連鎖，也不算玩家這一局主動操作過。
     * - 先校正決策計時（見 [GameDecisionAvailabilityService]）。決策暫停（呈現忙碌或所有真人離線）、權威遊戲已不是
     *   [expectedGame]，或對局不接受這個命令（例如正在等待續打的和牌呈現）時視為過期，回傳 null，由呼叫端下一輪重新判斷。
     * - 命令被拒絕時不改送其他命令。
     *
     * @param gameId 對局 Uuid。
     * @param playerId 被代為操作的真人玩家。
     * @param command 欲執行的操作。
     * @param expectedGame 平台決定送出命令時讀到的權威遊戲。
     * @return 命令結果。過期時為 null。已進入強制自動操作時為 [GameError.ForcedAutoPlayActive]。
     * @throws Throwable 同 [dispatch]。
     */
    suspend fun dispatchOnBehalf(
        gameId: Uuid,
        playerId: Uuid,
        command: GameCommand,
        expectedGame: Game,
    ): Outcome<Unit, GameError>? = deferringCommitFailures {
        if (!decisionAvailabilityService.reconcile(gameId)) return@deferringCommitFailures null
        if (gameRepository.getGame(gameId) != expectedGame) return@deferringCommitFailures null
        if (playerId in expectedGame.forcedAutoPlayPlayerIds) return@deferringCommitFailures Outcome.Error(GameError.ForcedAutoPlayActive(playerId, gameId))
        val result = guardProgress(expectedGame) { dispatchExpectedCommand(gameId, playerId, command, expectedGame) }
            ?: return@deferringCommitFailures null
        reconcileAfter(gameId, playerId, result)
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
        val converged = claims.withScope(gameId) {
            advanceAutomaticRuleDecisionUseCase(gameId).also { converged ->
                if (converged) roundConclusionFollowUp.afterRuleDecisionConverged(gameId, stepBefore.tableState)
            }
        }
        if (converged) return PreparedStep.Done(progressed = stepBefore != gameRepository.getGame(gameId))

        // 這一步只處理開始時的那一場；同一場地已換上新的一場時，不替新的一場決定、提交或中止。
        val ruleGame = gameRepository.getGame(gameId)?.takeIf { it.matchId == stepStart.matchId } ?: return PreparedStep.Done(progressed = false)
        // 等待續打的和牌呈現時，不代為提交續打的規則選擇；擷取與提交都以這份對局為基準。
        if (ruleGame.pendingTransition is PendingGameTransition.AwaitContinuationPresentation) return PreparedStep.Done(progressed = false)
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
        // 本局正在收尾（例如登記中、呈現忙碌而尚未接續），不再代為摸打。
        if (ruleGame.pendingTransition != null) return PreparedStep.Done(progressed = false)

        // 代打與真人自動設定都以 ruleGame 決定並提交；找不到安全命令等失敗也只在權威遊戲仍是 ruleGame 時中止。
        val resolved = capturing(ruleGame) {
            forcedAutoPlayDriver.resolveNextAction(ruleGame)?.let { HumanAction(it.first, it.second, forced = true) }
                ?: automaticDecisionDriver?.resolveNextAction(ruleGame)?.let { HumanAction(it.first, it.second, forced = false) }
        }
        val humanAction = when (resolved) {
            is CaptureResult.Failed -> return CaptureFailed(ruleGame, resolved.failure)
            is CaptureResult.Captured -> resolved.value
        }
        if (humanAction != null) {
            val (playerId, command, forced) = humanAction
            val result = submitAutomatedDecision(gameId, playerId, command, ruleGame) ?: return PreparedStep.Done(progressed = false)
            if (result is Outcome.Success) {
                recordRoundActivity(gameId, playerId, stepBefore, timedOut = forced)
            }
            if (forced && result is Outcome.Success) {
                clearForcedAutoPlay(gameId, playerId)
                decisionAvailabilityService.reconcile(gameId, playerId)
            }
            return PreparedStep.Done(progressed = resumeAfterCommand(gameId, stepBefore))
        }

        if (presentationBusyGate.isBusy(gameId)) return PreparedStep.Done(progressed = false)
        val turnGame = gameRepository.getGame(gameId)?.takeIf { it.matchId == stepStart.matchId } ?: return PreparedStep.Done(progressed = false)
        // 擷取以這份對局為基準；讀到時已掛上待完成流程（例如等待續打的和牌呈現）就不代為摸打。
        if (turnGame.pendingTransition != null) return PreparedStep.Done(progressed = false)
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
            recordRoundActivity(gameId, decision.playerId, stepBefore, timedOut = true)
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
     * - 根據明確的 [PendingGameTransition] 補做一般流局結算（[RoundConclusionFollowUp.settleExhaustiveDraw]）、
     *   補上已結束本局的結算摘要或判定續局（[RoundConclusionFollowUp.concludeRound]）、
     *   開啟本局結算後的規則選擇（[RoundConclusionFollowUp.beginRoundEndDecision]）、[advanceRoundUseCase] 或
     *   [returnToRoomUseCase]，不從桌況或呈現實作反推權威意圖。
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
        endUnclaimedContinuationWait(gameId)?.let { return it }
        if (presentationBusyGate.isBusy(gameId)) return false
        // 中途胡牌的呈現不一定阻塞其他玩家繼續摸打（因此 driveAutomatedPlayers 刻意不查這一項），但本局要等
        // 它結束才真的換局，否則尚未呈現完的結算會被新一局的開局呈現取代。
        if (presentationBusyGate.isPresentingContinuingWin(gameId)) return false
        pendingTransitionMutex.lock()
        try {
            val basis = gameRepository.getGame(gameId) ?: return false
            // 等鎖或讀取期間，其他工作可能已預備結算呈現並提交結算；讀到對局後再確認一次，呈現排入前不接續。
            if (presentationBusyGate.isBusy(gameId) || presentationBusyGate.isPresentingContinuingWin(gameId)) return false
            val transition = basis.pendingTransition ?: return false
            // 排定的流程要等規則選擇視窗關閉後才接續。
            if (basis.pendingRuleDecision != null) return false
            // 提交它的一般流程正在接續，恢復不搶先。
            if (claims.isClaimed(basis)) return false
            guardProgress(basis) {
                val result = when (transition) {
                    PendingGameTransition.SettleExhaustiveDraw -> roundConclusionFollowUp.settleExhaustiveDraw(basis)

                    is PendingGameTransition.ConcludeRound -> roundConclusionFollowUp.concludeRound(basis, transition)

                    is PendingGameTransition.BeginRoundEndDecision -> roundConclusionFollowUp.beginRoundEndDecision(basis, transition)

                    is PendingGameTransition.AwaitContinuationPresentation -> roundConclusionFollowUp.endContinuationPresentationWait(basis, transition)

                    PendingGameTransition.AdvanceRound -> {
                        when (val result = advanceRoundUseCase(basis)) {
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
                // 結算、補摘要、開窗或換局時規則違反契約，用例已以讀到的對局中止這一場（或這一場已被替換而沒有中止）；不再按場次中止一次。
                if (result is Outcome.Error && result.error !is GameError.GameNotFound && result.error !is GameError.MatchAborted) {
                    throw RuleContractViolationException(
                        reasonId = GameAbortReasonIds.INVALID_PROGRESSION,
                        diagnostic = "Pending transition ${transition::class.simpleName} was rejected: ${result.error::class.simpleName}",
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
     * 移除沒有工作接續的續打等待（[PendingGameTransition.AwaitContinuationPresentation]），例如接續的工作中途失敗或伺服器重啟後。
     *
     * - 在一般呈現忙碌與規則選擇視窗的檢查之前處理：移除只讓續打開始，之後的摸打與選擇仍各自等呈現閒置。
     * - 提交它的工作仍在接續（登記中）時不搶先。
     * - 以讀到的那一局與那一次等待條件式移除；失敗依原場次處理，不每拍重試同一個矛盾。
     *
     * @param gameId 場地識別碼。
     * @return 讀到等待時為 true（已移除，或因失敗而中止），提交它的工作仍在接續時為 false。沒有等待時為 null。
     */
    private suspend fun endUnclaimedContinuationWait(gameId: Uuid): Boolean? {
        val basis = gameRepository.getGame(gameId) ?: return null
        val wait = basis.pendingTransition as? PendingGameTransition.AwaitContinuationPresentation ?: return null
        if (claims.isClaimed(basis)) return false
        guardProgress(basis) { roundConclusionFollowUp.endContinuationPresentationWait(basis, wait) }
        return true
    }

    /**
     * 無條件分派 [command]、做系統銜接，再調整決策計時器（見 [reconcileAfter]）。命令回報的牌山摸完沒有後續處理時（見
     * [Chained.Unfollowed]）只回傳回饋，不調整計時。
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
        var unfollowed: Outcome.Error<GameError>? = null
        val result = guardProgress(basis) {
            when (val chained = dispatchAndChain(gameId, playerId, command, expectedGame = null) { gameActionRouter(gameId, playerId, command) }) {
                is Chained.Completed -> chained.result
                is Chained.Unfollowed -> chained.feedback.also { unfollowed = it }
                Chained.Stale -> null
            }
        }
        // 沒有後續處理的牌山摸完只回傳回饋，不依最新桌況調整計時。
        if (result != null && result === unfollowed) return result
        return reconcileAfter(gameId, playerId, requireNotNull(result) { "An unconditional dispatch is never stale" })
    }

    /**
     * 送出依 [expectedGame] 決定的自動命令，只在權威遊戲仍是 [expectedGame] 時套用。
     *
     * 權威遊戲已不是 [expectedGame]，或呈現忙碌時不送出；呈現是否忙碌在確認基準之後才查。基準正在等待續打的和牌呈現時，
     * [dispatchAndChain] 視為過期。
     * 命令的那一次權威寫入在交易內比對 [expectedGame]（見 [GameRepository.withExpectedGame]）。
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
        if (gameRepository.getGame(gameId) != expectedGame) return null
        if (presentationBusyGate.isBusy(gameId)) return null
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
     * @return 套用結果。過期，或命令回報的牌山摸完沒有後續處理時為 null。
     */
    private suspend fun dispatchExpectedCommand(
        gameId: Uuid,
        playerId: Uuid,
        command: GameCommand,
        expectedGame: Game,
    ): Outcome<Unit, GameError>? = when (
        val chained = dispatchAndChain(gameId, playerId, command, expectedGame) {
            dispatchExpectedCommandWrite(gameId, playerId, command, expectedGame)
        }
    ) {
        is Chained.Completed -> chained.result
        // 回報的牌山摸完沒有後續處理時視為過期：不改試後備命令，也不調整計時。
        is Chained.Unfollowed, Chained.Stale -> null
    }

    /**
     * 在交易內比對 [expectedGame] 後執行命令的權威寫入。
     *
     * @param gameId 場地識別碼。
     * @param playerId 行動者。
     * @param command 要提交的命令。
     * @param expectedGame 決策依據。
     * @return 套用結果。比對不符時為 null。
     * @throws RuleContractViolationException 命令嘗試第二次權威寫入時。
     */
    private suspend fun dispatchExpectedCommandWrite(
        gameId: Uuid,
        playerId: Uuid,
        command: GameCommand,
        expectedGame: Game,
    ): Outcome<Unit, GameError>? {
        val conditional = try {
            gameRepository.withExpectedGame(gameId, expectedGame) { gameActionRouter(gameId, playerId, command) }
        } catch (violation: ExpectedGameWrittenTwiceException) {
            throw RuleContractViolationException(
                reasonId = GameAbortReasonIds.AUTOMATIC_DECISION_FAILED,
                diagnostic = "Automated command ${command::class.simpleName} by $playerId attempted a second authoritative write; first write may be committed: ${violation.message}",
                cause = violation,
            )
        }
        return when (conditional) {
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
     * - 命令讓對局進入下一局，或場地已換成另一場之後才記錄時，不記到新的一局。
     *
     * @param gameId 對局識別碼。
     * @param playerId 完成決策的玩家。
     * @param sent 送出命令時讀到的對局，用來辨認同一局（場地、場次、局序與開局世代）。
     * @param timedOut 這次決策是否因逾時由伺服器代打。否則是玩家自己或自己開啟的自動操作完成。
     */
    private suspend fun recordRoundActivity(gameId: Uuid, playerId: Uuid, sent: Game, timedOut: Boolean) {
        gameRepository.updateGame(gameId) { game ->
            if (game == null || !game.isSameRoundAs(sent) || game.isAi(playerId)) return@updateGame game to Unit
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
     * 對局是否接受命令見 [acceptsPlayerCommand]：等待續打的和牌呈現時一律拒絕；規則選擇視窗開著，或已排定
     * [Game.pendingTransition] 時，除了 [GameCommand.SubmitRuleDecision] 以外一律拒絕。讀到時先判斷一次，命令本身的寫入再由
     * [CommandWriteGuard] 在交易內判斷，系統銜接不受守門。命令與其後的銜接在本局收尾的登記範圍內執行，見 [RoundConclusionClaims]。
     *
     * 帶 [expectedGame] 時：
     *
     * - 讀到的權威遊戲不是 [expectedGame] 就不分派，回傳 [Chained.Stale]。
     * - 上述拒絕判斷與結算前桌況都取自這次讀到的遊戲。
     * - 回傳拒絕前再讀一次權威遊戲，已不是 [expectedGame] 時改回傳 [Chained.Stale]。
     * - 因等待續打的和牌呈現而拒絕時，一律回傳 [Chained.Stale]，不視為命令失敗。
     *
     * 命令回報牌山摸完時，回報的場地必須是 [gameId]，而且只在對局仍是回報的局面時接著處理；場地不符，或接著處理時發現已過期，
     * 回傳 [Chained.Unfollowed]；判定過期之前已提交的結算與已發布的呈現保留，命令只是不再做後續銜接。
     *
     * @param gameId 對局識別碼。
     * @param playerId 發出命令的玩家識別碼。
     * @param command 欲分派的命令。
     * @param expectedGame 自動決策所依據的遊戲。真人命令為 null。
     * @param dispatchCommand 實際分派 [command] 的方式。回傳 null 代表命令因過期而沒有執行，此時不做任何系統銜接。
     * @return 命令的執行結果。已過期或 [dispatchCommand] 回傳 null 時為 [Chained.Stale]。
     */
    private suspend fun dispatchAndChain(
        gameId: Uuid,
        playerId: Uuid,
        command: GameCommand,
        expectedGame: Game?,
        dispatchCommand: suspend () -> Outcome<Unit, GameError>?,
    ): Chained = claims.withScope(gameId) {
        val current = gameRepository.getGame(gameId)
        if (expectedGame != null && current != expectedGame) return@withScope Chained.Stale
        val game = current ?: return@withScope Chained.Completed(Outcome.Error(GameError.GameNotFound(gameId)))
        val ruleSubmission = command is GameCommand.SubmitRuleDecision
        if (!acceptsPlayerCommand(game, ruleSubmission)) {
            if (expectedGame != null) {
                if (game.pendingTransition is PendingGameTransition.AwaitContinuationPresentation) return@withScope Chained.Stale
                if (gameRepository.getGame(gameId) != expectedGame) return@withScope Chained.Stale
            }
            return@withScope Chained.Completed(Outcome.Error(GameError.UnsupportedAction(gameId, playerId)))
        }
        val previousState = game.tableState
        val result = when (val guarded = runGuardedCommand(gameId, ruleSubmission) { dispatchCommand() }) {
            is GuardedCommandResult.Completed -> guarded.value ?: return@withScope Chained.Stale
            GuardedCommandResult.Rejected ->
                return@withScope if (expectedGame != null) Chained.Stale else Chained.Completed(Outcome.Error(GameError.UnsupportedAction(gameId, playerId)))
        }

        val error = (result as? Outcome.Error)?.error
        when {
            error is GameError.WallExhausted -> {
                // 回報必須屬於這個場地；不符時不依它解析、排程或呈現任何東西。
                if (error.gameId != gameId || error.basis.gameId != gameId) return@withScope Chained.Unfollowed(result)
                when (val followUp = roundConclusionFollowUp.afterWallExhausted(error.basis)) {
                    WallExhaustedFollowUp.Handled -> Chained.Completed(result)
                    WallExhaustedFollowUp.Stale -> Chained.Unfollowed(result)
                    is WallExhaustedFollowUp.Aborted -> Chained.Completed(followUp.error)
                }
            }
            result is Outcome.Success -> Chained.Completed(roundConclusionFollowUp.afterCommandSucceeded(gameId, previousState) ?: result)
            else -> Chained.Completed(result)
        }
    }

    /** [dispatchAndChain] 的結果。 */
    private sealed interface Chained {
        /**
         * 命令與系統銜接已完成。
         *
         * @property result 命令或取代它的中止結果。
         */
        data class Completed(val result: Outcome<Unit, GameError>) : Chained

        /**
         * 命令回報牌山摸完，但回報指向別的場地，或接著處理時發現已不是對局目前的局面，命令不再做後續銜接。
         * 判定過期之前已提交的結算與已發布的呈現保留。
         * 真人命令只收到這個回饋，不調整計時；自動命令視為過期。
         *
         * @property feedback 命令回報的牌山摸完。
         */
        data class Unfollowed(val feedback: Outcome.Error<GameError>) : Chained

        /** 命令因過期而沒有執行或結果被捨棄，沒有任何系統銜接。 */
        data object Stale : Chained
    }

    private companion object {
        /** 命令因 blocking presentation 暫時不可執行時使用的穩定原因 ID。 */
        const val PRESENTATION_BUSY_REASON_ID = "mahjongcraft:presentation_busy"

        /** [driveAutomatedPlayers] 的最大迭代次數，避免收斂性 bug 讓自動操作鏈路無限跑下去。 */
        const val MAX_ITERATIONS = 5000
    }
}
