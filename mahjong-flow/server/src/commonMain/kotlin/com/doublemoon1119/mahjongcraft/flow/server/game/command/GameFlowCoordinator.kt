package com.doublemoon1119.mahjongcraft.flow.server.game.command

import com.doublemoon1119.mahjongcraft.flow.common.error.platform.ExtensionFailurePolicy
import com.doublemoon1119.mahjongcraft.flow.common.game.model.Game
import com.doublemoon1119.mahjongcraft.flow.common.game.model.GameCommand
import com.doublemoon1119.mahjongcraft.flow.common.game.model.GameError
import com.doublemoon1119.mahjongcraft.flow.common.game.model.PendingGameTransition
import com.doublemoon1119.mahjongcraft.flow.common.game.model.PlayerDecisionIdentity
import com.doublemoon1119.mahjongcraft.flow.common.game.model.RoundDecisionBasis
import com.doublemoon1119.mahjongcraft.flow.common.game.model.RuleDecisionTiming
import com.doublemoon1119.mahjongcraft.flow.common.game.model.platform.GameAbortReasonIds
import com.doublemoon1119.mahjongcraft.flow.common.game.service.GamePresentationBusyGate
import com.doublemoon1119.mahjongcraft.flow.common.game.service.PresentationReservation
import com.doublemoon1119.mahjongcraft.flow.common.result.Outcome
import com.doublemoon1119.mahjongcraft.flow.server.api.extension.RuleContractViolationException
import com.doublemoon1119.mahjongcraft.flow.server.api.extension.isDrawWindowOpenFor
import com.doublemoon1119.mahjongcraft.flow.server.game.abort.GameAbortHandler
import com.doublemoon1119.mahjongcraft.flow.server.game.abort.GameFailureDiagnosticsReporter
import com.doublemoon1119.mahjongcraft.flow.server.game.abort.abortIfCurrent
import com.doublemoon1119.mahjongcraft.flow.server.game.automation.AiTurnDriver
import com.doublemoon1119.mahjongcraft.flow.server.game.automation.AutomatedAdvanceManager
import com.doublemoon1119.mahjongcraft.flow.server.game.automation.AutomatedDecisionRequest
import com.doublemoon1119.mahjongcraft.flow.server.game.automation.AutomatedRoundOutcome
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
import com.doublemoon1119.mahjongcraft.flow.server.game.automation.SubmittedDecision
import com.doublemoon1119.mahjongcraft.flow.server.game.cleanup.CleanupStepRunner
import com.doublemoon1119.mahjongcraft.flow.server.game.conclusion.RoundConclusionClaims
import com.doublemoon1119.mahjongcraft.flow.server.game.conclusion.RoundConclusionCredential
import com.doublemoon1119.mahjongcraft.flow.server.game.decision.GameDecisionAvailabilityService
import com.doublemoon1119.mahjongcraft.flow.server.game.decision.PlayerActionContextResolver
import com.doublemoon1119.mahjongcraft.flow.server.game.decision.playerDecisionIdentity
import com.doublemoon1119.mahjongcraft.flow.server.game.repository.CommandCompletionMark
import com.doublemoon1119.mahjongcraft.flow.server.game.repository.CommandWriteGuard
import com.doublemoon1119.mahjongcraft.flow.server.game.repository.CommandWriteRejection
import com.doublemoon1119.mahjongcraft.flow.server.game.repository.ExpectedGameResult
import com.doublemoon1119.mahjongcraft.flow.server.game.repository.ExpectedGameWrittenTwiceException
import com.doublemoon1119.mahjongcraft.flow.server.game.repository.GameExpectation
import com.doublemoon1119.mahjongcraft.flow.server.game.repository.GameReading
import com.doublemoon1119.mahjongcraft.flow.server.game.repository.GameRepository
import com.doublemoon1119.mahjongcraft.flow.server.game.repository.GuardedCommandResult
import com.doublemoon1119.mahjongcraft.flow.server.game.repository.PresentationBusyDeferredException
import com.doublemoon1119.mahjongcraft.flow.server.game.repository.ProgressionChain
import com.doublemoon1119.mahjongcraft.flow.server.game.repository.VenueWorkSupersededException
import com.doublemoon1119.mahjongcraft.flow.server.game.repository.VersionedGameReader
import com.doublemoon1119.mahjongcraft.flow.server.game.repository.acceptsPlayerCommand
import com.doublemoon1119.mahjongcraft.flow.server.game.repository.checkVenueScopes
import com.doublemoon1119.mahjongcraft.flow.server.game.repository.expectedMatchScopeFor
import com.doublemoon1119.mahjongcraft.flow.server.game.repository.getGameVersioned
import com.doublemoon1119.mahjongcraft.flow.server.game.repository.isDecisionProgress
import com.doublemoon1119.mahjongcraft.flow.server.game.repository.progressionChainFor
import com.doublemoon1119.mahjongcraft.flow.server.game.repository.readGame
import com.doublemoon1119.mahjongcraft.flow.server.game.repository.runAdmitted
import com.doublemoon1119.mahjongcraft.flow.server.game.repository.runGuardedCommand
import com.doublemoon1119.mahjongcraft.flow.server.game.repository.stoppingWhenSuperseded
import com.doublemoon1119.mahjongcraft.flow.server.game.repository.whenPresentationIdle
import com.doublemoon1119.mahjongcraft.flow.server.game.repository.withExpectedDecision
import com.doublemoon1119.mahjongcraft.flow.server.game.repository.withExpectedMatch
import com.doublemoon1119.mahjongcraft.flow.server.game.repository.withProgressionChain
import com.doublemoon1119.mahjongcraft.flow.server.game.round.AdvanceRoundUseCase
import com.doublemoon1119.mahjongcraft.flow.server.game.round.RoundConclusionFollowUp
import com.doublemoon1119.mahjongcraft.flow.server.game.round.RoundFollowUpResult
import com.doublemoon1119.mahjongcraft.flow.server.game.round.toResumeOutcome
import com.doublemoon1119.mahjongcraft.flow.server.game.rulecall.RuleFailureLedger
import com.doublemoon1119.mahjongcraft.flow.server.game.rulecall.attributeToRule
import com.doublemoon1119.mahjongcraft.flow.server.game.rulecall.ruleStep
import com.doublemoon1119.mahjongcraft.flow.server.game.ruledecision.AdvanceAutomaticRuleDecisionUseCase
import com.doublemoon1119.mahjongcraft.flow.server.game.ruledecision.AutomatedRuleDecision
import com.doublemoon1119.mahjongcraft.flow.server.game.ruledecision.BeginRuleDecisionUseCase
import com.doublemoon1119.mahjongcraft.flow.server.game.ruledecision.RuleDecisionAiDriver
import com.doublemoon1119.mahjongcraft.flow.server.game.ruledecision.RuleDecisionCapture
import com.doublemoon1119.mahjongcraft.flow.server.game.start.ReturnToRoomHold
import com.doublemoon1119.mahjongcraft.flow.server.game.start.ReturnToRoomUseCase
import com.doublemoon1119.mahjongcraft.flow.server.state.deferringCommitFailures
import com.doublemoon1119.mahjongcraft.flow.server.state.venue.VenueCommitReceipt
import com.doublemoon1119.mahjongcraft.flow.server.state.venue.VenueLocks
import com.doublemoon1119.mahjongcraft.flow.server.state.venue.VenueWriteKind
import com.doublemoon1119.mahjongcraft.flow.server.state.venue.VersionedGame
import com.doublemoon1119.mahjongcraft.flow.server.state.venue.collectingCommitReceipts
import kotlinx.coroutines.CancellationException
import kotlin.uuid.Uuid

