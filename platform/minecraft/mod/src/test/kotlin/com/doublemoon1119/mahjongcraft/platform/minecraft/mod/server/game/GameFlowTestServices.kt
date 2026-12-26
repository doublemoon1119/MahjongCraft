package com.doublemoon1119.mahjongcraft.platform.minecraft.mod.server.game

import com.doublemoon1119.mahjongcraft.ai.ExtensionGameActionAiRegistry
import com.doublemoon1119.mahjongcraft.ai.MahjongAiStrategyRegistryImpl
import com.doublemoon1119.mahjongcraft.ai.RandomAiStrategy
import com.doublemoon1119.mahjongcraft.ai.RegisteredAiStrategyServices
import com.doublemoon1119.mahjongcraft.ai.RuleDecisionAiRegistry
import com.doublemoon1119.mahjongcraft.ai.expectation.OpponentModelRegistry
import com.doublemoon1119.mahjongcraft.ai.registerBuiltInAiStrategies
import com.doublemoon1119.mahjongcraft.flow.common.error.platform.ExtensionFailurePolicy
import com.doublemoon1119.mahjongcraft.flow.common.game.model.GameCommand
import com.doublemoon1119.mahjongcraft.flow.common.game.model.GameError
import com.doublemoon1119.mahjongcraft.flow.common.game.service.GamePresentationBusyGate
import com.doublemoon1119.mahjongcraft.flow.common.result.Outcome
import com.doublemoon1119.mahjongcraft.flow.common.time.MonotonicClock
import com.doublemoon1119.mahjongcraft.flow.server.game.abort.AbortGameUseCase
import com.doublemoon1119.mahjongcraft.flow.server.game.abort.GameAbortEffects
import com.doublemoon1119.mahjongcraft.flow.server.game.abort.GameAbortHandler
import com.doublemoon1119.mahjongcraft.flow.server.game.automation.AiDecisionExecutor
import com.doublemoon1119.mahjongcraft.flow.server.game.automation.AiTurnDriver
import com.doublemoon1119.mahjongcraft.flow.server.game.automation.AutomaticGameCommandResolver
import com.doublemoon1119.mahjongcraft.flow.server.game.automation.ForcedAutoPlayDriver
import com.doublemoon1119.mahjongcraft.flow.server.game.cleanup.GameFailureDiagnosticsReporter
import com.doublemoon1119.mahjongcraft.flow.server.game.command.DefaultExtensionGameCommandContext
import com.doublemoon1119.mahjongcraft.flow.server.game.command.ExtensionGameCommandExecutor
import com.doublemoon1119.mahjongcraft.flow.server.game.command.ExtensionGameCommandExecutorRegistry
import com.doublemoon1119.mahjongcraft.flow.server.game.command.GameActionRouter
import com.doublemoon1119.mahjongcraft.flow.server.game.command.GameFlowCoordinator
import com.doublemoon1119.mahjongcraft.flow.server.game.command.HumanCommandObserver
import com.doublemoon1119.mahjongcraft.flow.server.game.conclusion.RoundConclusionClaims
import com.doublemoon1119.mahjongcraft.flow.server.game.decision.EndContinuationPresentationWaitUseCase
import com.doublemoon1119.mahjongcraft.flow.server.game.decision.GameDecisionAuthorityResolver
import com.doublemoon1119.mahjongcraft.flow.server.game.decision.GameDecisionAvailabilityService
import com.doublemoon1119.mahjongcraft.flow.server.game.decision.GameDecisionTimerManager
import com.doublemoon1119.mahjongcraft.flow.server.game.decision.GetLegalActionsUseCase
import com.doublemoon1119.mahjongcraft.flow.server.game.decision.PlayerDecisionTimerFactory
import com.doublemoon1119.mahjongcraft.flow.server.game.declaration.DeclareKanUseCase
import com.doublemoon1119.mahjongcraft.flow.server.game.declaration.DeclareTsumoUseCase
import com.doublemoon1119.mahjongcraft.flow.server.game.policy.GameVisibilityPolicyImpl
import com.doublemoon1119.mahjongcraft.flow.server.game.preference.HandSortPreferenceStore
import com.doublemoon1119.mahjongcraft.flow.server.game.presence.MatchAbsenceSettings
import com.doublemoon1119.mahjongcraft.flow.server.game.presence.OfflineMatchPause
import com.doublemoon1119.mahjongcraft.flow.server.game.presence.PlayerPresence
import com.doublemoon1119.mahjongcraft.flow.server.game.presentation.ExhaustiveDrawSettlementPresentationService
import com.doublemoon1119.mahjongcraft.flow.server.game.presentation.WinPresentationHandoff
import com.doublemoon1119.mahjongcraft.flow.server.game.presentation.WinSettlementDetailFailureReporter
import com.doublemoon1119.mahjongcraft.flow.server.game.presentation.WinSettlementDetailResolverRegistry
import com.doublemoon1119.mahjongcraft.flow.server.game.reaction.RespondToDiscardUseCase
import com.doublemoon1119.mahjongcraft.flow.server.game.reaction.RespondToRobbingUseCase
import com.doublemoon1119.mahjongcraft.flow.server.game.round.AdvanceRoundUseCase
import com.doublemoon1119.mahjongcraft.flow.server.game.round.ConcludeRoundUseCase
import com.doublemoon1119.mahjongcraft.flow.server.game.round.DeclareAbortiveDrawUseCase
import com.doublemoon1119.mahjongcraft.flow.server.game.round.DeclareExhaustiveDrawUseCase
import com.doublemoon1119.mahjongcraft.flow.server.game.round.PostReactionRoundOutcomeResolverRegistry
import com.doublemoon1119.mahjongcraft.flow.server.game.round.ResolvePostReactionRoundOutcomeUseCase
import com.doublemoon1119.mahjongcraft.flow.server.game.round.RoundConclusionFollowUp
import com.doublemoon1119.mahjongcraft.flow.server.game.round.WinRoundContinuationResolverRegistry
import com.doublemoon1119.mahjongcraft.flow.server.game.ruledecision.RuleDecisionResolverRegistry
import com.doublemoon1119.mahjongcraft.flow.server.game.start.ReturnToRoomHold
import com.doublemoon1119.mahjongcraft.flow.server.game.start.ReturnToRoomUseCase
import com.doublemoon1119.mahjongcraft.flow.server.game.step.GameplayAdmission
import com.doublemoon1119.mahjongcraft.flow.server.game.step.PostActionExhaustiveDrawResolverRegistry
import com.doublemoon1119.mahjongcraft.flow.server.game.turn.DiscardTileUseCase
import com.doublemoon1119.mahjongcraft.flow.server.game.turn.DrawTileUseCase
import com.doublemoon1119.mahjongcraft.flow.server.state.AuthoritativeStateStore
import com.doublemoon1119.mahjongcraft.logic.registry.platform.MahjongModuleRegistryImpl
import com.doublemoon1119.mahjongcraft.rules.riichi.extension.RiichiMahjongExtension
import com.doublemoon1119.mahjongcraft.rules.testing.bundledCoreExtensionRegistries
import com.doublemoon1119.mahjongcraft.rules.testing.bundledWinCelebrationCueResolverRegistry
import com.doublemoon1119.mahjongcraft.rules.testing.registerBundledRuleModules
import com.doublemoon1119.mahjongcraft.testing.flow.common.game.repository.componentValidatedGameRepository
import com.doublemoon1119.mahjongcraft.testing.flow.common.game.service.FakeGamePresentationBusyGate
import com.doublemoon1119.mahjongcraft.testing.flow.common.game.service.FakeGamePresentationPublisher
import com.doublemoon1119.mahjongcraft.testing.flow.server.RuleDecisionTestUseCases
import com.doublemoon1119.mahjongcraft.testing.flow.server.emptyRuleDecisionResolverRegistry
import com.doublemoon1119.mahjongcraft.testing.flow.server.observer.RecordingObserverVenueSynchronizer
import kotlin.test.fail
import kotlin.time.Duration
import kotlin.uuid.Uuid

