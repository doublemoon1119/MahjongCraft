package com.doublemoon1119.mahjongcraft.platform.minecraft.mod.server.game

import com.doublemoon1119.mahjongcraft.ai.ExtensionGameActionAiRegistry
import com.doublemoon1119.mahjongcraft.ai.MahjongAiStrategyRegistryImpl
import com.doublemoon1119.mahjongcraft.ai.RandomAiStrategy
import com.doublemoon1119.mahjongcraft.ai.RegisteredAiStrategyServices
import com.doublemoon1119.mahjongcraft.ai.expectation.OpponentModelRegistry
import com.doublemoon1119.mahjongcraft.bundled.BundledRiichiExtension
import com.doublemoon1119.mahjongcraft.flow.common.error.internal.ExtensionFailurePolicy
import com.doublemoon1119.mahjongcraft.flow.common.game.history.HistoryFact
import com.doublemoon1119.mahjongcraft.flow.common.game.history.internal.CommittedGameFacts
import com.doublemoon1119.mahjongcraft.flow.common.game.model.Game
import com.doublemoon1119.mahjongcraft.flow.common.game.model.GameCommand
import com.doublemoon1119.mahjongcraft.flow.common.game.model.PendingGameTransition
import com.doublemoon1119.mahjongcraft.flow.common.game.model.PendingRuleDecision
import com.doublemoon1119.mahjongcraft.flow.common.game.model.RoundPlayerActivity
import com.doublemoon1119.mahjongcraft.flow.common.game.model.RuleDecisionInputSpec
import com.doublemoon1119.mahjongcraft.flow.common.game.model.RuleDecisionStep
import com.doublemoon1119.mahjongcraft.flow.common.game.model.RuleDecisionSubmission
import com.doublemoon1119.mahjongcraft.flow.common.game.model.RuleDecisionTimeSource
import com.doublemoon1119.mahjongcraft.flow.common.game.model.RuleDecisionTiming
import com.doublemoon1119.mahjongcraft.flow.common.result.Outcome
import com.doublemoon1119.mahjongcraft.flow.common.time.MonotonicClock
import com.doublemoon1119.mahjongcraft.flow.persistence.format.state.AuthoritativeStatePersistenceCodec
import com.doublemoon1119.mahjongcraft.flow.server.api.extension.RuleDecisionResolution
import com.doublemoon1119.mahjongcraft.flow.server.api.extension.RuleDecisionResolver
import com.doublemoon1119.mahjongcraft.flow.server.game.conclusion.RoundConclusionClaims
import com.doublemoon1119.mahjongcraft.flow.server.game.orchestration.AiDecisionExecutor
import com.doublemoon1119.mahjongcraft.flow.server.game.orchestration.AiTurnDriver
import com.doublemoon1119.mahjongcraft.flow.server.game.orchestration.AutomatedAdvanceManager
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
import com.doublemoon1119.mahjongcraft.flow.server.state.AuthoritativeStateSnapshot
import com.doublemoon1119.mahjongcraft.flow.server.state.AuthoritativeStateStore
import com.doublemoon1119.mahjongcraft.flow.server.state.CommittedFactsListener
import com.doublemoon1119.mahjongcraft.logic.base.GameAction
import com.doublemoon1119.mahjongcraft.logic.base.Tile
import com.doublemoon1119.mahjongcraft.logic.component.internal.initializeRuleComponents
import com.doublemoon1119.mahjongcraft.logic.module.BuiltInRuleModuleIds
import com.doublemoon1119.mahjongcraft.logic.module.MahjongRuleModule
import com.doublemoon1119.mahjongcraft.logic.module.internal.MahjongModuleRegistryImpl
import com.doublemoon1119.mahjongcraft.logic.rules.riichi.RiichiGameLength
import com.doublemoon1119.mahjongcraft.logic.rules.riichi.RiichiRuleConfig
import com.doublemoon1119.mahjongcraft.logic.rules.riichi.RiichiTableComponents
import com.doublemoon1119.mahjongcraft.logic.rules.riichi.riichiPotPoints
import com.doublemoon1119.mahjongcraft.logic.table.TableState
import com.doublemoon1119.mahjongcraft.logic.table.TileWall
import com.doublemoon1119.mahjongcraft.logic.table.internal.GameInitializer
import com.doublemoon1119.mahjongcraft.platform.minecraft.mod.server.ServerHolder
import com.doublemoon1119.mahjongcraft.platform.minecraft.mod.server.event.TablePresentationBusyTracker
import com.doublemoon1119.mahjongcraft.platform.minecraft.table.TableLocationRegistry
import com.doublemoon1119.mahjongcraft.testing.flow.bundled.bundledComponentValidator
import com.doublemoon1119.mahjongcraft.testing.flow.bundled.bundledCoreExtensionRegistries
import com.doublemoon1119.mahjongcraft.testing.flow.bundled.bundledPersistenceRegistries
import com.doublemoon1119.mahjongcraft.testing.flow.bundled.bundledWinCelebrationCueResolverRegistry
import com.doublemoon1119.mahjongcraft.testing.flow.bundled.failOnSkippedHistoryEvent
import com.doublemoon1119.mahjongcraft.testing.flow.bundled.registerBuiltInAiStrategies
import com.doublemoon1119.mahjongcraft.testing.flow.bundled.registerBundledRuleModules
import com.doublemoon1119.mahjongcraft.testing.flow.common.game.repository.FakeGameSnapshotRepository
import com.doublemoon1119.mahjongcraft.testing.flow.common.game.repository.componentValidatedGameRepository
import com.doublemoon1119.mahjongcraft.testing.flow.common.game.service.FakeDecisionTimerUpdatePublisher
import com.doublemoon1119.mahjongcraft.testing.flow.common.game.service.FakeGameEventPublisher
import com.doublemoon1119.mahjongcraft.testing.flow.common.game.service.FakeGamePresentationBusyGate
import com.doublemoon1119.mahjongcraft.testing.flow.common.game.service.FakeGamePresentationPublisher
import com.doublemoon1119.mahjongcraft.testing.flow.common.game.testMatchSeed
import com.doublemoon1119.mahjongcraft.testing.flow.common.room.repository.FakeRoomSnapshotRepository
import com.doublemoon1119.mahjongcraft.testing.flow.common.room.service.FakeRoomEventPublisher
import com.doublemoon1119.mahjongcraft.testing.flow.server.RuleDecisionTestUseCases
import com.doublemoon1119.mahjongcraft.testing.flow.server.emptyRuleDecisionResolverRegistry
import com.doublemoon1119.mahjongcraft.testing.logic.base.FakeHandFactory
import com.doublemoon1119.mahjongcraft.testing.logic.table.testRoundRandomness
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.test.runTest
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertNotNull
import kotlin.test.assertNull
import kotlin.test.assertTrue
import kotlin.test.fail
import kotlin.time.Duration
import kotlin.uuid.Uuid

