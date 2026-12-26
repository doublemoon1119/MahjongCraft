package com.doublemoon1119.mahjongcraft.flow.server.headless

import com.doublemoon1119.mahjongcraft.flow.api.extension.v0.TableStep
import com.doublemoon1119.mahjongcraft.flow.common.error.platform.ExtensionFailurePolicy
import com.doublemoon1119.mahjongcraft.flow.common.game.model.ExhaustiveDrawSettlementPreparation
import com.doublemoon1119.mahjongcraft.flow.common.game.model.MatchSettlementPresentationRequest
import com.doublemoon1119.mahjongcraft.flow.common.game.model.WinCelebrationRequest
import com.doublemoon1119.mahjongcraft.flow.common.game.model.WinSettlementPresentationRequest
import com.doublemoon1119.mahjongcraft.flow.common.game.service.GamePresentationBusyGate
import com.doublemoon1119.mahjongcraft.flow.common.game.service.GamePresentationPublisher
import com.doublemoon1119.mahjongcraft.flow.common.game.service.OpeningWallStructure
import com.doublemoon1119.mahjongcraft.flow.common.time.MonotonicClock
import com.doublemoon1119.mahjongcraft.flow.server.game.abort.AbortGameUseCase
import com.doublemoon1119.mahjongcraft.flow.server.game.abort.GameAbortEffects
import com.doublemoon1119.mahjongcraft.flow.server.game.action.GameActionCommandMapper
import com.doublemoon1119.mahjongcraft.flow.server.game.automation.AiDecisionExecutor
import com.doublemoon1119.mahjongcraft.flow.server.game.automation.AiTurnDriver
import com.doublemoon1119.mahjongcraft.flow.server.game.automation.AutomaticDecisionDriver
import com.doublemoon1119.mahjongcraft.flow.server.game.automation.AutomaticGameCommandResolver
import com.doublemoon1119.mahjongcraft.flow.server.game.automation.ForcedAutoPlayDriver
import com.doublemoon1119.mahjongcraft.flow.server.game.automation.RuleDecisionAiDriver
import com.doublemoon1119.mahjongcraft.flow.server.game.cleanup.GameFailureDiagnosticsReporter
import com.doublemoon1119.mahjongcraft.flow.server.game.command.AutomatedAdvanceManager
import com.doublemoon1119.mahjongcraft.flow.server.game.command.DefaultExtensionGameCommandContext
import com.doublemoon1119.mahjongcraft.flow.server.game.command.ExtensionGameCommandExecutor
import com.doublemoon1119.mahjongcraft.flow.server.game.command.GameActionRouter
import com.doublemoon1119.mahjongcraft.flow.server.game.command.GameDecisionTimeoutService
import com.doublemoon1119.mahjongcraft.flow.server.game.command.GameFlowCoordinator
import com.doublemoon1119.mahjongcraft.flow.server.game.command.HumanCommandObserver
import com.doublemoon1119.mahjongcraft.flow.server.game.conclusion.RoundConclusionClaims
import com.doublemoon1119.mahjongcraft.flow.server.game.decision.AutomaticDecisionEvaluator
import com.doublemoon1119.mahjongcraft.flow.server.game.decision.EndContinuationPresentationWaitUseCase
import com.doublemoon1119.mahjongcraft.flow.server.game.decision.GameDecisionAuthorityResolver
import com.doublemoon1119.mahjongcraft.flow.server.game.decision.GameDecisionAvailabilityService
import com.doublemoon1119.mahjongcraft.flow.server.game.decision.GameDecisionTimerManager
import com.doublemoon1119.mahjongcraft.flow.server.game.decision.GetLegalActionsUseCase
import com.doublemoon1119.mahjongcraft.flow.server.game.decision.ObserverVenueSynchronizer
import com.doublemoon1119.mahjongcraft.flow.server.game.decision.PlayerActionContextResolver
import com.doublemoon1119.mahjongcraft.flow.server.game.decision.PlayerDecisionTimerFactory
import com.doublemoon1119.mahjongcraft.flow.server.game.declaration.DeclareKanUseCase
import com.doublemoon1119.mahjongcraft.flow.server.game.declaration.DeclareTsumoUseCase
import com.doublemoon1119.mahjongcraft.flow.server.game.policy.GameVisibilityPolicy
import com.doublemoon1119.mahjongcraft.flow.server.game.policy.GameVisibilityPolicyImpl
import com.doublemoon1119.mahjongcraft.flow.server.game.preference.HandSortPreferenceStore
import com.doublemoon1119.mahjongcraft.flow.server.game.presence.MatchAbsenceSettings
import com.doublemoon1119.mahjongcraft.flow.server.game.presentation.ExhaustiveDrawSettlementPresentationService
import com.doublemoon1119.mahjongcraft.flow.server.game.presentation.RuleDecisionWinPresentationStager
import com.doublemoon1119.mahjongcraft.flow.server.game.presentation.WinPresentationHandoff
import com.doublemoon1119.mahjongcraft.flow.server.game.random.RoundRandomnessSource
import com.doublemoon1119.mahjongcraft.flow.server.game.reaction.RespondToDiscardUseCase
import com.doublemoon1119.mahjongcraft.flow.server.game.reaction.RespondToRobbingUseCase
import com.doublemoon1119.mahjongcraft.flow.server.game.repository.GameRepositoryImpl
import com.doublemoon1119.mahjongcraft.flow.server.game.round.AdvanceRoundUseCase
import com.doublemoon1119.mahjongcraft.flow.server.game.round.ConcludeRoundUseCase
import com.doublemoon1119.mahjongcraft.flow.server.game.round.DeclareAbortiveDrawUseCase
import com.doublemoon1119.mahjongcraft.flow.server.game.round.DeclareExhaustiveDrawUseCase
import com.doublemoon1119.mahjongcraft.flow.server.game.round.ResolvePostReactionRoundOutcomeUseCase
import com.doublemoon1119.mahjongcraft.flow.server.game.round.RoundConclusionFollowUp
import com.doublemoon1119.mahjongcraft.flow.server.game.round.ScheduleRoundConclusionStepUseCase
import com.doublemoon1119.mahjongcraft.flow.server.game.ruledecision.AdvanceAutomaticRuleDecisionUseCase
import com.doublemoon1119.mahjongcraft.flow.server.game.ruledecision.BeginRuleDecisionUseCase
import com.doublemoon1119.mahjongcraft.flow.server.game.ruledecision.SubmitRuleDecisionUseCase
import com.doublemoon1119.mahjongcraft.flow.server.game.start.ReturnToRoomHold
import com.doublemoon1119.mahjongcraft.flow.server.game.start.ReturnToRoomUseCase
import com.doublemoon1119.mahjongcraft.flow.server.game.start.StartGameUseCase
import com.doublemoon1119.mahjongcraft.flow.server.game.step.GameplayAdmission
import com.doublemoon1119.mahjongcraft.flow.server.game.turn.DiscardTileUseCase
import com.doublemoon1119.mahjongcraft.flow.server.game.turn.DrawTileUseCase
import com.doublemoon1119.mahjongcraft.flow.server.id.IdSource
import com.doublemoon1119.mahjongcraft.flow.server.lifecycle.ServerSessionStateRestorer
import com.doublemoon1119.mahjongcraft.flow.server.membership.repository.PlayerMembershipRepositoryImpl
import com.doublemoon1119.mahjongcraft.flow.server.room.RoomAiStrategies
import com.doublemoon1119.mahjongcraft.flow.server.room.repository.RoomRepositoryImpl
import com.doublemoon1119.mahjongcraft.flow.server.room.usecase.AddAiPlayerUseCase
import com.doublemoon1119.mahjongcraft.flow.server.room.usecase.CreateRoomUseCase
import com.doublemoon1119.mahjongcraft.flow.server.room.usecase.JoinRoomUseCase
import com.doublemoon1119.mahjongcraft.flow.server.room.usecase.ToggleReadyUseCase
import com.doublemoon1119.mahjongcraft.flow.server.room.usecase.UpdateConfigUseCase
import com.doublemoon1119.mahjongcraft.flow.server.state.AuthoritativeStateSnapshot
import com.doublemoon1119.mahjongcraft.flow.server.state.AuthoritativeStateStore
import com.doublemoon1119.mahjongcraft.flow.server.time.MonotonicClockImpl
import com.doublemoon1119.mahjongcraft.logic.base.OpeningDiceRoll
import com.doublemoon1119.mahjongcraft.logic.component.table.platform.AuthoritativeComponentValidatorImpl
import com.doublemoon1119.mahjongcraft.logic.table.TableState
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlin.uuid.Uuid