/**
 * 在 [GameActionRouter] 之上，自動銜接系統觸發 use case（一般流局結算、[AdvanceRoundUseCase] 等）的呼叫時機。
 * 呼叫端只需要送出玩家的 [GameCommand]，不需要自己判斷本局是否已經結束、該推進到下一局。
 *
 * 外部整合層應該呼叫這裡，不直接呼叫 [GameActionRouter]。後者只做單純分派，不含這裡的自動銜接邏輯。
 *
 * 銜接時機：
 * 1. **最終反應後 outcome／一般流局**：命令記錄了牌山已摸完（[PendingGameTransition.ResolveExhaustedWall]）時，接續
 *    [RoundConclusionFollowUp.resolveExhaustedWall] 解析規則專屬結果或進行一般流局結算；恢復流程也接手同一個待完成流程。
 * 2. **連莊/過莊**：任一命令生效後，交給 [RoundConclusionFollowUp.afterCommandApplied]。沒有開啟摸牌後的規則選擇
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
 * @property diagnostics 接收記錄牌山摸完之後沒有被採用的命令結果。
 * @property ruleDecisionAiDriver 選出下一位由伺服器代為提交規則選擇的參與者，並決定提交內容。
 * @property advanceAutomaticRuleDecisionUseCase 收斂無須玩家輸入的規則選擇步驟。
 * @property beginRuleDecisionUseCase 自動推進前開啟摸牌後的規則選擇視窗。
 * @property claims 一般流程登記的本局收尾。命令與規則選擇收斂在登記範圍內執行，接續自己提交的本局收尾；恢復流程不接手登記中的待完成流程。
 * @property returnToRoomHold 收斂回房流程時、呼叫 [returnToRoomUseCase] 之前的等待點。
 * @property gameplayAdmission 是否准許遊戲推進。[advanceRound] 與 [whileAdmitted] 在不准許時等待，它們的寫入只在准許時發生。
 * @property humanCommandObserver 接收被採用的真人命令與它的來源，見 [HumanCommandObserver]。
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
    private val diagnostics: GameFailureDiagnosticsReporter,
    private val ruleDecisionAiDriver: RuleDecisionAiDriver,
    private val advanceAutomaticRuleDecisionUseCase: AdvanceAutomaticRuleDecisionUseCase,
    private val beginRuleDecisionUseCase: BeginRuleDecisionUseCase,
    private val claims: RoundConclusionClaims,
    private val returnToRoomHold: ReturnToRoomHold,
    private val gameplayAdmission: GameplayAdmission,
    private val humanCommandObserver: HumanCommandObserver,
) {
    /** 避免玩家命令與恢復心跳同時重複執行同一個待完成流程。每張桌各自一把，一張桌的恢復卡住時不影響其他桌。 */
    private val pendingTransitionLocks = VenueLocks()

    /**
     * 目前等待或持有 [gameId] 恢復鎖的呼叫數。
     *
     * @param gameId 對局。
     * @return 呼叫數。沒有呼叫時為 0。
     */
    internal fun recoveryLockUsers(gameId: Uuid): Int = pendingTransitionLocks.usersOf(gameId)

    /** 依桌況解析操作權，用來確認對局仍在等玩家看到的決策。 */
    private val actionContexts = PlayerActionContextResolver()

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
     * @param initiatedByPlayer 玩家自己送出時為 true：採用他這次決策的那一筆寫入一併記成他這一局主動操作過，見 [Game.roundActivity]。
     *   平台代替玩家送出的機械動作，例如伺服器替真人自動摸牌，傳 false，不算玩家主動操作。
     * @param adoption 記錄命令是否已被對局接受。呼叫端需要在命令丟出例外或被取消後判斷時傳入，每次呼叫一份。
     * @param expectedDecision 玩家送出時看到的決策，見 [playerDecisionIdentity]。對局已不在等這個決策時，命令不執行，結果為
     *   [GameError.Superseded]，見 [dispatchCommand]。null 時依送出當下的局面執行。
     * @param expectedMatchId 送出依據的那一場，例如玩家點下的牌所屬的場次。讀到的對局不是這一場、或場地沒有對局時，命令不執行，結果為
     *   [GameError.Superseded]；之後的處理只屬於這一場，見 [dispatchCommand]。null 時屬於讀到的那一場。
     * @return 命令結果，見 [GameCommandResult]。
     * @throws IllegalStateException [adoption] 已用於另一次呼叫。
     * @throws Throwable 交易提交之後通知接收者時發生的不可隔離錯誤。命令的收尾（結算呈現交接與局間銜接）
     *   完成後才丟出，見 [deferringCommitFailures]。
     */
    suspend fun dispatch(
        gameId: Uuid,
        playerId: Uuid,
        command: GameCommand,
        initiatedByPlayer: Boolean = true,
        adoption: CommandAdoption = CommandAdoption(),
        expectedDecision: PlayerDecisionIdentity? = null,
        expectedMatchId: Uuid? = null,
    ): GameCommandResult {
        adoption.claim()
        val sameDecision = expectedDecision?.let { expected -> { game: Game -> game.playerDecisionIdentity(playerId, actionContexts) == expected } }
        return deferringCommitFailures { dispatchCommand(gameId, playerId, command, initiatedByPlayer, adoption, sameDecision, expectedMatchId) }
    }

    /**
     * [dispatch] 的本體。交易提交後才發生的嚴重錯誤由 [dispatch] 在收尾完成後丟出。
     *
     * 命令與它的銜接只屬於讀到的那一場（見 [withExpectedMatch]）。場地一開始就沒有對局時回傳 [GameError.GameNotFound]；確定命令結果之前
     * 偵測到那一場已被取代或移除時回傳 [GameError.Superseded]，已有寫入生效時仍算已接受；確定結果之後才偵測到換場時，命令的結果
     * 照常回傳，之後的銜接與計時校正不寫入新的一場。命令執行中換場、但命令照常回傳（例如沒有寫入的合法成功）時，
     * 結果以命令的回傳為準。命令之前的拒絕（決策暫停、送出者在強制自動操作名單內）也先確認場地仍是這一場。
     *
     * 送出者已在強制自動操作名單內時拒絕。讀到時先判斷一次，命令的寫入改變對局之前再在交易內判斷，見 [CommandWriteGuard]。
     *
     * 帶 [sameDecision] 時，對局已不在等送出者看到的決策，就不執行命令，回傳沒有生效的 [GameError.Superseded]，優先於一般拒絕：
     * - 命令之前的拒絕確定時、命令讀到對局時都檢查；命令的寫入改變對局之前再在交易內檢查。
     * - 入口讀不到對局時也是這個結果。
     * - 命令沒有改變對局就回傳（成功或一般拒絕）時，回傳前再檢查一次。中止對局、契約矛盾與牌山摸完的回報不改。
     * - 這個結果沒有寫入，不記錄活動。命令前後的計時校正照常依目前的對局進行，不算完成決策。
     *
     * 帶 [expectedMatchId] 時，讀到的對局不是那一場（或場地沒有對局）就不執行命令，回傳沒有生效的 [GameError.Superseded]；
     * 是那一場時，之後的處理以 [withExpectedMatch] 限定在那一場，所以換場發生在讀取之後也不會落到新的一場。
     *
     * @param gameId 對局 Uuid。
     * @param playerId 發起操作的玩家 Uuid。
     * @param command 欲執行的操作。
     * @param initiatedByPlayer 玩家自己送出時為 true。
     * @param adoption 記錄命令是否已被對局接受。
     * @param sameDecision 對局是否仍在等送出者看到的決策。必須快、不可阻塞、不讀寫權威狀態。null 時不檢查。
     * @param expectedMatchId 送出依據的那一場。null 時不檢查。
     * @return 命令結果。
     */
    private suspend fun dispatchCommand(
        gameId: Uuid,
        playerId: Uuid,
        command: GameCommand,
        initiatedByPlayer: Boolean,
        adoption: CommandAdoption,
        sameDecision: ((Game) -> Boolean)?,
        expectedMatchId: Uuid?,
    ): GameCommandResult {
        val read = gameRepository.getGameVersioned(gameId)
        val game = read.game ?: return if (sameDecision != null || expectedMatchId != null) decisionChanged(gameId) else notApplied(GameError.GameNotFound(gameId))
        if (expectedMatchId != null && game.matchId != expectedMatchId) return decisionChanged(gameId)
        return withExpectedMatch(gameId, game.matchId, read.version.loadGeneration) {
            stoppingWhenSuperseded(onSuperseded = { replacedDuring(gameId, adoption) }) {
                if (!decisionAvailabilityService.reconcile(gameId)) {
                    return@withExpectedMatch rejectedBeforeCommand(gameId, sameDecision, GameError.UnsupportedAction(gameId, playerId, PRESENTATION_BUSY_REASON_ID))
                }
                if (playerId in game.forcedAutoPlayPlayerIds) {
                    return@withExpectedMatch rejectedBeforeCommand(gameId, sameDecision, GameError.ForcedAutoPlayActive(playerId, gameId))
                }
                dispatchAndReconcile(
                    gameId = gameId,
                    playerId = playerId,
                    command = command,
                    adoption = adoption,
                    sameDecision = sameDecision,
                    completion = DecisionCompletion.ACTIVE.takeIf { initiatedByPlayer },
                    source = if (initiatedByPlayer) HumanCommandSource.PLAYER else HumanCommandSource.SERVER_ACTION,
                )
            }
        }
    }

    /**
     * 命令之前的拒絕：先確認這份工作沒有被取代（見 [checkVenueScopes]），再確認對局仍在等送出者看到的決策。
     *
     * @param gameId 場地。
     * @param sameDecision 見 [dispatchCommand]。
     * @param error 拒絕的原因。
     * @return 決策已改變時為 [decisionChanged]，否則為這個拒絕。
     * @throws VenueWorkSupersededException 場地已沒有這一場，或推進鏈已不能接續。
     */
    private suspend fun rejectedBeforeCommand(gameId: Uuid, sameDecision: ((Game) -> Boolean)?, error: GameError): GameCommandResult {
        val read = gameRepository.getGameVersioned(gameId)
        checkVenueScopes(read)
        val current = read.game
        return if (current != null && sameDecision?.invoke(current) == false) decisionChanged(gameId) else notApplied(error)
    }

    /**
     * 對局已不在等送出者看到的決策，命令沒有執行。
     *
     * @param gameId 場地。
     * @return 沒有生效的 [GameError.Superseded]，銜接停止。
     */
    private fun decisionChanged(gameId: Uuid): GameCommandResult = GameCommandResult(
        outcome = Outcome.Error(GameError.Superseded(gameId)),
        applied = false,
        followUp = CommandFollowUp.Stopped,
    )

    /**
     * 命令執行期間場地已沒有送出時的那一場：主命令已回傳時保留它的結果，否則為 [GameError.Superseded]。銜接沒有做完。
     *
     * @param gameId 場地。
     * @param adoption 這次命令的接受紀錄。
     * @return 命令結果。
     */
    private fun replacedDuring(gameId: Uuid, adoption: CommandAdoption): GameCommandResult = GameCommandResult(
        outcome = adoption.mainOutcome ?: Outcome.Error(GameError.Superseded(gameId)),
        applied = adoption.applied,
        followUp = CommandFollowUp.Stopped,
    )

    /**
     * 命令沒有執行或沒有生效時的結果。
     *
     * @param error 拒絕的原因。
     * @return 命令結果。
     */
    private fun notApplied(error: GameError): GameCommandResult = GameCommandResult(Outcome.Error(error), applied = false, followUp = CommandFollowUp.Completed)

    /**
     * 同一刻讀取場地的權威對局，作為平台之後代送命令或中止的讀取點，見 [dispatchOnBehalf] 與 [GameAbortHandler.abortIfCurrent]。
     *
     * @param gameId 場地。
     * @return 讀取點。場地沒有對局時為 null。
     */
    suspend fun readGame(gameId: Uuid): GameReading? = gameRepository.readGame(gameId)

    /**
     * 逐場讀取所有場地的權威對局，見 [readGame]。
     *
     * 每個讀取點各自是同一刻讀到的對局與版本，不同場地之間不保證是同一刻：列出場地之後才移除的場地會被略過，之後才開的新場可能下一次才讀到。
     *
     * @return 讀取點。
     */
    suspend fun readGames(): List<GameReading> = gameRepository.getAllGameIds().mapNotNull { gameRepository.readGame(it) }

    /**
     * 平台依 [expected] 替真人送出機械動作（例如伺服器替真人自動摸牌），只在權威對局仍在等 [expected] 讀到的那一個決策時套用。
     *
     * 決策是否相同見 [GameExpectation.SameDecision]：同一次載入、同一場、決策修訂相同。只重排立牌、計時寫回或活動紀錄不影響；
     * 決策依據改變後又改回同樣內容，或權威狀態重新載入，都視為過期。
     *
     * 這個條件只保證決策依據沒有變（輪次、摸牌窗口、AI 與強制自動操作名單、終局、規則選擇視窗、待完成流程，以及立牌排列以外的桌況）。
     * [command] 只應依這些內容決定；依其他內容（例如保留時間或離線暫停）決定的命令，要由處理它的用例在交易內自己重新確認。
     *
     * 依序：
     * - 只屬於 [expected] 這一場，見 [withExpectedMatch]；場地已沒有這一場時視為過期。
     * - 讀到的對局已不符合 [expected] 時視為過期，不校正計時、不同步、不提交。
     * - [playerId] 在讀到的對局中已進入強制自動操作時回傳 [GameError.ForcedAutoPlayActive]，即使決策暫停中。
     * - 校正決策計時（見 [GameDecisionAvailabilityService]）。決策暫停（呈現忙碌或所有真人離線）時視為過期。
     *   校正可能寫回計時，不影響決策依據，已提交的校正不會撤銷。
     * - 校正後再讀一次，作為規則失敗中止的依據。分派命令前再比對 [expected]，已不符合時視為過期。
     * - 與 [dispatch] 一樣做系統銜接並調整計時，不接著驅動自動連鎖，也不算玩家這一局主動操作過。命令的權威寫入在交易內比對同一個條件。
     * - 分派前的資格檢查：對局正在等待續打的和牌呈現時視為過期；其他原因不接受這個命令、而條件仍符合時，結果是 [GameError.UnsupportedAction]。
     * - 命令還沒有寫入生效就被交易內的守門拒絕（例如分派後才開始的呈現）時視為過期。
     * - 命令被拒絕時不改送其他命令。
     *
     * @param gameId 對局 Uuid。
     * @param playerId 被代為操作的真人玩家。
     * @param command 欲執行的操作。
     * @param expected 平台決定送出命令時的讀取點，見 [readGame]。
     * @param adoption 記錄命令是否已被對局接受，見 [dispatch]。
     * @return 命令結果。
     *   - 過期時為 null，包括讀到之後才被列入強制自動操作。
     *   - 讀到時已進入強制自動操作為 [GameError.ForcedAutoPlayActive]。
     *   - 主命令已回傳之後才換場時保留它的結果。
     * @throws IllegalStateException [adoption] 已用於另一次呼叫。
     * @throws Throwable 同 [dispatch]。
     */
    suspend fun dispatchOnBehalf(
        gameId: Uuid,
        playerId: Uuid,
        command: GameCommand,
        expected: GameReading,
        adoption: CommandAdoption = CommandAdoption(),
    ): GameCommandResult? {
        adoption.claim()
        val expectation = GameExpectation.SameDecision(expected)
        return deferringCommitFailures {
            withExpectedMatch(gameId, expected.game.matchId, expected.version.loadGeneration) {
                stoppingWhenSuperseded(onSuperseded = { if (adoption.mainOutcome != null) replacedDuring(gameId, adoption) else null }) {
                    val first = gameRepository.getGameVersioned(gameId)
                    checkVenueScopes(first)
                    if (!expectation.matches(first)) return@withExpectedMatch null
                    if (playerId in expected.game.forcedAutoPlayPlayerIds) return@withExpectedMatch notApplied(GameError.ForcedAutoPlayActive(playerId, gameId))
                    if (!decisionAvailabilityService.reconcile(gameId)) return@withExpectedMatch null
                    val input = readChecked(gameId)
                    val chained = runCommand(input, adoption) {
                        dispatchExpectedCommand(
                            gameId = gameId,
                            playerId = playerId,
                            command = command,
                            expectation = expectation,
                            adoption = adoption,
                            onBehalfOfPlayer = true,
                            completion = null,
                            source = HumanCommandSource.SERVER_ACTION,
                        ) ?: Chained.Stale
                    }
                    val result = (chained as? Chained.Completed)?.toCommandResult() ?: return@withExpectedMatch null
                    reconcileAfter(gameId)
                    result
                }
            }
        }
    }

    /**
     * 依序驅動強制自動操作、真人自動設定與 AI，直到目前沒有任何自動決策需要執行。
     *
     * - 整輪在一條推進鏈內執行，見 [withProgressionChain]：推進途中有其他工作寫入這個場地時，下一次寫入或讀取核對就停止本輪。
     * - 每一步以推進鏈接受的回執判斷進展。只有決策進展（見 [isDecisionProgress]）而且沒有要求停止（過期、中止未被採用等）
     *   時才繼續；只有純校正（例如計時）的一步結束本輪。
     * - 本次推進只屬於原場次，同一場地已開新場時不繼續操作。
     * - 有進展的步數到 [maxAutomatedSteps] 仍未收斂時，只在推進鏈仍完好、鏈尾仍是原場次時，以鏈尾為依據中止原場次並記錄診斷，
     *   否則只結束本輪。
     * - 開局、逾時與定期檢查都經 [AutomatedAdvanceManager] 呼叫，沒有真人送出命令時仍能推進。
     * - 強制自動操作只鎖住逾時當下那一次決策。採用這次決策的那一筆寫入一併解除 [Game.forcedAutoPlayPlayerIds] 的標記，
     *   命令之後再校正下一次決策計時。決策沒有被採用時不把操作權交還給玩家。
     * - 每次迭代開始前都用 [presentationBusyGate] 確認目前沒有需要等待的呈現。
     *   連莊／過莊可能在迴圈中途觸發新一局的開局呈現（[advanceRoundUseCase] 銜接呼叫）。
     *   逐次檢查讓迴圈在呈現開始後停下，不在開局呈現結束前驅動新莊家的自動摸牌，等下次心跳或玩家操作再重新呼叫。
     *
     * @param gameId 欲推進的遊戲。
     * @param maxAutomatedSteps 一輪最多推進的有進展步數，用完時視為無法收斂。
     */
    internal suspend fun driveAutomatedPlayers(gameId: Uuid, maxAutomatedSteps: Int = MAX_ITERATIONS) {
        // 推進鏈從選出場次的那一次讀取開始：之後有任何寫入或重新載入時，這一輪不寫入。
        val start = gameRepository.getGameVersioned(gameId)
        val matchId = start.game?.matchId ?: return
        drivingAutomatedPlayers(gameId, matchId, maxAutomatedSteps, start)
    }

    /**
     * 同 [driveAutomatedPlayers]，只推進 [matchId] 這一場。場地已沒有這一場時不推進。
     *
     * @param gameId 欲推進的遊戲。
     * @param matchId 這一輪推進的場次，例如呼叫端這一輪先讀到的場次。
     * @param maxAutomatedSteps 一輪最多推進的有進展步數，用完時視為無法收斂。
     */
    internal suspend fun driveAutomatedPlayers(gameId: Uuid, matchId: Uuid, maxAutomatedSteps: Int = MAX_ITERATIONS) {
        drivingAutomatedPlayers(gameId, matchId, maxAutomatedSteps, firstRead = null)
    }

    /**
     * [driveAutomatedPlayers] 的共用本體。
     *
     * @param gameId 欲推進的遊戲。
     * @param matchId 這一輪推進的場次。
     * @param maxAutomatedSteps 一輪最多推進的有進展步數。
     * @param firstRead 呼叫端選出 [matchId] 的那一次讀取，作為推進鏈的起點。沒有時從這裡的讀取開始，見 [progressing]。
     */
    private suspend fun drivingAutomatedPlayers(gameId: Uuid, matchId: Uuid, maxAutomatedSteps: Int, firstRead: VersionedGame?) {
        deferringCommitFailures {
            stoppingWhenSuperseded(onSuperseded = {}) {
                progressing(gameId, matchId, firstRead) { chain -> driveAutomatedPlayersWithin(chain, maxAutomatedSteps) }
            }
        }
    }

    /**
     * 自動推進一輪：先收斂待完成流程，沒有可收斂的流程時再驅動自動操作，兩者共用同一條推進鏈。
     *
     * 回傳前再讀一次場地，作為推進鏈與之後由其他工作自行取樣的後續檢查之間的交界。依序判定：
     * - 鏈尾已沒有這一輪開始時的那一場，例如這一輪自己回房或中止：[AutomatedRoundOutcome.Superseded]。
     * - 推進鏈已斷，或這一輪已知過期（見 [ProgressionChain.stale]）：[AutomatedRoundOutcome.Superseded]。
     * - 最後一次讀到的版本不是鏈尾：[AutomatedRoundOutcome.Superseded]。
     * - 其餘：偵測到待完成流程（接續的結果不是「沒有待完成流程」）時為 [AutomatedRoundOutcome.Resumed]，否則為
     *   [AutomatedRoundOutcome.Completed]。
     *
     * 遊戲推進的准許（[gameplayAdmission]），見 [whileAdmitted]：
     * - 開始前等到准許；推進鏈確認局面與寫入的交易都確認仍准許，不准許時被擋下的那一筆沒有發生，已生效的寫入維持。
     * - 被擋下之後等到再次准許，從新的讀取重新推進這一輪，但只推進第一次選定的那一場：場地已換成另一場或重新載入時為
     *   [AutomatedRoundOutcome.Superseded]。
     * - AI 算出結果之後、提交之前也先等到准許，等待期間不持有任何鎖。
     *
     * 只推進 [accepted] 中的場次：場地目前的一場不在其中時為 [AutomatedRoundOutcome.Superseded]，不讀寫那一場。
     *
     * @param gameId 欲推進的場地。
     * @param accepted 接受的場次。null 表示不限。
     * @return 這一輪的結果。場地沒有對局時為 [AutomatedRoundOutcome.Idle]。
     */
    internal suspend fun advanceRound(gameId: Uuid, accepted: Set<Uuid>? = null): AutomatedRoundOutcome {
        var selected: SelectedMatch? = null
        return whileAdmitted { advanceRoundOnce(gameId, accepted, selected) { selected = it } }
    }

    /**
     * 以這個協調器的遊戲推進准許執行 [block]，見 [GameplayAdmission.runAdmitted]。
     *
     * @param T 結果型別。
     * @param block 推進遊戲的工作，例如自動推進之後替真人玩家自動摸牌。
     * @return [block] 沒有被擋下的那一次結果。
     */
    internal suspend fun <T : Any> whileAdmitted(block: suspend () -> T): T = gameplayAdmission.runAdmitted(block)

    /**
     * [advanceRound] 的一輪，在遊戲推進的守門下執行。
     *
     * @param gameId 欲推進的場地。
     * @param accepted 接受的場次。null 表示不限。
     * @param selected 之前被擋下的那一輪選定的場次。第一次為 null。
     * @param onSelected 收到這一輪選定的場次。
     * @return 這一輪的結果。
     */
    private suspend fun advanceRoundOnce(
        gameId: Uuid,
        accepted: Set<Uuid>?,
        selected: SelectedMatch?,
        onSelected: (SelectedMatch) -> Unit,
    ): AutomatedRoundOutcome = deferringCommitFailures {
        val start = gameRepository.getGameVersioned(gameId)
        val current = start.game?.let { SelectedMatch(it.matchId, start.version.loadGeneration) }
        when {
            selected != null && current != selected -> return@deferringCommitFailures AutomatedRoundOutcome.Superseded
            current == null -> return@deferringCommitFailures AutomatedRoundOutcome.Idle
            accepted != null && current.matchId !in accepted -> return@deferringCommitFailures AutomatedRoundOutcome.Superseded
        }
        onSelected(current)
        val matchId = current.matchId
        stoppingWhenSuperseded(onSuperseded = { AutomatedRoundOutcome.Superseded }) {
            withProgressionChain(start, matchId, stopsWhen = decisionAvailabilityService::isOfflinePaused) { chain ->
                val resumed = resumePending(gameId, matchId) != ResumeResult.NONE
                if (!resumed) driveAutomatedPlayersWithin(chain, MAX_ITERATIONS)
                roundOutcome(chain, resumed)
            } ?: AutomatedRoundOutcome.Idle
        }
    }

    /**
     * 依 [advanceRound] 的順序判定這一輪的結果。
     *
     * @param chain 這一輪的推進鏈。
     * @param resumed 這一輪偵測到待完成流程，沒有驅動自動操作。
     * @return 這一輪的結果。
     */
    private suspend fun roundOutcome(chain: ProgressionChain, resumed: Boolean): AutomatedRoundOutcome {
        if (chain.tip.game?.matchId != chain.matchId) return AutomatedRoundOutcome.Superseded
        if (chain.broken || chain.stale) return AutomatedRoundOutcome.Superseded
        if (gameRepository.getGameVersioned(chain.gameId).version != chain.tip.version) return AutomatedRoundOutcome.Superseded
        return if (resumed) AutomatedRoundOutcome.Resumed else AutomatedRoundOutcome.Completed(chain.matchId)
    }

    /**
     * 在 [matchId] 這一場的推進鏈內執行 [block]。已在這個場地的推進鏈內時沿用它，見 [withProgressionChain]。
     *
     * @param T 結果型別。
     * @param gameId 場地。
     * @param matchId 推進所屬的場次。
     * @param firstRead 新推進鏈的起點，例如呼叫端選出 [matchId] 的那一次讀取。沒有時重新讀取。已在推進鏈內時不用。
     * @param block 鏈內的推進。
     * @return [block] 的結果。場地已沒有這一場時為 null。
     */
    private suspend fun <T> progressing(gameId: Uuid, matchId: Uuid, firstRead: VersionedGame? = null, block: suspend (ProgressionChain) -> T): T? {
        val start = progressionChainFor(gameId)?.tip ?: firstRead ?: gameRepository.getGameVersioned(gameId)
        return withProgressionChain(start, matchId, stopsWhen = decisionAvailabilityService::isOfflinePaused, block = block)
    }

    /**
     * [driveAutomatedPlayers] 的本體。交易提交後才發生的嚴重錯誤由呼叫端在收尾完成後丟出。
     *
     * @param chain 這一輪的推進鏈。
     * @param maxAutomatedSteps 一輪最多推進的有進展步數。
     */
    private suspend fun driveAutomatedPlayersWithin(chain: ProgressionChain, maxAutomatedSteps: Int) {
        val gameId = chain.gameId
        val matchId = chain.matchId
        val progressBefore = chain.progressCount
        repeat(maxAutomatedSteps) {
            if (!chain.isIntact || chain.tip.game?.matchId != matchId) return
            val step = deferringCommitFailures { advanceStep(chain) }
            if (!step.progressed) return
            // 已排入下一段轉移或呈現忙碌時維持原本的交接節奏，留待後續恢復入口。
            if (chain.tip.game?.pendingTransition != null || presentationBusyGate.isBusy(gameId)) return
        }
        // 這次沒有任何進展（例如上限為 0）、鏈已斷、已知過期，或鏈尾已屬於另一場時，不替它中止。鏈尾可能是最後一次進展之後自己的純校正。
        if (chain.progressCount == progressBefore || !chain.isIntact) return
        val basis = chain.tip.takeIf { it.game?.matchId == matchId } ?: return
        val lastRevision = chain.lastProgress?.after?.decisionRevision
        abortGameUseCase.abortIfCurrent(
            basis = basis,
            reasonId = GameAbortReasonIds.AUTOMATIC_DECISION_FAILED,
            diagnostic = "Automatic progression exceeded $maxAutomatedSteps steps; last progress at decision revision $lastRevision",
        )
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
     * @return 這一步有推進鏈接受的提交（含純校正），而且沒有要求停止時為 `true`。過期、中止（不論是否採用）、場地已換成另一場或沒有可做的事時為
     *   `false`，即使停止之前已提交其他寫入。
     */
    internal suspend fun advanceAutomatedPlayerStep(gameId: Uuid): Boolean = deferringCommitFailures {
        val start = gameRepository.getGameVersioned(gameId)
        val matchId = start.game?.matchId ?: return@deferringCommitFailures false
        stoppingWhenSuperseded(onSuperseded = { false }) {
            withProgressionChain(start, matchId, stopsWhen = decisionAvailabilityService::isOfflinePaused) { chain -> advanceStep(chain).let { it.committed && !it.stopped } } ?: false
        }
    }

    /**
     * 在 [chain] 內推進一步，以推進鏈在這一步接受的回執判斷提交與進展。
     *
     * 整步在推進鏈場次的預期場次範圍內執行（見 [withExpectedMatch]）：場地已沒有這一場時，這一步的任何寫入（命令、銜接、計時校正、
     * 回房等）都不發生，這一步停止。
     *
     * @param chain 這一輪的推進鏈。
     * @return 這一步的結果。
     */
    private suspend fun advanceStep(chain: ProgressionChain): AutomatedStepOutcome {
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
     * 讀取場地的對局，並以目前協程的場次範圍與推進鏈核對，見 [checkVenueScopes]。作為擷取、命令或失敗依據的讀取經這裡；
     * 接續待完成流程時取得鎖之後的讀取先確認呈現，再自行核對，見 [resumePendingGameTransition]。
     *
     * @param gameId 場地。
     * @return 讀到的對局與版本。
     * @throws VenueWorkSupersededException 場地已沒有預期的那一場，或讀到的不是推進鏈的鏈尾（推進鏈同時記下過期）。
     */
    private suspend fun readChecked(gameId: Uuid): VersionedGame = gameRepository.getGameVersioned(gameId).also { checkVenueScopes(it) }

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
        val stepStart = readChecked(gameId).game?.takeIf { it.matchId == matchId } ?: return PreparedStep.Done(stopped = true)
        val prepared = try {
            prepareAutomatedStepUnchecked(gameId, stepStart)
        } catch (cancelled: CancellationException) {
            throw cancelled
        } catch (superseded: VenueWorkSupersededException) {
            throw superseded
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
        if (readChecked(gameId).game?.matchId != matchId) return PreparedStep.Done(stopped = true)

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
                if (converged) convergedFollowUp = roundConclusionFollowUp.afterRuleDecisionConverged(gameId)
            }
        }
        if (converged) return PreparedStep.Done(stopped = convergedFollowUp != RoundFollowUpResult.Handled)

        // 這一步只處理開始時的那一場；同一場地已換上新的一場時，不替新的一場決定、提交或中止。
        val ruleInput = readChecked(gameId)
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
        val turnInput = readChecked(gameId)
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
                !abortForFailure(ruleFailures, gameId, failure).stopsStep()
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
    } catch (superseded: VenueWorkSupersededException) {
        throw superseded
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
     * - 在推進鏈內收斂，見 [withProgressionChain]：進入之後有其他工作寫入這個場地時停止，回傳 `true`。
     *   取得鎖之後先確認呈現，呈現忙碌時不論是否有其他寫入都回傳 `false`，留待下一次；之後的自動操作或寫入仍會核對推進鏈。
     * - 回傳 `true` 代表偵測到待完成的流程：已執行收斂、因契約矛盾而嘗試中止該場（以讀到待完成流程時的版本條件中止），
     *   或收斂途中場地已沒有那一場。呼叫端這一輪不再驅動自動操作，不對無法執行的同一步無限重試。
     *
     * @param gameId 欲收斂待完成流程的對局。
     * @return 是否偵測到待完成的遊戲流程。
     */
    suspend fun resumePendingGameTransition(gameId: Uuid): Boolean {
        // 推進鏈從選出場次的那一次讀取開始：之後有任何寫入或重新載入時，這一次不寫入。
        val start = gameRepository.getGameVersioned(gameId)
        val matchId = start.game?.matchId ?: return false
        return resumePending(gameId, matchId, start) != ResumeResult.NONE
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
     * 整段在 [matchId] 的預期場次範圍與推進鏈內執行（已在這一場的推進鏈內時沿用）：場地已沒有對局、已換成另一場，或推進鏈之外有其他寫入時為
     * [ResumeResult.STOPPED]，不寫入。呈現忙碌的確認有兩次，忙碌時都是 [ResumeResult.NONE]：
     *
     * - 讀取時的確認在推進鏈核對之前。
     * - 收斂第一次改變對局之前，每一筆寫入在交易內再確認一次，排在場次與推進鏈的核對之後：同時已換場或推進鏈已斷時以
     *   [ResumeResult.STOPPED] 為準。
     *
     * @param gameId 欲收斂待完成流程的對局。
     * @param matchId 只收斂這一場的待完成流程。
     * @param firstRead 呼叫端選出 [matchId] 的那一次讀取，作為推進鏈的起點。沒有時重新讀取，見 [progressing]。
     * @return 收斂的結果。
     */
    private suspend fun resumePending(gameId: Uuid, matchId: Uuid, firstRead: VersionedGame? = null): ResumeResult = deferringCommitFailures {
        stoppingWhenSuperseded(onSuperseded = { ResumeResult.STOPPED }) {
            progressing(gameId, matchId, firstRead) { chain ->
                withExpectedMatch(gameId, matchId, chain.loadGeneration) { resumePendingGameTransitionWithin(gameId, matchId) }
            } ?: ResumeResult.STOPPED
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
        return pendingTransitionLocks.withLock(gameId) { resumeLocked(gameId, matchId) }
    }

    /**
     * 持有這張桌的恢復鎖收斂一次待完成流程，見 [resumePendingGameTransitionWithin]。
     *
     * @param gameId 欲收斂待完成流程的對局。
     * @param matchId 只收斂這一場的待完成流程。
     * @return 收斂的結果。
     */
    private suspend fun resumeLocked(gameId: Uuid, matchId: Uuid): ResumeResult {
        val input = gameRepository.getGameVersioned(gameId)
        val basis = input.game?.takeIf { it.matchId == matchId } ?: return ResumeResult.STOPPED
        // 等鎖或讀取期間，其他工作可能已預備結算呈現並提交結算；讀到對局後再確認一次，呈現排入前不接續。
        if (presentationBusyGate.isBusy(gameId) || presentationBusyGate.isPresentingContinuingWin(gameId)) return ResumeResult.NONE
        // 收斂以這份對局為依據；等鎖期間推進鏈之外有寫入時停止。
        checkVenueScopes(input)
        val transition = basis.pendingTransition ?: return ResumeResult.NONE
        // 排定的流程要等規則選擇視窗關閉後才接續。
        if (basis.pendingRuleDecision != null) return ResumeResult.NONE
        // 提交它的一般流程正在接續，恢復不搶先。
        if (claims.isClaimed(input)) return ResumeResult.NONE
        // 第一次改變對局之前的每一筆寫入都在交易內再確認呈現閒置；剛開始的呈現讓這次收斂延後，對局與待完成流程原樣保留。
        val resumed = try {
            whenPresentationIdle(gameId, isBusy = { current, owned -> presentationBusyGate.isProgressionBusyFor(gameId, current.matchId, owned) }) {
                resumeTransition(gameId, matchId, input, basis, transition)
            }
        } catch (_: PresentationBusyDeferredException) {
            return ResumeResult.NONE
        }
        return resumed.toResumeResult()
    }

    /**
     * 收斂 [transition] 一次，見 [resumeLocked]。
     *
     * @param gameId 欲收斂待完成流程的對局。
     * @param matchId 只收斂這一場的待完成流程。
     * @param input 收斂依據的對局與版本。
     * @param basis [input] 的對局。
     * @param transition [basis] 的待完成流程。
     * @return 收斂的結果。
     */
    private suspend fun resumeTransition(
        gameId: Uuid,
        matchId: Uuid,
        input: VersionedGame,
        basis: Game,
        transition: PendingGameTransition,
    ): Outcome<Unit, GameError>? = guardProgress(input) {
        val result = when (transition) {
            is PendingGameTransition.ResolveExhaustedWall ->
                roundConclusionFollowUp.resolveExhaustedWall(RoundConclusionCredential.of(basis, input.version.loadGeneration)).toResumeOutcome()

            PendingGameTransition.SettleExhaustiveDraw -> roundConclusionFollowUp.settleExhaustiveDraw(basis, input.version.loadGeneration).toResumeOutcome()

            is PendingGameTransition.ConcludeRound -> roundConclusionFollowUp.concludeRound(basis, transition, input.version.loadGeneration).toResumeOutcome()

            is PendingGameTransition.BeginRoundEndDecision -> roundConclusionFollowUp.beginRoundEndDecision(basis, transition, input.version.loadGeneration).toResumeOutcome()

            is PendingGameTransition.AwaitContinuationPresentation ->
                roundConclusionFollowUp.endContinuationPresentationWait(basis, transition, input.version.loadGeneration).toResumeOutcome()

            PendingGameTransition.AdvanceRound -> {
                when (val result = advanceRoundUseCase(basis)) {
                    is Outcome.Success -> Outcome.Success(Unit)
                    is Outcome.Error -> result
                }
            }

            PendingGameTransition.ReturnToRoom -> {
                returnToRoomHold.beforeReturn(gameId, matchId)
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
        val input = readChecked(gameId)
        val basis = input.game?.takeIf { it.matchId == matchId } ?: return ResumeResult.STOPPED
        val wait = basis.pendingTransition as? PendingGameTransition.AwaitContinuationPresentation ?: return null
        if (claims.isClaimed(input)) return ResumeResult.NONE
        return guardProgress(input) { roundConclusionFollowUp.endContinuationPresentationWait(basis, wait, input.version.loadGeneration).toResumeOutcome() }.toResumeResult()
    }

    /**
     * 無條件分派 [command]、做系統銜接，再調整決策計時器（見 [reconcileAfter]）。命令回報的牌山摸完沒有後續處理時（見
     * [Chained.Unfollowed]）只回傳回饋，不調整計時。
     *
     * @param gameId 對局識別碼。
     * @param playerId 發出命令的玩家識別碼。
     * @param command 欲分派的命令。
     * @param adoption 記錄命令是否已被對局接受。
     * @param sameDecision 見 [dispatchCommand]。
     * @param completion 見 [dispatchAndChain]。
     * @param source 見 [dispatchAndChain]。
     * @return 分派及後續計時調整後的結果。
     */
    private suspend fun dispatchAndReconcile(
        gameId: Uuid,
        playerId: Uuid,
        command: GameCommand,
        adoption: CommandAdoption,
        sameDecision: ((Game) -> Boolean)?,
        completion: DecisionCompletion?,
        source: HumanCommandSource,
    ): GameCommandResult {
        val input = readChecked(gameId)
        // 入口已讀到這一場；之後才被移除時與被取代相同。
        if (input.game == null) return replacedDuring(gameId, adoption)
        val chained = runCommand(input, adoption) {
            dispatchAndChain(
                gameId = gameId,
                playerId = playerId,
                command = command,
                expectation = null,
                adoption = adoption,
                onBehalfOfPlayer = true,
                sameDecision = sameDecision,
                completion = completion,
                source = source,
            ) {
                gameActionRouter(gameId, playerId, command)
            }
        }
        return when (chained) {
            // 沒有後續處理的牌山摸完只回傳回饋，不依最新桌況調整計時。
            is Chained.Unfollowed -> GameCommandResult(chained.feedback, applied = chained.applied, followUp = CommandFollowUp.Stopped)

            is Chained.Completed -> chained.toCommandResult().also {
                // 真人命令的結果已確定；校正時場地已換場也照常回傳。
                reconcileAfter(gameId)
            }

            Chained.Stale -> error("An unconditional dispatch is never stale")
        }
    }

    /**
     * 在 [guardProgress] 保護下執行命令與它的銜接（[chain]），把失敗換成命令結果。
     *
     * 命令或銜接以規則失敗中止（或中止依據已過期）時：
     * - 主命令已回傳時，保留主命令的結果，中止記在 [GameCommandResult.followUp]。
     * - 主命令沒有回傳（失敗發生在命令本身），或主命令回報了契約矛盾（[GameError.InvalidMatchProgression]）時，結果是中止錯誤。
     *
     * 是否生效一律取自 [adoption]。沒有規則失敗依據的可隔離失敗、取消與無法隔離的失敗原樣外傳。
     *
     * @param input 這次操作開始前讀到的對局與版本。
     * @param adoption 主命令的接受紀錄。
     * @param chain 命令與它的銜接。
     * @return 銜接結果，或換成命令結果的中止。
     */
    private suspend fun runCommand(input: VersionedGame, adoption: CommandAdoption, chain: suspend () -> Chained): Chained {
        val guarded = guardProgress(input) {
            when (val chained = chain()) {
                is Chained.Completed -> chained.reportingProgressionError()
                else -> Outcome.Success(chained)
            }
        }
        return when (guarded) {
            is Outcome.Success -> guarded.value

            is Outcome.Error -> {
                val abort = (guarded.error as? GameError.MatchAborted)?.let { CommandFollowUp.Aborted(it.reasonId) } ?: CommandFollowUp.Stopped
                // 主命令自己回報的契約矛盾是命令本身的失敗，結果換成中止。
                adoption.mainOutcome
                    ?.takeUnless { main -> main is Outcome.Error && main.error is GameError.InvalidMatchProgression }
                    ?.let { main -> Chained.Completed(main, applied = adoption.applied, followUp = abort) }
                    ?: Chained.Completed(guarded, applied = adoption.applied, followUp = CommandFollowUp.Stopped)
            }

            null -> error("A command chain always reports a result")
        }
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
     * @param completion 主要命令與後備共用，見 [dispatchAndChain]。
     * @param source 主要命令與後備共用，見 [dispatchAndChain]。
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
        completion: DecisionCompletion?,
        source: HumanCommandSource,
    ): SubmittedDecision? {
        val input = readChecked(gameId)
        if (input.game != expectedGame) return null
        if (presentationBusyGate.isBusy(gameId)) return null
        val primary = CommandAdoption().also { it.claim() }
        var fallbackAdoption: CommandAdoption? = null
        val guarded = guardProgress(input) {
            val dispatched = dispatchExpectedCommand(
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
            val redispatched = dispatchExpectedCommand(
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
        val stillCurrent = reconcileAfter(gameId)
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

        is GameError.UnsupportedAction -> reasonId != PRESENTATION_BUSY_REASON_ID

        else -> false
    }

    /**
     * 只為主要命令建立一次條件式寫入範圍，後備與系統銜接不共用舊範圍。
     *
     * @param gameId 場地識別碼。
     * @param playerId 行動者。
     * @param command 要提交的命令。
     * @param expectation 決策依據必須符合的條件。
     * @param adoption 這次命令的接受紀錄。
     * @param onBehalfOfPlayer 平台代真人送出時為 true，見 [dispatchAndChain]。
     * @param completion 見 [dispatchAndChain]。
     * @param source 見 [dispatchAndChain]。
     * @return 套用結果與接續是否過期。命令過期，或命令回報的牌山摸完沒有後續處理、而且命令沒有寫入生效時為 null。
     */
    private suspend fun dispatchExpectedCommand(
        gameId: Uuid,
        playerId: Uuid,
        command: GameCommand,
        expectation: GameExpectation,
        adoption: CommandAdoption,
        onBehalfOfPlayer: Boolean,
        completion: DecisionCompletion?,
        source: HumanCommandSource,
    ): Chained.Completed? = when (
        val chained = dispatchAndChain(gameId, playerId, command, expectation, adoption, onBehalfOfPlayer, completion = completion, source = source) {
            dispatchExpectedCommandWrite(gameId, playerId, command, expectation)
        }
    ) {
        is Chained.Completed -> chained
        // 命令已有寫入生效時保留它的結果，銜接沒有做完。
        is Chained.Unfollowed -> if (chained.applied) Chained.Completed(chained.feedback, applied = true, followUp = CommandFollowUp.Stopped) else null
        // 回報的牌山摸完沒有後續處理、也沒有寫入生效時視為過期：不改試後備命令，也不調整計時。
        Chained.Stale -> null
    }

    /**
     * 在交易內比對 [expectation] 後執行命令的權威寫入。值比對經 [GameRepository.withExpectedGame]，決策比對經
     * [VersionedGameReader.withExpectedDecision]。
     *
     * @param gameId 場地識別碼。
     * @param playerId 行動者。
     * @param command 要提交的命令。
     * @param expectation 決策依據必須符合的條件。
     * @return 套用結果。比對不符時為 null。
     * @throws RuleContractViolationException 命令嘗試第二次權威寫入時，附上第一次寫入留下的依據，見
     *   [ExpectedGameWrittenTwiceException.basis]。
     * @throws ExpectedGameWrittenTwiceException 命令嘗試第二次權威寫入，而第一次寫入沒有正常完成時。
     */
    private suspend fun dispatchExpectedCommandWrite(
        gameId: Uuid,
        playerId: Uuid,
        command: GameCommand,
        expectation: GameExpectation,
    ): Outcome<Unit, GameError>? {
        val conditional = try {
            when (expectation) {
                is GameExpectation.SameGame -> gameRepository.withExpectedGame(gameId, expectation.game) { gameActionRouter(gameId, playerId, command) }
                is GameExpectation.SameDecision -> gameRepository.withExpectedDecision(expectation.reading) { gameActionRouter(gameId, playerId, command) }
            }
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
     * - 取消、無法隔離的失敗、工作已被取代與呈現忙碌的延後（[PresentationBusyDeferredException]）原樣外傳。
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
        } catch (superseded: VenueWorkSupersededException) {
            throw superseded
        } catch (deferred: PresentationBusyDeferredException) {
            throw deferred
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
     * @return 中止錯誤。依據已過期而沒有中止時為 [GameError.GameNotFound]（推進鏈由 [AbortGameUseCase] 記下過期）。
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
     * 分派命令與系統銜接完成後，依最終權威桌況調整決策計時器，見 [GameDecisionAvailabilityService.reconcile]：玩家換到另一個決策時重新計時，
     * 仍在做同一個決策時沿用原本的計時器。
     *
     * 在預期場次範圍內呼叫時，校正之前或校正完成時場地已沒有這一場，就不替新的一場校正，回傳 false；命令的結果由呼叫端決定如何回報。
     *
     * @param gameId 對局識別碼。
     * @return 校正完成時場地仍是這一場為 true。
     */
    private suspend fun reconcileAfter(gameId: Uuid): Boolean = stoppingWhenSuperseded(onSuperseded = { false }) {
        decisionAvailabilityService.reconcile(gameId)
        checkVenueScopes(gameRepository.getGameVersioned(gameId))
        true
    }

    /**
     * [playerId] 在 [game] 正在做的決策，用來辨認命令完成的是哪一個決策。
     *
     * - 有決策身分（見 [playerDecisionIdentity]）時就是它。
     * - 否則輪到他摸牌、而且沒有規則選擇、待完成流程，對局也沒有結束時，是這一局在這個決策修訂的摸牌。
     * - 其餘為 null。
     *
     * @param game 對局。
     * @param playerId 玩家。
     * @return 正在做的決策。沒有時為 null。
     */
    private fun pendingDecisionOf(game: Game, playerId: Uuid): PendingPlayerDecision? {
        game.playerDecisionIdentity(playerId, actionContexts)?.let { return PendingPlayerDecision.Identified(it) }
        val drawing = !game.isMatchOver && game.pendingRuleDecision == null && game.pendingTransition == null && game.tableState.isDrawWindowOpenFor(playerId)
        if (!drawing) return null
        return PendingPlayerDecision.AwaitingDraw(
            matchId = game.matchId,
            roundSerial = game.tableState.roundSerial,
            openingGeneration = game.openingGeneration,
            decisionRevision = game.decisionRevision,
        )
    }

    /**
     * 依 [game] 上 [playerId] 正在做的決策建立命令的完成標記，見 [CommandCompletionMark]。
     *
     * @param game 命令讀到的對局。
     * @param playerId 送出命令的玩家。
     * @param completion 完成的方式。
     * @return 完成標記。玩家沒有正在做的決策時為 null。
     */
    private fun completionMark(game: Game, playerId: Uuid, completion: DecisionCompletion): CommandCompletionMark? {
        val sent = pendingDecisionOf(game, playerId) ?: return null
        return CommandCompletionMark(
            playerId = playerId,
            timedOut = completion.timedOut,
            releasesForcedAutoPlay = completion.releasesForcedAutoPlay,
            awaits = { current -> pendingDecisionOf(current, playerId) == sent },
        )
    }

    /**
     * 分派 [command] 並自動銜接對應的系統觸發 use case。抽出成獨立方法讓 [driveAutomatedPlayers] 能
     * 直接呼叫——AI 送出的命令也必須經過同一套系統銜接邏輯，不能繞過去。
     *
     * 對局是否接受命令見 [acceptsPlayerCommand]：等待續打的和牌呈現時一律拒絕；規則選擇視窗開著，或已排定
     * [Game.pendingTransition] 時，除了 [GameCommand.SubmitRuleDecision] 以外一律拒絕。讀到時先判斷一次，命令本身的寫入再由
     * [CommandWriteGuard] 在交易內判斷，系統銜接不受守門。命令與其後的銜接在本局收尾的登記範圍內執行，見 [RoundConclusionClaims]。
     *
     * 帶 [expectation] 時：
     *
     * - 讀到的權威遊戲不符合 [expectation] 就不分派，回傳 [Chained.Stale]。
     * - 上述拒絕判斷與結算前桌況都取自這次讀到的遊戲。
     * - 回傳拒絕前再讀一次權威遊戲，已不符合 [expectation] 時改回傳 [Chained.Stale]。
     * - 因等待續打的和牌呈現而拒絕時，一律回傳 [Chained.Stale]，不視為命令失敗。
     * - 命令的寫入改變對局之前，交易內也確認呈現閒置；呈現已開始忙碌時不寫入，回傳 [Chained.Stale]。
     *
     * 讀到的已是另一場或沒有對局（見 [withExpectedMatch]），或推進鏈已不能接續（見 [withProgressionChain]）時，丟出
     * [VenueWorkSupersededException]，不依讀到的對局拒絕或分派。
     *
     * 命令回報牌山摸完時，回報的場地必須是 [gameId]，而且只在對局仍是回報的局面時接著處理；場地不符，或接著處理時發現已過期，
     * 回傳 [Chained.Unfollowed]；判定過期之前已提交的結算與已發布的呈現保留，命令只是不再做後續銜接。
     *
     * 命令本身（[dispatchCommand]）改變這個場地對局的交易採用時記到 [adoption]，見 [CommandAdoption]。之後的銜接：
     * - 命令回報契約矛盾（[GameError.InvalidMatchProgression]）：不銜接，直接交給呼叫端的中止守門。
     * - 牌山摸完：命令已生效時，先接續這次命令登記的本局收尾（不開摸牌後的規則選擇視窗）；再依回報的局面處理牌山摸完。
     * - 命令沒有生效（包括沒有改變對局的合法成功）：不銜接。
     * - 命令已生效：接續這次命令登記的本局收尾；命令也成功時，先依命令最後一筆生效寫入之後的局面開摸牌後的規則選擇視窗，
     *   決策基準已不符或命令最後移除了對局時不開，銜接停止，見 [RoundConclusionFollowUp.afterCommandApplied]。
     *
     * @param gameId 對局識別碼。
     * @param playerId 發出命令的玩家識別碼。
     * @param command 欲分派的命令。
     * @param expectation 自動決策或平台代送時，決策依據必須符合的條件。真人命令為 null。
     * @param adoption 這次命令的接受紀錄。
     * @param onBehalfOfPlayer 命令由玩家自己或平台代他送出時為 true：他在強制自動操作名單內時，改變對局之前的寫入在交易內拒絕。伺服器自動決策為 false。
     * @param sameDecision 真人命令時，對局是否仍在等送出者看到的決策，見 [dispatchCommand]。不符時回傳沒有生效的 [GameError.Superseded]：
     *   讀到時檢查，改變對局之前的寫入在交易內檢查，沒有改變對局就回傳時回傳前再檢查（中止對局、契約矛盾與牌山摸完的回報除外）。
     *   null 時不檢查。
     * @param completion 命令完成真人玩家決策的方式。標記以這個函式讀到的對局上他正在做的決策（見 [pendingDecisionOf]）建立：
     *   真人命令省略預期決策時，活動歸屬於分派時讀到的局面；交易前像已換局或已在等另一個決策時不套用。採用這個決策的那一筆寫入一併記錄活動，
     *   逾時代打時也解除強制自動操作，見 [CommandCompletionMark]；AI 只解除、不記活動。null 時都不做，例如 AI 回合或平台代真人送出的機械動作。
     * @param source [playerId] 是真人時命令由誰決定。命令的第一筆一般寫入生效時，在交易鎖內回報給 [humanCommandObserver]。
     * @param dispatchCommand 實際分派 [command] 的方式。回傳 null 代表命令因過期而沒有執行，此時不做任何系統銜接。
     * @return 命令的執行結果。已過期或 [dispatchCommand] 回傳 null 時為 [Chained.Stale]。
     */
    private suspend fun dispatchAndChain(
        gameId: Uuid,
        playerId: Uuid,
        command: GameCommand,
        expectation: GameExpectation?,
        adoption: CommandAdoption,
        onBehalfOfPlayer: Boolean,
        sameDecision: ((Game) -> Boolean)? = null,
        completion: DecisionCompletion? = null,
        source: HumanCommandSource,
        dispatchCommand: suspend () -> Outcome<Unit, GameError>?,
    ): Chained = claims.withScope(gameId) {
        val versioned = gameRepository.getGameVersioned(gameId)
        val current = versioned.game
        // 讀到的已是另一場，或推進鏈已不能接續時，不依它的資格拒絕或分派。
        checkVenueScopes(versioned)
        if (expectation != null && !expectation.matches(versioned)) return@withScope Chained.Stale
        val game = current ?: return@withScope Chained.Completed(Outcome.Error(GameError.GameNotFound(gameId)), applied = false)
        if (sameDecision?.invoke(game) == false) return@withScope decisionChanged(gameId).toChained()
        val ruleSubmission = command is GameCommand.SubmitRuleDecision
        if (!acceptsPlayerCommand(game, ruleSubmission)) {
            if (expectation != null) {
                if (game.pendingTransition is PendingGameTransition.AwaitContinuationPresentation) return@withScope Chained.Stale
                if (!expectation.matches(gameRepository.getGameVersioned(gameId))) return@withScope Chained.Stale
            }
            return@withScope Chained.Completed(Outcome.Error(GameError.UnsupportedAction(gameId, playerId)), applied = false)
        }
        // 命令的寫入要在呈現閒置、也沒有因所有真人離線而暫停時發生：平台最後一次檢查之後才開始的呈現或暫停，在交易內以交易讀到的
        // 那一場擋下。寫入自己的預備不算。
        val isBusy = { current: Game, owned: PresentationReservation? ->
            presentationBusyGate.isBusyFor(gameId, current.matchId, owned) || decisionAvailabilityService.isOfflinePaused(current)
        }
        var commandAfter: Game? = null
        var exhaustedWall: VenueCommitReceipt? = null
        var reported = false
        val guarded = collectingCommitReceipts(
            onReceipt = { receipt ->
                if (receipt.venueId == gameId) {
                    when (receipt.kind) {
                        // 只記錄牌山已摸完的寫入不算命令生效；之後的寫入都被閂鎖拒絕，所以至多一張。
                        VenueWriteKind.EXHAUSTED_WALL -> exhaustedWall = receipt
                        VenueWriteKind.REGULAR -> {
                            if (!reported && !game.isAi(playerId)) {
                                humanCommandObserver.onAdopted(
                                    command = AdoptedHumanCommand(venueId = gameId, matchId = game.matchId, playerId = playerId, command = command, source = source),
                                )
                            }
                            reported = true
                            adoption.markApplied()
                            commandAfter = receipt.after
                        }
                    }
                }
            },
        ) {
            runGuardedCommand(
                gameId = gameId,
                ruleSubmission = ruleSubmission,
                forcedAutoPlayPlayerId = playerId.takeIf { onBehalfOfPlayer },
                isBusy = isBusy,
                sameDecision = sameDecision,
                completion = completion?.let { completionMark(game, playerId, it) },
            ) { dispatchCommand() }
        }
        // 記錄了牌山已摸完時，結果與接續都依它決定，優先於下面所有依處理器結果判斷的出口。
        exhaustedWall?.let { recorded ->
            val returned = when (guarded) {
                is GuardedCommandResult.Completed -> guarded
                is GuardedCommandResult.Rejected -> guarded.returnedAfterCatching
            }
            return@withScope chainExhaustedWall(gameId, playerId, command, recorded, returned, adoption)
        }
        val result = when (guarded) {
            // 交易內比對不符：沒有任何寫入生效。
            is GuardedCommandResult.Completed -> guarded.value ?: return@withScope Chained.Stale

            is GuardedCommandResult.Rejected -> when (guarded.reason) {
                // 只可能發生在命令改變對局之前：沒有任何寫入生效。
                CommandWriteRejection.DECISION_CHANGED -> return@withScope decisionChanged(gameId).toChained()

                CommandWriteRejection.FORCED_AUTO_PLAY -> Outcome.Error(GameError.ForcedAutoPlayActive(playerId, gameId))
                // 自動命令沒有任何寫入生效時視為過期，由下一輪重新判斷；已部分套用時保留拒絕。
                CommandWriteRejection.NOT_ACCEPTED ->
                    if (expectation != null && !adoption.applied) return@withScope Chained.Stale else Outcome.Error(GameError.UnsupportedAction(gameId, playerId))

                // 只檢查命令改變對局之前的寫入：沒有任何寫入生效。自動命令由下一輪重新判斷。
                CommandWriteRejection.PRESENTATION_BUSY ->
                    if (expectation != null) return@withScope Chained.Stale else Outcome.Error(GameError.UnsupportedAction(gameId, playerId, PRESENTATION_BUSY_REASON_ID))

                CommandWriteRejection.EXHAUSTED_WALL_RECORDED -> error("A latched command always recorded the exhausted wall")
            }
        }
        // 沒有改變對局就回傳的命令可能沒有經過交易內的檢查：回傳前確認仍是送出者看到的決策，而且權威狀態沒有重新載入。
        // 中止與局末的回報照原樣處理。
        if (sameDecision != null && !adoption.applied && !result.reportsMatchProgress()) {
            val after = gameRepository.getGameVersioned(gameId)
            val reloaded = expectedMatchScopeFor(gameId)?.let { it.loadGeneration != after.version.loadGeneration } == true
            if (after.game?.let(sameDecision) != true || reloaded) return@withScope decisionChanged(gameId).toChained()
        }
        adoption.recordMainOutcome(result)
        val applied = adoption.applied
        // 命令自己回報的契約矛盾不銜接，直接交給中止守門。
        if (result is Outcome.Error && result.error is GameError.InvalidMatchProgression) return@withScope Chained.Completed(result, applied)
        // 命令已套用之後場地才換場時，命令的結果照常回傳，銜接停止。
        stoppingWhenSuperseded(
            onSuperseded = {
                if (result is Outcome.Error && result.error is GameError.WallExhausted) {
                    Chained.Unfollowed(result, applied)
                } else {
                    Chained.Completed(result, applied, CommandFollowUp.Stopped)
                }
            },
        ) {
            chainFollowUp(gameId, result, applied, commandBasis = commandAfter?.let(RoundDecisionBasis::of))
        }
    }

    /**
     * [dispatchAndChain] 在命令執行之後的系統銜接。
     *
     * @param gameId 對局識別碼。
     * @param result 命令的結果。
     * @param applied 命令是否有改變對局的寫入已生效。
     * @param commandBasis 命令最後一筆生效寫入之後的局面，見 [RoundConclusionFollowUp.afterCommandApplied]。沒有生效寫入或命令最後移除了對局時為 null。
     * @return 銜接後的結果。
     */
    private suspend fun chainFollowUp(
        gameId: Uuid,
        result: Outcome<Unit, GameError>,
        applied: Boolean,
        commandBasis: RoundDecisionBasis?,
    ): Chained {
        val error = (result as? Outcome.Error)?.error
        return when {
            // 沒有記錄成牌山已摸完的回報（指向別的場地、條件不成立，或處理器自行建構）沒有後續；命令已生效的寫入登記的本局收尾照常接續。
            error is GameError.WallExhausted -> {
                if (applied) {
                    val claimed = roundConclusionFollowUp.afterCommandApplied(gameId, completed = false, commandBasis = commandBasis)
                    if (claimed is RoundFollowUpResult.Aborted) return Chained.Completed(result, applied, claimed.toCommandFollowUp())
                }
                Chained.Unfollowed(result, applied)
            }

            // 沒有生效的命令（包括沒有改變對局的合法成功）沒有需要接續的事。
            !applied -> Chained.Completed(result, applied = false)

            else -> Chained.Completed(
                result = result,
                applied = true,
                followUp = roundConclusionFollowUp.afterCommandApplied(
                    gameId = gameId,
                    completed = result is Outcome.Success,
                    commandBasis = commandBasis,
                ).toCommandFollowUp(),
            )
        }
    }

    /**
     * 命令記錄了牌山已摸完（[recorded]）之後的結果與接續，三個入口共用：
     *
     * - 公開結果一律是記錄時的 [GameError.WallExhausted]，依據是寫入前的局面，取代處理器回傳的任何結果與之後被閂鎖拒絕的寫入。
     *   是否生效只看較早的一般寫入。這個結果在接續之前就記為主命令的結果，之後的取代與中止轉接都沿用它。
     * - 不做「決策已改變」的回傳前檢查，自動命令也不視為過期、不改送後備。
     * - 依提交順序接續這次命令登記的本局收尾與牌山已摸完，不開摸牌後的規則選擇視窗。接續內的規則失敗在這裡收斂成中止或停止，
     *   見 [guardProgress]；推進鏈或預期場次被取代時停止。
     *
     * - 處理器照常返回、結果不是這個 [GameError.WallExhausted] 時，接續之後交給 [GameFailureDiagnosticsReporter.onCommandResultNotAdopted]。
     *   回報器的失敗照 [CleanupStepRunner.runReporter] 處理，不改變結果與已完成的接續。
     *
     * @param gameId 場地。
     * @param playerId 命令所屬的玩家。
     * @param command 處理器執行的命令。
     * @param recorded 記錄牌山已摸完的寫入的回執。
     * @param returned 處理器照常返回的結果，包括攔下拒絕之後返回的。拒絕直接結束處理器時為 null。
     * @param adoption 這次命令的接受紀錄。
     * @return 銜接結果。
     */
    private suspend fun chainExhaustedWall(
        gameId: Uuid,
        playerId: Uuid,
        command: GameCommand,
        recorded: VenueCommitReceipt,
        returned: GuardedCommandResult.Completed<Outcome<Unit, GameError>?>?,
        adoption: CommandAdoption,
    ): Chained.Completed {
        val before = checkNotNull(recorded.before)
        val wallExhausted = GameError.WallExhausted(gameId, RoundDecisionBasis.of(before))
        val feedback = Outcome.Error(wallExhausted)
        adoption.recordMainOutcome(feedback)
        val followUp = stoppingWhenSuperseded(onSuperseded = { CommandFollowUp.Stopped }) {
            when (val guarded = guardProgress(recorded.afterImage) { Outcome.Success(roundConclusionFollowUp.afterExhaustedWallRecorded(gameId)) }) {
                is Outcome.Success -> guarded.value.toCommandFollowUp()
                is Outcome.Error -> (guarded.error as? GameError.MatchAborted)?.let { CommandFollowUp.Aborted(it.reasonId) } ?: CommandFollowUp.Stopped
                null -> CommandFollowUp.Stopped
            }
        }
        if (returned != null && returned.value != feedback) {
            val steps = CleanupStepRunner.create(venueId = gameId, reporter = diagnostics, failurePolicy = failurePolicy)
            steps.runReporter {
                diagnostics.onCommandResultNotAdopted(
                    gameId = gameId,
                    matchId = before.matchId,
                    playerId = playerId,
                    command = command,
                    recorded = wallExhausted,
                    returned = returned.value,
                )
            }
            steps.finish()
        }
        return Chained.Completed(feedback, adoption.applied, followUp)
    }

    /**
     * 包成 [guardProgress] 的結果。命令回報的契約矛盾（[GameError.InvalidMatchProgression]）原樣交給 [guardProgress] 換成中止。
     *
     * @return 契約矛盾的錯誤，或包著這個結果的成功。
     */
    private fun <C : Chained> C.reportingProgressionError(): Outcome<C, GameError> {
        val error = ((this as? Chained.Completed)?.result as? Outcome.Error)?.takeIf { it.error is GameError.InvalidMatchProgression }
        return error ?: Outcome.Success(this)
    }

    /**
     * 命令的結果是否回報了對局本身的進展：中止對局、契約矛盾或牌山摸完。這些結果照原樣處理，不改成決策已改變。
     *
     * @return 是這三種錯誤之一時為 true。
     */
    private fun Outcome<Unit, GameError>.reportsMatchProgress(): Boolean = this is Outcome.Error &&
        (error is GameError.MatchAborted || error is GameError.InvalidMatchProgression || error is GameError.WallExhausted)

    /** 換成 [dispatchAndChain] 的結果。 */
    private fun GameCommandResult.toChained(): Chained.Completed = Chained.Completed(outcome, applied, followUp)

    /**
     * 換成命令結果的銜接欄位。
     *
     * @return [RoundFollowUpResult.Handled] 為完成，[RoundFollowUpResult.Stale] 為停止，[RoundFollowUpResult.Aborted] 為中止。
     */
    private fun RoundFollowUpResult.toCommandFollowUp(): CommandFollowUp = when (this) {
        RoundFollowUpResult.Handled -> CommandFollowUp.Completed
        RoundFollowUpResult.Stale -> CommandFollowUp.Stopped
        is RoundFollowUpResult.Aborted -> (error.error as? GameError.MatchAborted)?.let { CommandFollowUp.Aborted(it.reasonId) } ?: CommandFollowUp.Stopped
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
         * @property result 命令本身的結果，或命令本身失敗時的中止錯誤。
         * @property applied 命令是否有改變對局的寫入已生效。
         * @property followUp 之後的系統銜接。沒有做完時，真人命令照常收到結果；自動推進停止這一輪。
         */
        data class Completed(
            val result: Outcome<Unit, GameError>,
            val applied: Boolean,
            val followUp: CommandFollowUp = CommandFollowUp.Completed,
        ) : Chained {
            /** 銜接沒有完成。 */
            val stopped: Boolean get() = followUp != CommandFollowUp.Completed

            /** 換成對外的命令結果。 */
            fun toCommandResult(): GameCommandResult = GameCommandResult(result, applied, followUp)
        }

        /**
         * 命令回報牌山摸完，但回報指向別的場地，或接著處理時發現已不是對局目前的局面，命令不再做後續銜接。
         * 判定過期之前已提交的結算與已發布的呈現保留。
         * 真人命令只收到這個回饋，不調整計時；自動命令視為過期。
         *
         * @property feedback 命令回報的牌山摸完。
         * @property applied 命令是否有改變對局的寫入已生效。
         */
        data class Unfollowed(val feedback: Outcome.Error<GameError>, val applied: Boolean) : Chained

        /** 命令因過期而沒有執行或結果被捨棄，沒有任何系統銜接。 */
        data object Stale : Chained
    }

    /** 命令送出時玩家正在做的決策，見 [pendingDecisionOf]。 */
    private sealed interface PendingPlayerDecision {
        /**
         * 有決策身分的決策。
         *
         * @property identity 決策身分。
         */
        data class Identified(val identity: PlayerDecisionIdentity) : PendingPlayerDecision

        /**
         * 輪到玩家摸牌。
         *
         * @property matchId 場次。
         * @property roundSerial 局序。
         * @property openingGeneration 開局世代。
         * @property decisionRevision 決策修訂。
         */
        data class AwaitingDraw(val matchId: Uuid, val roundSerial: Int, val openingGeneration: Long, val decisionRevision: Long) : PendingPlayerDecision
    }

    /**
     * 命令怎麼完成真人玩家的決策。
     *
     * @property timedOut 是否因逾時由伺服器代打。否則是玩家自己或自己開啟的自動操作完成。
     * @property releasesForcedAutoPlay 採用時是否解除強制自動操作。
     */
    private enum class DecisionCompletion(val timedOut: Boolean, val releasesForcedAutoPlay: Boolean) {
        /** 玩家自己或自己開啟的自動操作完成。 */
        ACTIVE(timedOut = false, releasesForcedAutoPlay = false),

        /** 逾時後由伺服器代打完成，同時解除強制自動操作。 */
        TIMED_OUT(timedOut = true, releasesForcedAutoPlay = true),
    }

    companion object {
        /** 場地暫時不接受命令（例如仍有呈現中的工作）而不執行時，[GameError.UnsupportedAction] 使用的穩定原因識別碼。 */
        const val PRESENTATION_BUSY_REASON_ID = "mahjongcraft:presentation_busy"

        /** [driveAutomatedPlayers] 預設的最大迭代次數，避免收斂性 bug 讓自動操作鏈路無限跑下去。 */
        private const val MAX_ITERATIONS = 5000
    }
}

/**
 * [GameFlowCoordinator.advanceRound] 選定推進的那一場。
 *
 * @property matchId 場次。
 * @property loadGeneration 選定時權威狀態的載入代數。
 */
private data class SelectedMatch(val matchId: Uuid, val loadGeneration: Long)
