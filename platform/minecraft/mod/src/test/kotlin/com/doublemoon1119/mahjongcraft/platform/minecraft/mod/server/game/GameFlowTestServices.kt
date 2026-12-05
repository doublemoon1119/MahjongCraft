package com.doublemoon1119.mahjongcraft.platform.minecraft.mod.server.game

import com.doublemoon1119.mahjongcraft.ai.ExtensionGameActionAiRegistry
import com.doublemoon1119.mahjongcraft.ai.MahjongAiStrategyRegistryImpl
import com.doublemoon1119.mahjongcraft.ai.RandomAiStrategy
import com.doublemoon1119.mahjongcraft.ai.RegisteredAiStrategyServices
import com.doublemoon1119.mahjongcraft.ai.expectation.OpponentModelRegistry
import com.doublemoon1119.mahjongcraft.bundled.BundledRiichiExtension
import com.doublemoon1119.mahjongcraft.flow.common.error.internal.ExtensionFailurePolicy
import com.doublemoon1119.mahjongcraft.flow.common.game.service.GamePresentationBusyGate
import com.doublemoon1119.mahjongcraft.flow.common.time.MonotonicClock
import com.doublemoon1119.mahjongcraft.flow.server.game.conclusion.RoundConclusionClaims
import com.doublemoon1119.mahjongcraft.flow.server.game.orchestration.AiDecisionExecutor
import com.doublemoon1119.mahjongcraft.flow.server.game.orchestration.AiTurnDriver
import com.doublemoon1119.mahjongcraft.flow.server.game.orchestration.AutomaticGameCommandResolver
import com.doublemoon1119.mahjongcraft.flow.server.game.orchestration.DefaultExtensionGameCommandContext
import com.doublemoon1119.mahjongcraft.flow.server.game.orchestration.ExtensionGameCommandExecutor
import com.doublemoon1119.mahjongcraft.flow.server.game.orchestration.ExtensionGameCommandExecutorRegistry
import com.doublemoon1119.mahjongcraft.flow.server.game.orchestration.ForcedAutoPlayDriver
import com.doublemoon1119.mahjongcraft.flow.server.game.orchestration.GameActionRouter
import com.doublemoon1119.mahjongcraft.flow.server.game.orchestration.GameFlowCoordinator
import com.doublemoon1119.mahjongcraft.flow.server.game.orchestration.PostActionExhaustiveDrawResolverRegistry
import com.doublemoon1119.mahjongcraft.flow.server.game.orchestration.PostReactionRoundOutcomeResolverRegistry
import com.doublemoon1119.mahjongcraft.flow.server.game.orchestration.RoundConclusionFollowUp
import com.doublemoon1119.mahjongcraft.flow.server.game.orchestration.RuleDecisionResolverRegistry
import com.doublemoon1119.mahjongcraft.flow.server.game.orchestration.WinRoundContinuationResolverRegistry
import com.doublemoon1119.mahjongcraft.flow.server.game.policy.GameVisibilityPolicyImpl
import com.doublemoon1119.mahjongcraft.flow.server.game.service.DecisionTimerSynchronizationService
import com.doublemoon1119.mahjongcraft.flow.server.game.service.ExhaustiveDrawSettlementPresentationService
import com.doublemoon1119.mahjongcraft.flow.server.game.service.GameAbortEffects
import com.doublemoon1119.mahjongcraft.flow.server.game.service.GameAbortHandler
import com.doublemoon1119.mahjongcraft.flow.server.game.service.GameDecisionAuthorityResolver
import com.doublemoon1119.mahjongcraft.flow.server.game.service.GameDecisionAvailabilityService
import com.doublemoon1119.mahjongcraft.flow.server.game.service.GameDecisionTimerManager
import com.doublemoon1119.mahjongcraft.flow.server.game.service.GameFailureDiagnosticsReporter
import com.doublemoon1119.mahjongcraft.flow.server.game.service.GameSnapshotSynchronizer
import com.doublemoon1119.mahjongcraft.flow.server.game.service.HandSortPreferenceStore
import com.doublemoon1119.mahjongcraft.flow.server.game.service.MatchAbsenceSettings
import com.doublemoon1119.mahjongcraft.flow.server.game.service.OfflineMatchPause
import com.doublemoon1119.mahjongcraft.flow.server.game.service.PlayerDecisionTimerFactory
import com.doublemoon1119.mahjongcraft.flow.server.game.service.PlayerPresence
import com.doublemoon1119.mahjongcraft.flow.server.game.service.WinPresentationHandoff
import com.doublemoon1119.mahjongcraft.flow.server.game.service.WinSettlementDetailFailureReporter
import com.doublemoon1119.mahjongcraft.flow.server.game.service.WinSettlementDetailResolverRegistry
import com.doublemoon1119.mahjongcraft.flow.server.game.usecase.AbortGameUseCase
import com.doublemoon1119.mahjongcraft.flow.server.game.usecase.AdvanceRoundUseCase
import com.doublemoon1119.mahjongcraft.flow.server.game.usecase.ConcludeRoundUseCase
import com.doublemoon1119.mahjongcraft.flow.server.game.usecase.DeclareAbortiveDrawUseCase
import com.doublemoon1119.mahjongcraft.flow.server.game.usecase.DeclareExhaustiveDrawUseCase
import com.doublemoon1119.mahjongcraft.flow.server.game.usecase.DeclareKanUseCase
import com.doublemoon1119.mahjongcraft.flow.server.game.usecase.DeclareTsumoUseCase
import com.doublemoon1119.mahjongcraft.flow.server.game.usecase.DiscardTileUseCase
import com.doublemoon1119.mahjongcraft.flow.server.game.usecase.DrawTileUseCase
import com.doublemoon1119.mahjongcraft.flow.server.game.usecase.EndContinuationPresentationWaitUseCase
import com.doublemoon1119.mahjongcraft.flow.server.game.usecase.GetLegalActionsUseCase
import com.doublemoon1119.mahjongcraft.flow.server.game.usecase.ResolvePostReactionRoundOutcomeUseCase
import com.doublemoon1119.mahjongcraft.flow.server.game.usecase.RespondToDiscardUseCase
import com.doublemoon1119.mahjongcraft.flow.server.game.usecase.RespondToRobbingUseCase
import com.doublemoon1119.mahjongcraft.flow.server.game.usecase.ReturnToRoomUseCase
import com.doublemoon1119.mahjongcraft.flow.server.state.AuthoritativeStateStore
import com.doublemoon1119.mahjongcraft.logic.module.internal.MahjongModuleRegistryImpl
import com.doublemoon1119.mahjongcraft.testing.flow.bundled.bundledCoreExtensionRegistries
import com.doublemoon1119.mahjongcraft.testing.flow.bundled.bundledWinCelebrationCueResolverRegistry
import com.doublemoon1119.mahjongcraft.testing.flow.bundled.registerBuiltInAiStrategies
import com.doublemoon1119.mahjongcraft.testing.flow.bundled.registerBundledRuleModules
import com.doublemoon1119.mahjongcraft.testing.flow.common.game.repository.FakeGameSnapshotRepository
import com.doublemoon1119.mahjongcraft.testing.flow.common.game.repository.componentValidatedGameRepository
import com.doublemoon1119.mahjongcraft.testing.flow.common.game.service.FakeDecisionTimerUpdatePublisher
import com.doublemoon1119.mahjongcraft.testing.flow.common.game.service.FakeGameEventPublisher
import com.doublemoon1119.mahjongcraft.testing.flow.common.game.service.FakeGamePresentationBusyGate
import com.doublemoon1119.mahjongcraft.testing.flow.common.game.service.FakeGamePresentationPublisher
import com.doublemoon1119.mahjongcraft.testing.flow.common.room.repository.FakeRoomSnapshotRepository
import com.doublemoon1119.mahjongcraft.testing.flow.common.room.service.FakeRoomEventPublisher
import com.doublemoon1119.mahjongcraft.testing.flow.server.RuleDecisionTestUseCases
import com.doublemoon1119.mahjongcraft.testing.flow.server.emptyRuleDecisionResolverRegistry
import kotlin.test.fail
import kotlin.time.Duration
import kotlin.uuid.Uuid