/**
 * 不依賴平台的完整伺服器流程：房間、開局、真人命令、AI 與自動推進、決策計時與回房，都走正式的用例與 [GameFlowCoordinator]。
 *
 * - 沒有任何平台呈現：呈現通知全部丟棄，呈現永遠閒置，也沒有觀察者需要同步。
 * - 自動推進不另外排程，由呼叫端以 [step] 逐步推進；逾時認領後的推進請求同樣不排程。
 * - 一個 session 對應一份權威狀態。多桌可共用同一個 [store]，如同正式伺服器上同時進行的多桌。
 *
 * @param registries 執行環境已完成登記並凍結的規則整合。
 * @property store 這個 session 讀寫的權威狀態。
 * @param decisionExecutor 呼叫 AI 策略的執行器。
 * @param roundRandomnessSource 每一局的亂數來源。固定內容的對局可指定骰子與牌山排列。
 * @param clock 決策計時使用的時鐘。
 * @param ids 新的房間、AI 玩家、副露、反應視窗與規則選擇視窗識別碼的來源。
 * @param instrumentation 包裝部分元件的量測接點。
 */
class HeadlessFlowSession(
    registries: HeadlessFlowRegistries,
    val store: AuthoritativeStateStore,
    decisionExecutor: AiDecisionExecutor,
    roundRandomnessSource: RoundRandomnessSource = RoundRandomnessSource.SEEDED,
    clock: MonotonicClock = MonotonicClockImpl(),
    ids: IdSource = IdSource.RANDOM,
    instrumentation: HeadlessFlowInstrumentation = HeadlessFlowInstrumentation.NONE,
) {
    /** 隔離的對局倉庫，以正式的組件驗證器檢查每次寫入。 */
    val gameRepository: GameRepositoryImpl = GameRepositoryImpl(store, AuthoritativeComponentValidatorImpl(registries.moduleRegistry, registries.componentRegistry))

    /** 隔離的房間倉庫。 */
    val roomRepository: RoomRepositoryImpl = RoomRepositoryImpl(store)

    /** 玩家唯一場地歸屬。 */
    private val memberships = PlayerMembershipRepositoryImpl()

    /** 判斷 AI 的策略是否適用房間的規則。 */
    private val aiStrategies = RoomAiStrategies(registries.aiStrategyRegistry, registries.moduleRegistry)

    /** 建立房間。 */
    val createRoom: CreateRoomUseCase = CreateRoomUseCase(store, memberships, aiStrategies, ids = ids)

    /** 真人加入房間。 */
    val joinRoom: JoinRoomUseCase = JoinRoomUseCase(roomRepository, memberships)

    /** 切換真人的準備狀態。 */
    val toggleReady: ToggleReadyUseCase = ToggleReadyUseCase(roomRepository)

    /** 加入 AI 座位。 */
    val addAiPlayer: AddAiPlayerUseCase = AddAiPlayerUseCase(roomRepository, aiStrategies, ids = ids)

    /** 房主更新房間設定。 */
    val updateConfig: UpdateConfigUseCase = UpdateConfigUseCase(roomRepository, aiStrategies)

    /** 依玩家目前的操作情境解析決策。 */
    val actionContexts: PlayerActionContextResolver = PlayerActionContextResolver()

    /** 把規則列出的合法動作轉成命令。 */
    val commandMapper: GameActionCommandMapper = GameActionCommandMapper(registries.gameActionCommandFactoryRegistry)

    /** 依正式規則裁切每位觀察者看得到的桌況與規則選擇。 */
    val visibilityPolicy: GameVisibilityPolicy = GameVisibilityPolicyImpl(registries.moduleRegistry, componentRegistry = registries.componentRegistry)

    /** 查詢玩家目前的合法動作。 */
    val getLegalActions: GetLegalActionsUseCase = GetLegalActionsUseCase(gameRepository, registries.moduleRegistry)

    /** 中止無法繼續的對局並還原房間。 */
    val abortGame: AbortGameUseCase

    /** 對局結束或中止後把場地轉回房間。 */
    val returnToRoom: ReturnToRoomUseCase

    /** 正式開局。 */
    val startGame: StartGameUseCase

    /** 協調真人命令、自動操作與待完成流程的正式流程。 */
    val coordinator: GameFlowCoordinator

    /** 決策計時器，依 [clock] 計時。 */
    val decisionTimers: GameDecisionTimerManager

    /** 校正決策計時。 */
    val decisionAvailability: GameDecisionAvailabilityService

    /** 認領已逾時的決策並轉成強制自動操作。 */
    val decisionTimeouts: GameDecisionTimeoutService

    /** 同一局同一時間只有一個推進；推進只由 [step] 執行，不另外排程。 */
    val advances: AutomatedAdvanceManager = AutomatedAdvanceManager(
        scope = CoroutineScope(SupervisorJob()),
        dispatcher = Dispatchers.Unconfined,
        advanceOnce = { _, _ -> null },
        failureReporter = { _, error -> throw error },
    )

    init {
        val moduleRegistry = registries.moduleRegistry
        val componentRegistry = registries.componentRegistry
        val presentation = NoOpPresentation()
        val busy = NoOpBusyGate()
        val aiPolicy = instrumentation.aiVisibilityPolicy(visibilityPolicy)
        val aiStrategies = instrumentation.aiStrategies(registries.aiStrategyRegistry)
        val handSort = HandSortPreferenceStore()
        val createCue = registries.winCelebrationCueResolverRegistry
        val winHandoff = WinPresentationHandoff()
        val postAction = registries.postActionExhaustiveDrawResolverRegistry
        val winDetails = registries.winSettlementDetailResolverRegistry
        val ruleDecisions = registries.ruleDecisionResolverRegistry
        val commands = ExtensionGameCommandExecutor(
            registry = registries.gameCommandRegistry,
            context = DefaultExtensionGameCommandContext(
                componentRegistry = componentRegistry,
                gameRepository = gameRepository,
                moduleRegistry = moduleRegistry,
                handSortPreferenceStore = handSort,
                postActionExhaustiveDrawResolverRegistry = postAction,
                presentationPublisher = presentation,
                ids = ids,
            ),
        )
        // 規則強制的自動操作（例如和牌後鎖牌只能摸切）也要停掉決策計時，並由自動推進代為執行，與正式伺服器相同。
        val automaticDecisions = AutomaticDecisionEvaluator(moduleRegistry, visibilityPolicy, actionContexts)
        decisionTimers = GameDecisionTimerManager(
            gameRepository = gameRepository,
            authorityResolver = GameDecisionAuthorityResolver(actionContexts, automaticDecisions),
            timerFactory = PlayerDecisionTimerFactory(clock),
            clock = clock,
        )
        decisionAvailability = GameDecisionAvailabilityService(busy, decisionTimers, NoOpVenueSynchronizer())
        decisionTimeouts = GameDecisionTimeoutService(
            timerManager = decisionTimers,
            advanceManager = advances,
            busyGate = busy,
            gameplayAdmission = GameplayAdmission.ALWAYS,
        )
        abortGame = AbortGameUseCase(
            store = store,
            presentation = presentation,
            winHandoff = winHandoff,
            effects = GameAbortEffects.NONE,
            moduleRegistry = moduleRegistry,
            diagnostics = GameFailureDiagnosticsReporter.NONE,
            failurePolicy = ExtensionFailurePolicy.Default,
        )
        returnToRoom = ReturnToRoomUseCase(store, presentation, GameFailureDiagnosticsReporter.NONE, ExtensionFailurePolicy.Default)
        val ruleDecisionWins = RuleDecisionWinPresentationStager(winHandoff, winDetails)
        val beginRuleDecision = BeginRuleDecisionUseCase(gameRepository, moduleRegistry, ruleDecisions, abortGame, ids = ids)
        val scheduleRoundConclusionStep = ScheduleRoundConclusionStepUseCase(gameRepository, moduleRegistry, ruleDecisions, abortGame, ExtensionFailurePolicy.Default, ids = ids)
        val router = GameActionRouter(
            drawTileUseCase = DrawTileUseCase(gameRepository, moduleRegistry, ruleDecisions, presentation, componentRegistry = componentRegistry, ids = ids),
            discardTileUseCase = DiscardTileUseCase(gameRepository, moduleRegistry, handSort, postAction, presentation, componentRegistry = componentRegistry, ids = ids),
            declareTsumoUseCase = DeclareTsumoUseCase(gameRepository, moduleRegistry, presentation, winHandoff, createCue, winDetails, componentRegistry = componentRegistry),
            declareKanUseCase = DeclareKanUseCase(gameRepository, moduleRegistry, presentation, componentRegistry = componentRegistry, ids = ids),
            respondToDiscardUseCase = RespondToDiscardUseCase(gameRepository, moduleRegistry, handSort, presentation, winHandoff, createCue, winDetails, postAction, componentRegistry = componentRegistry, ids = ids),
            respondToRobbingUseCase = RespondToRobbingUseCase(gameRepository, moduleRegistry, presentation, winHandoff, createCue, winDetails, componentRegistry = componentRegistry, ids = ids),
            declareAbortiveDrawUseCase = DeclareAbortiveDrawUseCase(gameRepository, moduleRegistry, presentation, ExhaustiveDrawSettlementPresentationService(presentation, moduleRegistry)),
            extensionCommandExecutor = commands,
            submitRuleDecisionUseCase = SubmitRuleDecisionUseCase(
                gameRepository = gameRepository,
                moduleRegistry = moduleRegistry,
                resolverRegistry = ruleDecisions,
                presentationPublisher = presentation,
                winPresentationStager = ruleDecisionWins,
                handSortPreferenceStore = handSort,
                ids = ids,
            ),
        )
        val ai = AiTurnDriver(
            getLegalActionsUseCase = getLegalActions,
            aiStrategyRegistry = aiStrategies,
            visibilityPolicy = aiPolicy,
            moduleRegistry = moduleRegistry,
            decisionExecutor = decisionExecutor,
            commandResolver = AutomaticGameCommandResolver(moduleRegistry),
        )
        val coordinatorRepository = instrumentation.coordinatorRepository(gameRepository)
        coordinator = GameFlowCoordinator(
            gameplayAdmission = GameplayAdmission.ALWAYS,
            humanCommandObserver = HumanCommandObserver.NONE,
            gameActionRouter = router,
            gameRepository = coordinatorRepository,
            roundConclusionFollowUp = RoundConclusionFollowUp(
                gameRepository = coordinatorRepository,
                declareExhaustiveDrawUseCase = DeclareExhaustiveDrawUseCase(
                    gameRepository = gameRepository,
                    moduleRegistry = moduleRegistry,
                    abortGameHandler = abortGame,
                    failurePolicy = ExtensionFailurePolicy.Default,
                ),
                resolvePostReactionRoundOutcomeUseCase = ResolvePostReactionRoundOutcomeUseCase(
                    gameRepository = gameRepository,
                    moduleRegistry = moduleRegistry,
                    resolverRegistry = registries.postReactionRoundOutcomeResolverRegistry,
                    winSettlementDetailResolverRegistry = winDetails,
                    abortGameHandler = abortGame,
                    failurePolicy = ExtensionFailurePolicy.Default,
                ),
                beginRuleDecisionUseCase = beginRuleDecision,
                scheduleRoundConclusionStepUseCase = scheduleRoundConclusionStep,
                concludeRoundUseCase = ConcludeRoundUseCase(
                    gameRepository = gameRepository,
                    moduleRegistry = moduleRegistry,
                    resolution = registries.winRoundContinuationResolverRegistry,
                    ruleDecisionResolverRegistry = ruleDecisions,
                    handSortPreferenceStore = handSort,
                    componentRegistry = componentRegistry,
                    abortGameHandler = abortGame,
                    ids = ids,
                ),
                endContinuationPresentationWaitUseCase = EndContinuationPresentationWaitUseCase(gameRepository, decisionTimers, presentation),
                exhaustiveDrawSettlementPresentationService = ExhaustiveDrawSettlementPresentationService(presentation, moduleRegistry),
                winPresentationHandoff = winHandoff,
                presentationPublisher = presentation,
                diagnostics = GameFailureDiagnosticsReporter.NONE,
                failurePolicy = ExtensionFailurePolicy.Default,
            ),
            advanceRoundUseCase = AdvanceRoundUseCase(
                gameRepository = gameRepository,
                moduleRegistry = moduleRegistry,
                handSortPreferenceStore = handSort,
                presentationPublisher = presentation,
                componentRegistry = componentRegistry,
                resolverRegistry = ruleDecisions,
                abortGameHandler = abortGame,
                roundRandomnessSource = roundRandomnessSource,
                absenceSettings = MatchAbsenceSettings.DISABLED,
                failurePolicy = ExtensionFailurePolicy.Default,
                ids = ids,
            ),
            returnToRoomUseCase = returnToRoom,
            aiTurnDriver = ai,
            forcedAutoPlayDriver = ForcedAutoPlayDriver(
                commandResolver = AutomaticGameCommandResolver(moduleRegistry),
            ),
            automaticDecisionDriver = AutomaticDecisionDriver(automaticDecisions, commandMapper, actionContexts),
            decisionAvailabilityService = decisionAvailability,
            presentationBusyGate = busy,
            abortGameUseCase = abortGame,
            automaticCommandResolver = AutomaticGameCommandResolver(moduleRegistry),
            diagnostics = GameFailureDiagnosticsReporter.NONE,
            ruleDecisionAiDriver = RuleDecisionAiDriver(moduleRegistry, ruleDecisions, aiStrategies, aiPolicy, decisionExecutor),
            advanceAutomaticRuleDecisionUseCase = AdvanceAutomaticRuleDecisionUseCase(
                gameRepository = gameRepository,
                moduleRegistry = moduleRegistry,
                resolverRegistry = ruleDecisions,
                presentationPublisher = presentation,
                winPresentationStager = ruleDecisionWins,
                handSortPreferenceStore = handSort,
                ids = ids,
            ),
            beginRuleDecisionUseCase = beginRuleDecision,
            failurePolicy = ExtensionFailurePolicy.Default,
            claims = RoundConclusionClaims(),
            returnToRoomHold = ReturnToRoomHold.NONE,
        )
        startGame = StartGameUseCase(
            authoritativeStateStore = store,
            moduleRegistry = moduleRegistry,
            handSortPreferenceStore = handSort,
            presentationPublisher = presentation,
            componentRegistry = componentRegistry,
            resolverRegistry = ruleDecisions,
            failurePolicy = ExtensionFailurePolicy.Default,
            roundRandomnessSource = roundRandomnessSource,
            ids = ids,
        )
    }

    /**
     * 推進 [gameId] 一個自動步驟：待完成流程、規則選擇、強制自動操作或 AI 決策。這一局已在推進時不推進。
     *
     * @param gameId 場地。
     * @return 是否實際推進權威流程。
     */
    suspend fun step(gameId: Uuid): Boolean = advances.runExclusive(gameId) { coordinator.advanceAutomatedPlayerStep(gameId) } ?: false

    /**
     * 執行 [block]，回報場地的對局或它的版本是否因此改變。
     *
     * 推進的回傳值不一定代表有沒有寫入，例如：
     * - 一步可能先提交寫入（例如局末結算）再要求停止，[step] 回傳 false，但下一步仍有事可做。
     * - 牌山已空時的摸牌命令不會被採用，但會接著寫入本局的流局結算。
     *
     * @param gameId 場地。
     * @param block 可能寫入場地的工作。
     * @return 場地的對局或它的版本在 [block] 之後改變時為 true。
     */
    suspend fun changesGame(gameId: Uuid, block: suspend () -> Unit): Boolean {
        val before = gameRepository.readVersioned(gameId)
        block()
        return gameRepository.readVersioned(gameId) != before
    }

    /**
     * 測試與開發工具準備特定局面的入口：以 [transform] 改寫 [gameId] 目前的桌況，經正式的組件驗證寫入。
     *
     * 只改桌況，不改流程階段、待完成流程或決策計時。
     *
     * @param gameId 場地。
     * @param transform 依目前桌況產生要寫入的桌況。
     * @return 寫入後的桌況。場地沒有對局時為 null，不寫入。
     * @throws IllegalArgumentException 改寫後的組件不符合登記的規格。
     */
    suspend fun prepareTable(gameId: Uuid, transform: (TableState) -> TableState): TableState? = gameRepository.updateGame(gameId) { game ->
        val prepared = game?.copy(tableState = transform(game.tableState))
        prepared to prepared?.tableState
    }

    /**
     * 讀檔時安裝權威狀態並重建玩家場地歸屬與決策計時，之後開始接受一般場地寫入，如同伺服器重新啟動後讀檔。
     *
     * [store] 必須從場地寫入初始化階段開始，而且尚未安裝任何狀態。
     *
     * @param state 讀到的權威狀態。
     * @throws IllegalStateException [store] 不在場地寫入初始化階段。
     */
    suspend fun installLoadedState(state: AuthoritativeStateSnapshot) {
        store.initializeVenueWrites {
            ServerSessionStateRestorer(store, memberships, decisionTimers, decisionAvailability).installLoadedState(aiStrategies.withUsableStrategies(state))
        }
        store.openVenueWrites()
    }
}

