package com.doublemoon1119.mahjongcraft.flow.server.game.command

import com.doublemoon1119.mahjongcraft.flow.common.error.platform.ExtensionFailurePolicy
import com.doublemoon1119.mahjongcraft.flow.common.game.model.Game
import com.doublemoon1119.mahjongcraft.flow.common.game.model.GameCommand
import com.doublemoon1119.mahjongcraft.flow.common.game.model.GameError
import com.doublemoon1119.mahjongcraft.flow.common.game.model.PendingGameTransition
import com.doublemoon1119.mahjongcraft.flow.common.game.model.PlayerDecisionIdentity
import com.doublemoon1119.mahjongcraft.flow.common.game.model.platform.GameAbortReasonIds
import com.doublemoon1119.mahjongcraft.flow.common.game.service.GamePresentationBusyGate
import com.doublemoon1119.mahjongcraft.flow.server.game.abort.GameAbortHandler
import com.doublemoon1119.mahjongcraft.flow.server.game.abort.abortIfCurrent
import com.doublemoon1119.mahjongcraft.flow.server.game.automation.AiTurnDriver
import com.doublemoon1119.mahjongcraft.flow.server.game.automation.AutomatedRoundOutcome
import com.doublemoon1119.mahjongcraft.flow.server.game.automation.AutomaticDecisionDriver
import com.doublemoon1119.mahjongcraft.flow.server.game.automation.AutomaticGameCommandResolver
import com.doublemoon1119.mahjongcraft.flow.server.game.automation.ForcedAutoPlayDriver
import com.doublemoon1119.mahjongcraft.flow.server.game.automation.RuleDecisionAiDriver
import com.doublemoon1119.mahjongcraft.flow.server.game.cleanup.GameFailureDiagnosticsReporter
import com.doublemoon1119.mahjongcraft.flow.server.game.conclusion.RoundConclusionClaims
import com.doublemoon1119.mahjongcraft.flow.server.game.decision.GameDecisionAvailabilityService
import com.doublemoon1119.mahjongcraft.flow.server.game.decision.playerDecisionIdentity
import com.doublemoon1119.mahjongcraft.flow.server.game.repository.CommandWriteGuard
import com.doublemoon1119.mahjongcraft.flow.server.game.repository.GameExpectation
import com.doublemoon1119.mahjongcraft.flow.server.game.repository.GameReading
import com.doublemoon1119.mahjongcraft.flow.server.game.repository.GameRepository
import com.doublemoon1119.mahjongcraft.flow.server.game.repository.ProgressionChain
import com.doublemoon1119.mahjongcraft.flow.server.game.repository.VenueWorkSupersededException
import com.doublemoon1119.mahjongcraft.flow.server.game.repository.checkVenueScopes
import com.doublemoon1119.mahjongcraft.flow.server.game.repository.getGameVersioned
import com.doublemoon1119.mahjongcraft.flow.server.game.repository.isDecisionProgress
import com.doublemoon1119.mahjongcraft.flow.server.game.repository.readGame
import com.doublemoon1119.mahjongcraft.flow.server.game.repository.runAdmitted
import com.doublemoon1119.mahjongcraft.flow.server.game.repository.stoppingWhenSuperseded
import com.doublemoon1119.mahjongcraft.flow.server.game.repository.withExpectedMatch
import com.doublemoon1119.mahjongcraft.flow.server.game.repository.withProgressionChain
import com.doublemoon1119.mahjongcraft.flow.server.game.round.AdvanceRoundUseCase
import com.doublemoon1119.mahjongcraft.flow.server.game.round.RoundConclusionFollowUp
import com.doublemoon1119.mahjongcraft.flow.server.game.ruledecision.AdvanceAutomaticRuleDecisionUseCase
import com.doublemoon1119.mahjongcraft.flow.server.game.ruledecision.BeginRuleDecisionUseCase
import com.doublemoon1119.mahjongcraft.flow.server.game.start.ReturnToRoomHold
import com.doublemoon1119.mahjongcraft.flow.server.game.start.ReturnToRoomUseCase
import com.doublemoon1119.mahjongcraft.flow.server.game.step.GameplayAdmission
import com.doublemoon1119.mahjongcraft.flow.server.state.deferringCommitFailures
import com.doublemoon1119.mahjongcraft.flow.server.state.venue.VersionedGame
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
 * @param roundConclusionFollowUp 本局結束的後續處理。命令後、無須玩家輸入的規則選擇收斂後，以及恢復排定的一般流局結算時使用。
 * @param advanceRoundUseCase 連莊/過莊/開下一局用例。
 * @param returnToRoomUseCase 對局結束後把場地轉回房間用例。[advanceRoundUseCase] 判定對局結束時
 *   會先持久化 [PendingGameTransition.ReturnToRoom]，再於同一次待完成流程收斂中呼叫此用例。
 * @param aiTurnDriver 擷取下一個該行動的 AI 玩家需要的資料，並據此決定命令。
 * @param forcedAutoPlayDriver 找出下一個必須由伺服器固定操作的真人玩家與命令。
 * @param automaticDecisionDriver 找出下一個由真人玩家本局自動設定立即執行的命令。
 * @property decisionAvailabilityService 在呈現忙碌時暫停玩家決策，閒置時恢復或調整計時並立即同步。
 * @property presentationBusyGate 查詢平台是否仍在呈現需要等待的內容。[driveAutomatedPlayers] 與
 *   [resumePendingGameTransition] 都會在推進權威流程前檢查，忙碌時直接返回並留待後續心跳重試。
 *   實作由平台層提供，理由見 [GamePresentationBusyGate] KDoc。
 * @property abortGameUseCase 無法安全繼續時中止原場次並還原房間。
 * @param automaticCommandResolver 從同一份權威桌況取得安全代打命令。
 * @param failurePolicy 判斷流程中擴充失敗是否能隔離。取消與致命錯誤原樣外傳。
 * @param diagnostics 接收記錄牌山摸完之後沒有被採用的命令結果。
 * @param ruleDecisionAiDriver 選出下一位由伺服器代為提交規則選擇的參與者，並決定提交內容。
 * @param advanceAutomaticRuleDecisionUseCase 收斂無須玩家輸入的規則選擇步驟。
 * @param beginRuleDecisionUseCase 自動推進前開啟摸牌後的規則選擇視窗。
 * @param claims 一般流程登記的本局收尾。命令與規則選擇收斂在登記範圍內執行，接續自己提交的本局收尾；恢復流程不接手登記中的待完成流程。
 * @param returnToRoomHold 收斂回房流程時、呼叫 [returnToRoomUseCase] 之前的等待點。
 * @property gameplayAdmission 是否准許遊戲推進。[advanceRound] 與 [whileAdmitted] 在不准許時等待，它們的寫入只在准許時發生。
 * @param humanCommandObserver 接收被採用的真人命令與它的來源，見 [HumanCommandObserver]。
 */