/**
 * [MahjongAutoDrawService] 的單元測試類別。
 *
 * 透過正式的 [GameFlowCoordinator] 驗證真人自動摸牌的適用條件。
 */
class MahjongAutoDrawServiceTest {

    private class Fixtures(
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
        val clock = MutableMonotonicClock()
        val decisionTimerManager = GameDecisionTimerManager(
            gameRepository = gameRepo,
            authorityResolver = GameDecisionAuthorityResolver(),
            timerFactory = PlayerDecisionTimerFactory(clock),
            clock = clock,
        )
        val decisionAvailabilityService = GameDecisionAvailabilityService(
            busyGate = presentationBusyGate,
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
            presentationBusyGate = presentationBusyGate,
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
        val autoDrawService = MahjongAutoDrawService(
            gameRepository = gameRepo,
            gameFlowCoordinator = coordinator,
            busyTracker = TablePresentationBusyTracker(ServerHolder(), TableLocationRegistry()),
        )

        /**
         * 以正式的推進流程推進 [gameId] 並在返回前跑完：推進協程在 [scope] 上立即執行，AI 策略在呼叫端直接計算。推進失敗時讓測試失敗。
         */
        fun advance(scope: CoroutineScope, gameId: Uuid) {
            AutomatedAdvanceManager.forCoordinator(
                scope = scope,
                dispatcher = Dispatchers.Unconfined,
                coordinator = coordinator,
                followUp = autoDrawService::checkAndAutoDraw,
                failureReporter = { _, error -> throw error },
            ).request(gameId)
        }

        /**
         * 開始記錄之後提交的牌譜事實。
         *
         * @return 每筆事實的動作者與種類（接受的動作再附上動作種類），依提交順序。
         */
        fun captureCommittedFacts(): List<String> {
            val committed = mutableListOf<String>()
            store.setCommittedFactsListener(
                listener = object : CommittedFactsListener {
                    override fun onCommitted(sequence: Long, facts: CommittedGameFacts) {
                        facts.facts.mapTo(committed) { draft ->
                            val action = (draft.fact as? HistoryFact.ActionAccepted)?.action?.let { "/${it::class.simpleName}" }.orEmpty()
                            "${draft.actorPlayerId} ${draft.fact::class.simpleName}$action"
                        }
                    }

                    override fun onReleased(sequence: Long) = Unit
                },
            )
            return committed
        }
    }

    /**
     * 在 [timings] 詢問第一位玩家確認的規則，確認後不改桌況。思考時間沿用一般操作的時間。
     *
     * @property timings 開啟確認的時間點。
     */
    private class ConfirmationResolver(private val timings: Set<RuleDecisionTiming>) : RuleDecisionResolver {
        override val ruleModuleId: String = BuiltInRuleModuleIds.RIICHI

        override fun begin(timing: RuleDecisionTiming, tableState: TableState, ruleModule: MahjongRuleModule<*>): RuleDecisionStep? = RuleDecisionStep(
            stepId = "test:confirm_${timing.name.lowercase()}",
            stepIndex = 0,
            inputSpecsByPlayerId = mapOf(tableState.players.first().id to RuleDecisionInputSpec.Confirmation),
            timeSource = RuleDecisionTimeSource.ACTION_TIME,
        ).takeIf { timing in timings }

        override fun resolve(
            tableState: TableState,
            decision: PendingRuleDecision,
            ruleModule: MahjongRuleModule<*>,
        ): RuleDecisionResolution = RuleDecisionResolution(tableState, nextStep = null)
    }

    /**
     * 流局交接時保存的存檔。
     *
     * @property label 保存當下的待轉移，有開著的選擇時附上時間點。
     * @property encoded 存檔內容。
     * @property factsBefore 保存當下已提交的牌譜事實數。
     */
    private data class SavePoint(val label: String, val encoded: String, val factsBefore: Int)

    /** 測試使用的上限。 */
    private companion object {
        /** 流局到下一局開局之間最多推進或確認的次數。 */
        const val MAX_ROUND_END_STEPS = 10

        /** 流局前場上的供託點數。 */
        const val STICK_POT_POINTS = 2_000

        /** 不聽的玩家各付給唯一聽牌者的點數。 */
        const val NOTEN_PAYMENT = 1_000

        /** 一般流局結算的牌譜事實描述結尾。 */
        const val EXHAUSTIVE_DRAW_FACT = "ActionAccepted/ExhaustiveDraw"

        /** 新一局開局的牌譜事實描述結尾。 */
        const val ROUND_STARTED_FACT = "RoundStarted"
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

    /**
     * 以場地目前的那一場檢查自動摸牌，如同那一場自己的一輪推進。
     *
     * @param gameId 場地。
     * @return 是否替真人摸了牌。
     */
    private suspend fun Fixtures.autoDraw(gameId: Uuid): Boolean = autoDrawService.checkAndAutoDraw(gameId, requireNotNull(store.getGame(gameId)).matchId)

    /**
     * 建立一場已開局、尚未有任何玩家摸牌的真局。
     *
     * @param dealerIsAi 所有座位是否都由 AI 操作；false 時莊家（東家）維持真人。
     * @param config 對局的規則設定。
     */
    private suspend fun Fixtures.createStartedGame(dealerIsAi: Boolean = false, config: RiichiRuleConfig = RiichiRuleConfig()): Uuid {
        val playerIds = List(4) { Uuid.random() }
        val module = moduleRegistry.getModule(config)
        val gameId = Uuid.random()
        val result = GameInitializer.initialize(
            id = gameId,
            playerIds = playerIds,
            module = module,
            randomness = testRoundRandomness(),
        )
        gameRepo.setTableState(result.initializeRuleComponents(module.id, bundledCoreExtensionRegistries().componentRegistry, random = testRoundRandomness().components).tableState)
        gameRepo.updateGame(gameId) { game -> game!!.copy(matchSeed = testMatchSeed(0)) to Unit }
        if (dealerIsAi) {
            gameRepo.updateGame(gameId) { game -> game!!.copy(aiPlayerStrategyKeys = playerIds.associateWith { RandomAiStrategy.KEY }) to Unit }
        }
        return gameId
    }

    /**
     * 建立一場東風戰、牌山已摸盡，莊家下一次摸牌即流局的真人對局：只有莊家聽牌，場上有 [STICK_POT_POINTS] 點供託。
     */
    private suspend fun Fixtures.createExhaustedGame(): Uuid {
        val gameId = createStartedGame(config = RiichiRuleConfig(gameLength = RiichiGameLength.East))
        gameRepo.updateGame(gameId) { game ->
            val state = game!!.tableState
            val reservedIds = state.reservedWallTiles.mapTo(mutableSetOf()) { it.id }
            val dealerId = state.currentPlayer.id
            game.copy(
                tableState = state.copy(
                    players = state.players.map { player -> player.copy(hand = if (player.id == dealerId) tenpaiHand() else notTenpaiHand()) },
                    tileWall = TileWall(emptyList()),
                    physicalWallLayout = state.physicalWallLayout?.retainOnly(reservedIds),
                    components = state.components.with(RiichiTableComponents.POT_POINTS, STICK_POT_POINTS),
                ),
            ) to Unit
        }
        return gameId
    }

    /** 十三張萬子 1112345678999m，加入任一張萬子都能和牌。 */
    private fun tenpaiHand() = FakeHandFactory.create(
        tiles = listOf(1, 1, 1, 2, 3, 4, 5, 6, 7, 8, 9, 9, 9).map { Tile.Numeric(Tile.Suit.Character, it) },
    )

    /** 十三張互不相連的牌，任何一張都無法聽牌。 */
    private fun notTenpaiHand() = FakeHandFactory.create(
        tiles = listOf(Tile.Suit.Character, Tile.Suit.Dot, Tile.Suit.Bamboo).flatMap { suit -> listOf(1, 4, 7).map { Tile.Numeric(suit, it) } } +
            listOf(Tile.Honor.East, Tile.Honor.South, Tile.Honor.West, Tile.Honor.North),
    )

    /**
     * 確認一般流局結算的效果：莊家收下三家各 [NOTEN_PAYMENT] 點的不聽罰符，供託留在場上。
     *
     * @param initialScores 流局前每位玩家的分數。
     * @param dealerId 唯一聽牌的莊家。
     * @param game 結算後的對局。
     * @param context 失敗訊息的前綴。
     */
    private fun assertDrawSettled(initialScores: Map<Uuid, Int>, dealerId: Uuid, game: Game, context: String) {
        val expected = initialScores.mapValues { (id, score) -> if (id == dealerId) score + NOTEN_PAYMENT * 3 else score - NOTEN_PAYMENT }
        assertEquals(expected, game.tableState.players.associate { it.id to it.score }, "$context: scores")
        assertEquals(STICK_POT_POINTS, game.tableState.riichiPotPoints(), "$context: stick pot")
    }

    /**
     * 以正式推進與玩家確認走完流局到下一局開局：開著選擇時由第一位玩家確認，否則請求一次推進。換到下一局且沒有待轉移後，
     * 再推進一次讓莊家摸牌，所有路徑停在同一個狀態。
     */
    private suspend fun Fixtures.finishRoundEnd(scope: CoroutineScope, gameId: Uuid, roundSerial: Int) {
        val trace = mutableListOf<String>()
        repeat(MAX_ROUND_END_STEPS) {
            val game = gameRepo.getGame(gameId)
            trace += game?.let {
                "serial=${it.tableState.roundSerial} transition=${it.pendingTransition} window=${it.pendingRuleDecision?.timing} " +
                    "completion=${it.roundCompletion?.outcomeId} matchOver=${it.isMatchOver}"
            } ?: "room=${store.getRoom(gameId) != null}"
            val window = game?.pendingRuleDecision
            when {
                game == null -> fail("The game left the table during the round end: $trace")
                window != null -> assertEquals(
                    expected = Outcome.Success(Unit),
                    actual = coordinator.dispatch(gameId, game.tableState.players.first().id, GameCommand.SubmitRuleDecision(window.id, RuleDecisionSubmission.Confirmed)),
                )
                game.tableState.roundSerial > roundSerial && game.pendingTransition == null -> {
                    advance(scope, gameId)
                    return
                }
                else -> advance(scope, gameId)
            }
        }
        fail("The round end did not reach the next round within $MAX_ROUND_END_STEPS steps: $trace")
    }

    /**
     * 一般流局從排定結算到換局的每個交接點存檔、讀回新的伺服器再接續，結果與不中斷時相同：下一局的對局內容一致，
     * 分數、供託與牌譜事實都只套用一次。分別驗證流局前與局末都開著規則選擇，以及都不開選擇。
     */
    @Test
    fun `test every exhaustive draw handoff survives a save and load`() = runTest {
        val codec = AuthoritativeStatePersistenceCodec(
            registries = bundledPersistenceRegistries(),
            componentValidator = bundledComponentValidator(),
            skippedHistoryEventReporter = failOnSkippedHistoryEvent,
        )
        val windowTimings = setOf(RuleDecisionTiming.BEFORE_EXHAUSTIVE_DRAW, RuleDecisionTiming.ROUND_END)
        val expectedLabels = mapOf(
            windowTimings to listOf(
                "SettleExhaustiveDraw+BEFORE_EXHAUSTIVE_DRAW",
                "SettleExhaustiveDraw",
                "BeginRoundEndDecision",
                "AdvanceRound+ROUND_END",
                "AdvanceRound",
            ),
            emptySet<RuleDecisionTiming>() to listOf("SettleExhaustiveDraw", "BeginRoundEndDecision", "AdvanceRound"),
        )
        expectedLabels.forEach { (timings, labels) ->
            fun fixtures() = Fixtures(
                resolverRegistry = RuleDecisionResolverRegistry().apply {
                    register(ConfirmationResolver(timings))
                    freeze()
                },
            )
            val reference = fixtures()
            val gameId = reference.createExhaustedGame()
            val exhausted = reference.gameRepo.getGame(gameId)!!
            val roundSerial = exhausted.tableState.roundSerial
            val dealerId = exhausted.tableState.currentPlayer.id
            val initialScores = exhausted.tableState.players.associate { it.id to it.score }
            val facts = reference.captureCommittedFacts()
            val saves = mutableListOf(SavePoint("Exhausted", codec.encode(rooms = emptyList(), games = listOf(exhausted)), factsBefore = 0))
            var pending: Pair<String, String>? = null
            fun flush() {
                pending?.let { (label, encoded) -> saves += SavePoint(label, encoded, facts.size) }
                pending = null
            }
            reference.store.setDirtyListener { snapshot ->
                flush()
                val game = snapshot.games[gameId] ?: return@setDirtyListener
                val transition = game.pendingTransition
                if (transition is PendingGameTransition.SettleExhaustiveDraw ||
                    transition is PendingGameTransition.BeginRoundEndDecision ||
                    transition is PendingGameTransition.AdvanceRound
                ) {
                    val label = transition::class.simpleName + game.pendingRuleDecision?.let { "+${it.timing}" }.orEmpty()
                    pending = label to codec.encode(rooms = emptyList(), games = listOf(game), historyRecordingState = snapshot.historyRecordingState)
                }
                if (transition is PendingGameTransition.BeginRoundEndDecision) {
                    assertDrawSettled(initialScores, dealerId, game, "Settled round")
                    assertTrue(game.tableState.players.first { it.id == dealerId }.actionHistory.last() is GameAction.ExhaustiveDraw, "The tenpai dealer should record the draw")
                }
            }
            reference.finishRoundEnd(this, gameId, roundSerial)
            flush()
            val nextRound = reference.gameRepo.getGame(gameId)!!
            val expectedGame = codec.encode(rooms = emptyList(), games = listOf(nextRound))
            assertEquals(listOf("Exhausted") + labels, saves.map { it.label }.distinct(), "Every handoff of the round end should be saved")
            assertDrawSettled(initialScores, dealerId, nextRound, "Next round")
            assertEquals(1, facts.count { it.endsWith(EXHAUSTIVE_DRAW_FACT) }, "The draw should be recorded once")
            assertEquals(1, facts.count { it.endsWith(ROUND_STARTED_FACT) }, "The next round should start once")

            saves.forEach { save ->
                val restored = fixtures()
                val decoded = codec.decode(save.encoded)
                restored.store.load(AuthoritativeStateSnapshot(decoded.rooms, decoded.games, decoded.historyRecordingState))
                val restoredFacts = restored.captureCommittedFacts()

                restored.finishRoundEnd(this, gameId, roundSerial)

                val context = "Resuming from ${save.label}"
                assertEquals(expectedGame, codec.encode(rooms = emptyList(), games = listOf(restored.gameRepo.getGame(gameId)!!)), context)
                assertEquals(facts.drop(save.factsBefore), restoredFacts, context)
                val combined = facts.take(save.factsBefore) + restoredFacts
                assertEquals(1, combined.count { it.endsWith(EXHAUSTIVE_DRAW_FACT) }, "$context: the draw should be recorded once")
                assertEquals(1, combined.count { it.endsWith(ROUND_STARTED_FACT) }, "$context: the next round should start once")
            }
        }
    }

    /**
     * 驗證真人莊家尚未摸牌時，`checkAndAutoDraw` 會實際幫他摸到一張牌。輪次與合法動作由私人操作 HUD
     * prompt 呈現，不經聊天訊息。
     */
    @Test
    fun `test checkAndAutoDraw draws for human player who has not drawn yet`() = runTest {
        val fixtures = Fixtures()
        val gameId = fixtures.createStartedGame()

        fixtures.autoDraw(gameId)

        val state = fixtures.gameRepo.getTableState(gameId)
        assertNotNull(state)
        val drawnTile = state.currentPlayer.hand.lastDrawn
        assertNotNull(drawnTile, "Human dealer should have been auto-drawn a tile.")
        assertEquals(RoundPlayerActivity(), fixtures.gameRepo.getGame(gameId)?.roundActivity, "A server-sent draw must not count as the player acting.")
    }

    /** 驗證呼叫端這一輪的場次已被取代時不替讀到的那一場摸牌，那一場自己的一輪照常摸牌。 */
    @Test
    fun `test checkAndAutoDraw skips a match other than the advancing one`() = runTest {
        val fixtures = Fixtures()
        val gameId = fixtures.createStartedGame()

        assertFalse(fixtures.autoDrawService.checkAndAutoDraw(gameId, matchId = Uuid.random()))
        assertNull(fixtures.gameRepo.getTableState(gameId)?.currentPlayer?.hand?.lastDrawn)

        assertTrue(fixtures.autoDraw(gameId))
        assertNotNull(fixtures.gameRepo.getTableState(gameId)?.currentPlayer?.hand?.lastDrawn)
    }

    /** 驗證目前玩家是 AI 時，`checkAndAutoDraw` 不會介入（交給自動推進處理）。 */
    @Test
    fun `test checkAndAutoDraw skips when current player is ai`() = runTest {
        val fixtures = Fixtures()
        val gameId = fixtures.createStartedGame(dealerIsAi = true)

        fixtures.autoDraw(gameId)

        val state = fixtures.gameRepo.getTableState(gameId)
        assertNotNull(state)
        assertNull(state.currentPlayer.hand.lastDrawn, "AI dealer should not be auto-drawn by MahjongAutoDrawService.")
    }

    /** 驗證已經摸過牌的玩家再次呼叫時不會重複摸牌。 */
    @Test
    fun `test checkAndAutoDraw does not draw twice for the same turn`() = runTest {
        val fixtures = Fixtures()
        val gameId = fixtures.createStartedGame()

        fixtures.autoDraw(gameId)
        val remainingAfterFirstDraw = fixtures.gameRepo.getTableState(gameId)?.tileWall?.remainingCount

        fixtures.autoDraw(gameId)
        val remainingAfterSecondCall = fixtures.gameRepo.getTableState(gameId)?.tileWall?.remainingCount

        assertEquals(remainingAfterFirstDraw, remainingAfterSecondCall, "Second call should not draw another tile.")
    }

    /**
     * 驗證目前玩家是已進入強制自動操作的真人時，`checkAndAutoDraw` 不會介入，由 `ForcedAutoPlayDriver`
     * 在自動推進中代打。否則這次摸牌會被 [GameFlowCoordinator] 的強制自動操作守門檢查擋下、靜默失敗。
     */
    @Test
    fun `test checkAndAutoDraw skips when current player is forced auto play`() = runTest {
        val fixtures = Fixtures()
        val gameId = fixtures.createStartedGame()
        val dealerId = fixtures.gameRepo.getTableState(gameId)!!.currentPlayer.id
        fixtures.gameRepo.updateGame(gameId) { game ->
            game!!.copy(forcedAutoPlayPlayerIds = setOf(dealerId)) to Unit
        }

        fixtures.autoDraw(gameId)

        val state = fixtures.gameRepo.getTableState(gameId)
        assertNotNull(state)
        assertNull(state.currentPlayer.hand.lastDrawn, "Forced auto-play player should not be auto-drawn by MahjongAutoDrawService.")
    }

    /** 本局已排定結算或換局時，即使輪到真人且還沒摸牌，自動摸牌也摸不到牌。 */
    @Test
    fun `test checkAndAutoDraw skips while a transition is pending`() = runTest {
        val fixtures = Fixtures()
        val gameId = fixtures.createStartedGame()
        fixtures.gameRepo.updateGame(gameId) { game ->
            game!!.copy(pendingTransition = PendingGameTransition.AdvanceRound) to Unit
        }

        assertFalse(fixtures.autoDraw(gameId))

        assertNull(fixtures.gameRepo.getTableState(gameId)!!.currentPlayer.hand.lastDrawn)
    }

    /** 所有真人都離線時，推進後的自動摸牌不替任何人摸牌；有人重新上線後，下一次推進重新選人並摸牌。 */
    @Test
    fun `test an automated advance draws for nobody while every human is offline`() = runTest {
        var online = false
        val fixtures = Fixtures(playerPresence = PlayerPresence { online })
        val gameId = fixtures.createStartedGame()

        fixtures.advance(this, gameId)

        assertNull(fixtures.gameRepo.getTableState(gameId)!!.currentPlayer.hand.lastDrawn)

        online = true
        fixtures.advance(this, gameId)

        assertNotNull(fixtures.gameRepo.getTableState(gameId)!!.currentPlayer.hand.lastDrawn)
    }

    /**
     * 已進入強制自動操作的真人，請求一次推進即可完成當下的捨牌，無須觸發逾時。摸牌先經 [MahjongAutoDrawService] 完成。
     */
    @Test
    fun `test an automated advance serves a forced auto play player without any timeout event`() = runTest {
        val fixtures = Fixtures()
        val gameId = fixtures.createStartedGame()
        val dealerId = fixtures.gameRepo.getTableState(gameId)!!.currentPlayer.id
        fixtures.autoDraw(gameId)
        fixtures.gameRepo.updateGame(gameId) { game ->
            game!!.copy(forcedAutoPlayPlayerIds = setOf(dealerId)) to Unit
        }

        fixtures.advance(this, gameId)

        val game = fixtures.gameRepo.getGame(gameId)
        assertNotNull(game)
        assertEquals(1, game.tableState.players.first { it.id == dealerId }.discardPile.entries.size, "Forced player should have discarded the tile it was stuck on.")
        assertTrue(dealerId !in game.forcedAutoPlayPlayerIds, "Player must regain control after the single missed decision is served.")
    }

    /**
     * 全 AI 對局（含房主）結束後先停在終局呈現邊界，之後桌子從對局轉回房間，房間重建並保留房主。
     */
    @Test
    fun `test match ending moves the table from Game back to Room`() = runTest {
        val fixtures = Fixtures()
        val playerIds = List(4) { Uuid.random() }
        val hostId = playerIds.first()
        val gameId = Uuid.random()
        val aiStrategyKeys = playerIds.associateWith { RandomAiStrategy.KEY }
        val module = fixtures.moduleRegistry.getModule(RiichiRuleConfig(gameLength = RiichiGameLength.OneGame))
        val initializationResult = GameInitializer.initialize(
            id = gameId,
            playerIds = playerIds,
            module = module,
            randomness = testRoundRandomness(),
        )
        val remainingReservedIds = initializationResult.tableState.reservedWallTiles.mapTo(mutableSetOf()) { it.id }
        val initialized = initializationResult.initializeRuleComponents(module.id, bundledCoreExtensionRegistries().componentRegistry, random = testRoundRandomness().components).tableState
        val emptyWallState = initialized.copy(
            tileWall = TileWall(emptyList()),
            physicalWallLayout = initializationResult.tableState.physicalWallLayout?.retainOnly(remainingReservedIds),
        )
        fixtures.gameRepo.setTableState(emptyWallState)
        // GameInitializer 依座位風重排玩家順序，setTableState 預設把 hostId 定成第一位玩家的 id，
        // 不保證真的是 hostId 這位玩家——比照 StartGameUseCase 實際上是明確從 Room.hostId 帶入，
        // 這裡也要明確蓋回去才是在測「hostId 有沒有被正確保留」，不是在測隨機湊巧對上。
        fixtures.gameRepo.updateGame(gameId) { game -> game!!.copy(hostId = hostId, aiPlayerStrategyKeys = aiStrategyKeys, matchSeed = testMatchSeed(0)) to Unit }

        fixtures.advance(this, gameId)

        val settledGame = fixtures.store.getGame(gameId)
        assertNotNull(settledGame, "Game must remain available while the match settlement presentation is pending.")
        assertTrue(settledGame.isMatchOver)
        assertEquals(PendingGameTransition.ReturnToRoom, settledGame.pendingTransition)
        assertTrue(fixtures.coordinator.resumePendingGameTransition(gameId))

        assertNull(fixtures.store.getGame(gameId), "Game record must be removed once the match ends.")
        val room = fixtures.store.getRoom(gameId)
        assertNotNull(room, "Table must become a Room again once the match ends.")
        assertEquals(hostId, room.hostId, "Original room host must be preserved across the round trip.")
        assertEquals(playerIds.toSet(), room.playerIds.toSet())
        assertEquals(aiStrategyKeys, room.aiPlayerStrategyKeys)
        assertEquals(playerIds.toSet() - hostId, room.readyPlayerIds.toSet(), "Only non-host AI seats belong in the ready set.")
        assertTrue(room.canStart, "An all-AI room must remain ready to start without counting its host twice.")
    }
}