/** 完成呈現握手但不產生平台副作用的無頭 adapter。 */
private class NoOpPresentation : GamePresentationPublisher {
    /** 丟棄流局結算呈現，不執行準備。 */
    override fun publishExhaustiveDrawSettlement(
        gameId: Uuid,
        matchId: Uuid,
        openingGeneration: Long,
        roundSerial: Int,
        preparation: ExhaustiveDrawSettlementPreparation,
    ) = Unit

    /** 丟棄終局結算呈現。 */
    override fun publishMatchSettlement(gameId: Uuid, matchId: Uuid, request: MatchSettlementPresentationRequest) = Unit

    /** 丟棄骰子呈現。 */
    override fun publishOpeningRolls(gameId: Uuid, matchId: Uuid, openingGeneration: Long, roundSerial: Int, rolls: List<OpeningDiceRoll>) = Unit

    /** 丟棄牌牆呈現。 */
    override fun publishWallStructure(
        gameId: Uuid,
        matchId: Uuid,
        openingGeneration: Long,
        roundSerial: Int,
        wall: OpeningWallStructure?,
        dealerSeatIndex: Int,
        reservedWallTileIds: Set<Uuid>,
        openingDiceCounts: List<Int>,
        isNewOpening: Boolean,
        revealedTileIds: Set<Uuid>,
    ) = Unit

