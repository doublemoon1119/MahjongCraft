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
import com.doublemoon1119.mahjongcraft.flow.server.game.repository.MatchReplacedException
import com.doublemoon1119.mahjongcraft.flow.server.game.repository.acceptsPlayerCommand
import com.doublemoon1119.mahjongcraft.flow.server.game.repository.expectedMatchScopeFor
import com.doublemoon1119.mahjongcraft.flow.server.game.repository.getGameVersioned
import com.doublemoon1119.mahjongcraft.flow.server.game.repository.runGuardedCommand
import com.doublemoon1119.mahjongcraft.flow.server.game.repository.stoppingOnMatchReplaced
import com.doublemoon1119.mahjongcraft.flow.server.game.repository.withExpectedMatch
import com.doublemoon1119.mahjongcraft.flow.server.game.service.GameAbortHandler
import com.doublemoon1119.mahjongcraft.flow.server.game.service.GameDecisionAvailabilityService
import com.doublemoon1119.mahjongcraft.flow.server.game.usecase.AdvanceAutomaticRuleDecisionUseCase
import com.doublemoon1119.mahjongcraft.flow.server.game.usecase.AdvanceRoundUseCase
import com.doublemoon1119.mahjongcraft.flow.server.game.usecase.BeginRuleDecisionUseCase
import com.doublemoon1119.mahjongcraft.flow.server.game.usecase.ReturnToRoomUseCase
import com.doublemoon1119.mahjongcraft.flow.server.game.usecase.abortIfCurrent
import com.doublemoon1119.mahjongcraft.flow.server.game.usecase.isSameRoundAs
import com.doublemoon1119.mahjongcraft.flow.server.state.VenueCommitReceipt
import com.doublemoon1119.mahjongcraft.flow.server.state.VersionedGame
import com.doublemoon1119.mahjongcraft.flow.server.state.collectingCommitReceipts
import com.doublemoon1119.mahjongcraft.flow.server.state.deferringCommitFailures
import com.doublemoon1119.mahjongcraft.logic.table.TableState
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
     * 命令與它的銜接只屬於讀到的那一場（見 [withExpectedMatch]）。命令寫入之前場地已沒有這一場時，回傳 [GameError.GameNotFound]；
     * 命令已套用之後才換場時，命令的結果照常回傳，之後的銜接、計時校正與活動記錄不寫入新的一場。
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
        return withExpectedMatch(gameId, game.matchId) {
            stoppingOnMatchReplaced(onReplaced = { Outcome.Error(GameError.GameNotFound(gameId)) }) {
                if (!decisionAvailabilityService.reconcile(gameId)) {
                    return@withExpectedMatch Outcome.Error(GameError.UnsupportedAction(gameId, playerId, PRESENTATION_BUSY_REASON_ID))
                }
                if (playerId in game.forcedAutoPlayPlayerIds) {
                    return@withExpectedMatch Outcome.Error(GameError.ForcedAutoPlayActive(playerId, gameId))
                }
                val result = dispatchAndReconcile(gameId, playerId, command)
                if (result is Outcome.Success && initiatedByPlayer) recordRoundActivity(gameId, playerId, game, timedOut = false)
                result
            }
        }
    }

    /**
     * 平台依 [expectedGame] 替真人送出機械動作（例如伺服器替真人自動摸牌），只在權威遊戲仍是 [expectedGame] 時套用。
     *
     * - 與 [dispatch] 一樣做系統銜接並調整計時，不接著驅動自動連鎖，也不算玩家這一局主動操作過。
     * - 只屬於 [expectedGame] 這一場，見 [withExpectedMatch]；場地已沒有這一場時視為過期。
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
        withExpectedMatch(gameId, expectedGame.matchId) {
            stoppingOnMatchReplaced(onReplaced = { null }) {
                if (!decisionAvailabilityService.reconcile(gameId)) return@withExpectedMatch null
                val input = gameRepository.getGameVersioned(gameId)
                if (input.game != expectedGame) return@withExpectedMatch null
                if (playerId in expectedGame.forcedAutoPlayPlayerIds) return@withExpectedMatch Outcome.Error(GameError.ForcedAutoPlayActive(playerId, gameId))
                val result = guardProgress(input) { dispatchExpectedCommand(gameId, playerId, command, expectedGame)?.result }
                    ?: return@withExpectedMatch null
                reconcileAfter(gameId, playerId, result)
                result
            }
        }
    }

    /**
     * 依序驅動強制自動操作、真人自動設定與 AI，直到目前沒有任何自動決策需要執行。
     *
     * - 每一步以它提交的交易回執判斷進展，沒有提交、或這一步要求停止（過期、中止未被採用等）時便停止。
     * - 本次推進只屬於原場次，同一場地已開新場時不繼續操作。
     * - 超過 [maxAutomatedSteps] 仍未收斂時，只在最後一步提交的對局仍屬於原場次、而且之後沒有其他寫入時中止原場次並記錄診斷，
     *   否則只結束本輪。
     * - 開局、逾時與定期檢查都經 [AutomatedAdvanceManager] 呼叫，沒有真人送出命令時仍能推進。
     * - 強制自動操作只鎖住逾時當下那一次決策。命令成功後才解除 [Game.forcedAutoPlayPlayerIds] 的標記，
     *   並校正下一次決策計時。失敗時不提前把操作權交還給玩家。
     * - 每次迭代開始前都用 [presentationBusyGate] 確認目前沒有需要等待的呈現。
     *   連莊／過莊可能在迴圈中途觸發新一局的開局呈現（[advanceRoundUseCase] 銜接呼叫）。
     *   逐次檢查讓迴圈在呈現開始後停下，不在開局呈現結束前驅動新莊家的自動摸牌，等下次心跳或玩家操作再重新呼叫。
     *
     * @param gameId 欲推進的遊戲。
     * @param maxAutomatedSteps 一輪最多推進的步數，用完時視為無法收斂。
     */
    internal suspend fun driveAutomatedPlayers(gameId: Uuid, maxAutomatedSteps: Int = MAX_ITERATIONS) {
        val matchId = currentMatchId(gameId) ?: return
        driveAutomatedPlayers(gameId, matchId, maxAutomatedSteps)
    }

    /**
     * 同 [driveAutomatedPlayers]，只推進 [matchId] 這一場。場地已沒有這一場時不推進。
     *
     * @param gameId 欲推進的遊戲。
     * @param matchId 這一輪推進的場次，例如呼叫端這一輪先讀到的場次。
     * @param maxAutomatedSteps 一輪最多推進的步數，用完時視為無法收斂。
     */
    internal suspend fun driveAutomatedPlayers(gameId: Uuid, matchId: Uuid, maxAutomatedSteps: Int = MAX_ITERATIONS) = deferringCommitFailures {
        driveAutomatedPlayersWithin(gameId, matchId, maxAutomatedSteps)
    }

    /**
     * [driveAutomatedPlayers] 的本體。交易提交後才發生的嚴重錯誤由 [driveAutomatedPlayers] 在收尾完成後丟出。
     *
     * @param gameId 欲驅動的對局。
     * @param matchId 這一輪推進的場次。
     * @param maxAutomatedSteps 一輪最多推進的步數。
     */
    private suspend fun driveAutomatedPlayersWithin(gameId: Uuid, matchId: Uuid, maxAutomatedSteps: Int) {
        var lastReceipt: VenueCommitReceipt? = null
        repeat(maxAutomatedSteps) {
            if (currentMatchId(gameId) != matchId) return
            val step = deferringCommitFailures { advanceStep(gameId, matchId) }
            if (!step.progressed) return
            lastReceipt = step.lastReceipt
            // 已排入下一段轉移或呈現忙碌時維持原本的交接節奏，留待後續恢復入口。
            if (gameRepository.getGame(gameId)?.pendingTransition != null || presentationBusyGate.isBusy(gameId)) return
        }
        // 最後一步提交的對局若已屬於另一場（例如開始前已換場），不替它中止。
        val basis = lastReceipt?.afterImage?.takeIf { it.game?.matchId == matchId } ?: return
        abortGameUseCase.abortIfCurrent(basis, GameAbortReasonIds.AUTOMATIC_DECISION_FAILED, "Automatic progression exceeded $maxAutomatedSteps steps")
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
     * - 呈現忙碌、沒有可執行決策、自動提交或接續的收尾已過期、中止（不論是否採用）、場地已換成另一場，或這一步沒有提交任何改變權威
     *   [Game] 的交易時，立即停止。
     * - 不會等待下一步，適合由外部逐次收集自動操作事件並以背壓控制推進速度。
     * - 只經 [AutomatedAdvanceManager.runExclusive] 呼叫。
     *
     * 一步分成三段，只有第一段與第三段讀寫權威狀態，等待 AI 策略時不讀寫：
     * 1. [prepareAutomatedStep]：完成不需要等待的處理；輪到 AI 時只擷取決策需要的資料。
     * 2. [computeAutomatedDecision]：問 AI 策略，只用擷取的資料。
     * 3. [commitAutomatedDecision]：只在權威 [Game] 仍是擷取時的遊戲時提交結果，或以擷取時的版本條件中止失敗的場次。
     *
     * 失敗的處理見 [abortForFailure]：有規則失敗依據的失敗以依據的版本條件中止，其餘可隔離的失敗原樣往外丟。
     *
     * @param gameId 欲推進的遊戲。
     * @return 這一步提交了改變權威 [Game] 的交易，而且沒有要求停止時為 `true`。過期、中止（不論是否採用）、場地已換成另一場或沒有可做的事時為
     *   `false`，即使停止之前已提交其他寫入。
     */
    internal suspend fun advanceAutomatedPlayerStep(gameId: Uuid): Boolean = deferringCommitFailures {
        val matchId = currentMatchId(gameId) ?: return@deferringCommitFailures false
        advanceStep(gameId, matchId).progressed
    }

    /**
     * 推進一步，收集這一步三段在這個協程情境提交、改變這個場地對局的交易回執。其他場地與這一步以外的寫入不計入。
     *
     * 整步在 [matchId] 的預期場次範圍內執行（見 [withExpectedMatch]）：場地已沒有這一場時，這一步的任何寫入（命令、銜接、計時校正、
     * 解除代打、回房等）都不發生，這一步停止。
     *
     * @param gameId 欲推進的遊戲。
     * @param matchId 這一輪推進的場次。
     * @return 這一步的結果。
     */
    private suspend fun advanceStep(gameId: Uuid, matchId: Uuid): AutomatedStepOutcome {
        var lastReceipt: VenueCommitReceipt? = null
        val ruleFailures = RuleFailureLedger.open()
        val stopped = collectingCommitReceipts(onReceipt = { receipt -> if (receipt.venueId == gameId) lastReceipt = receipt }) {
            withExpectedMatch(gameId, matchId) {
                stoppingOnMatchReplaced(onReplaced = { true }) {
                    ruleFailures.track {
                        when (val prepared = prepareAutomatedStep(gameId, matchId, ruleFailures)) {
                            is PreparedStep.Done -> prepared.stopped
                            is PreparedStep.Compute -> !commitAutomatedDecision(prepared, computeAutomatedDecision(prepared), ruleFailures)
                        }
                    }
                }
            }
        }
        return AutomatedStepOutcome(lastReceipt = lastReceipt, stopped = stopped)
    }

    /**
     * 推進的第一段：依序完成不需要等待的處理；輪到 AI 時擷取決策需要的資料，不問策略。
     *
     * - 擷取前的處理失敗時，依這一步的規則失敗紀錄處理，見 [abortForFailure]。
     * - 擷取失敗時，只在權威對局的版本仍是擷取時的版本時中止。
     *
     * @param gameId 欲推進的遊戲。
     * @param matchId 這一輪推進的場次。
     * @param ruleFailures 這一步的規則失敗紀錄。
     * @return 已處理完的結果，或待計算的 AI 請求。
     */
    private suspend fun prepareAutomatedStep(gameId: Uuid, matchId: Uuid, ruleFailures: RuleFailureLedger): PreparedStep {
        val stepStart = gameRepository.getGame(gameId)?.takeIf { it.matchId == matchId } ?: return PreparedStep.Done(stopped = true)
        val prepared = try {
            prepareAutomatedStepUnchecked(gameId, stepStart)
        } catch (cancelled: CancellationException) {
            throw cancelled
        } catch (failure: Throwable) {
            if (!failurePolicy.isIsolatable(failure)) throw failure
            return PreparedStep.Done(stopped = abortForFailure(ruleFailures, gameId, failure).stopsStep())
        }
        return when (prepared) {
            is CaptureFailed -> PreparedStep.Done(stopped = abortForFailure(ruleFailures, gameId, prepared.failure).stopsStep())
            is PreparedStep -> prepared
        }
    }

    /**
     * [prepareAutomatedStep] 的本體。擷取前的處理失敗由外層處理，擷取失敗以 [CaptureFailed] 回傳。
     *
     * @param gameId 要推進的場地。
     * @param stepStart 步驟開始時的對局。這一步只處理這一場，寫入時的場次核對見 [advanceStep]。
     * @return 這一段的結果。
     */
    private suspend fun prepareAutomatedStepUnchecked(gameId: Uuid, stepStart: Game): PreparationResult {
        val matchId = stepStart.matchId
        if (!decisionAvailabilityService.reconcile(gameId)) return PreparedStep.Done(stopped = true)
        val stepBefore = gameRepository.getGame(gameId)?.takeIf { it.matchId == matchId } ?: return PreparedStep.Done(stopped = true)

        when (resumePending(gameId, matchId)) {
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
                if (converged) convergedFollowUp = roundConclusionFollowUp.afterRuleDecisionConverged(gameId, stepBefore.tableState)
            }
        }
        if (converged) return PreparedStep.Done(stopped = convergedFollowUp != RoundFollowUpResult.Handled)

        // 這一步只處理開始時的那一場；同一場地已換上新的一場時，不替新的一場決定、提交或中止。
        val ruleInput = gameRepository.getGameVersioned(gameId)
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
                    is RuleDecisionCapture.Ready -> PreparedStep.Done(stopped = !commitRuleDecision(capture.decision, stepBefore))
                    is RuleDecisionCapture.Pending -> PreparedStep.Compute(AutomatedDecisionRequest.RuleDecision(capture), ruleInput, stepBefore)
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
            val submitted = submitAutomatedDecision(gameId, playerId, command, ruleGame) ?: return PreparedStep.Done(stopped = true)
            if (submitted.result is Outcome.Success) {
                recordRoundActivity(gameId, playerId, stepBefore, timedOut = forced)
            }
            if (forced && submitted.result is Outcome.Success) {
                clearForcedAutoPlay(gameId, playerId)
                decisionAvailabilityService.reconcile(gameId, playerId)
            }
            if (submitted.stopped) return PreparedStep.Done(stopped = true)
            return PreparedStep.Done(stopped = resumeAfterCommand(gameId, matchId))
        }

        if (presentationBusyGate.isBusy(gameId)) return PreparedStep.Done(stopped = true)
        val turnInput = gameRepository.getGameVersioned(gameId)
        val turnGame = turnInput.game?.takeIf { it.matchId == matchId } ?: return PreparedStep.Done(stopped = true)
        // 擷取以這份對局為基準；讀到時已掛上待完成流程（例如等待續打的和牌呈現）就不代為摸打。
        if (turnGame.pendingTransition != null) return PreparedStep.Done(stopped = true)
        return when (val captured = capturing(turnInput) { aiTurnDriver.capture(turnGame) }) {
            is CaptureResult.Failed -> CaptureFailed(captured.failure)
            is CaptureResult.Captured ->
                captured.value
                    ?.let { PreparedStep.Compute(AutomatedDecisionRequest.Turn(it), turnInput, stepBefore) }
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
     * - 計算失敗時，只在權威對局的版本仍是擷取時的版本時中止，見 [abortForFailure]。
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

            is ComputedDecision.Failed -> !abortForFailure(ruleFailures, gameId, computed.failure).stopsStep()

            is ComputedDecision.Turn, is ComputedDecision.RuleDecision -> try {
                when (computed) {
                    is ComputedDecision.Turn -> {
                        val decision = computed.decision
                        val submitted = submitAutomatedDecision(gameId, decision.playerId, decision.command, decision.basis) ?: return false
                        !submitted.stopped && !resumeAfterCommand(gameId, decision.basis.matchId)
                    }

                    is ComputedDecision.RuleDecision -> commitRuleDecision(computed.decision, prepared.stepBefore)
                }
            } catch (cancelled: CancellationException) {
                throw cancelled
            } catch (failure: Throwable) {
                if (!failurePolicy.isIsolatable(failure)) throw failure
                !abortForFailure(ruleFailures, gameId, failure).stopsStep()
            }
        }
    }

    /**
     * 提交一筆自動規則選擇。參與者在強制自動操作名單內時，提交成功後解除名單、記錄逾時並校正計時；逾時記錄不含 AI。
     *
     * @param decision 要提交的規則選擇。
     * @param stepBefore 這一步開始時的遊戲，用來辨認要記錄的同一局。
     * @return 這一步沒有要求停止時為 true。提交已過期、呈現忙碌或已嘗試中止時為 false。
     */
    private suspend fun commitRuleDecision(decision: AutomatedRuleDecision, stepBefore: Game): Boolean {
        val gameId = decision.basis.id
        val submitted = submitAutomatedDecision(gameId, decision.playerId, decision.command, decision.basis) ?: return false
        if (decision.clearsForcedAutoPlay && submitted.result is Outcome.Success) {
            clearForcedAutoPlay(gameId, decision.playerId)
            recordRoundActivity(gameId, decision.playerId, stepBefore, timedOut = true)
            decisionAvailabilityService.reconcile(gameId, decision.playerId)
        }
        return !submitted.stopped
    }

    /**
     * 自動命令已套用後，呈現閒置時接續待完成流程。呈現忙碌時不接續，只確認場地仍是這一場。
     *
     * @param gameId 場地識別碼。
     * @param matchId 命令所屬的場次。
     * @return 接續要求停止這一步，或呈現忙碌而場地已沒有這一場時為 true，見 [resumePending]。
     */
    private suspend fun resumeAfterCommand(gameId: Uuid, matchId: Uuid): Boolean = if (presentationBusyGate.isBusy(gameId)) {
        currentMatchId(gameId) != matchId
    } else {
        resumePending(gameId, matchId) == ResumeResult.STOPPED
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
     * - 收斂場地目前的那一場。進入時讀到的場次之後被取代或移除時，不替新的一場收斂或寫入，見 [withExpectedMatch]。
     * - 回傳 `true` 代表偵測到待完成的流程：已執行收斂、因契約矛盾而嘗試中止該場（以讀到待完成流程時的版本條件中止），
     *   或收斂途中場地已沒有那一場。呼叫端這一輪不再驅動自動操作，不對無法執行的同一步無限重試。
     *
     * @param gameId 欲收斂待完成流程的對局。
     * @return 是否偵測到待完成的遊戲流程。
     */
    suspend fun resumePendingGameTransition(gameId: Uuid): Boolean {
        val matchId = currentMatchId(gameId) ?: return false
        return resumePendingGameTransition(gameId, matchId)
    }

    /**
     * 同 [resumePendingGameTransition]，只收斂 [matchId] 這一場。場地已沒有這一場時回傳 true，呼叫端這一輪不再驅動自動操作。
     *
     * @param gameId 欲收斂待完成流程的對局。
     * @param matchId 呼叫端這一輪讀到的場次。
     * @return 是否偵測到待完成的遊戲流程，或場地已沒有這一場。
     */
    internal suspend fun resumePendingGameTransition(gameId: Uuid, matchId: Uuid): Boolean = resumePending(gameId, matchId) != ResumeResult.NONE

    /**
     * 收斂 [matchId] 這一場的待完成流程，見 [resumePendingGameTransition]。交易提交後才發生的嚴重錯誤在收尾完成後丟出。
     *
     * 整段在 [matchId] 的預期場次範圍內執行：場地已沒有對局或已換成另一場時為 [ResumeResult.STOPPED]，不寫入。
     *
     * @param gameId 欲收斂待完成流程的對局。
     * @param matchId 只收斂這一場的待完成流程。
     * @return 收斂的結果。
     */
    private suspend fun resumePending(gameId: Uuid, matchId: Uuid): ResumeResult = deferringCommitFailures {
        withExpectedMatch(gameId, matchId) {
            stoppingOnMatchReplaced(onReplaced = { ResumeResult.STOPPED }) { resumePendingGameTransitionWithin(gameId, matchId) }
        }
    }

    /**
     * [resumePending] 的本體。
     *
     * @param gameId 欲收斂待完成流程的對局。
     * @param matchId 只收斂這一場的待完成流程。
     * @return 收斂的結果。
     */
    private suspend fun resumePendingGameTransitionWithin(gameId: Uuid, matchId: Uuid): ResumeResult {
        endUnclaimedContinuationWait(gameId, matchId)?.let { return it }
        if (presentationBusyGate.isBusy(gameId)) return ResumeResult.NONE
        // 中途胡牌的呈現不一定阻塞其他玩家繼續摸打（因此 driveAutomatedPlayers 刻意不查這一項），但本局要等
        // 它結束才真的換局，否則尚未呈現完的結算會被新一局的開局呈現取代。
        if (presentationBusyGate.isPresentingContinuingWin(gameId)) return ResumeResult.NONE
        pendingTransitionMutex.lock()
        try {
            val input = gameRepository.getGameVersioned(gameId)
            val basis = input.game?.takeIf { it.matchId == matchId } ?: return ResumeResult.STOPPED
            // 等鎖或讀取期間，其他工作可能已預備結算呈現並提交結算；讀到對局後再確認一次，呈現排入前不接續。
            if (presentationBusyGate.isBusy(gameId) || presentationBusyGate.isPresentingContinuingWin(gameId)) return ResumeResult.NONE
            val transition = basis.pendingTransition ?: return ResumeResult.NONE
            // 排定的流程要等規則選擇視窗關閉後才接續。
            if (basis.pendingRuleDecision != null) return ResumeResult.NONE
            // 提交它的一般流程正在接續，恢復不搶先。
            if (claims.isClaimed(basis)) return ResumeResult.NONE
            val resumed = guardProgress(input) {
                val result = when (transition) {
                    PendingGameTransition.SettleExhaustiveDraw -> roundConclusionFollowUp.settleExhaustiveDraw(basis).toResumeOutcome()

                    is PendingGameTransition.ConcludeRound -> roundConclusionFollowUp.concludeRound(basis, transition).toResumeOutcome()

                    is PendingGameTransition.BeginRoundEndDecision -> roundConclusionFollowUp.beginRoundEndDecision(basis, transition).toResumeOutcome()

                    is PendingGameTransition.AwaitContinuationPresentation ->
                        roundConclusionFollowUp.endContinuationPresentationWait(basis, transition).toResumeOutcome()

                    PendingGameTransition.AdvanceRound -> {
                        when (val result = advanceRoundUseCase(basis)) {
                            is Outcome.Success -> Outcome.Success(Unit)
                            is Outcome.Error -> result
                        }
                    }

                    PendingGameTransition.ReturnToRoom -> {
                        when (val result = returnToRoomUseCase(gameId, pendingOnly = true)) {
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
                    ).also { it.attributeToRule(input) }
                }
                result
            }
            return resumed.toResumeResult()
        } finally {
            pendingTransitionMutex.unlock()
        }
    }

    /**
     * 把收斂一次待完成流程的結果換成 [ResumeResult]。過期與中止（包括已採用的中止）都要求停止。
     *
     * @return 成功時為 [ResumeResult.CONTINUED]，其餘為 [ResumeResult.STOPPED]。
     */
    private fun Outcome<Unit, GameError>?.toResumeResult(): ResumeResult = if (this is Outcome.Success) ResumeResult.CONTINUED else ResumeResult.STOPPED

    /**
     * 移除沒有工作接續的續打等待（[PendingGameTransition.AwaitContinuationPresentation]），例如接續的工作中途失敗或伺服器重啟後。
     *
     * - 在一般呈現忙碌與規則選擇視窗的檢查之前處理：移除只讓續打開始，之後的摸打與選擇仍各自等呈現閒置。
     * - 提交它的工作仍在接續（登記中）時不搶先。
     * - 以讀到的那一局與那一次等待條件式移除；失敗依原場次處理，不每拍重試同一個矛盾。
     *
     * @param gameId 場地識別碼。
     * @param matchId 只移除這一場的等待。
     * @return 移除的結果，提交它的工作仍在接續時為 [ResumeResult.NONE]。場地已沒有 [matchId] 這一場時為 [ResumeResult.STOPPED]，
     *   不再查詢呈現。沒有等待時為 null。
     */
    private suspend fun endUnclaimedContinuationWait(gameId: Uuid, matchId: Uuid): ResumeResult? {
        val input = gameRepository.getGameVersioned(gameId)
        val basis = input.game?.takeIf { it.matchId == matchId } ?: return ResumeResult.STOPPED
        val wait = basis.pendingTransition as? PendingGameTransition.AwaitContinuationPresentation ?: return null
        if (claims.isClaimed(basis)) return ResumeResult.NONE
        return guardProgress(input) { roundConclusionFollowUp.endContinuationPresentationWait(basis, wait).toResumeOutcome() }.toResumeResult()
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
        val input = gameRepository.getGameVersioned(gameId)
        if (input.game == null) return Outcome.Error(GameError.GameNotFound(gameId))
        var unfollowed: Outcome.Error<GameError>? = null
        val result = guardProgress(input) {
            when (val chained = dispatchAndChain(gameId, playerId, command, expectedGame = null) { gameActionRouter(gameId, playerId, command) }) {
                is Chained.Completed -> chained.result
                is Chained.Unfollowed -> chained.feedback.also { unfollowed = it }
                Chained.Stale -> null
            }
        }
        // 沒有後續處理的牌山摸完只回傳回饋，不依最新桌況調整計時。
        if (result != null && result === unfollowed) return result
        val applied = requireNotNull(result) { "An unconditional dispatch is never stale" }
        // 真人命令的結果已確定；校正時場地已換場也照常回傳。
        reconcileAfter(gameId, playerId, applied)
        return applied
    }

    /**
     * 送出依 [expectedGame] 決定的自動命令，只在權威遊戲仍是 [expectedGame] 時套用。
     *
     * 權威遊戲已不是 [expectedGame]，或呈現忙碌時不送出；呈現是否忙碌在確認基準之後、主要命令與後備各自送出之前都查一次。基準正在等待續打的和牌呈現時，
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
     * 主要命令與後備都被拒絕，或找不到安全的後備時是契約矛盾，以送出前讀到的對局與版本條件中止，見 [guardProgress]。
     *
     * @return 命令或一次合法後備的結果，以及這一步是否要停止。過期、呈現忙碌，或後備被拒時對局已改變為 null。契約矛盾時結果為中止錯誤，中止依據已過期時為
     *   [GameError.GameNotFound]。
     */
    private suspend fun submitAutomatedDecision(
        gameId: Uuid,
        playerId: Uuid,
        command: GameCommand,
        expectedGame: Game,
    ): SubmittedDecision? {
        val input = gameRepository.getGameVersioned(gameId)
        if (input.game != expectedGame) return null
        if (presentationBusyGate.isBusy(gameId)) return null
        var followUpStopped = false
        val result = guardProgress(input) {
            val dispatched = dispatchExpectedCommand(gameId, playerId, command, expectedGame) ?: return@guardProgress null
            followUpStopped = dispatched.stopped
            val first = dispatched.result
            if (first !is Outcome.Error || !first.error.allowsFallback()) return@guardProgress first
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
            val redispatched = dispatchExpectedCommand(gameId, playerId, fallback, expectedGame) ?: return@guardProgress null
            followUpStopped = redispatched.stopped
            val retried = redispatched.result
            if (retried is Outcome.Error && retried.error.allowsFallback()) {
                // 後備被拒時對局已改變：拒絕可能來自新的局面，不中止，這一步停止。
                if (gameRepository.getGameVersioned(gameId).version != input.version) return@guardProgress null
                throw RuleContractViolationException(
                    reasonId = GameAbortReasonIds.AUTOMATIC_DECISION_FAILED,
                    diagnostic = "Fallback ${fallback::class.simpleName} was rejected: ${retried.error::class.simpleName}",
                ).also { it.attributeToRule(input) }
            }
            retried
        } ?: return null
        val stillCurrent = reconcileAfter(gameId, playerId, result)
        return SubmittedDecision(result = result, stopped = followUpStopped || result.stopsStep() || !stillCurrent)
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

        is GameError.UnsupportedAction -> reasonId != PRESENTATION_BUSY_REASON_ID

        else -> false
    }

    /**
     * 只為主要命令建立一次條件式寫入範圍，後備與系統銜接不共用舊範圍。
     *
     * @param gameId 場地識別碼。
     * @param playerId 行動者。
     * @param command 要提交的命令。
     * @param expectedGame 決策依據。
     * @return 套用結果與接續是否過期。命令過期，或命令回報的牌山摸完沒有後續處理時為 null。
     */
    private suspend fun dispatchExpectedCommand(
        gameId: Uuid,
        playerId: Uuid,
        command: GameCommand,
        expectedGame: Game,
    ): Chained.Completed? = when (
        val chained = dispatchAndChain(gameId, playerId, command, expectedGame) {
            dispatchExpectedCommandWrite(gameId, playerId, command, expectedGame)
        }
    ) {
        is Chained.Completed -> chained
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
     * @throws RuleContractViolationException 命令嘗試第二次權威寫入時，附上第一次寫入留下的依據，見
     *   [ExpectedGameWrittenTwiceException.basis]。
     * @throws ExpectedGameWrittenTwiceException 命令嘗試第二次權威寫入，而第一次寫入沒有正常完成時。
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
            // 第一次寫入沒有正常完成時沒有中止依據，原樣往外丟，不以送出前的對局中止。
            val basis = violation.basis ?: throw violation
            throw RuleContractViolationException(
                reasonId = GameAbortReasonIds.AUTOMATIC_DECISION_FAILED,
                diagnostic = "Automated command ${command::class.simpleName} by $playerId attempted a second authoritative write; first write may be committed: ${violation.message}",
                cause = violation,
            ).also { it.attributeToRule(basis) }
        }
        return when (conditional) {
            is ExpectedGameResult.Applied -> conditional.value
            ExpectedGameResult.Stale -> null
        }
    }

    /**
     * 保護命令或系統銜接，把有規則失敗依據的失敗轉成條件中止。正常拒絕與過期結果保持原語意。
     *
     * - 取消與無法隔離的失敗原樣外傳。
     * - 依據只來自實際執行規則的邊界，或流程自己判定的契約矛盾。其他地方丟出的契約矛盾（[RuleContractViolationException]）
     *   不在這裡補上依據。
     * - 用例回報的 [GameError.InvalidMatchProgression] 是流程判定的契約矛盾，以 [input]（這次操作開始前讀到的對局與版本）為依據。
     *   之後只要同一場地有改變對局的採用寫入，中止就不會被採用。
     * - 其餘處理見 [abortForFailure]。
     *
     * @param T 用例成功結果型別。
     * @param input 這次操作開始前讀到的對局與版本。
     * @param block 要保護的命令或系統銜接。
     * @return 原結果，或中止結果。過期仍為 null。
     */
    private suspend fun <T> guardProgress(input: VersionedGame, block: suspend () -> Outcome<T, GameError>?): Outcome<T, GameError>? {
        val ruleFailures = RuleFailureLedger.open()
        return try {
            ruleFailures.track {
                val result = block()
                val progressionError = (result as? Outcome.Error)?.error as? GameError.InvalidMatchProgression
                if (progressionError != null) {
                    throw RuleContractViolationException(GameAbortReasonIds.INVALID_PROGRESSION, progressionError.reason).also { it.attributeToRule(input) }
                }
                result
            }
        } catch (cancelled: CancellationException) {
            throw cancelled
        } catch (failure: Throwable) {
            if (!failurePolicy.isIsolatable(failure)) throw failure
            abortForFailure(ruleFailures, input.venueId, failure)
        }
    }

    /**
     * 依這次操作的規則失敗紀錄處理可隔離的失敗，見 [RuleFailureLedger]。
     *
     * - 有依據時，只在權威對局的版本仍是依據的版本時中止。依據之後有任何寫入時不中止，只回報未採用的診斷。
     * - 沒有依據的失敗不是規則造成的，例如儲存或通知故障：不中止，原樣丟出，由呼叫端回報。
     * - 兩種情況都處置了這一次失敗，見 [RuleFailureLedger.claim]。
     *
     * @param ruleFailures 涵蓋失敗發生處的規則失敗紀錄。
     * @param venueId 失敗所屬的場地。其他場地的依據不採用。
     * @param failure 可隔離的失敗。
     * @return 中止錯誤。依據已過期而沒有中止時為 [GameError.GameNotFound]。
     * @throws Throwable 沒有這個場地的依據時丟出 [failure]。
     */
    private suspend fun abortForFailure(ruleFailures: RuleFailureLedger, venueId: Uuid, failure: Throwable): Outcome.Error<GameError> {
        val evidence = ruleFailures.claim(failure, venueId) ?: throw failure
        val reasonId = (failure as? RuleContractViolationException)?.reasonId ?: GameAbortReasonIds.RULE_EXECUTION_FAILED
        return if (abortGameUseCase.abortIfCurrent(evidence, reasonId, failure)) {
            Outcome.Error(GameError.MatchAborted(evidence.venueId, reasonId))
        } else {
            Outcome.Error(GameError.GameNotFound(evidence.venueId))
        }
    }

    /**
     * 分派命令與系統銜接完成後，依最終權威桌況調整決策計時器。
     *
     * 成功命令會將 [playerId] 視為完成一次決策，結算舊 timer。失敗命令只進行狀態校正，不重設該玩家
     * 已存在的基本思考時間。機械摸牌成功前沒有 timer，但完成後仍會透過相同流程建立自己回合的新 timer。
     *
     * 在預期場次範圍內呼叫時，校正之前或校正完成時場地已沒有這一場，就不替新的一場校正，回傳 false；命令的結果由呼叫端決定如何回報。
     *
     * @param gameId 對局識別碼。
     * @param playerId 發出命令的玩家識別碼。
     * @param result 命令執行結果。
     * @return 校正完成時場地仍是這一場為 true。
     */
    private suspend fun reconcileAfter(
        gameId: Uuid,
        playerId: Uuid,
        result: Outcome<Unit, GameError>,
    ): Boolean = stoppingOnMatchReplaced(onReplaced = { false }) {
        decisionAvailabilityService.reconcile(
            gameId = gameId,
            completedPlayerId = playerId.takeIf { result is Outcome.Success },
        )
        expectedMatchScopeFor(gameId)?.checkBeforeWrite(gameRepository.getGame(gameId))
        true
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
        stoppingOnMatchReplaced(onReplaced = {}) { recordRoundActivityWithin(gameId, playerId, sent, timedOut) }
    }

    /**
     * [recordRoundActivity] 的寫入。
     *
     * @param gameId 對局識別碼。
     * @param playerId 完成決策的玩家。
     * @param sent 送出命令時讀到的對局。
     * @param timedOut 這次決策是否因逾時由伺服器代打。
     */
    private suspend fun recordRoundActivityWithin(gameId: Uuid, playerId: Uuid, sent: Game, timedOut: Boolean) {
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
     * - 命令的第一筆寫入在交易內也確認呈現閒置；呈現已開始忙碌時不寫入，回傳 [Chained.Stale]。
     *
     * 在預期場次範圍內（見 [withExpectedMatch]）讀到的已是另一場或沒有對局時，丟出 [MatchReplacedException]，不依讀到的對局拒絕或分派。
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
        // 讀到的已是另一場時，不依它的資格拒絕或分派。
        expectedMatchScopeFor(gameId)?.checkBeforeWrite(current)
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
        // 自動命令的寫入也要在呈現閒置時發生：最後一次檢查之後才開始的呈現，在交易內擋下。
        val isBusy = if (expectedGame != null) ({ presentationBusyGate.isBusy(gameId) }) else null
        val guarded = runGuardedCommand(gameId = gameId, ruleSubmission = ruleSubmission, isBusy = isBusy) { dispatchCommand() }
        val result = when (guarded) {
            is GuardedCommandResult.Completed -> guarded.value ?: return@withScope Chained.Stale
            GuardedCommandResult.Rejected ->
                return@withScope if (expectedGame != null) Chained.Stale else Chained.Completed(Outcome.Error(GameError.UnsupportedAction(gameId, playerId)))
        }

        val error = (result as? Outcome.Error)?.error
        // 命令已套用之後場地才換場時，命令的結果照常回傳，銜接停止。
        stoppingOnMatchReplaced(onReplaced = { if (result is Outcome.Error && error is GameError.WallExhausted) Chained.Unfollowed(result) else Chained.Completed(result, stopped = true) }) {
            chainFollowUp(gameId, previousState, result)
        }
    }

    /**
     * [dispatchAndChain] 在命令套用之後的系統銜接。
     *
     * @param gameId 對局識別碼。
     * @param previousState 命令前的桌況。
     * @param result 命令的結果。
     * @return 銜接後的結果。
     */
    private suspend fun chainFollowUp(gameId: Uuid, previousState: TableState, result: Outcome<Unit, GameError>): Chained {
        val error = (result as? Outcome.Error)?.error
        return when {
            error is GameError.WallExhausted -> {
                // 回報必須屬於這個場地；不符時不依它解析、排程或呈現任何東西。
                if (error.gameId != gameId || error.basis.gameId != gameId) return Chained.Unfollowed(result)
                when (val followUp = roundConclusionFollowUp.afterWallExhausted(error.basis)) {
                    RoundFollowUpResult.Handled -> Chained.Completed(result)
                    RoundFollowUpResult.Stale -> Chained.Unfollowed(result)
                    is RoundFollowUpResult.Aborted -> Chained.Completed(followUp.error)
                }
            }
            result is Outcome.Success -> when (val followUp = roundConclusionFollowUp.afterCommandSucceeded(gameId, previousState)) {
                RoundFollowUpResult.Handled -> Chained.Completed(result)
                RoundFollowUpResult.Stale -> Chained.Completed(result, stopped = true)
                is RoundFollowUpResult.Aborted -> Chained.Completed(followUp.error)
            }
            else -> Chained.Completed(result)
        }
    }

    /** 收斂一次待完成流程的結果。 */
    private enum class ResumeResult {
        /** 沒有可收斂的待完成流程，或還不能收斂（呈現忙碌、規則選擇開著、提交它的工作仍在接續）。 */
        NONE,

        /** 已收斂，這一步可以繼續。 */
        CONTINUED,

        /** 偵測到待完成流程，但收斂過期、中止，或場地已換成另一場，這一步停止。 */
        STOPPED,
    }

    /** [dispatchAndChain] 的結果。 */
    private sealed interface Chained {
        /**
         * 命令與系統銜接已完成。
         *
         * @property result 命令或取代它的中止結果。
         * @property stopped 命令已套用，但接續的本局收尾已過期。真人命令照常收到結果；自動推進停止這一輪。
         */
        data class Completed(val result: Outcome<Unit, GameError>, val stopped: Boolean = false) : Chained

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

        /** [driveAutomatedPlayers] 預設的最大迭代次數，避免收斂性 bug 讓自動操作鏈路無限跑下去。 */
        const val MAX_ITERATIONS = 5000
    }
}
