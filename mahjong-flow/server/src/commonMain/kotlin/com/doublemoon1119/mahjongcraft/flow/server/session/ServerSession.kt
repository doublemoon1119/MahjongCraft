package com.doublemoon1119.mahjongcraft.flow.server.session

import com.doublemoon1119.mahjongcraft.flow.server.game.abort.AbortGameUseCase
import com.doublemoon1119.mahjongcraft.flow.server.game.action.GameActionCommandMapper
import com.doublemoon1119.mahjongcraft.flow.server.game.analysis.SpectatorHandAnalysisPolicy
import com.doublemoon1119.mahjongcraft.flow.server.game.automation.AiDecisionExecutor
import com.doublemoon1119.mahjongcraft.flow.server.game.automation.AiTurnDriver
import com.doublemoon1119.mahjongcraft.flow.server.game.automation.AutomaticDecisionDriver
import com.doublemoon1119.mahjongcraft.flow.server.game.automation.AutomaticGameCommandResolver
import com.doublemoon1119.mahjongcraft.flow.server.game.automation.ForcedAutoPlayDriver
import com.doublemoon1119.mahjongcraft.flow.server.game.automation.RuleDecisionAiDriver
import com.doublemoon1119.mahjongcraft.flow.server.game.automation.UpdatePlayerAutomaticControlsUseCase
import com.doublemoon1119.mahjongcraft.flow.server.game.command.AutomatedAdvanceManager
import com.doublemoon1119.mahjongcraft.flow.server.game.command.DefaultExtensionGameCommandContext
import com.doublemoon1119.mahjongcraft.flow.server.game.command.ExtensionGameCommandExecutor
import com.doublemoon1119.mahjongcraft.flow.server.game.command.GameActionRouter
import com.doublemoon1119.mahjongcraft.flow.server.game.command.GameDecisionTimeoutService
import com.doublemoon1119.mahjongcraft.flow.server.game.command.GameFlowCoordinator
import com.doublemoon1119.mahjongcraft.flow.server.game.conclusion.RoundConclusionClaims
import com.doublemoon1119.mahjongcraft.flow.server.game.decision.AutomaticDecisionEvaluator
import com.doublemoon1119.mahjongcraft.flow.server.game.decision.EndContinuationPresentationWaitUseCase
import com.doublemoon1119.mahjongcraft.flow.server.game.decision.GameDecisionAuthorityResolver
import com.doublemoon1119.mahjongcraft.flow.server.game.decision.GameDecisionAvailabilityService
import com.doublemoon1119.mahjongcraft.flow.server.game.decision.GameDecisionTimerManager
import com.doublemoon1119.mahjongcraft.flow.server.game.decision.GetLegalActionsUseCase
import com.doublemoon1119.mahjongcraft.flow.server.game.decision.GetPlayerDecisionOptionsUseCase
import com.doublemoon1119.mahjongcraft.flow.server.game.decision.PlayerActionContextResolver
import com.doublemoon1119.mahjongcraft.flow.server.game.decision.PlayerDecisionTimerFactory
import com.doublemoon1119.mahjongcraft.flow.server.game.declaration.DeclareKanUseCase
import com.doublemoon1119.mahjongcraft.flow.server.game.declaration.DeclareTsumoUseCase
import com.doublemoon1119.mahjongcraft.flow.server.game.history.HistoryTilePresentationResolverImpl
import com.doublemoon1119.mahjongcraft.flow.server.game.policy.GameVisibilityPolicyImpl
import com.doublemoon1119.mahjongcraft.flow.server.game.policy.HandReadinessVisibilityPolicy
import com.doublemoon1119.mahjongcraft.flow.server.game.preference.HandSortPreferenceStore
import com.doublemoon1119.mahjongcraft.flow.server.game.preference.SetHandSortPreferenceUseCase
import com.doublemoon1119.mahjongcraft.flow.server.game.presence.OfflineMatchPause
import com.doublemoon1119.mahjongcraft.flow.server.game.presence.OfflinePauseExpiryService
import com.doublemoon1119.mahjongcraft.flow.server.game.presentation.ExhaustiveDrawSettlementPresentationService
import com.doublemoon1119.mahjongcraft.flow.server.game.presentation.RuleDecisionWinPresentationStager
import com.doublemoon1119.mahjongcraft.flow.server.game.presentation.WinPresentationHandoff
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
import com.doublemoon1119.mahjongcraft.flow.server.game.start.ReturnToRoomUseCase
import com.doublemoon1119.mahjongcraft.flow.server.game.start.StartGameUseCase
import com.doublemoon1119.mahjongcraft.flow.server.game.turn.DeclareAndDiscardUseCase
import com.doublemoon1119.mahjongcraft.flow.server.game.turn.DiscardTileUseCase
import com.doublemoon1119.mahjongcraft.flow.server.game.turn.DrawTileUseCase
import com.doublemoon1119.mahjongcraft.flow.server.membership.repository.PlayerMembershipRepositoryImpl
import com.doublemoon1119.mahjongcraft.flow.server.observer.DefaultObserverViewProjector
import com.doublemoon1119.mahjongcraft.flow.server.observer.ObserverDecisionProjector
import com.doublemoon1119.mahjongcraft.flow.server.observer.ObserverResultDelivery
import com.doublemoon1119.mahjongcraft.flow.server.observer.ObserverViewReplicator
import com.doublemoon1119.mahjongcraft.flow.server.room.RoomAiStrategies
import com.doublemoon1119.mahjongcraft.flow.server.room.repository.RoomRepositoryImpl
import com.doublemoon1119.mahjongcraft.flow.server.room.usecase.AddAiPlayerUseCase
import com.doublemoon1119.mahjongcraft.flow.server.room.usecase.AllowRoomParticipantUseCase
import com.doublemoon1119.mahjongcraft.flow.server.room.usecase.ChangeAiStrategyUseCase
import com.doublemoon1119.mahjongcraft.flow.server.room.usecase.CreateRoomUseCase
import com.doublemoon1119.mahjongcraft.flow.server.room.usecase.JoinExternalRoomParticipantUseCase
import com.doublemoon1119.mahjongcraft.flow.server.room.usecase.JoinRoomUseCase
import com.doublemoon1119.mahjongcraft.flow.server.room.usecase.KickPlayerUseCase
import com.doublemoon1119.mahjongcraft.flow.server.room.usecase.LeaveRoomUseCase
import com.doublemoon1119.mahjongcraft.flow.server.room.usecase.ToggleReadyUseCase
import com.doublemoon1119.mahjongcraft.flow.server.room.usecase.UpdateConfigUseCase
import com.doublemoon1119.mahjongcraft.flow.server.state.AuthoritativeStateStore