/**
 * 以正式的 [GameFlowCoordinator] 與權威狀態組成的對局流程，供平台服務的測試在真實的命令寫入與守門上執行。
 *
 * @param resolverRegistry 規則選擇的解析器登記。
 * @param playerPresence 玩家在線狀態。null 時不因離線暫停對局。
 * @param startsInitializing 權威狀態是否像開檔一樣從初始化階段開始，先載入存檔再開放寫入。
 */
internal open class GameFlowTestServices(
    resolverRegistry: RuleDecisionResolverRegistry = emptyRuleDecisionResolverRegistry(),
    playerPresence: PlayerPresence? = null,
    startsInitializing: Boolean = false,
) {
    val store = AuthoritativeStateStore(enforcesVenueWriteProofs = true, startsInitializing = startsInitializing)
    val gameRepo = componentValidatedGameRepository(store, bundledCoreExtensionRegistries().componentRegistry)
    val moduleRegistry = MahjongModuleRegistryImpl().also(::registerBundledRuleModules)
    val handSortPreferenceStore = HandSortPreferenceStore()
    val postActionExhaustiveDrawResolverRegistry = PostActionExhaustiveDrawResolverRegistry().apply {
        RiichiMahjongExtension.registerPostActionExhaustiveDrawResolvers(this)
        freeze()
    }
    val winSettlementDetailResolverRegistry = WinSettlementDetailResolverRegistry(bundledCoreExtensionRegistries().componentRegistry, ExtensionFailurePolicy.Default, WinSettlementDetailFailureReporter.NONE).apply {
        RiichiMahjongExtension.registerWinSettlementDetailResolvers(this)
        freeze()
    }
    val presentationPublisher = FakeGamePresentationPublisher()
    val winPresentationHandoff = WinPresentationHandoff()
    val presentationBusyGate = FakeGamePresentationBusyGate()

    /**
     * 每次查呈現是否忙碌時收到場地。
     *
     * - 協調器讀到命令的對局之後，校正決策可用性時會查一次；測試可用第一次查詢觀察命令已送進協調器。
     * - 協調器的其他路徑也會查。入口讀不到對局時直接回傳，不會查。
     */
    var onBusyCheck: ((Uuid) -> Unit)? = null

    /** 查詢時通知 [onBusyCheck] 的 [presentationBusyGate]。 */
    private val observedBusyGate = object : GamePresentationBusyGate by presentationBusyGate {
        override fun isBusy(gameId: Uuid): Boolean = presentationBusyGate.isBusy(gameId).also { onBusyCheck?.invoke(gameId) }
    }
    val extensionCommandExecutor = ExtensionGameCommandExecutor(
        registry = ExtensionGameCommandExecutorRegistry().apply {
            RiichiMahjongExtension.registerGameCommandHandlers(this)
            freeze()
        },
        context = DefaultExtensionGameCommandContext(
            gameRepository = gameRepo,
            moduleRegistry = moduleRegistry,
            handSortPreferenceStore = handSortPreferenceStore,
            postActionExhaustiveDrawResolverRegistry = postActionExhaustiveDrawResolverRegistry,
            presentationPublisher = presentationPublisher,
            componentRegistry = bundledCoreExtensionRegistries().componentRegistry,
        ),
    )
    val aiStrategyServices = RegisteredAiStrategyServices(
        moduleRegistry = moduleRegistry,
        extensionActionRegistry = ExtensionGameActionAiRegistry(moduleRegistry),
        opponentModelRegistry = OpponentModelRegistry().apply { RiichiMahjongExtension.registerOpponentModels(this) },
        ruleDecisionAiRegistry = RuleDecisionAiRegistry(),
    )
    val aiStrategyRegistry = MahjongAiStrategyRegistryImpl(defaultKey = RandomAiStrategy.KEY, services = aiStrategyServices).apply {
        registerBuiltInAiStrategies(this)
    }
    val ruleDecisions = RuleDecisionTestUseCases(
        gameRepository = gameRepo,
        moduleRegistry = moduleRegistry,
        presentationPublisher = presentationPublisher,
        handSortPreferenceStore = handSortPreferenceStore,
        winPresentationHandoff = winPresentationHandoff,
        winSettlementDetailResolverRegistry = winSettlementDetailResolverRegistry,
        aiStrategyRegistry = aiStrategyRegistry,
        visibilityPolicy = GameVisibilityPolicyImpl(moduleRegistry, componentRegistry = bundledCoreExtensionRegistries().componentRegistry),
        resolverRegistry = resolverRegistry,
        abortGameHandler = GameAbortHandler { _, reasonId, diagnostic -> fail("Unexpected match abort $reasonId: $diagnostic") },
    )
    val router = GameActionRouter(
        drawTileUseCase = DrawTileUseCase(gameRepo, moduleRegistry, resolverRegistry, presentationPublisher, componentRegistry = bundledCoreExtensionRegistries().componentRegistry),
        discardTileUseCase = DiscardTileUseCase(
            gameRepository = gameRepo,
            moduleRegistry = moduleRegistry,
            handSortPreferenceStore = handSortPreferenceStore,
            postActionExhaustiveDrawResolverRegistry = postActionExhaustiveDrawResolverRegistry,
            presentationPublisher = presentationPublisher,
            componentRegistry = bundledCoreExtensionRegistries().componentRegistry,
        ),
        declareTsumoUseCase = DeclareTsumoUseCase(
            gameRepository = gameRepo,
            moduleRegistry = moduleRegistry,
            presentationPublisher = presentationPublisher,
            winPresentationHandoff = winPresentationHandoff,
            winCelebrationCueResolverRegistry = bundledWinCelebrationCueResolverRegistry(),
            winSettlementDetailResolverRegistry = winSettlementDetailResolverRegistry,
            componentRegistry = bundledCoreExtensionRegistries().componentRegistry,
        ),
        declareKanUseCase = DeclareKanUseCase(gameRepo, moduleRegistry, presentationPublisher, componentRegistry = bundledCoreExtensionRegistries().componentRegistry),
        respondToDiscardUseCase = RespondToDiscardUseCase(
            gameRepository = gameRepo,
            moduleRegistry = moduleRegistry,
            handSortPreferenceStore = handSortPreferenceStore,
            presentationPublisher = presentationPublisher,
            winPresentationHandoff = winPresentationHandoff,
            winCelebrationCueResolverRegistry = bundledWinCelebrationCueResolverRegistry(),
            winSettlementDetailResolverRegistry = winSettlementDetailResolverRegistry,
            postActionExhaustiveDrawResolverRegistry = postActionExhaustiveDrawResolverRegistry,
            componentRegistry = bundledCoreExtensionRegistries().componentRegistry,
        ),
        respondToRobbingUseCase = RespondToRobbingUseCase(
            gameRepository = gameRepo,
            moduleRegistry = moduleRegistry,
            presentationPublisher = presentationPublisher,
            winPresentationHandoff = winPresentationHandoff,
            winCelebrationCueResolverRegistry = bundledWinCelebrationCueResolverRegistry(),
            winSettlementDetailResolverRegistry = winSettlementDetailResolverRegistry,
            componentRegistry = bundledCoreExtensionRegistries().componentRegistry,
        ),
        declareAbortiveDrawUseCase = DeclareAbortiveDrawUseCase(gameRepo, moduleRegistry, presentationPublisher, ExhaustiveDrawSettlementPresentationService(presentationPublisher, moduleRegistry)),
        extensionCommandExecutor = extensionCommandExecutor,
        submitRuleDecisionUseCase = ruleDecisions.submit,
    )
    val getLegalActionsUseCase = GetLegalActionsUseCase(gameRepo, moduleRegistry)
    val aiTurnDriver = AiTurnDriver(
        getLegalActionsUseCase = getLegalActionsUseCase,
        aiStrategyRegistry = aiStrategyRegistry,
        visibilityPolicy = GameVisibilityPolicyImpl(moduleRegistry, componentRegistry = bundledCoreExtensionRegistries().componentRegistry),
        moduleRegistry = moduleRegistry,
        decisionExecutor = AiDecisionExecutor.direct(failurePolicy = ExtensionFailurePolicy.Default),
        commandResolver = AutomaticGameCommandResolver(moduleRegistry),
    )
    private val clock = MutableMonotonicClock()
    val decisionTimerManager = GameDecisionTimerManager(
        gameRepository = gameRepo,
        authorityResolver = GameDecisionAuthorityResolver(),
        timerFactory = PlayerDecisionTimerFactory(clock),
        clock = clock,
    )
    val decisionAvailabilityService = GameDecisionAvailabilityService(
        busyGate = observedBusyGate,
        timerManager = decisionTimerManager,
        synchronizer = RecordingObserverVenueSynchronizer(),
        offlinePause = playerPresence?.let { OfflineMatchPause(gameRepo, it, clock) },
    )
    val roundConclusionClaims = RoundConclusionClaims()
    val coordinator = GameFlowCoordinator(
        gameplayAdmission = GameplayAdmission.ALWAYS,
        humanCommandObserver = HumanCommandObserver.NONE,
        claims = roundConclusionClaims,
        returnToRoomHold = ReturnToRoomHold.NONE,
        gameActionRouter = router,
        gameRepository = gameRepo,
        roundConclusionFollowUp = RoundConclusionFollowUp(
            gameRepository = gameRepo,
            declareExhaustiveDrawUseCase = DeclareExhaustiveDrawUseCase(
                gameRepository = gameRepo,
                moduleRegistry = moduleRegistry,
                abortGameHandler = ruleDecisions.abortGameHandler,
                failurePolicy = ExtensionFailurePolicy.Default,
            ),
            resolvePostReactionRoundOutcomeUseCase = ResolvePostReactionRoundOutcomeUseCase(
                gameRepository = gameRepo,
                moduleRegistry = moduleRegistry,
                resolverRegistry = PostReactionRoundOutcomeResolverRegistry().apply { freeze() },
                winSettlementDetailResolverRegistry = winSettlementDetailResolverRegistry,
                abortGameHandler = ruleDecisions.abortGameHandler,
                failurePolicy = ExtensionFailurePolicy.Default,
            ),
            beginRuleDecisionUseCase = ruleDecisions.begin,
            scheduleRoundConclusionStepUseCase = ruleDecisions.scheduleRoundConclusionStep,
            concludeRoundUseCase = ConcludeRoundUseCase(
                gameRepository = gameRepo,
                moduleRegistry = moduleRegistry,
                resolution = WinRoundContinuationResolverRegistry().apply { freeze() },
                ruleDecisionResolverRegistry = emptyRuleDecisionResolverRegistry(),
                handSortPreferenceStore = handSortPreferenceStore,
                componentRegistry = bundledCoreExtensionRegistries().componentRegistry,
                abortGameHandler = ruleDecisions.abortGameHandler,
            ),
            endContinuationPresentationWaitUseCase = EndContinuationPresentationWaitUseCase(gameRepo, decisionTimerManager, presentationPublisher),
            exhaustiveDrawSettlementPresentationService = ExhaustiveDrawSettlementPresentationService(presentationPublisher, moduleRegistry),
            winPresentationHandoff = winPresentationHandoff,
            presentationPublisher = presentationPublisher,
            diagnostics = FailingDiagnostics,
            failurePolicy = ExtensionFailurePolicy.Default,
        ),
        advanceRoundUseCase = AdvanceRoundUseCase(
            gameRepository = gameRepo,
            moduleRegistry = moduleRegistry,
            handSortPreferenceStore = handSortPreferenceStore,
            presentationPublisher = presentationPublisher,
            componentRegistry = bundledCoreExtensionRegistries().componentRegistry,
            resolverRegistry = ruleDecisions.resolverRegistry,
            abortGameHandler = ruleDecisions.abortGameHandler,
            absenceSettings = MatchAbsenceSettings.DISABLED,
            failurePolicy = ExtensionFailurePolicy.Default,
        ),
        returnToRoomUseCase = ReturnToRoomUseCase(
            authoritativeStateStore = store,
            presentationPublisher = presentationPublisher,
            diagnostics = FailingDiagnostics,
            failurePolicy = ExtensionFailurePolicy.Default,
        ),
        aiTurnDriver = aiTurnDriver,
        forcedAutoPlayDriver = ForcedAutoPlayDriver(AutomaticGameCommandResolver(moduleRegistry)),
        decisionAvailabilityService = decisionAvailabilityService,
        presentationBusyGate = observedBusyGate,
        abortGameUseCase = AbortGameUseCase(
            store = store,
            presentation = presentationPublisher,
            winHandoff = winPresentationHandoff,
            effects = GameAbortEffects.NONE,
            moduleRegistry = moduleRegistry,
            diagnostics = FailingDiagnostics,
            failurePolicy = ExtensionFailurePolicy.Default,
        ),
        automaticCommandResolver = AutomaticGameCommandResolver(moduleRegistry),
        diagnostics = FailingDiagnostics,
        ruleDecisionAiDriver = ruleDecisions.aiDriver,
        advanceAutomaticRuleDecisionUseCase = ruleDecisions.advanceAutomatic,
        beginRuleDecisionUseCase = ruleDecisions.begin,
        failurePolicy = ExtensionFailurePolicy.Default,
    )
}

/** 對局中止或收尾步驟失敗時讓測試失敗，保留原本的診斷。 */
private object FailingDiagnostics : GameFailureDiagnosticsReporter {
    override fun onMatchAborted(gameId: Uuid, matchId: Uuid, ruleModuleId: String?, reasonId: String, diagnostic: String) {
        fail("Unexpected match abort $reasonId: $diagnostic")
    }

    override fun onCommandResultNotAdopted(
        gameId: Uuid,
        matchId: Uuid,
        playerId: Uuid,
        command: GameCommand,
        recorded: GameError.WallExhausted,
        returned: Outcome<Unit, GameError>?,
    ) {
        fail("Unexpected command result not adopted after $recorded: $returned")
    }

    override fun onCleanupStepFailed(venueId: Uuid, step: String, recipientId: Uuid?, failure: Throwable): Unit = throw AssertionError("Unexpected cleanup failure in $step", failure)
}

/** 提供固定時間的假時鐘，避免測試依賴真實系統時間。 */
private class MutableMonotonicClock : MonotonicClock {
    override fun now(): Duration = Duration.ZERO
}