/**
 * 以正式的 [GameFlowCoordinator] 與權威狀態組成的對局流程，供平台服務的測試在真實的命令寫入與守門上執行。
 *
 * @param resolverRegistry 規則選擇的解析器登記。
 * @param playerPresence 玩家在線狀態。null 時不因離線暫停對局。
 */
internal open class GameFlowTestServices(
    resolverRegistry: RuleDecisionResolverRegistry = emptyRuleDecisionResolverRegistry(),
    playerPresence: PlayerPresence? = null,
) {
    val store = AuthoritativeStateStore()
    val gameRepo = componentValidatedGameRepository(store)
    val roomSnapshotRepo = FakeRoomSnapshotRepository()
    val roomEventPublisher = FakeRoomEventPublisher()
    val moduleRegistry = MahjongModuleRegistryImpl().apply { registerBundledRuleModules() }
    val snapshotRepo = FakeGameSnapshotRepository()
    val snapshotSynchronizer = GameSnapshotSynchronizer(gameRepo, snapshotRepo, GameVisibilityPolicyImpl(moduleRegistry, componentRegistry = bundledCoreExtensionRegistries().componentRegistry))
    val handSortPreferenceStore = HandSortPreferenceStore()
    val postActionExhaustiveDrawResolverRegistry = PostActionExhaustiveDrawResolverRegistry().apply {
        BundledRiichiExtension.registerPostActionExhaustiveDrawResolvers(this)
        freeze()
    }
    val winSettlementDetailResolverRegistry = WinSettlementDetailResolverRegistry(bundledCoreExtensionRegistries().componentRegistry, ExtensionFailurePolicy.Default, WinSettlementDetailFailureReporter.NONE).apply {
        BundledRiichiExtension.registerWinSettlementDetailResolvers(this)
        freeze()
    }
    val eventPublisher = FakeGameEventPublisher()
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
            BundledRiichiExtension.registerGameCommandHandlers(this)
            freeze()
        },
        context = DefaultExtensionGameCommandContext(
            gameRepository = gameRepo,
            moduleRegistry = moduleRegistry,
            snapshotSynchronizer = snapshotSynchronizer,
            handSortPreferenceStore = handSortPreferenceStore,
            postActionExhaustiveDrawResolverRegistry = postActionExhaustiveDrawResolverRegistry,
            eventPublisher = eventPublisher,
            presentationPublisher = presentationPublisher,
            componentRegistry = bundledCoreExtensionRegistries().componentRegistry,
        ),
    )
    val aiStrategyServices = RegisteredAiStrategyServices(
        moduleRegistry = moduleRegistry,
        extensionActionRegistry = ExtensionGameActionAiRegistry(moduleRegistry),
        opponentModelRegistry = OpponentModelRegistry().apply { BundledRiichiExtension.registerOpponentModels(this) },
    )
    val aiStrategyRegistry = MahjongAiStrategyRegistryImpl(defaultKey = RandomAiStrategy.KEY, services = aiStrategyServices).apply {
        registerBuiltInAiStrategies()
    }
    val ruleDecisions = RuleDecisionTestUseCases(
        gameRepository = gameRepo,
        moduleRegistry = moduleRegistry,
        snapshotSynchronizer = snapshotSynchronizer,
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
        drawTileUseCase = DrawTileUseCase(gameRepo, moduleRegistry, snapshotSynchronizer, eventPublisher, presentationPublisher, componentRegistry = bundledCoreExtensionRegistries().componentRegistry),
        discardTileUseCase = DiscardTileUseCase(
            gameRepository = gameRepo,
            moduleRegistry = moduleRegistry,
            snapshotSynchronizer = snapshotSynchronizer,
            handSortPreferenceStore = handSortPreferenceStore,
            postActionExhaustiveDrawResolverRegistry = postActionExhaustiveDrawResolverRegistry,
            eventPublisher = eventPublisher,
            presentationPublisher = presentationPublisher,
            componentRegistry = bundledCoreExtensionRegistries().componentRegistry,
        ),
        declareTsumoUseCase = DeclareTsumoUseCase(
            gameRepository = gameRepo,
            moduleRegistry = moduleRegistry,
            snapshotSynchronizer = snapshotSynchronizer,
            eventPublisher = eventPublisher,
            presentationPublisher = presentationPublisher,
            winPresentationHandoff = winPresentationHandoff,
            winCelebrationCueResolverRegistry = bundledWinCelebrationCueResolverRegistry(),
            winSettlementDetailResolverRegistry = winSettlementDetailResolverRegistry,
            componentRegistry = bundledCoreExtensionRegistries().componentRegistry,
        ),
        declareKanUseCase = DeclareKanUseCase(gameRepo, moduleRegistry, snapshotSynchronizer, eventPublisher, presentationPublisher, componentRegistry = bundledCoreExtensionRegistries().componentRegistry),
        respondToDiscardUseCase = RespondToDiscardUseCase(
            gameRepository = gameRepo,
            moduleRegistry = moduleRegistry,
            snapshotSynchronizer = snapshotSynchronizer,
            handSortPreferenceStore = handSortPreferenceStore,
            eventPublisher = eventPublisher,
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
            snapshotSynchronizer = snapshotSynchronizer,
            eventPublisher = eventPublisher,
            presentationPublisher = presentationPublisher,
            winPresentationHandoff = winPresentationHandoff,
            winCelebrationCueResolverRegistry = bundledWinCelebrationCueResolverRegistry(),
            winSettlementDetailResolverRegistry = winSettlementDetailResolverRegistry,
            componentRegistry = bundledCoreExtensionRegistries().componentRegistry,
        ),
        declareAbortiveDrawUseCase = DeclareAbortiveDrawUseCase(gameRepo, moduleRegistry, snapshotSynchronizer, eventPublisher),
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
        synchronizationService = DecisionTimerSynchronizationService(
            timerManager = decisionTimerManager,
            gameRepository = gameRepo,
            publisher = FakeDecisionTimerUpdatePublisher(),
        ),
        offlinePause = playerPresence?.let { OfflineMatchPause(gameRepo, it, clock) },
    )
    val roundConclusionClaims = RoundConclusionClaims()
    val coordinator = GameFlowCoordinator(
        claims = roundConclusionClaims,
        gameActionRouter = router,
        gameRepository = gameRepo,
        roundConclusionFollowUp = RoundConclusionFollowUp(
            gameRepository = gameRepo,
            moduleRegistry = moduleRegistry,
            declareExhaustiveDrawUseCase = DeclareExhaustiveDrawUseCase(
                gameRepository = gameRepo,
                moduleRegistry = moduleRegistry,
                snapshotSynchronizer = snapshotSynchronizer,
                eventPublisher = eventPublisher,
                abortGameHandler = ruleDecisions.abortGameHandler,
                failurePolicy = ExtensionFailurePolicy.Default,
            ),
            resolvePostReactionRoundOutcomeUseCase = ResolvePostReactionRoundOutcomeUseCase(
                gameRepository = gameRepo,
                moduleRegistry = moduleRegistry,
                resolverRegistry = PostReactionRoundOutcomeResolverRegistry().apply { freeze() },
                snapshotSynchronizer = snapshotSynchronizer,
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
                snapshotSynchronizer = snapshotSynchronizer,
                abortGameHandler = ruleDecisions.abortGameHandler,
            ),
            endContinuationPresentationWaitUseCase = EndContinuationPresentationWaitUseCase(gameRepo, snapshotSynchronizer, decisionTimerManager),
            exhaustiveDrawSettlementPresentationService = ExhaustiveDrawSettlementPresentationService(presentationPublisher),
            winPresentationHandoff = winPresentationHandoff,
            presentationPublisher = presentationPublisher,
            diagnostics = FailingDiagnostics,
            failurePolicy = ExtensionFailurePolicy.Default,
        ),
        advanceRoundUseCase = AdvanceRoundUseCase(
            gameRepository = gameRepo,
            moduleRegistry = moduleRegistry,
            snapshotSynchronizer = snapshotSynchronizer,
            handSortPreferenceStore = handSortPreferenceStore,
            eventPublisher = eventPublisher,
            presentationPublisher = presentationPublisher,
            componentRegistry = bundledCoreExtensionRegistries().componentRegistry,
            resolverRegistry = ruleDecisions.resolverRegistry,
            abortGameHandler = ruleDecisions.abortGameHandler,
            absenceSettings = MatchAbsenceSettings.DISABLED,
            failurePolicy = ExtensionFailurePolicy.Default,
        ),
        returnToRoomUseCase = ReturnToRoomUseCase(
            authoritativeStateStore = store,
            roomSnapshotRepository = roomSnapshotRepo,
            eventPublisher = roomEventPublisher,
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
            gameSnapshots = snapshotRepo,
            roomSnapshots = roomSnapshotRepo,
            roomEvents = roomEventPublisher,
            presentation = presentationPublisher,
            availability = decisionAvailabilityService,
            winHandoff = winPresentationHandoff,
            effects = GameAbortEffects.NONE,
            moduleRegistry = moduleRegistry,
            diagnostics = FailingDiagnostics,
            failurePolicy = ExtensionFailurePolicy.Default,
        ),
        automaticCommandResolver = AutomaticGameCommandResolver(moduleRegistry),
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

    override fun onCleanupStepFailed(venueId: Uuid, step: String, recipientId: Uuid?, failure: Throwable): Unit = throw AssertionError("Unexpected cleanup failure in $step", failure)
}

/** 提供固定時間的假時鐘，避免測試依賴真實系統時間。 */
private class MutableMonotonicClock : MonotonicClock {
    override fun now(): Duration = Duration.ZERO
}
