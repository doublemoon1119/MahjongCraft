package com.doublemoon1119.mahjongcraft.flow.server.game.command

import com.doublemoon1119.mahjongcraft.flow.common.error.platform.ExtensionFailurePolicy
import com.doublemoon1119.mahjongcraft.flow.common.game.model.Game
import com.doublemoon1119.mahjongcraft.flow.common.game.model.GameCommand
import com.doublemoon1119.mahjongcraft.flow.common.game.model.GameError
import com.doublemoon1119.mahjongcraft.flow.common.game.model.PendingGameTransition
import com.doublemoon1119.mahjongcraft.flow.common.game.model.RuleDecisionTiming
import com.doublemoon1119.mahjongcraft.flow.common.game.model.platform.GameAbortReasonIds
import com.doublemoon1119.mahjongcraft.flow.common.game.service.GamePresentationBusyGate
import com.doublemoon1119.mahjongcraft.flow.common.result.Outcome
import com.doublemoon1119.mahjongcraft.flow.server.api.extension.v0.RuleContractViolationException
import com.doublemoon1119.mahjongcraft.flow.server.game.automation.AiTurnDriver
import com.doublemoon1119.mahjongcraft.flow.server.game.automation.AutomatedDecisionRequest
import com.doublemoon1119.mahjongcraft.flow.server.game.automation.AutomatedStepOutcome
import com.doublemoon1119.mahjongcraft.flow.server.game.automation.AutomaticDecisionDriver
import com.doublemoon1119.mahjongcraft.flow.server.game.automation.AutomaticGameCommandResolver
import com.doublemoon1119.mahjongcraft.flow.server.game.automation.CaptureFailed
import com.doublemoon1119.mahjongcraft.flow.server.game.automation.CaptureResult
import com.doublemoon1119.mahjongcraft.flow.server.game.automation.ComputedDecision
import com.doublemoon1119.mahjongcraft.flow.server.game.automation.ForcedAutoPlayDriver
import com.doublemoon1119.mahjongcraft.flow.server.game.automation.HumanAction
import com.doublemoon1119.mahjongcraft.flow.server.game.automation.PreparationResult
import com.doublemoon1119.mahjongcraft.flow.server.game.automation.PreparedStep
import com.doublemoon1119.mahjongcraft.flow.server.game.automation.RuleDecisionAiDriver
import com.doublemoon1119.mahjongcraft.flow.server.game.automation.SubmittedDecision
import com.doublemoon1119.mahjongcraft.flow.server.game.conclusion.RoundConclusionClaims
import com.doublemoon1119.mahjongcraft.flow.server.game.decision.GameDecisionAvailabilityService
import com.doublemoon1119.mahjongcraft.flow.server.game.repository.GameExpectation
import com.doublemoon1119.mahjongcraft.flow.server.game.repository.GameRepository
import com.doublemoon1119.mahjongcraft.flow.server.game.repository.ProgressionChain
import com.doublemoon1119.mahjongcraft.flow.server.game.repository.RuleFailureLedger
import com.doublemoon1119.mahjongcraft.flow.server.game.repository.VenueWorkSupersededException
import com.doublemoon1119.mahjongcraft.flow.server.game.repository.attributeToRule
import com.doublemoon1119.mahjongcraft.flow.server.game.repository.getGameVersioned
import com.doublemoon1119.mahjongcraft.flow.server.game.repository.ruleStep
import com.doublemoon1119.mahjongcraft.flow.server.game.repository.stoppingWhenSuperseded
import com.doublemoon1119.mahjongcraft.flow.server.game.repository.withExpectedMatch
import com.doublemoon1119.mahjongcraft.flow.server.game.round.RoundConclusionFollowUp
import com.doublemoon1119.mahjongcraft.flow.server.game.round.RoundFollowUpResult
import com.doublemoon1119.mahjongcraft.flow.server.game.ruledecision.AdvanceAutomaticRuleDecisionUseCase
import com.doublemoon1119.mahjongcraft.flow.server.game.ruledecision.AutomatedRuleDecision
import com.doublemoon1119.mahjongcraft.flow.server.game.ruledecision.BeginRuleDecisionUseCase
import com.doublemoon1119.mahjongcraft.flow.server.game.ruledecision.RuleDecisionCapture
import com.doublemoon1119.mahjongcraft.flow.server.game.step.GameplayAdmission
import com.doublemoon1119.mahjongcraft.flow.server.state.venue.VersionedGame
import kotlinx.coroutines.CancellationException
import kotlin.uuid.Uuid
/**
 * 自動推進的一步：依序收斂待完成流程、規則選擇、強制自動操作、真人自動設定與 AI 決策，見 [advanceStep]。
 *
 * @property gameRepository 權威對局數據倉庫。
 * @property commands 提交自動命令與規則失敗中止。
 * @property recovery 一步開始時與命令之後收斂待完成流程。
 * @property aiTurnDriver 擷取下一個該行動的 AI 玩家需要的資料，並據此決定命令。
 * @property forcedAutoPlayDriver 找出下一個必須由伺服器固定操作的真人玩家與命令。
 * @property automaticDecisionDriver 找出下一個由真人玩家本局自動設定立即執行的命令。
 * @property decisionAvailabilityService 一步開始時校正決策計時。
 * @property presentationBusyGate 呈現忙碌時不擷取、不提交。
 * @property automaticCommandResolver 主要命令被拒時取得安全的後備命令。
 * @property failurePolicy 判斷失敗是否能隔離。
 * @property ruleDecisionAiDriver 選出下一位由伺服器代為提交規則選擇的參與者，並決定提交內容。
 * @property advanceAutomaticRuleDecisionUseCase 收斂無須玩家輸入的規則選擇步驟。
 * @property beginRuleDecisionUseCase 開啟摸牌後的規則選擇視窗。
 * @property claims 規則選擇收斂在本局收尾的登記範圍內執行。
 * @property roundConclusionFollowUp 規則選擇收斂後的本局收尾。
 * @property gameplayAdmission AI 算出結果之後、提交之前等到准許遊戲推進。
 */
