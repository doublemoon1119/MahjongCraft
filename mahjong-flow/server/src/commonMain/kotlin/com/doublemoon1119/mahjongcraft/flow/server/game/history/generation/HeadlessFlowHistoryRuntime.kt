package com.doublemoon1119.mahjongcraft.flow.server.game.history.generation

import com.doublemoon1119.mahjongcraft.ai.BuiltInAiStrategyKeys
import com.doublemoon1119.mahjongcraft.flow.api.extension.v0.TableStep
import com.doublemoon1119.mahjongcraft.flow.common.error.platform.ExtensionFailurePolicy
import com.doublemoon1119.mahjongcraft.flow.common.game.model.ExhaustiveDrawSettlementPreparation
import com.doublemoon1119.mahjongcraft.flow.common.game.model.Game
import com.doublemoon1119.mahjongcraft.flow.common.game.model.GameConfig
import com.doublemoon1119.mahjongcraft.flow.common.game.model.MatchSettlementPresentationRequest
import com.doublemoon1119.mahjongcraft.flow.common.game.model.WinCelebrationRequest
import com.doublemoon1119.mahjongcraft.flow.common.game.model.WinSettlementPresentationRequest
import com.doublemoon1119.mahjongcraft.flow.common.game.random.MatchSeed
import com.doublemoon1119.mahjongcraft.flow.common.game.service.GamePresentationBusyGate
import com.doublemoon1119.mahjongcraft.flow.common.game.service.GamePresentationPublisher
import com.doublemoon1119.mahjongcraft.flow.common.game.service.OpeningWallStructure
import com.doublemoon1119.mahjongcraft.flow.common.result.Outcome
import com.doublemoon1119.mahjongcraft.flow.server.game.abort.AbortGameUseCase
import com.doublemoon1119.mahjongcraft.flow.server.game.abort.GameAbortEffects
import com.doublemoon1119.mahjongcraft.flow.server.game.automation.AiDecisionExecutor
import com.doublemoon1119.mahjongcraft.flow.server.game.automation.AiTurnDriver
import com.doublemoon1119.mahjongcraft.flow.server.game.automation.AutomaticGameCommandResolver
import com.doublemoon1119.mahjongcraft.flow.server.game.automation.ForcedAutoPlayDriver
import com.doublemoon1119.mahjongcraft.flow.server.game.automation.RuleDecisionAiDriver
import com.doublemoon1119.mahjongcraft.flow.server.game.cleanup.GameFailureDiagnosticsReporter
import com.doublemoon1119.mahjongcraft.flow.server.game.command.AutomatedAdvanceManager
import com.doublemoon1119.mahjongcraft.flow.server.game.command.DefaultExtensionGameCommandContext
import com.doublemoon1119.mahjongcraft.flow.server.game.command.ExtensionGameCommandExecutor
import com.doublemoon1119.mahjongcraft.flow.server.game.command.GameActionRouter
import com.doublemoon1119.mahjongcraft.flow.server.game.command.GameFlowCoordinator
import com.doublemoon1119.mahjongcraft.flow.server.game.command.HumanCommandObserver
import com.doublemoon1119.mahjongcraft.flow.server.game.conclusion.RoundConclusionClaims
import com.doublemoon1119.mahjongcraft.flow.server.game.decision.EndContinuationPresentationWaitUseCase
import com.doublemoon1119.mahjongcraft.flow.server.game.decision.GameDecisionAuthorityResolver
import com.doublemoon1119.mahjongcraft.flow.server.game.decision.GameDecisionAvailabilityService
import com.doublemoon1119.mahjongcraft.flow.server.game.decision.GameDecisionTimerManager
import com.doublemoon1119.mahjongcraft.flow.server.game.decision.GetLegalActionsUseCase
import com.doublemoon1119.mahjongcraft.flow.server.game.decision.ObserverVenueSynchronizer
import com.doublemoon1119.mahjongcraft.flow.server.game.decision.PlayerDecisionTimerFactory
import com.doublemoon1119.mahjongcraft.flow.server.game.declaration.DeclareKanUseCase
import com.doublemoon1119.mahjongcraft.flow.server.game.declaration.DeclareTsumoUseCase
import com.doublemoon1119.mahjongcraft.flow.server.game.history.HistoryTilePresentationResolverImpl
import com.doublemoon1119.mahjongcraft.flow.server.game.policy.GameVisibilityPolicyImpl
import com.doublemoon1119.mahjongcraft.flow.server.game.preference.HandSortPreferenceStore
import com.doublemoon1119.mahjongcraft.flow.server.game.presence.MatchAbsenceSettings
import com.doublemoon1119.mahjongcraft.flow.server.game.presentation.ExhaustiveDrawSettlementPresentationService
import com.doublemoon1119.mahjongcraft.flow.server.game.presentation.RuleDecisionWinPresentationStager
import com.doublemoon1119.mahjongcraft.flow.server.game.presentation.WinPresentationHandoff
import com.doublemoon1119.mahjongcraft.flow.server.game.random.RoundRandomnessSource
import com.doublemoon1119.mahjongcraft.flow.server.game.reaction.RespondToDiscardUseCase
import com.doublemoon1119.mahjongcraft.flow.server.game.reaction.RespondToRobbingUseCase
import com.doublemoon1119.mahjongcraft.flow.server.game.repository.ExpectedGameResult
import com.doublemoon1119.mahjongcraft.flow.server.game.repository.GameReading
import com.doublemoon1119.mahjongcraft.flow.server.game.repository.GameRepository
import com.doublemoon1119.mahjongcraft.flow.server.game.repository.GameRepositoryImpl
import com.doublemoon1119.mahjongcraft.flow.server.game.repository.VersionedGameReader
import com.doublemoon1119.mahjongcraft.flow.server.game.repository.getGameVersioned
import com.doublemoon1119.mahjongcraft.flow.server.game.repository.withExpectedDecision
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
import com.doublemoon1119.mahjongcraft.flow.server.membership.repository.PlayerMembershipRepositoryImpl
import com.doublemoon1119.mahjongcraft.flow.server.room.repository.RoomRepositoryImpl
import com.doublemoon1119.mahjongcraft.flow.server.room.usecase.AddAiPlayerUseCase
import com.doublemoon1119.mahjongcraft.flow.server.room.usecase.CreateRoomUseCase
import com.doublemoon1119.mahjongcraft.flow.server.state.AuthoritativeStateStore
import com.doublemoon1119.mahjongcraft.flow.server.state.venue.RawAuthoritativeWrite
import com.doublemoon1119.mahjongcraft.flow.server.state.venue.VersionedGame
import com.doublemoon1119.mahjongcraft.flow.server.time.MonotonicClockImpl
import com.doublemoon1119.mahjongcraft.logic.base.OpeningDiceRoll
import com.doublemoon1119.mahjongcraft.logic.component.table.platform.AuthoritativeComponentValidatorImpl
import com.doublemoon1119.mahjongcraft.logic.table.TableState
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlin.uuid.Uuid