/**
 * 一個世界 session 的 flow server 服務。
 *
 * - 每個服務在第一次被取用時才建立（執行緒安全），之後整個 session 共用同一個實例。建構這個物件本身不建立任何服務，
 *   也不啟動任何工作。
 * - 有平台實作的依賴都明確傳入：來自這個 session 的其他服務，或來自 [ports]。AI 決策執行器的時間來源與儲存的牌譜時鐘
 *   沿用它們內建的預設值。
 * - 平台實作的介面與凍結的登記表由 [ports] 在需要時提供。平台的實作可以依賴這裡的服務，只要不在自己建立時反過來
 *   取用正在建立中的服務。
 * - 同一個 session 的權威狀態、成員資格、讀入存檔與清除只經由 [authority] 進行。
 *
 * @property ports 平台提供的介面與登記表。
 */
class ServerSession(
    private val ports: ServerSessionPorts,
) {
    val aiTurnDriver: AiTurnDriver by lazy {
        AiTurnDriver(
            getLegalActionsUseCase = getLegalActionsUseCase,
            aiStrategyRegistry = ports.mahjongAiStrategyRegistry,
            visibilityPolicy = gameVisibilityPolicy,
            moduleRegistry = ports.mahjongModuleRegistry,
            decisionExecutor = aiDecisionExecutor,
            commandResolver = automaticGameCommandResolver,
            actionContextResolver = playerActionContextResolver,
        )
    }

    val automaticDecisionDriver: AutomaticDecisionDriver by lazy {
        AutomaticDecisionDriver(
            evaluator = automaticDecisionEvaluator,
            commandMapper = gameActionCommandMapper,
            actionContextResolver = playerActionContextResolver,
        )
    }

    val automaticGameCommandResolver: AutomaticGameCommandResolver by lazy {
        AutomaticGameCommandResolver(
            moduleRegistry = ports.mahjongModuleRegistry,
            actionContextResolver = playerActionContextResolver,
        )
    }

    val abortGameUseCase: AbortGameUseCase by lazy {
        AbortGameUseCase(
            store = authoritativeStateStore,
            presentation = ports.gamePresentationPublisher,
            winHandoff = winPresentationHandoff,
            effects = ports.gameAbortEffects,
            moduleRegistry = ports.mahjongModuleRegistry,
            diagnostics = ports.gameFailureDiagnosticsReporter,
            failurePolicy = ports.extensionFailurePolicy,
        )
    }

    val extensionGameCommandContext: DefaultExtensionGameCommandContext by lazy {
        DefaultExtensionGameCommandContext(
            gameRepository = gameRepository,
            moduleRegistry = ports.mahjongModuleRegistry,
            handSortPreferenceStore = handSortPreferenceStore,
            postActionExhaustiveDrawResolverRegistry = ports.postActionExhaustiveDrawResolverRegistry,
            presentationPublisher = ports.gamePresentationPublisher,
            componentRegistry = ports.componentRegistry,
        )
    }

    val extensionGameCommandExecutor: ExtensionGameCommandExecutor by lazy {
        ExtensionGameCommandExecutor(
            registry = ports.extensionGameCommandExecutorRegistry,
            context = extensionGameCommandContext,
        )
    }

    val forcedAutoPlayDriver: ForcedAutoPlayDriver by lazy {
        ForcedAutoPlayDriver(
            commandResolver = automaticGameCommandResolver,
        )
    }

    val gameActionCommandMapper: GameActionCommandMapper by lazy {
        GameActionCommandMapper(
            extensionRegistry = ports.extensionGameActionCommandFactoryRegistry,
        )
    }

    val gameActionRouter: GameActionRouter by lazy {
        GameActionRouter(
            drawTileUseCase = drawTileUseCase,
            discardTileUseCase = discardTileUseCase,
            declareTsumoUseCase = declareTsumoUseCase,
            declareKanUseCase = declareKanUseCase,
            respondToDiscardUseCase = respondToDiscardUseCase,
            respondToRobbingUseCase = respondToRobbingUseCase,
            declareAbortiveDrawUseCase = declareAbortiveDrawUseCase,
            extensionCommandExecutor = extensionGameCommandExecutor,
            submitRuleDecisionUseCase = submitRuleDecisionUseCase,
        )
    }

    val gameFlowCoordinator: GameFlowCoordinator by lazy {
        GameFlowCoordinator(
            gameActionRouter = gameActionRouter,
            gameRepository = gameRepository,
            roundConclusionFollowUp = roundConclusionFollowUp,
            advanceRoundUseCase = advanceRoundUseCase,
            returnToRoomUseCase = returnToRoomUseCase,
            aiTurnDriver = aiTurnDriver,
            forcedAutoPlayDriver = forcedAutoPlayDriver,
            automaticDecisionDriver = automaticDecisionDriver,
            decisionAvailabilityService = gameDecisionAvailabilityService,
            presentationBusyGate = ports.gamePresentationBusyGate,
            abortGameUseCase = abortGameUseCase,
            automaticCommandResolver = automaticGameCommandResolver,
            failurePolicy = ports.extensionFailurePolicy,
            diagnostics = ports.gameFailureDiagnosticsReporter,
            ruleDecisionAiDriver = ruleDecisionAiDriver,
            advanceAutomaticRuleDecisionUseCase = advanceAutomaticRuleDecisionUseCase,
            beginRuleDecisionUseCase = beginRuleDecisionUseCase,
            claims = roundConclusionClaims,
            returnToRoomHold = ports.returnToRoomHold,
            gameplayAdmission = ports.gameplayAdmission,
            humanCommandObserver = ports.humanCommandObserver,
        )
    }

    val ruleDecisionAiDriver: RuleDecisionAiDriver by lazy {
        RuleDecisionAiDriver(
            moduleRegistry = ports.mahjongModuleRegistry,
            resolverRegistry = ports.ruleDecisionResolverRegistry,
            aiStrategyRegistry = ports.mahjongAiStrategyRegistry,
            visibilityPolicy = gameVisibilityPolicy,
            decisionExecutor = aiDecisionExecutor,
        )
    }

    val roundConclusionFollowUp: RoundConclusionFollowUp by lazy {
        RoundConclusionFollowUp(
            gameRepository = gameRepository,
            declareExhaustiveDrawUseCase = declareExhaustiveDrawUseCase,
            resolvePostReactionRoundOutcomeUseCase = resolvePostReactionRoundOutcomeUseCase,
            beginRuleDecisionUseCase = beginRuleDecisionUseCase,
            scheduleRoundConclusionStepUseCase = scheduleRoundConclusionStepUseCase,
            concludeRoundUseCase = concludeRoundUseCase,
            endContinuationPresentationWaitUseCase = endContinuationPresentationWaitUseCase,
            exhaustiveDrawSettlementPresentationService = exhaustiveDrawSettlementPresentationService,
            winPresentationHandoff = winPresentationHandoff,
            presentationPublisher = ports.gamePresentationPublisher,
            diagnostics = ports.gameFailureDiagnosticsReporter,
            failurePolicy = ports.extensionFailurePolicy,
        )
    }

    val gameVisibilityPolicy: GameVisibilityPolicyImpl by lazy {
        GameVisibilityPolicyImpl(
            moduleRegistry = ports.mahjongModuleRegistry,
            componentRegistry = ports.componentRegistry,
        )
    }

    val handReadinessVisibilityPolicy: HandReadinessVisibilityPolicy by lazy {
        HandReadinessVisibilityPolicy(
            moduleRegistry = ports.mahjongModuleRegistry,
            visibilityPolicy = gameVisibilityPolicy,
        )
    }

    /** 向看得到各家手牌的旁觀者提供各家聽的牌與會放銃的牌。 */
    private val spectatorHandAnalysisPolicy: SpectatorHandAnalysisPolicy by lazy {
        SpectatorHandAnalysisPolicy(
            moduleRegistry = ports.mahjongModuleRegistry,
            visibilityPolicy = gameVisibilityPolicy,
            componentRegistry = ports.componentRegistry,
        )
    }

    val gameRepository: GameRepositoryImpl by lazy {
        GameRepositoryImpl(
            store = authoritativeStateStore,
            componentValidator = ports.authoritativeComponentValidator,
        )
    }

    val declareAndDiscardUseCase: DeclareAndDiscardUseCase by lazy {
        DeclareAndDiscardUseCase(
            gameRepository = gameRepository,
            moduleRegistry = ports.mahjongModuleRegistry,
            handSortPreferenceStore = handSortPreferenceStore,
            postActionExhaustiveDrawResolverRegistry = ports.postActionExhaustiveDrawResolverRegistry,
            presentationPublisher = ports.gamePresentationPublisher,
            componentRegistry = ports.componentRegistry,
        )
    }

    val automaticDecisionEvaluator: AutomaticDecisionEvaluator by lazy {
        AutomaticDecisionEvaluator(
            moduleRegistry = ports.mahjongModuleRegistry,
            visibilityPolicy = gameVisibilityPolicy,
            actionContextResolver = playerActionContextResolver,
        )
    }

    val exhaustiveDrawSettlementPresentationService: ExhaustiveDrawSettlementPresentationService by lazy {
        ExhaustiveDrawSettlementPresentationService(
            presentationPublisher = ports.gamePresentationPublisher,
            moduleRegistry = ports.mahjongModuleRegistry,
        )
    }

    val gameDecisionAuthorityResolver: GameDecisionAuthorityResolver by lazy {
        GameDecisionAuthorityResolver(
            actionContextResolver = playerActionContextResolver,
            automaticDecisionEvaluator = automaticDecisionEvaluator,
        )
    }

    val gameDecisionAvailabilityService: GameDecisionAvailabilityService by lazy {
        GameDecisionAvailabilityService(
            busyGate = ports.gamePresentationBusyGate,
            timerManager = gameDecisionTimerManager,
            synchronizer = ports.observerVenueSynchronizer,
            offlinePause = offlineMatchPause,
            timerHold = ports.decisionTimerHold,
        )
    }

    val gameDecisionTimeoutService: GameDecisionTimeoutService by lazy {
        GameDecisionTimeoutService(
            timerManager = gameDecisionTimerManager,
            advanceManager = automatedAdvanceManager,
            busyGate = ports.gamePresentationBusyGate,
            offlinePause = offlineMatchPause,
            gameplayAdmission = ports.gameplayAdmission,
            timerHold = ports.decisionTimerHold,
            timeoutHold = ports.decisionTimeoutHold,
        )
    }

    val gameDecisionTimerManager: GameDecisionTimerManager by lazy {
        GameDecisionTimerManager(
            gameRepository = gameRepository,
            authorityResolver = gameDecisionAuthorityResolver,
            timerFactory = playerDecisionTimerFactory,
            clock = ports.monotonicClock,
        )
    }

    val handSortPreferenceStore: HandSortPreferenceStore by lazy {
        HandSortPreferenceStore()
    }

    val offlineMatchPause: OfflineMatchPause by lazy {
        OfflineMatchPause(
            gameRepository = gameRepository,
            presence = ports.playerPresence,
            clock = ports.monotonicClock,
        )
    }

    val offlinePauseExpiryService: OfflinePauseExpiryService by lazy {
        OfflinePauseExpiryService(
            gameRepository = gameRepository,
            settings = ports.matchAbsenceSettings,
            offlinePause = offlineMatchPause,
            admission = ports.gameplayAdmission,
            abortGame = abortGameUseCase,
        )
    }

    val playerActionContextResolver: PlayerActionContextResolver by lazy {
        PlayerActionContextResolver()
    }

    val playerDecisionTimerFactory: PlayerDecisionTimerFactory by lazy {
        PlayerDecisionTimerFactory(
            clock = ports.monotonicClock,
        )
    }

    val winPresentationHandoff: WinPresentationHandoff by lazy {
        WinPresentationHandoff()
    }

    val roundConclusionClaims: RoundConclusionClaims by lazy {
        RoundConclusionClaims()
    }

    val ruleDecisionWinPresentationStager: RuleDecisionWinPresentationStager by lazy {
        RuleDecisionWinPresentationStager(
            handoff = winPresentationHandoff,
            detailResolverRegistry = ports.winSettlementDetailResolverRegistry,
        )
    }

    val advanceAutomaticRuleDecisionUseCase: AdvanceAutomaticRuleDecisionUseCase by lazy {
        AdvanceAutomaticRuleDecisionUseCase(
            gameRepository = gameRepository,
            moduleRegistry = ports.mahjongModuleRegistry,
            resolverRegistry = ports.ruleDecisionResolverRegistry,
            presentationPublisher = ports.gamePresentationPublisher,
            winPresentationStager = ruleDecisionWinPresentationStager,
            handSortPreferenceStore = handSortPreferenceStore,
        )
    }

    val advanceRoundUseCase: AdvanceRoundUseCase by lazy {
        AdvanceRoundUseCase(
            gameRepository = gameRepository,
            moduleRegistry = ports.mahjongModuleRegistry,
            handSortPreferenceStore = handSortPreferenceStore,
            presentationPublisher = ports.gamePresentationPublisher,
            componentRegistry = ports.componentRegistry,
            resolverRegistry = ports.ruleDecisionResolverRegistry,
            abortGameHandler = abortGameUseCase,
            failurePolicy = ports.extensionFailurePolicy,
            roundRandomnessSource = ports.roundRandomnessSource,
            absenceSettings = ports.matchAbsenceSettings,
        )
    }

    val scheduleRoundConclusionStepUseCase: ScheduleRoundConclusionStepUseCase by lazy {
        ScheduleRoundConclusionStepUseCase(
            gameRepository = gameRepository,
            moduleRegistry = ports.mahjongModuleRegistry,
            resolverRegistry = ports.ruleDecisionResolverRegistry,
            abortGameHandler = abortGameUseCase,
            failurePolicy = ports.extensionFailurePolicy,
        )
    }

    val beginRuleDecisionUseCase: BeginRuleDecisionUseCase by lazy {
        BeginRuleDecisionUseCase(
            gameRepository = gameRepository,
            moduleRegistry = ports.mahjongModuleRegistry,
            resolverRegistry = ports.ruleDecisionResolverRegistry,
            abortGameHandler = abortGameUseCase,
        )
    }

    val declareAbortiveDrawUseCase: DeclareAbortiveDrawUseCase by lazy {
        DeclareAbortiveDrawUseCase(
            gameRepository = gameRepository,
            moduleRegistry = ports.mahjongModuleRegistry,
            presentationPublisher = ports.gamePresentationPublisher,
            drawPresentation = exhaustiveDrawSettlementPresentationService,
        )
    }

    val declareExhaustiveDrawUseCase: DeclareExhaustiveDrawUseCase by lazy {
        DeclareExhaustiveDrawUseCase(
            gameRepository = gameRepository,
            moduleRegistry = ports.mahjongModuleRegistry,
            abortGameHandler = abortGameUseCase,
            failurePolicy = ports.extensionFailurePolicy,
        )
    }

    val declareKanUseCase: DeclareKanUseCase by lazy {
        DeclareKanUseCase(
            gameRepository = gameRepository,
            moduleRegistry = ports.mahjongModuleRegistry,
            presentationPublisher = ports.gamePresentationPublisher,
            componentRegistry = ports.componentRegistry,
        )
    }

    val declareTsumoUseCase: DeclareTsumoUseCase by lazy {
        DeclareTsumoUseCase(
            gameRepository = gameRepository,
            moduleRegistry = ports.mahjongModuleRegistry,
            presentationPublisher = ports.gamePresentationPublisher,
            winPresentationHandoff = winPresentationHandoff,
            winCelebrationCueResolverRegistry = ports.winCelebrationCueResolverRegistry,
            winSettlementDetailResolverRegistry = ports.winSettlementDetailResolverRegistry,
            componentRegistry = ports.componentRegistry,
        )
    }

    val discardTileUseCase: DiscardTileUseCase by lazy {
        DiscardTileUseCase(
            gameRepository = gameRepository,
            moduleRegistry = ports.mahjongModuleRegistry,
            handSortPreferenceStore = handSortPreferenceStore,
            postActionExhaustiveDrawResolverRegistry = ports.postActionExhaustiveDrawResolverRegistry,
            presentationPublisher = ports.gamePresentationPublisher,
            componentRegistry = ports.componentRegistry,
        )
    }

    val drawTileUseCase: DrawTileUseCase by lazy {
        DrawTileUseCase(
            gameRepository = gameRepository,
            moduleRegistry = ports.mahjongModuleRegistry,
            ruleDecisionResolverRegistry = ports.ruleDecisionResolverRegistry,
            presentationPublisher = ports.gamePresentationPublisher,
            componentRegistry = ports.componentRegistry,
        )
    }

    val getLegalActionsUseCase: GetLegalActionsUseCase by lazy {
        GetLegalActionsUseCase(
            gameRepository = gameRepository,
            moduleRegistry = ports.mahjongModuleRegistry,
            actionContextResolver = playerActionContextResolver,
        )
    }

    val getPlayerDecisionOptionsUseCase: GetPlayerDecisionOptionsUseCase by lazy {
        GetPlayerDecisionOptionsUseCase(
            gameRepository = gameRepository,
            automaticDecisionEvaluator = automaticDecisionEvaluator,
        )
    }

    val resolvePostReactionRoundOutcomeUseCase: ResolvePostReactionRoundOutcomeUseCase by lazy {
        ResolvePostReactionRoundOutcomeUseCase(
            gameRepository = gameRepository,
            moduleRegistry = ports.mahjongModuleRegistry,
            resolverRegistry = ports.postReactionRoundOutcomeResolverRegistry,
            winSettlementDetailResolverRegistry = ports.winSettlementDetailResolverRegistry,
            abortGameHandler = abortGameUseCase,
            failurePolicy = ports.extensionFailurePolicy,
        )
    }

    val concludeRoundUseCase: ConcludeRoundUseCase by lazy {
        ConcludeRoundUseCase(
            gameRepository = gameRepository,
            moduleRegistry = ports.mahjongModuleRegistry,
            resolution = ports.winRoundContinuationResolution,
            ruleDecisionResolverRegistry = ports.ruleDecisionResolverRegistry,
            handSortPreferenceStore = handSortPreferenceStore,
            componentRegistry = ports.componentRegistry,
            abortGameHandler = abortGameUseCase,
        )
    }

    val endContinuationPresentationWaitUseCase: EndContinuationPresentationWaitUseCase by lazy {
        EndContinuationPresentationWaitUseCase(
            gameRepository = gameRepository,
            timerManager = gameDecisionTimerManager,
            presentationPublisher = ports.gamePresentationPublisher,
        )
    }

    val respondToDiscardUseCase: RespondToDiscardUseCase by lazy {
        RespondToDiscardUseCase(
            gameRepository = gameRepository,
            moduleRegistry = ports.mahjongModuleRegistry,
            handSortPreferenceStore = handSortPreferenceStore,
            presentationPublisher = ports.gamePresentationPublisher,
            winPresentationHandoff = winPresentationHandoff,
            winCelebrationCueResolverRegistry = ports.winCelebrationCueResolverRegistry,
            winSettlementDetailResolverRegistry = ports.winSettlementDetailResolverRegistry,
            postActionExhaustiveDrawResolverRegistry = ports.postActionExhaustiveDrawResolverRegistry,
            componentRegistry = ports.componentRegistry,
        )
    }

    val respondToRobbingUseCase: RespondToRobbingUseCase by lazy {
        RespondToRobbingUseCase(
            gameRepository = gameRepository,
            moduleRegistry = ports.mahjongModuleRegistry,
            presentationPublisher = ports.gamePresentationPublisher,
            winPresentationHandoff = winPresentationHandoff,
            winCelebrationCueResolverRegistry = ports.winCelebrationCueResolverRegistry,
            winSettlementDetailResolverRegistry = ports.winSettlementDetailResolverRegistry,
            componentRegistry = ports.componentRegistry,
        )
    }

    val returnToRoomUseCase: ReturnToRoomUseCase by lazy {
        ReturnToRoomUseCase(
            authoritativeStateStore = authoritativeStateStore,
            presentationPublisher = ports.gamePresentationPublisher,
            diagnostics = ports.gameFailureDiagnosticsReporter,
            failurePolicy = ports.extensionFailurePolicy,
        )
    }

    val setHandSortPreferenceUseCase: SetHandSortPreferenceUseCase by lazy {
        SetHandSortPreferenceUseCase(
            gameRepository = gameRepository,
            moduleRegistry = ports.mahjongModuleRegistry,
            preferenceStore = handSortPreferenceStore,
            presentationPublisher = ports.gamePresentationPublisher,
            store = authoritativeStateStore,
            memberships = playerMembershipRepository,
        )
    }

    val startGameUseCase: StartGameUseCase by lazy {
        StartGameUseCase(
            authoritativeStateStore = authoritativeStateStore,
            moduleRegistry = ports.mahjongModuleRegistry,
            handSortPreferenceStore = handSortPreferenceStore,
            presentationPublisher = ports.gamePresentationPublisher,
            componentRegistry = ports.componentRegistry,
            resolverRegistry = ports.ruleDecisionResolverRegistry,
            failurePolicy = ports.extensionFailurePolicy,
            roundRandomnessSource = ports.roundRandomnessSource,
        )
    }

    val submitRuleDecisionUseCase: SubmitRuleDecisionUseCase by lazy {
        SubmitRuleDecisionUseCase(
            gameRepository = gameRepository,
            moduleRegistry = ports.mahjongModuleRegistry,
            resolverRegistry = ports.ruleDecisionResolverRegistry,
            presentationPublisher = ports.gamePresentationPublisher,
            winPresentationStager = ruleDecisionWinPresentationStager,
            handSortPreferenceStore = handSortPreferenceStore,
        )
    }

    val updatePlayerAutomaticControlsUseCase: UpdatePlayerAutomaticControlsUseCase by lazy {
        UpdatePlayerAutomaticControlsUseCase(
            gameRepository = gameRepository,
            moduleRegistry = ports.mahjongModuleRegistry,
        )
    }

    val playerMembershipRepository: PlayerMembershipRepositoryImpl by lazy {
        PlayerMembershipRepositoryImpl()
    }

    val observerViewProjector: DefaultObserverViewProjector by lazy {
        DefaultObserverViewProjector(
            visibilityPolicy = gameVisibilityPolicy,
            handReadinessVisibilityPolicy = handReadinessVisibilityPolicy,
            spectatorHandAnalysisPolicy = spectatorHandAnalysisPolicy,
            moduleRegistry = ports.mahjongModuleRegistry,
            failurePolicy = ports.extensionFailurePolicy,
            failureListener = ports.observerViewProjectionFailureListener,
        )
    }

    val observerViewReplicator: ObserverViewReplicator by lazy {
        ObserverViewReplicator(
            store = authoritativeStateStore,
            projector = observerViewProjector,
            decisionProjector = observerDecisionProjector,
            timerSource = gameDecisionTimerManager,
            clock = ports.monotonicClock,
            audience = ports.observerAudienceSource,
            sender = ports.observerViewSender,
        )
    }

    val observerResultDelivery: ObserverResultDelivery by lazy {
        ObserverResultDelivery(
            store = authoritativeStateStore,
            audience = ports.observerAudienceSource,
            sender = ports.observerResultSender,
            invalidations = observerViewReplicator,
            listener = ports.observerResultDeliveryListener,
            failurePolicy = ports.extensionFailurePolicy,
        )
    }

    val observerDecisionProjector: ObserverDecisionProjector by lazy {
        ObserverDecisionProjector(
            authorityResolver = gameDecisionAuthorityResolver,
            promptProjector = ports.observerDecisionPromptProjector,
            failurePolicy = ports.extensionFailurePolicy,
            failureListener = ports.observerViewProjectionFailureListener,
        )
    }

    val roomRepository: RoomRepositoryImpl by lazy {
        RoomRepositoryImpl(
            store = authoritativeStateStore,
        )
    }

    private val roomAiStrategies: RoomAiStrategies by lazy {
        RoomAiStrategies(
            registry = ports.mahjongAiStrategyRegistry,
            moduleRegistry = ports.mahjongModuleRegistry,
        )
    }

    val joinExternalRoomParticipantUseCase: JoinExternalRoomParticipantUseCase by lazy {
        JoinExternalRoomParticipantUseCase(
            store = authoritativeStateStore,
            aiStrategies = roomAiStrategies,
            rosterPolicy = ports.roomRosterChangePolicy,
        )
    }

    val allowRoomParticipantUseCase: AllowRoomParticipantUseCase by lazy {
        AllowRoomParticipantUseCase(
            rooms = roomRepository,
        )
    }

    val addAiPlayerUseCase: AddAiPlayerUseCase by lazy {
        AddAiPlayerUseCase(
            roomRepository = roomRepository,
            aiStrategies = roomAiStrategies,
            rosterPolicy = ports.roomRosterChangePolicy,
        )
    }

    val changeAiStrategyUseCase: ChangeAiStrategyUseCase by lazy {
        ChangeAiStrategyUseCase(
            roomRepository = roomRepository,
            aiStrategies = roomAiStrategies,
        )
    }

    val createRoomUseCase: CreateRoomUseCase by lazy {
        CreateRoomUseCase(
            authoritativeStateStore = authoritativeStateStore,
            membershipRepository = playerMembershipRepository,
            aiStrategies = roomAiStrategies,
        )
    }

    val joinRoomUseCase: JoinRoomUseCase by lazy {
        JoinRoomUseCase(
            roomRepository = roomRepository,
            membershipRepository = playerMembershipRepository,
            rosterPolicy = ports.roomRosterChangePolicy,
        )
    }

    val kickPlayerUseCase: KickPlayerUseCase by lazy {
        KickPlayerUseCase(
            roomRepository = roomRepository,
            membershipRepository = playerMembershipRepository,
            rosterPolicy = ports.roomRosterChangePolicy,
        )
    }

    val leaveRoomUseCase: LeaveRoomUseCase by lazy {
        LeaveRoomUseCase(
            roomRepository = roomRepository,
            membershipRepository = playerMembershipRepository,
        )
    }

    val toggleReadyUseCase: ToggleReadyUseCase by lazy {
        ToggleReadyUseCase(
            roomRepository = roomRepository,
        )
    }

    val updateConfigUseCase: UpdateConfigUseCase by lazy {
        UpdateConfigUseCase(
            roomRepository = roomRepository,
            aiStrategies = roomAiStrategies,
            rosterPolicy = ports.roomRosterChangePolicy,
        )
    }

    val historyTilePresentationResolver: HistoryTilePresentationResolverImpl by lazy {
        HistoryTilePresentationResolverImpl(
            moduleRegistry = ports.mahjongModuleRegistry,
            componentRegistry = ports.componentRegistry,
        )
    }

    val aiDecisionExecutor: AiDecisionExecutor by lazy {
        AiDecisionExecutor(
            dispatcher = ports.coroutineDispatchers.aiDecision,
            capacity = ports.coroutineDispatchers.aiDecisionParallelism * AiDecisionExecutor.CAPACITY_PER_THREAD,
            reporter = ports.aiDecisionReporter,
            failurePolicy = ports.extensionFailurePolicy,
            observer = ports.aiDecisionObserver,
            timeouts = ports.aiDecisionTimeouts,
        )
    }

    val automatedAdvanceManager: AutomatedAdvanceManager by lazy {
        AutomatedAdvanceManager.forCoordinator(
            scope = ports.applicationScope,
            dispatcher = ports.coroutineDispatchers.main,
            coordinator = gameFlowCoordinator,
            followUp = ports.automatedAdvanceFollowUp,
            failureReporter = ports.automatedAdvanceFailureReporter,
        )
    }

    val authoritativeStateStore: AuthoritativeStateStore by lazy {
        AuthoritativeStateStore(
            tilePresentationResolver = historyTilePresentationResolver,
            failureReporter = ports.authoritativeStateFailureReporter,
            failurePolicy = ports.extensionFailurePolicy,
            enforcesVenueWriteProofs = true,
            startsInitializing = true,
        )
    }

    /** 這個 session 的權威狀態與成員資格；讀入存檔、清除與釋放成員資格都經由它，所用的零件都屬於這個 session。 */
    val authority: ServerSessionAuthority by lazy {
        ServerSessionAuthority(
            store = authoritativeStateStore,
            memberships = playerMembershipRepository,
            games = gameRepository,
            rooms = roomRepository,
            decisionTimerManager = gameDecisionTimerManager,
            decisionAvailabilityService = gameDecisionAvailabilityService,
            offlineMatchPause = offlineMatchPause,
            aiStrategies = roomAiStrategies,
        )
    }
}