internal class AutomatedStepRunner(
    private val gameRepository: GameRepository,
    private val commands: GameCommandChain,
    private val recovery: PendingTransitionRecovery,
    private val aiTurnDriver: AiTurnDriver,
    private val forcedAutoPlayDriver: ForcedAutoPlayDriver,
    private val automaticDecisionDriver: AutomaticDecisionDriver?,
    private val decisionAvailabilityService: GameDecisionAvailabilityService,
    private val presentationBusyGate: GamePresentationBusyGate,
    private val automaticCommandResolver: AutomaticGameCommandResolver,
    private val failurePolicy: ExtensionFailurePolicy,
    private val ruleDecisionAiDriver: RuleDecisionAiDriver,
    private val advanceAutomaticRuleDecisionUseCase: AdvanceAutomaticRuleDecisionUseCase,
    private val beginRuleDecisionUseCase: BeginRuleDecisionUseCase,
    private val claims: RoundConclusionClaims,
    private val roundConclusionFollowUp: RoundConclusionFollowUp,
    private val gameplayAdmission: GameplayAdmission,
) {
    /**
     * 在 [chain] 內推進一步，以推進鏈在這一步接受的回執判斷提交與進展。
     *
     * 整步在推進鏈場次的預期場次範圍內執行（見 [withExpectedMatch]）：場地已沒有這一場時，這一步的任何寫入（命令、銜接、計時校正、
     * 回房等）都不發生，這一步停止。
     *
     * @param chain 這一輪的推進鏈。
     * @return 這一步的結果。
     */
    internal suspend fun advanceStep(chain: ProgressionChain): AutomatedStepOutcome {
        val gameId = chain.gameId
        val matchId = chain.matchId
        val receiptsBefore = chain.receiptCount
        val progressBefore = chain.progressCount
        val ruleFailures = RuleFailureLedger.open()
        val stopped = withExpectedMatch(gameId, matchId, chain.loadGeneration) {
            stoppingWhenSuperseded(onSuperseded = { true }) {
                ruleFailures.track {
                    when (val prepared = prepareAutomatedStep(gameId, matchId, ruleFailures)) {
                        is PreparedStep.Done -> prepared.stopped
                        is PreparedStep.Compute -> {
                            val computed = computeAutomatedDecision(prepared)
                            gameplayAdmission.awaitOpen()
                            !commitAutomatedDecision(prepared, computed, ruleFailures)
                        }
                    }
                }
            }
        }
        return AutomatedStepOutcome(
            committed = chain.receiptCount > receiptsBefore,
            lastProgress = chain.lastProgress.takeIf { chain.progressCount > progressBefore },
            stopped = stopped,
        )
    }

    /**
     * 推進的第一段：依序完成不需要等待的處理；輪到 AI 時擷取決策需要的資料，不問策略。
     *
     * - 擷取前的處理失敗時，依這一步的規則失敗紀錄處理，見 [GameCommandChain.abortForFailure]。
     * - 擷取失敗時，只在權威對局的版本仍是擷取時的版本時中止。
     *
     * @param gameId 欲推進的遊戲。
     * @param matchId 這一輪推進的場次。
     * @param ruleFailures 這一步的規則失敗紀錄。
     * @return 已處理完的結果，或待計算的 AI 請求。
     */
    private suspend fun prepareAutomatedStep(gameId: Uuid, matchId: Uuid, ruleFailures: RuleFailureLedger): PreparedStep {
        val stepStart = commands.readChecked(gameId).game?.takeIf { it.matchId == matchId } ?: return PreparedStep.Done(stopped = true)
        val prepared = try {
            prepareAutomatedStepUnchecked(gameId, stepStart)
        } catch (cancelled: CancellationException) {
            throw cancelled
        } catch (superseded: VenueWorkSupersededException) {
            throw superseded
        } catch (failure: Throwable) {
            if (!failurePolicy.isIsolatable(failure)) throw failure
            return PreparedStep.Done(stopped = commands.abortForFailure(ruleFailures, gameId, failure).stopsStep())
        }
        return when (prepared) {
            is CaptureFailed -> PreparedStep.Done(stopped = commands.abortForFailure(ruleFailures, gameId, prepared.failure).stopsStep())
            is PreparedStep -> prepared
        }
    }

    /**
     * [prepareAutomatedStep] 的本體。擷取前的處理失敗由外層處理，擷取失敗以 [CaptureFailed] 回傳。
     *
     * 摸牌後的規則選擇視窗：
     * - 通常由命令的接續以命令的局面開窗。接續在開窗之前被取消或失敗時，這裡為場地目前符合條件的局面開窗。
     * - 先接續待完成的流程（例如局末的收尾）才開窗；有待完成的流程時不開窗。
     * - 開窗不帶命令的局面，只以推進鏈核對：讀到局面之後有其他寫入、換成新的一場或重新載入時，開窗的寫入被拒，這一步停止。
     *
     * @param gameId 要推進的場地。
     * @param stepStart 步驟開始時的對局。這一步只處理這一場，寫入時的場次核對見 [advanceStep]。
     * @return 這一段的結果。
     */
    private suspend fun prepareAutomatedStepUnchecked(gameId: Uuid, stepStart: Game): PreparationResult {
        val matchId = stepStart.matchId
        if (!decisionAvailabilityService.reconcile(gameId)) return PreparedStep.Done(stopped = true)
        if (commands.readChecked(gameId).game?.matchId != matchId) return PreparedStep.Done(stopped = true)

        when (recovery.resumePending(gameId, matchId)) {
            ResumeResult.NONE -> Unit
            ResumeResult.CONTINUED -> return PreparedStep.Done(stopped = false)
            ResumeResult.STOPPED -> return PreparedStep.Done(stopped = true)
        }
        when (val opened = beginRuleDecisionUseCase(gameId, RuleDecisionTiming.DRAW_FOLLOW_UP)) {
            // 開窗過期或已中止：不再替這一步做自動選擇或代打。
            is Outcome.Error -> return PreparedStep.Done(stopped = true)
            is Outcome.Success -> if (opened.value) return PreparedStep.Done(stopped = false)
        }
        var convergedFollowUp: RoundFollowUpResult = RoundFollowUpResult.Handled
        val converged = claims.withScope(gameId) {
            advanceAutomaticRuleDecisionUseCase(gameId).also { converged ->
                if (converged) convergedFollowUp = roundConclusionFollowUp.afterRuleDecisionConverged(gameId)
            }
        }
        if (converged) return PreparedStep.Done(stopped = convergedFollowUp != RoundFollowUpResult.Handled)

        // 這一步只處理開始時的那一場；同一場地已換上新的一場時，不替新的一場決定、提交或中止。
        val ruleInput = commands.readChecked(gameId)
        val ruleGame = ruleInput.game?.takeIf { it.matchId == matchId } ?: return PreparedStep.Done(stopped = true)
        // 等待續打的和牌呈現時，不代為提交續打的規則選擇；擷取與提交都以這份對局為基準。
        if (ruleGame.pendingTransition is PendingGameTransition.AwaitContinuationPresentation) return PreparedStep.Done(stopped = true)
        val participant = when (val selected = capturing(ruleInput) { ruleDecisionAiDriver.nextParticipant(ruleGame) }) {
            is CaptureResult.Failed -> return CaptureFailed(selected.failure)
            is CaptureResult.Captured -> selected.value
        }
        if (participant != null) {
            // AI 的資料在確認呈現閒置後才備齊；逾時真人的固定提交不受影響。
            if (ruleGame.isAi(participant) && presentationBusyGate.isBusy(gameId)) return PreparedStep.Done(stopped = true)
            return when (val captured = capturing(ruleInput) { ruleDecisionAiDriver.capture(ruleGame, participant) }) {
                is CaptureResult.Failed -> CaptureFailed(captured.failure)

                is CaptureResult.Captured -> when (val capture = captured.value) {
                    // 規則沒有解析器時，選擇視窗維持等待。
                    null -> PreparedStep.Done(stopped = true)
                    is RuleDecisionCapture.Ready -> PreparedStep.Done(stopped = !commitRuleDecision(capture.decision))
                    is RuleDecisionCapture.Pending -> PreparedStep.Compute(AutomatedDecisionRequest.RuleDecision(capture), ruleInput)
                }
            }
        }

        // 規則選擇仍在等待參與者提交時，暫停一般自動決策，直到選擇步驟完成。
        if (ruleGame.pendingRuleDecision != null) return PreparedStep.Done(stopped = true)
        // 本局正在收尾（例如登記中、呈現忙碌而尚未接續），不再代為摸打。
        if (ruleGame.pendingTransition != null) return PreparedStep.Done(stopped = true)

        // 代打與真人自動設定都以 ruleGame 決定並提交；找不到安全命令等失敗也只在權威對局的版本仍是 ruleInput 時中止。
        val resolved = capturing(ruleInput) {
            forcedAutoPlayDriver.resolveNextAction(ruleGame)?.let { HumanAction(it.first, it.second, forced = true) }
                ?: automaticDecisionDriver?.resolveNextAction(ruleGame)?.let { HumanAction(it.first, it.second, forced = false) }
        }
        val humanAction = when (resolved) {
            is CaptureResult.Failed -> return CaptureFailed(resolved.failure)
            is CaptureResult.Captured -> resolved.value
        }
        if (humanAction != null) {
            val (playerId, command, forced) = humanAction
            val completion = if (forced) DecisionCompletion.TIMED_OUT else DecisionCompletion.ACTIVE
            val source = if (forced) HumanCommandSource.FORCED else HumanCommandSource.AUTOMATIC_CONTROL
            val submitted = submitAutomatedDecision(gameId, playerId, command, ruleGame, completion, source) ?: return PreparedStep.Done(stopped = true)
            if (submitted.stopped) return PreparedStep.Done(stopped = true)
            return PreparedStep.Done(stopped = resumeAfterCommand(gameId, matchId))
        }

        if (presentationBusyGate.isBusy(gameId)) return PreparedStep.Done(stopped = true)
        val turnInput = commands.readChecked(gameId)
        val turnGame = turnInput.game?.takeIf { it.matchId == matchId } ?: return PreparedStep.Done(stopped = true)
        // 擷取以這份對局為基準；讀到時已掛上待完成流程（例如等待續打的和牌呈現）就不代為摸打。
        if (turnGame.pendingTransition != null) return PreparedStep.Done(stopped = true)
        return when (val captured = capturing(turnInput) { aiTurnDriver.capture(turnGame) }) {
            is CaptureResult.Failed -> CaptureFailed(captured.failure)
            is CaptureResult.Captured ->
                captured.value
                    ?.let { PreparedStep.Compute(AutomatedDecisionRequest.Turn(it), turnInput) }
                    ?: PreparedStep.Done(stopped = true)
        }
    }

    /**
     * 推進的第二段：問 AI 策略。只用擷取的資料，不讀寫權威狀態。
     *
     * @param prepared 第一段擷取的請求與擷取時的對局版本。
     * @return 決策、沒有決策（這一局已有策略呼叫正在計算），或附有擷取時依據的失敗。取消與無法隔離的失敗原樣外傳。
     */
    private suspend fun computeAutomatedDecision(prepared: PreparedStep.Compute): ComputedDecision {
        val decided = capturing(prepared.input) {
            when (val request = prepared.request) {
                is AutomatedDecisionRequest.Turn -> aiTurnDriver.decide(request.request)?.let(ComputedDecision::Turn)
                is AutomatedDecisionRequest.RuleDecision -> ruleDecisionAiDriver.decide(request.pending)?.let(ComputedDecision::RuleDecision)
            }
        }
        return when (decided) {
            is CaptureResult.Captured -> decided.value ?: ComputedDecision.NoDecision
            is CaptureResult.Failed -> ComputedDecision.Failed(decided.failure)
        }
    }

    /**
     * 推進的第三段：提交第二段的結果。
     *
     * - 決策只在權威 [Game] 仍是擷取時的遊戲時提交；過期時這一步停止，也不做任何後續銜接。
     * - 計算失敗時，只在權威對局的版本仍是擷取時的版本時中止，見 [GameCommandChain.abortForFailure]。
     * - 提交途中的失敗同樣依這一步的紀錄處理。
     *
     * @param prepared 第一段的結果。
     * @param computed 第二段的結果。
     * @param ruleFailures 這一步的規則失敗紀錄。
     * @return 這一步沒有要求停止時為 true。
     */
    private suspend fun commitAutomatedDecision(prepared: PreparedStep.Compute, computed: ComputedDecision, ruleFailures: RuleFailureLedger): Boolean {
        val gameId = prepared.request.basis.id
        return when (computed) {
            ComputedDecision.NoDecision -> false

            is ComputedDecision.Failed -> !commands.abortForFailure(ruleFailures, gameId, computed.failure).stopsStep()

            is ComputedDecision.Turn, is ComputedDecision.RuleDecision -> try {
                when (computed) {
                    is ComputedDecision.Turn -> {
                        val decision = computed.decision
                        // AI 的回合；AI 的命令不回報來源。
                        val submitted = submitAutomatedDecision(
                            gameId = gameId,
                            playerId = decision.playerId,
                            command = decision.command,
                            expectedGame = decision.basis,
                            completion = null,
                            source = HumanCommandSource.FORCED,
                        ) ?: return false
                        !submitted.stopped && !resumeAfterCommand(gameId, decision.basis.matchId)
                    }

                    is ComputedDecision.RuleDecision -> commitRuleDecision(computed.decision)
                }
            } catch (cancelled: CancellationException) {
                throw cancelled
            } catch (superseded: VenueWorkSupersededException) {
                throw superseded
            } catch (failure: Throwable) {
                if (!failurePolicy.isIsolatable(failure)) throw failure
                !commands.abortForFailure(ruleFailures, gameId, failure).stopsStep()
            }
        }
    }

    /**
     * 提交一筆自動規則選擇。參與者在強制自動操作名單內時，採用這次選擇的那一筆寫入一併解除名單並記錄逾時，見 [DecisionCompletion.TIMED_OUT]。
     *
     * @param decision 要提交的規則選擇。
     * @return 這一步沒有要求停止時為 true。提交已過期、呈現忙碌或已嘗試中止時為 false。
     */
    private suspend fun commitRuleDecision(decision: AutomatedRuleDecision): Boolean {
        val completion = DecisionCompletion.TIMED_OUT.takeIf { decision.clearsForcedAutoPlay }
        // 伺服器替參與者提交規則選擇：真人只在逾時時由伺服器提交。
        val submitted = submitAutomatedDecision(
            gameId = decision.basis.id,
            playerId = decision.playerId,
            command = decision.command,
            expectedGame = decision.basis,
            completion = completion,
            source = HumanCommandSource.FORCED,
        ) ?: return false
        return !submitted.stopped
    }

    /**
     * 自動命令已套用後，呈現閒置時接續待完成流程。呈現忙碌時不接續，只確認場地仍是這一場。
     *
     * @param gameId 場地識別碼。
     * @param matchId 命令所屬的場次。
     * @return 接續要求停止這一步，或呈現忙碌而場地已沒有這一場時為 true，見 [PendingTransitionRecovery.resumePending]。
     */
    private suspend fun resumeAfterCommand(gameId: Uuid, matchId: Uuid): Boolean = if (presentationBusyGate.isBusy(gameId)) {
        gameRepository.getGame(gameId)?.matchId != matchId
    } else {
        recovery.resumePending(gameId, matchId) == ResumeResult.STOPPED
    }

    /**
     * 自動命令或中止的結果是否要求停止這一步：過期（null）、對局已不存在或中止依據已過期（[GameError.GameNotFound]），或已採用的中止
     * （[GameError.MatchAborted]）。已採用的中止有提交，仍要求停止這一輪。
     *
     * @return 要停止時為 true。
     */
    private fun Outcome<*, GameError>?.stopsStep(): Boolean {
        val error = (this as? Outcome.Error)?.error
        return this == null || error is GameError.GameNotFound || error is GameError.MatchAborted
    }

    /**
     * 執行擷取或計算，把可隔離的失敗轉成結果。失敗附上 [input] 作為規則失敗的依據，見 [ruleStep]。取消與無法隔離的失敗原樣外傳。
     *
     * @param T 結果型別。
     * @param input 擷取或計算使用的對局與版本。
     * @param block 擷取或計算。
     * @return 結果或可隔離的失敗。
     */
    private suspend fun <T> capturing(input: VersionedGame, block: suspend () -> T): CaptureResult<T> = try {
        CaptureResult.Captured(ruleStep(input) { block() })
    } catch (cancelled: CancellationException) {
        throw cancelled
    } catch (superseded: VenueWorkSupersededException) {
        throw superseded
    } catch (failure: Throwable) {
        if (!failurePolicy.isIsolatable(failure)) throw failure
        CaptureResult.Failed(failure)
    }

    /**
     * 送出依 [expectedGame] 決定的自動命令，只在權威遊戲仍是 [expectedGame] 時套用。
     *
     * 權威遊戲已不是 [expectedGame]，或呈現忙碌時不送出；呈現是否忙碌在確認基準之後、主要命令與後備各自送出之前都查一次。基準正在等待續打的和牌呈現時，
     * [GameCommandChain.dispatchAndChain] 視為過期。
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
     * @param completion 主要命令與後備共用，見 [GameCommandChain.dispatchAndChain]。
     * @param source 主要命令與後備共用，見 [GameCommandChain.dispatchAndChain]。
     * 主要命令與後備都被拒絕，或找不到安全的後備時是契約矛盾，以送出前讀到的對局與版本條件中止，見 [GameCommandChain.guardProgress]。
     *
     * @return 命令或一次合法後備的結果，以及這一步是否要停止。過期、呈現忙碌，或後備被拒時對局已改變為 null。契約矛盾時結果為中止錯誤，中止依據已過期時為
     *   [GameError.GameNotFound]。
     */
    private suspend fun submitAutomatedDecision(
        gameId: Uuid,
        playerId: Uuid,
        command: GameCommand,
        expectedGame: Game,
        completion: DecisionCompletion?,
        source: HumanCommandSource,
    ): SubmittedDecision? {
        val input = commands.readChecked(gameId)
        if (input.game != expectedGame) return null
        if (presentationBusyGate.isBusy(gameId)) return null
        val primary = CommandAdoption().also { it.claim() }
        var fallbackAdoption: CommandAdoption? = null
        val guarded = commands.guardProgress(input) {
            val dispatched = commands.dispatchExpectedCommand(
                gameId = gameId,
                playerId = playerId,
                command = command,
                expectation = GameExpectation.SameGame(expectedGame),
                adoption = primary,
                onBehalfOfPlayer = false,
                completion = completion,
                source = source,
            )
                ?: return@guardProgress null
            val first = dispatched.result
            // 已有寫入生效時不改送後備：命令已經部分套用。
            if (dispatched.applied || first !is Outcome.Error || !first.error.allowsFallback()) return@guardProgress dispatched.reportingProgressionError()
            // 後備只用在同一份對局上：主要命令被拒之後有任何改變對局的寫入，或呈現開始忙碌時，這一步停止。
            if (gameRepository.getGameVersioned(gameId).version != input.version || presentationBusyGate.isBusy(gameId)) return@guardProgress null
            val fallback = ruleStep(input) { automaticCommandResolver.resolve(expectedGame.tableState, playerId) }
            if (presentationBusyGate.isBusy(gameId)) return@guardProgress null
            if (fallback == null || fallback == command || command is GameCommand.SubmitRuleDecision) {
                throw RuleContractViolationException(
                    reasonId = GameAbortReasonIds.AUTOMATIC_DECISION_FAILED,
                    diagnostic = "Automatic command ${command::class.simpleName} was rejected: ${first.error::class.simpleName}; no safe distinct fallback",
                ).also { it.attributeToRule(input) }
            }
            val secondary = CommandAdoption().also { it.claim() }
            fallbackAdoption = secondary
            val redispatched = commands.dispatchExpectedCommand(
                gameId = gameId,
                playerId = playerId,
                command = fallback,
                expectation = GameExpectation.SameGame(expectedGame),
                adoption = secondary,
                onBehalfOfPlayer = false,
                completion = completion,
                source = source,
            )
                ?: return@guardProgress null
            val retried = redispatched.result
            if (!redispatched.applied && retried is Outcome.Error && retried.error.allowsFallback()) {
                // 後備被拒時對局已改變：拒絕可能來自新的局面，不中止，這一步停止。
                if (gameRepository.getGameVersioned(gameId).version != input.version) return@guardProgress null
                throw RuleContractViolationException(
                    reasonId = GameAbortReasonIds.AUTOMATIC_DECISION_FAILED,
                    diagnostic = "Fallback ${fallback::class.simpleName} was rejected: ${retried.error::class.simpleName}",
                ).also { it.attributeToRule(input) }
            }
            redispatched.reportingProgressionError()
        } ?: return null
        val applied = primary.applied || fallbackAdoption?.applied == true
        val submitted = when (guarded) {
            // 沒有寫入生效的合法成功不算進展，這一步停止。
            is Outcome.Success -> guarded.value.let {
                SubmittedDecision(it.result, applied = it.applied, stopped = it.stopped || it.result.stopsStep() || (it.result is Outcome.Success && !it.applied))
            }
            // 中止（不論是否採用）一律停止這一步。
            is Outcome.Error -> SubmittedDecision(guarded, applied = applied, stopped = true)
        }
        val stillCurrent = commands.reconcileAfter(gameId)
        return if (stillCurrent) submitted else submitted.copy(stopped = true)
    }

    /**
     * 這個拒絕是否來自規則對命令本身的判斷，可以改送後備命令。對局不存在、已中止、呈現忙碌、強制自動操作中等流程結果不改送。
     *
     * @return 可以改送後備時為 true。
     */
    private fun GameError.allowsFallback(): Boolean = when (this) {
        is GameError.NotPlayersTurn,
        is GameError.IllegalAction,
        is GameError.PlayerNotInGame,
        is GameError.RuleDecisionUnavailable,
        is GameError.InvalidRuleDecisionSubmission,
        -> true

        is GameError.UnsupportedAction -> reasonId != GameFlowCoordinator.PRESENTATION_BUSY_REASON_ID

        else -> false
    }
}