    /** 丟棄桌況步驟。 */
    override fun publishTableSteps(gameId: Uuid, matchId: Uuid, openingGeneration: Long, steps: List<TableStep>) = Unit

    /** 丟棄初始發牌通知。 */
    override fun publishInitialDeal(
        gameId: Uuid,
        matchId: Uuid,
        openingGeneration: Long,
        tableState: TableState,
        handTileIdsBySeatIndex: Map<Int, List<Uuid>>,
        dealBatchSizes: List<Int>,
        openingDiceCounts: List<Int>,
    ) = Unit

    /** 丟棄清除玩家區域呈現的要求。 */
    override fun clearPlayerTiles(gameId: Uuid, matchId: Uuid, openingGeneration: Long) = Unit

    /** 丟棄回房清桌的要求。 */
    override fun clearRemovedMatch(venueId: Uuid, matchId: Uuid) = Unit

    /** 丟棄開局通知。 */
    override fun publishGameStarted(gameId: Uuid, matchId: Uuid, openingGeneration: Long, roundSerial: Int, seatedPlayerIds: List<Uuid>) = Unit

    /** 丟棄局間換位通知。 */
    override fun publishSeatOrderChanged(gameId: Uuid, matchId: Uuid, openingGeneration: Long, roundSerial: Int, seatedPlayerIds: List<Uuid>) = Unit

    /** 丟棄胡牌慶祝通知。 */
    override fun publishWinCelebration(gameId: Uuid, matchId: Uuid, openingGeneration: Long, roundSerial: Int, request: WinCelebrationRequest) = Unit

    /** 丟棄胡牌結算通知。 */
    override fun publishWinSettlement(
        gameId: Uuid,
        matchId: Uuid,
        openingGeneration: Long,
        roundSerial: Int,
        request: WinSettlementPresentationRequest,
        earlierWinSettlements: List<WinSettlementPresentationRequest>,
    ) = Unit
}

/** 表示沒有需要等待的呈現的無頭 gate。 */
private class NoOpBusyGate : GamePresentationBusyGate {
    /** 回報沒有進行中的呈現。 */
    override fun isBusy(gameId: Uuid) = false
}

/** 沒有觀察者連線的無頭同步。 */
private class NoOpVenueSynchronizer : ObserverVenueSynchronizer {
    /** 沒有觀察者，不需要同步。 */
    override suspend fun synchronize(venueId: Uuid, correctDecision: Boolean) = Unit

    /** 沒有觀察者，不需要校正。 */
    override suspend fun correctAll() = Unit
}