class GameFlowCoordinator(
    private val gameActionRouter: GameActionRouter,
    private val gameRepository: GameRepository,
    roundConclusionFollowUp: RoundConclusionFollowUp,
    advanceRoundUseCase: AdvanceRoundUseCase,
    returnToRoomUseCase: ReturnToRoomUseCase,
    aiTurnDriver: AiTurnDriver,
    forcedAutoPlayDriver: ForcedAutoPlayDriver,
    automaticDecisionDriver: AutomaticDecisionDriver? = null,
    private val decisionAvailabilityService: GameDecisionAvailabilityService,
    private val presentationBusyGate: GamePresentationBusyGate,
    private val abortGameUseCase: GameAbortHandler,
    automaticCommandResolver: AutomaticGameCommandResolver,
    failurePolicy: ExtensionFailurePolicy,
    diagnostics: GameFailureDiagnosticsReporter,
    ruleDecisionAiDriver: RuleDecisionAiDriver,
    advanceAutomaticRuleDecisionUseCase: AdvanceAutomaticRuleDecisionUseCase,
    beginRuleDecisionUseCase: BeginRuleDecisionUseCase,
    claims: RoundConclusionClaims,
    returnToRoomHold: ReturnToRoomHold,
    private val gameplayAdmission: GameplayAdmission,
    humanCommandObserver: HumanCommandObserver,
) {
    /** 命令與它的系統銜接。 */
    private val commands = GameCommandChain(
        gameActionRouter = gameActionRouter,
        gameRepository = gameRepository,
        roundConclusionFollowUp = roundConclusionFollowUp,
        decisionAvailabilityService = decisionAvailabilityService,
        presentationBusyGate = presentationBusyGate,
        abortGameUseCase = abortGameUseCase,
        failurePolicy = failurePolicy,
        diagnostics = diagnostics,
        claims = claims,
        humanCommandObserver = humanCommandObserver,
    )

    /** 待完成流程的收斂。 */
    private val recovery = PendingTransitionRecovery(
        gameRepository = gameRepository,
        commands = commands,
        roundConclusionFollowUp = roundConclusionFollowUp,
        advanceRoundUseCase = advanceRoundUseCase,
        returnToRoomUseCase = returnToRoomUseCase,
        decisionAvailabilityService = decisionAvailabilityService,
        presentationBusyGate = presentationBusyGate,
        claims = claims,
        returnToRoomHold = returnToRoomHold,
    )

    /** 自動推進的一步。 */
    private val steps = AutomatedStepRunner(
        gameRepository = gameRepository,
        commands = commands,
        recovery = recovery,
        aiTurnDriver = aiTurnDriver,
        forcedAutoPlayDriver = forcedAutoPlayDriver,
        automaticDecisionDriver = automaticDecisionDriver,
        decisionAvailabilityService = decisionAvailabilityService,
        presentationBusyGate = presentationBusyGate,
        automaticCommandResolver = automaticCommandResolver,
        failurePolicy = failurePolicy,
        ruleDecisionAiDriver = ruleDecisionAiDriver,
        advanceAutomaticRuleDecisionUseCase = advanceAutomaticRuleDecisionUseCase,
        beginRuleDecisionUseCase = beginRuleDecisionUseCase,
        claims = claims,
        roundConclusionFollowUp = roundConclusionFollowUp,
        gameplayAdmission = gameplayAdmission,
    )

    /**
     * 目前等待或持有 [gameId] 恢復鎖的呼叫數，見 [PendingTransitionRecovery.recoveryLockUsers]。
     *
     * @param gameId 對局。
     * @return 呼叫數。沒有呼叫時為 0。
     */
    internal fun recoveryLockUsers(gameId: Uuid): Int = recovery.recoveryLockUsers(gameId)

    /**
     * 分派 [command] 並自動銜接對應的系統觸發 use case，**不會**接著驅動自動連鎖：呼叫端分派後須向
     * [AutomatedAdvanceManager] 請求推進，AI／強制自動操作玩家才會接著行動。被拒絕的手動命令（例如強制自動操作中的玩家）
     * 視為完全沒發生過，呼叫端可自行決定是否仍要請求推進。
     *
     * 已進入強制自動操作（[Game.forcedAutoPlayPlayerIds]）的玩家一律拒絕。自動操作透過
     * [AutomatedStepRunner.submitAutomatedDecision] 提交，不經過此真人請求入口。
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
        val sameDecision = expectedDecision?.let { expected -> { game: Game -> game.playerDecisionIdentity(playerId, commands.actionContexts) == expected } }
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
        val game = read.game ?: return if (sameDecision != null || expectedMatchId != null) commands.decisionChanged(gameId) else commands.notApplied(GameError.GameNotFound(gameId))
        if (expectedMatchId != null && game.matchId != expectedMatchId) return commands.decisionChanged(gameId)
        return withExpectedMatch(gameId, game.matchId, read.version.loadGeneration) {
            stoppingWhenSuperseded(onSuperseded = { commands.replacedDuring(gameId, adoption) }) {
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
     * @return 決策已改變時為 [GameCommandChain.decisionChanged]，否則為這個拒絕。
     * @throws VenueWorkSupersededException 場地已沒有這一場，或推進鏈已不能接續。
     */
    private suspend fun rejectedBeforeCommand(gameId: Uuid, sameDecision: ((Game) -> Boolean)?, error: GameError): GameCommandResult {
        val read = gameRepository.getGameVersioned(gameId)
        checkVenueScopes(read)
        val current = read.game
        return if (current != null && sameDecision?.invoke(current) == false) commands.decisionChanged(gameId) else commands.notApplied(error)
    }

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
                stoppingWhenSuperseded(onSuperseded = { if (adoption.mainOutcome != null) commands.replacedDuring(gameId, adoption) else null }) {
                    val first = gameRepository.getGameVersioned(gameId)
                    checkVenueScopes(first)
                    if (!expectation.matches(first)) return@withExpectedMatch null
                    if (playerId in expected.game.forcedAutoPlayPlayerIds) return@withExpectedMatch commands.notApplied(GameError.ForcedAutoPlayActive(playerId, gameId))
                    if (!decisionAvailabilityService.reconcile(gameId)) return@withExpectedMatch null
                    val input = commands.readChecked(gameId)
                    val chained = commands.runCommand(input, adoption) {
                        commands.dispatchExpectedCommand(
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
                    commands.reconcileAfter(gameId)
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
     * @param firstRead 呼叫端選出 [matchId] 的那一次讀取，作為推進鏈的起點。沒有時從這裡的讀取開始，見 [PendingTransitionRecovery.progressing]。
     */
    private suspend fun drivingAutomatedPlayers(gameId: Uuid, matchId: Uuid, maxAutomatedSteps: Int, firstRead: VersionedGame?) {
        deferringCommitFailures {
            stoppingWhenSuperseded(onSuperseded = {}) {
                recovery.progressing(gameId, matchId, firstRead) { chain -> driveAutomatedPlayersWithin(chain, maxAutomatedSteps) }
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
                val resumed = recovery.resumePending(gameId, matchId) != ResumeResult.NONE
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
            val step = deferringCommitFailures { steps.advanceStep(chain) }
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
     * 1. [AutomatedStepRunner.prepareAutomatedStep]：完成不需要等待的處理；輪到 AI 時只擷取決策需要的資料。
     * 2. [AutomatedStepRunner.computeAutomatedDecision]：問 AI 策略，只用擷取的資料。
     * 3. [AutomatedStepRunner.commitAutomatedDecision]：只在權威 [Game] 仍是擷取時的遊戲時提交結果，或以擷取時的版本條件中止失敗的場次。
     *
     * 失敗的處理見 [GameCommandChain.abortForFailure]：有規則失敗依據的失敗以依據的版本條件中止，其餘可隔離的失敗原樣往外丟。
     *
     * @param gameId 欲推進的遊戲。
     * @return 這一步有推進鏈接受的提交（含純校正），而且沒有要求停止時為 `true`。過期、中止（不論是否採用）、場地已換成另一場或沒有可做的事時為
     *   `false`，即使停止之前已提交其他寫入。
     */
    internal suspend fun advanceAutomatedPlayerStep(gameId: Uuid): Boolean = deferringCommitFailures {
        val start = gameRepository.getGameVersioned(gameId)
        val matchId = start.game?.matchId ?: return@deferringCommitFailures false
        stoppingWhenSuperseded(onSuperseded = { false }) {
            withProgressionChain(start, matchId, stopsWhen = decisionAvailabilityService::isOfflinePaused) { chain -> steps.advanceStep(chain).let { it.committed && !it.stopped } } ?: false
        }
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
        return recovery.resumePending(gameId, matchId, start) != ResumeResult.NONE
    }

    /**
     * 同 [resumePendingGameTransition]，只收斂 [matchId] 這一場。場地已沒有這一場時回傳 true，呼叫端這一輪不再驅動自動操作。
     *
     * @param gameId 欲收斂待完成流程的對局。
     * @param matchId 呼叫端這一輪讀到的場次。
     * @return 是否偵測到待完成的遊戲流程，或場地已沒有這一場。
     */
    internal suspend fun resumePendingGameTransition(gameId: Uuid, matchId: Uuid): Boolean = recovery.resumePending(gameId, matchId) != ResumeResult.NONE

    /**
     * 無條件分派 [command]、做系統銜接，再調整決策計時器（見 [GameCommandChain.reconcileAfter]）。命令回報的牌山摸完沒有後續處理時（見
     * [Chained.Unfollowed]）只回傳回饋，不調整計時。
     *
     * @param gameId 對局識別碼。
     * @param playerId 發出命令的玩家識別碼。
     * @param command 欲分派的命令。
     * @param adoption 記錄命令是否已被對局接受。
     * @param sameDecision 見 [dispatchCommand]。
     * @param completion 見 [GameCommandChain.dispatchAndChain]。
     * @param source 見 [GameCommandChain.dispatchAndChain]。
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
        val input = commands.readChecked(gameId)
        // 入口已讀到這一場；之後才被移除時與被取代相同。
        if (input.game == null) return commands.replacedDuring(gameId, adoption)
        val chained = commands.runCommand(input, adoption) {
            commands.dispatchAndChain(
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
                commands.reconcileAfter(gameId)
            }

            Chained.Stale -> error("An unconditional dispatch is never stale")
        }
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