/**
 * 不依賴平台或測試 fixture 的單場 Flow 對局執行環境，用來以正式流程驗證歷史記錄與封存管線。
 *
 * 從已完成登記的 [HeadlessHistoryRegistries] 建立對局；使用呼叫端提供的權威儲存，另建快照儲存，不向平台送出通知。
 *
 * @property scenario 生成情境。
 * @property store 隔離權威狀態儲存。
 * @property venueId 場地識別碼。
 * @property gameRepository 隔離對局 repository。
 * @property coordinator 真實流程 coordinator。
 * @property advances 這一局的單局推進。[step] 經它執行，這一局已在推進時略過。
 * @property gameId 目前對局識別碼。
 * @property match 場次識別碼。
 */
class HeadlessFlowHistoryRuntime private constructor(
    override val scenario: HeadlessHistoryScenario,
    override val store: AuthoritativeStateStore,
    override val venueId: Uuid,
    private val gameRepository: GameRepositoryImpl,
    private val coordinator: GameFlowCoordinator,
    private val advances: AutomatedAdvanceManager,
    private val gameId: Uuid,
    private val match: Uuid,
) : HeadlessHistoryMatchRuntime {
    /**
     * 目前場次識別碼。
     *
     * @return 場次 UUID。
     */
    override suspend fun matchId(): Uuid = match

    /**
     * 推進一個自動玩家步驟。這一局已在推進時不推進。
     *
     * @return 是否實際推進權威流程。
     */
    override suspend fun step(): Boolean = advances.runExclusive(gameId) { coordinator.advanceAutomatedPlayerStep(gameId) } ?: false

    /**
     * 取得目前對局。對局已移出權威狀態時為 null。
     *
     * @return 目前對局，或對局已移除時的 null。
     */
    override suspend fun currentGame(): Game? = gameRepository.getGame(gameId)

    /** 建立隔離且完整的全 AI 對局執行環境。 */
    companion object {
        /**
         * 建立一場使用真實 AI 策略的無頭對局。
         *
         * @param scenario 對局規則與場長情境。
         * @param registries 執行環境已完成登記的規則整合。
         * @param store 承載這場對局的權威來源。多場對局可共用同一個來源，如同正式伺服器上同時進行的多桌。
         * @param stepTimer 累計 AI 視角快照、策略思考與歷史記錄耗時，以及過期 AI 決策數的計時器，null 時不量測。
         *   歷史記錄耗時由 [store] 自己的觀察者量測。
         * @param decisionExecutor 呼叫 AI 策略的執行器，由呼叫端決定排程方式與擴充失敗判斷。
         * @param matchSeed 指定對局種子以重現同一場對局，null 時以安全亂數產生。
         * @param roundRandomnessSource 每一局的亂數來源。固定內容的對局可指定骰子與牌山排列。
         * @param aiStrategyKey 每個座位使用的 AI 策略，必須已登記在 [registries] 的策略登記中。
         * @return 已開局且可逐步推進的 runtime。
         */
        suspend fun create(
            scenario: HeadlessHistoryScenario,
            registries: HeadlessHistoryRegistries,
            store: AuthoritativeStateStore = AuthoritativeStateStore(
                historyRecordingEnabled = true,
                tilePresentationResolver = HistoryTilePresentationResolverImpl(registries.moduleRegistry, registries.componentRegistry),
                enforcesVenueWriteProofs = true,
            ),
            stepTimer: HeadlessStepTimer? = null,
            decisionExecutor: AiDecisionExecutor,
            matchSeed: MatchSeed? = null,
            roundRandomnessSource: RoundRandomnessSource = RoundRandomnessSource.SEEDED,
            aiStrategyKey: String = BuiltInAiStrategyKeys.BEGINNER,
        ): HeadlessFlowHistoryRuntime {
            val gameRepository = GameRepositoryImpl(store, AuthoritativeComponentValidatorImpl(registries.moduleRegistry, registries.componentRegistry))
            val roomRepository = RoomRepositoryImpl(store)
            val membership = PlayerMembershipRepositoryImpl()
            val presentation = NoOpPresentation()
            val busy = NoOpBusyGate()
            val moduleRegistry = registries.moduleRegistry
            val aiPolicy = GameVisibilityPolicyImpl(moduleRegistry, componentRegistry = registries.componentRegistry).let { policy ->
                if (stepTimer == null) policy else TimedVisibilityPolicy(delegate = policy, timeSource = stepTimer.timeSource, record = stepTimer::addAiContext)
            }
            val aiStrategies = registries.aiStrategyRegistry.let { strategies ->
                if (stepTimer == null) strategies else TimedAiStrategyRegistry(strategies, stepTimer)
            }
            val handSort = HandSortPreferenceStore()
            val create = CreateRoomUseCase(store, membership)
            val addAi = AddAiPlayerUseCase(roomRepository, registries.aiStrategyRegistry)
            val createCue = registries.winCelebrationCueResolverRegistry
            val winHandoff = WinPresentationHandoff()
            val claims = RoundConclusionClaims()
            val postAction = registries.postActionExhaustiveDrawResolverRegistry
            val winDetails = registries.winSettlementDetailResolverRegistry
            val commands = ExtensionGameCommandExecutor(
                registry = registries.gameCommandRegistry,
                context = DefaultExtensionGameCommandContext(
                    componentRegistry = registries.componentRegistry,
                    gameRepository = gameRepository,
                    moduleRegistry = moduleRegistry,
                    handSortPreferenceStore = handSort,
                    postActionExhaustiveDrawResolverRegistry = postAction,
                    presentationPublisher = presentation,
                ),
            )
            val clock = MonotonicClockImpl()
            val timers = GameDecisionTimerManager(gameRepository, GameDecisionAuthorityResolver(), PlayerDecisionTimerFactory(clock), clock)
            val availability = GameDecisionAvailabilityService(busy, timers, NoOpVenueSynchronizer())
            val abort = AbortGameUseCase(
                store = store,
                presentation = presentation,
                winHandoff = winHandoff,
                effects = GameAbortEffects.NONE,
                moduleRegistry = moduleRegistry,
                diagnostics = GameFailureDiagnosticsReporter.NONE,
                failurePolicy = ExtensionFailurePolicy.Default,
            )
            val ruleDecisions = registries.ruleDecisionResolverRegistry
            val ruleDecisionWins = RuleDecisionWinPresentationStager(winHandoff, winDetails)
            val beginRuleDecision = BeginRuleDecisionUseCase(gameRepository, moduleRegistry, ruleDecisions, abort)
            val scheduleRoundConclusionStep = ScheduleRoundConclusionStepUseCase(gameRepository, moduleRegistry, ruleDecisions, abort, ExtensionFailurePolicy.Default)
            val router = GameActionRouter(
                drawTileUseCase = DrawTileUseCase(gameRepository, moduleRegistry, presentation, componentRegistry = registries.componentRegistry),
                discardTileUseCase = DiscardTileUseCase(gameRepository, moduleRegistry, handSort, postAction, presentation, componentRegistry = registries.componentRegistry),
                declareTsumoUseCase = DeclareTsumoUseCase(gameRepository, moduleRegistry, presentation, winHandoff, createCue, winDetails, componentRegistry = registries.componentRegistry),
                declareKanUseCase = DeclareKanUseCase(gameRepository, moduleRegistry, presentation, componentRegistry = registries.componentRegistry),
                respondToDiscardUseCase = RespondToDiscardUseCase(gameRepository, moduleRegistry, handSort, presentation, winHandoff, createCue, winDetails, postAction, componentRegistry = registries.componentRegistry),
                respondToRobbingUseCase = RespondToRobbingUseCase(gameRepository, moduleRegistry, presentation, winHandoff, createCue, winDetails, componentRegistry = registries.componentRegistry),
                declareAbortiveDrawUseCase = DeclareAbortiveDrawUseCase(gameRepository, moduleRegistry, presentation, ExhaustiveDrawSettlementPresentationService(presentation, moduleRegistry)),
                extensionCommandExecutor = commands,
                submitRuleDecisionUseCase = SubmitRuleDecisionUseCase(
                    gameRepository = gameRepository,
                    moduleRegistry = moduleRegistry,
                    resolverRegistry = ruleDecisions,
                    presentationPublisher = presentation,
                    winPresentationStager = ruleDecisionWins,
                    handSortPreferenceStore = handSort,
                ),
            )
            val getLegal = GetLegalActionsUseCase(gameRepository, moduleRegistry)
            val ai = AiTurnDriver(
                getLegalActionsUseCase = getLegal,
                aiStrategyRegistry = aiStrategies,
                visibilityPolicy = aiPolicy,
                moduleRegistry = moduleRegistry,
                decisionExecutor = decisionExecutor,
                commandResolver = AutomaticGameCommandResolver(moduleRegistry),
            )
            // 協調者以這個倉庫提交 AI 決策；量測時一併計算過期而沒有套用的決策。
            val decisionRepository = if (stepTimer == null) gameRepository else StaleCountingGameRepository(gameRepository, stepTimer)
            val coordinator = GameFlowCoordinator(
                gameplayAdmission = GameplayAdmission.ALWAYS,
                humanCommandObserver = HumanCommandObserver.NONE,
                gameActionRouter = router,
                gameRepository = decisionRepository,
                roundConclusionFollowUp = RoundConclusionFollowUp(
                    gameRepository = decisionRepository,
                    declareExhaustiveDrawUseCase = DeclareExhaustiveDrawUseCase(
                        gameRepository = gameRepository,
                        moduleRegistry = moduleRegistry,
                        abortGameHandler = abort,
                        failurePolicy = ExtensionFailurePolicy.Default,
                    ),
                    resolvePostReactionRoundOutcomeUseCase = ResolvePostReactionRoundOutcomeUseCase(
                        gameRepository = gameRepository,
                        moduleRegistry = moduleRegistry,
                        resolverRegistry = registries.postReactionRoundOutcomeResolverRegistry,
                        winSettlementDetailResolverRegistry = winDetails,
                        abortGameHandler = abort,
                        failurePolicy = ExtensionFailurePolicy.Default,
                    ),
                    beginRuleDecisionUseCase = beginRuleDecision,
                    scheduleRoundConclusionStepUseCase = scheduleRoundConclusionStep,
                    concludeRoundUseCase = ConcludeRoundUseCase(
                        gameRepository = gameRepository,
                        moduleRegistry = moduleRegistry,
                        resolution = registries.winRoundContinuationResolverRegistry,
                        ruleDecisionResolverRegistry = ruleDecisions,
                        abortGameHandler = abort,
                    ),
                    endContinuationPresentationWaitUseCase = EndContinuationPresentationWaitUseCase(gameRepository, timers),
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
                    componentRegistry = registries.componentRegistry,
                    resolverRegistry = ruleDecisions,
                    abortGameHandler = abort,
                    roundRandomnessSource = roundRandomnessSource,
                    absenceSettings = MatchAbsenceSettings.DISABLED,
                    failurePolicy = ExtensionFailurePolicy.Default,
                ),
                returnToRoomUseCase = ReturnToRoomUseCase(store, presentation, GameFailureDiagnosticsReporter.NONE, ExtensionFailurePolicy.Default),
                aiTurnDriver = ai,
                forcedAutoPlayDriver = ForcedAutoPlayDriver(
                    commandResolver = AutomaticGameCommandResolver(moduleRegistry),
                ),
                automaticDecisionDriver = null,
                decisionAvailabilityService = availability,
                presentationBusyGate = busy,
                abortGameUseCase = abort,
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
                ),
                beginRuleDecisionUseCase = beginRuleDecision,
                failurePolicy = ExtensionFailurePolicy.Default,
                claims = claims,
                returnToRoomHold = ReturnToRoomHold.NONE,
            )
            val start = StartGameUseCase(
                authoritativeStateStore = store,
                moduleRegistry = moduleRegistry,
                handSortPreferenceStore = handSort,
                presentationPublisher = presentation,
                componentRegistry = registries.componentRegistry,
                resolverRegistry = ruleDecisions,
                failurePolicy = ExtensionFailurePolicy.Default,
                roundRandomnessSource = roundRandomnessSource,
            )
            val venueId = Uuid.random()
            val host = Uuid.random()
            val config = GameConfig(ruleConfig = scenario.ruleConfig)
            check(create(venueId, host, config, hostAiStrategyKey = aiStrategyKey) is Outcome.Success)
            repeat(scenario.ruleConfig.maxPlayers - 1) { check(addAi(venueId, host, aiStrategyKey) is Outcome.Success) }
            val started = start(roomId = venueId, operatorId = host, matchSeed = matchSeed)
            check(started is Outcome.Success) { "Headless history runtime failed to start game: $started" }
            val id = started.value
            val game = checkNotNull(store.getGame(id))
            // 無頭對局由 step 驅動，不使用自動推進排程。
            val advances = AutomatedAdvanceManager(
                scope = CoroutineScope(SupervisorJob()),
                dispatcher = Dispatchers.Unconfined,
                advanceOnce = { _, _ -> null },
                failureReporter = { _, error -> throw error },
            )
            return HeadlessFlowHistoryRuntime(scenario, store, venueId, gameRepository, coordinator, advances, id, game.matchId)
        }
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
    override fun publishWinSettlement(gameId: Uuid, matchId: Uuid, openingGeneration: Long, roundSerial: Int, request: WinSettlementPresentationRequest) = Unit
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

/**
 * 計算過期 AI 決策的倉庫：[GameRepository.withExpectedGame] 回報過期時記到 [timer]，其餘直接交給 [delegate]。
 *
 * @property delegate 實際的倉庫。
 * @property timer 接收過期的 AI 決策。
 */
private class StaleCountingGameRepository(
    private val delegate: GameRepository,
    private val timer: HeadlessStepTimer,
) : GameRepository by delegate,
    VersionedGameReader {
    override suspend fun getGameVersioned(gameId: Uuid): VersionedGame = delegate.getGameVersioned(gameId)

    override suspend fun <T> withExpectedDecision(reading: GameReading, command: suspend () -> T): ExpectedGameResult<T> = delegate.withExpectedDecision(reading, command)

    @RawAuthoritativeWrite
    override suspend fun <T> withExpectedGame(gameId: Uuid, expectedGame: Game, command: suspend () -> T): ExpectedGameResult<T> = delegate.withExpectedGame(gameId, expectedGame, command).also { result ->
        if (result == ExpectedGameResult.Stale) timer.addStaleDecision()
    }
}
