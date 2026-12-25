package com.doublemoon1119.mahjongcraft.flow.server.game.command

import com.doublemoon1119.mahjongcraft.ai.MahjongAiStrategyRegistryImpl
import com.doublemoon1119.mahjongcraft.ai.api.extension.v0.AiDecisionContext
import com.doublemoon1119.mahjongcraft.ai.api.extension.v0.AiDecisionPhase
import com.doublemoon1119.mahjongcraft.ai.api.extension.v0.MahjongAiStrategy
import com.doublemoon1119.mahjongcraft.ai.api.extension.v0.MahjongAiStrategyDefinition
import com.doublemoon1119.mahjongcraft.flow.common.error.platform.ExtensionFailurePolicy
import com.doublemoon1119.mahjongcraft.flow.common.game.history.HistoryEventDraft
import com.doublemoon1119.mahjongcraft.flow.common.game.history.HistoryFact
import com.doublemoon1119.mahjongcraft.flow.common.game.history.platform.HistoryOutboxEvent
import com.doublemoon1119.mahjongcraft.flow.common.game.model.Game
import com.doublemoon1119.mahjongcraft.flow.common.game.model.GameCommand
import com.doublemoon1119.mahjongcraft.flow.common.game.model.GameConfig
import com.doublemoon1119.mahjongcraft.flow.common.game.model.GameFlowConfig
import com.doublemoon1119.mahjongcraft.flow.common.game.model.PendingGameTransition
import com.doublemoon1119.mahjongcraft.flow.common.game.model.PendingRuleDecision
import com.doublemoon1119.mahjongcraft.flow.common.game.model.RuleDecisionConfig
import com.doublemoon1119.mahjongcraft.flow.common.game.model.RuleDecisionInputSpec
import com.doublemoon1119.mahjongcraft.flow.common.game.model.RuleDecisionStep
import com.doublemoon1119.mahjongcraft.flow.common.game.model.RuleDecisionTiming
import com.doublemoon1119.mahjongcraft.flow.common.game.model.platform.GameAbortReasonIds
import com.doublemoon1119.mahjongcraft.flow.common.game.random.MatchSeed
import com.doublemoon1119.mahjongcraft.flow.common.game.service.GamePresentationBusyGate
import com.doublemoon1119.mahjongcraft.flow.common.result.Outcome
import com.doublemoon1119.mahjongcraft.flow.server.api.extension.v0.RuleDecisionResolution
import com.doublemoon1119.mahjongcraft.flow.server.api.extension.v0.RuleDecisionResolver
import com.doublemoon1119.mahjongcraft.flow.server.game.abort.AbortGameUseCase
import com.doublemoon1119.mahjongcraft.flow.server.game.abort.GameAbortEffects
import com.doublemoon1119.mahjongcraft.flow.server.game.abort.GameAbortHandler
import com.doublemoon1119.mahjongcraft.flow.server.game.automation.AiDecisionExecutor
import com.doublemoon1119.mahjongcraft.flow.server.game.automation.AiTurnDriver
import com.doublemoon1119.mahjongcraft.flow.server.game.automation.AutomaticGameCommandResolver
import com.doublemoon1119.mahjongcraft.flow.server.game.automation.ForcedAutoPlayDriver
import com.doublemoon1119.mahjongcraft.flow.server.game.cleanup.GameFailureDiagnosticsReporter
import com.doublemoon1119.mahjongcraft.flow.server.game.conclusion.RoundConclusionClaims
import com.doublemoon1119.mahjongcraft.flow.server.game.decision.EndContinuationPresentationWaitUseCase
import com.doublemoon1119.mahjongcraft.flow.server.game.decision.GameDecisionAuthorityResolver
import com.doublemoon1119.mahjongcraft.flow.server.game.decision.GameDecisionAvailabilityService
import com.doublemoon1119.mahjongcraft.flow.server.game.decision.GameDecisionTimerManager
import com.doublemoon1119.mahjongcraft.flow.server.game.decision.GetLegalActionsUseCase
import com.doublemoon1119.mahjongcraft.flow.server.game.decision.PlayerDecisionTimerFactory
import com.doublemoon1119.mahjongcraft.flow.server.game.declaration.DeclareKanUseCase
import com.doublemoon1119.mahjongcraft.flow.server.game.declaration.DeclareTsumoUseCase
import com.doublemoon1119.mahjongcraft.flow.server.game.history.HistoryTilePresentationResolverImpl
import com.doublemoon1119.mahjongcraft.flow.server.game.policy.GameVisibilityPolicyImpl
import com.doublemoon1119.mahjongcraft.flow.server.game.preference.HandSortPreferenceStore
import com.doublemoon1119.mahjongcraft.flow.server.game.presence.MatchAbsenceSettings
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
import com.doublemoon1119.mahjongcraft.flow.server.game.start.RoundStartAutoResolver
import com.doublemoon1119.mahjongcraft.flow.server.game.start.StartGameUseCase
import com.doublemoon1119.mahjongcraft.flow.server.game.start.singleResolverRegistry
import com.doublemoon1119.mahjongcraft.flow.server.game.step.GameplayAdmission
import com.doublemoon1119.mahjongcraft.flow.server.game.step.PostActionExhaustiveDrawResolverRegistry
import com.doublemoon1119.mahjongcraft.flow.server.game.turn.DiscardTileUseCase
import com.doublemoon1119.mahjongcraft.flow.server.game.turn.DrawTileUseCase
import com.doublemoon1119.mahjongcraft.flow.server.membership.repository.PlayerMembershipRepositoryImpl
import com.doublemoon1119.mahjongcraft.flow.server.room.RoomAiStrategies
import com.doublemoon1119.mahjongcraft.flow.server.room.repository.RoomRepositoryImpl
import com.doublemoon1119.mahjongcraft.flow.server.room.usecase.AddAiPlayerUseCase
import com.doublemoon1119.mahjongcraft.flow.server.room.usecase.CreateRoomUseCase
import com.doublemoon1119.mahjongcraft.flow.server.state.AuthoritativeStateSnapshot
import com.doublemoon1119.mahjongcraft.flow.server.state.AuthoritativeStateStore
import com.doublemoon1119.mahjongcraft.flow.server.state.AuthoritativeStateUpdate
import com.doublemoon1119.mahjongcraft.flow.server.state.installRecordingSaveTarget
import com.doublemoon1119.mahjongcraft.flow.server.state.venue.updateVenue
import com.doublemoon1119.mahjongcraft.flow.server.time.MonotonicClockImpl
import com.doublemoon1119.mahjongcraft.logic.base.GameAction
import com.doublemoon1119.mahjongcraft.logic.base.Hand
import com.doublemoon1119.mahjongcraft.logic.base.Tile
import com.doublemoon1119.mahjongcraft.logic.base.Wind
import com.doublemoon1119.mahjongcraft.logic.config.MahjongRuleConfig
import com.doublemoon1119.mahjongcraft.logic.module.MahjongRuleModule
import com.doublemoon1119.mahjongcraft.logic.registry.platform.MahjongModuleRegistryImpl
import com.doublemoon1119.mahjongcraft.logic.table.RoundConclusion
import com.doublemoon1119.mahjongcraft.logic.table.TableState
import com.doublemoon1119.mahjongcraft.logic.table.TurnPhase
import com.doublemoon1119.mahjongcraft.rules.riichi.extension.RiichiMahjongExtension
import com.doublemoon1119.mahjongcraft.rules.riichi.logic.config.RiichiExhaustiveDrawReason
import com.doublemoon1119.mahjongcraft.rules.riichi.logic.config.RiichiGameLength
import com.doublemoon1119.mahjongcraft.rules.riichi.logic.config.RiichiRuleConfig
import com.doublemoon1119.mahjongcraft.rules.riichi.logic.config.RiichiRuleModuleIds
import com.doublemoon1119.mahjongcraft.rules.riichi.testing.FakeRiichiTableStateFactory
import com.doublemoon1119.mahjongcraft.rules.riichi.testing.riichiDeclarationComponents
import com.doublemoon1119.mahjongcraft.rules.taiwan.flow.server.TaiwanFlowerRuleDecisionResolver
import com.doublemoon1119.mahjongcraft.rules.taiwan.logic.config.TaiwanRuleConfig
import com.doublemoon1119.mahjongcraft.rules.taiwan.logic.flower.TaiwanFlowerRuleDecisionIds
import com.doublemoon1119.mahjongcraft.rules.taiwan.logic.tile.TaiwanTileTypes
import com.doublemoon1119.mahjongcraft.rules.testing.bundledCoreExtensionRegistries
import com.doublemoon1119.mahjongcraft.rules.testing.bundledWinCelebrationCueResolverRegistry
import com.doublemoon1119.mahjongcraft.rules.testing.emptyAiStrategyServices
import com.doublemoon1119.mahjongcraft.rules.testing.registerBundledRuleModules
import com.doublemoon1119.mahjongcraft.testing.flow.common.game.repository.componentValidatedGameRepository
import com.doublemoon1119.mahjongcraft.testing.flow.common.game.service.FakeGamePresentationBusyGate
import com.doublemoon1119.mahjongcraft.testing.flow.common.game.service.FakeGamePresentationPublisher
import com.doublemoon1119.mahjongcraft.testing.flow.common.game.testMatchSeed
import com.doublemoon1119.mahjongcraft.testing.flow.server.RuleDecisionTestUseCases
import com.doublemoon1119.mahjongcraft.testing.flow.server.emptyRuleDecisionResolverRegistry
import com.doublemoon1119.mahjongcraft.testing.flow.server.observer.RecordingObserverVenueSynchronizer
import com.doublemoon1119.mahjongcraft.testing.logic.base.FakeIdentifiedTileFactory
import com.doublemoon1119.mahjongcraft.testing.logic.table.FakeDiscardPile
import com.doublemoon1119.mahjongcraft.testing.logic.table.FakeMahjongPlayerFactory
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.CoroutineStart
import kotlinx.coroutines.Deferred
import kotlinx.coroutines.async
import kotlinx.coroutines.test.runTest
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertNotEquals
import kotlin.test.assertNotNull
import kotlin.test.assertNull
import kotlin.test.assertTrue
import kotlin.time.Duration.Companion.seconds
import kotlin.uuid.Uuid
/**
 * 驗證創建房間、加入 AI、開局、完成對局、返回房間及再次開局的完整生命週期。
 * 房間與遊戲用例共用同一個 [AuthoritativeStateStore]，檢查房主、座位、準備狀態與新對局分數。
 *
 * 兩場對局都以固定種子開局，搭配固定決策的 [FakeAiStrategy]，每次執行產生相同對局。斷言著重狀態轉換，
 * 不依賴特定牌序。
 */
class RoomToRoomFullLifecycleIntegrationTest {

    /**
     * 串接房間、遊戲與決策流程的測試依賴。
     *
     * @param historyRecordingEnabled 是否保留權威交易的待寫歷史事件。
     * @param resolverRegistry 規則提供的選擇流程；預設沒有任何規則選擇。
     * @param busyGate 取代 [presentationBusyGate] 給協調器與決策計時使用的呈現忙碌查詢。
     * @property ruleAbortRequests 規則選擇違反契約時要求中止的原因。
     * @property store 房間與對局共用的權威狀態儲存區。
     * @property commits 開始記錄後每次提交的權威狀態，依提交順序排列，見 [recordCommits]。
     * @property gameRepo 權威遊戲儲存庫。
     * @property roomRepo 權威房間儲存庫。
     * @property membershipRepo 玩家成員關係儲存庫。
     * @property presentationPublisher 收集呈現請求的測試發佈器。
     * @property winPresentationHandoff 保存和牌呈現交接資料的元件。
     * @property presentationBusyGate 控制呈現忙碌狀態的測試閘門。
     * @property moduleRegistry 提供內建規則的模組登錄表。
     * @property handSortPreferenceStore 玩家理牌偏好儲存區。
     * @property createRoomUseCase 建立房間的用例。
     * @property addAiPlayerUseCase 加入 AI 玩家的用例。
     * @property startGameUseCase 將房間轉為對局的用例。
     * @property postActionExhaustiveDrawResolverRegistry 動作完成後的途中流局解析器。
     * @property winSettlementDetailResolverRegistry 和牌詳情解析器。
     * @property extensionCommandExecutor 執行規則擴充命令的元件。
     * @property router 分派玩家命令的路由。
     * @property getLegalActionsUseCase 查詢合法動作的用例。
     * @property aiStrategyRegistry 提供固定決策策略的登錄表。
     * @property aiTurnDriver 建立 AI 決策情境與命令的驅動器。
     * @property clock 決策計時使用的單調時鐘。
     * @property decisionTimerManager 管理玩家決策時間的元件。
     * @property coordinator 推進用例與局間流程的協調器。
     */
    private class Fixtures(
        historyRecordingEnabled: Boolean = false,
        resolverRegistry: RuleDecisionResolverRegistry = emptyRuleDecisionResolverRegistry(),
        busyGate: GamePresentationBusyGate? = null,
    ) {
        /** 規則選擇違反契約時要求中止的原因，依要求順序排列。這組依賴的規則選擇不真的中止對局。 */
        val ruleAbortRequests = mutableListOf<String>()

        val store = AuthoritativeStateStore(
            historyRecordingEnabled = historyRecordingEnabled,
            maxPendingHistoryEvents = 20_000,
            enforcesVenueWriteProofs = true,
            tilePresentationResolver = bundledCoreExtensionRegistries().let { HistoryTilePresentationResolverImpl(it.moduleRegistry, it.componentRegistry) },
        )
        val commits = mutableListOf<AuthoritativeStateSnapshot>()

        /** 回房等待點收到的場地、場次，以及當時場地是否仍是那一場對局而且還沒有房間。 */
        val returnHolds = mutableListOf<Triple<Uuid, Uuid, Boolean>>()

        /** 回房等待點記錄之後額外執行的等待。 */
        var onReturnHold: (suspend () -> Unit)? = null
        val gameRepo = componentValidatedGameRepository(store, bundledCoreExtensionRegistries().componentRegistry)
        val roomRepo = RoomRepositoryImpl(store)
        val membershipRepo = PlayerMembershipRepositoryImpl()
        val presentationPublisher = FakeGamePresentationPublisher()
        val winPresentationHandoff = WinPresentationHandoff()
        val presentationBusyGate = FakeGamePresentationBusyGate()
        val moduleRegistry = MahjongModuleRegistryImpl().also(::registerBundledRuleModules)
        val handSortPreferenceStore = HandSortPreferenceStore()

        val aiStrategyRegistry = MahjongAiStrategyRegistryImpl(defaultKey = FakeAiStrategy.KEY, services = emptyAiStrategyServices()).apply {
            register(MahjongAiStrategyDefinition(FakeAiStrategy.KEY) { FakeAiStrategy() })
        }
        val roomAiStrategies = RoomAiStrategies(aiStrategyRegistry, moduleRegistry)
        val createRoomUseCase = CreateRoomUseCase(store, membershipRepo, roomAiStrategies)
        val addAiPlayerUseCase = AddAiPlayerUseCase(roomRepo, roomAiStrategies)
        val winSettlementDetailResolverRegistry = WinSettlementDetailResolverRegistry(bundledCoreExtensionRegistries().componentRegistry, ExtensionFailurePolicy.Default, WinSettlementDetailFailureReporter.NONE).apply {
            RiichiMahjongExtension.registerWinSettlementDetailResolvers(this)
            freeze()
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
            abortGameHandler = GameAbortHandler { _, reasonId, _ -> false.also { ruleAbortRequests += reasonId } },
        )
        val startGameUseCase = StartGameUseCase(
            authoritativeStateStore = store,
            moduleRegistry = moduleRegistry,
            handSortPreferenceStore = handSortPreferenceStore,
            presentationPublisher = presentationPublisher,
            componentRegistry = bundledCoreExtensionRegistries().componentRegistry,
            resolverRegistry = ruleDecisions.resolverRegistry,
            failurePolicy = ExtensionFailurePolicy.Default,
        )

        val postActionExhaustiveDrawResolverRegistry = PostActionExhaustiveDrawResolverRegistry().apply {
            RiichiMahjongExtension.registerPostActionExhaustiveDrawResolvers(this)
            freeze()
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
        val clock = MonotonicClockImpl()
        val decisionTimerManager = GameDecisionTimerManager(
            gameRepository = gameRepo,
            authorityResolver = GameDecisionAuthorityResolver(),
            timerFactory = PlayerDecisionTimerFactory(clock),
            clock = clock,
        )
        val decisionAvailabilityService = GameDecisionAvailabilityService(
            busyGate = busyGate ?: presentationBusyGate,
            timerManager = decisionTimerManager,
            synchronizer = RecordingObserverVenueSynchronizer(),
        )
        val advanceRoundUseCase = AdvanceRoundUseCase(
            gameRepository = gameRepo,
            moduleRegistry = moduleRegistry,
            handSortPreferenceStore = handSortPreferenceStore,
            presentationPublisher = presentationPublisher,
            componentRegistry = bundledCoreExtensionRegistries().componentRegistry,
            resolverRegistry = ruleDecisions.resolverRegistry,
            abortGameHandler = ruleDecisions.abortGameHandler,
            absenceSettings = MatchAbsenceSettings.DISABLED,
            failurePolicy = ExtensionFailurePolicy.Default,
        )
        val roundConclusionClaims = RoundConclusionClaims()
        val coordinator = GameFlowCoordinator(
            gameplayAdmission = GameplayAdmission.ALWAYS,
            humanCommandObserver = HumanCommandObserver.NONE,
            claims = roundConclusionClaims,
            returnToRoomHold = ReturnToRoomHold { venueId, matchId ->
                returnHolds += Triple(venueId, matchId, store.getGame(venueId)?.matchId == matchId && store.getRoom(venueId) == null)
                onReturnHold?.invoke()
            },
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
                diagnostics = GameFailureDiagnosticsReporter.NONE,
                failurePolicy = ExtensionFailurePolicy.Default,
            ),
            advanceRoundUseCase = advanceRoundUseCase,
            returnToRoomUseCase = ReturnToRoomUseCase(
                authoritativeStateStore = store,
                presentationPublisher = presentationPublisher,
                diagnostics = GameFailureDiagnosticsReporter.NONE,
                failurePolicy = ExtensionFailurePolicy.Default,
            ),
            aiTurnDriver = aiTurnDriver,
            forcedAutoPlayDriver = ForcedAutoPlayDriver(AutomaticGameCommandResolver(moduleRegistry)),
            decisionAvailabilityService = decisionAvailabilityService,
            presentationBusyGate = busyGate ?: presentationBusyGate,
            abortGameUseCase = AbortGameUseCase(
                store = store,
                presentation = presentationPublisher,
                winHandoff = winPresentationHandoff,
                effects = GameAbortEffects.NONE,
                moduleRegistry = moduleRegistry,
                diagnostics = GameFailureDiagnosticsReporter.NONE,
                failurePolicy = ExtensionFailurePolicy.Default,
            ),
            automaticCommandResolver = AutomaticGameCommandResolver(moduleRegistry),
            diagnostics = GameFailureDiagnosticsReporter.NONE,
            ruleDecisionAiDriver = ruleDecisions.aiDriver,
            advanceAutomaticRuleDecisionUseCase = ruleDecisions.advanceAutomatic,
            beginRuleDecisionUseCase = ruleDecisions.begin,
            failurePolicy = ExtensionFailurePolicy.Default,
        )
    }

    /**
     * 驗證完整生命週期：創房 → 房主加 3 個固定邏輯 AI → 開局 → 打完整場東風戰（4 局）→ 自動退回房間
     * → 房間狀態正確（房主不變、玩家與 AI 策略保留、AI 維持準備、房主需要重新準備以外可以直接再開局）
     * → 成功開出第二場全新對局。
     */
    @Test
    fun `test full room to game to room to game lifecycle for east-only`() = runTest {
        testFullLifecycle(RiichiGameLength.East, matchSeeds = testMatchSeed(1) to testMatchSeed(2))
    }

    /**
     * 跟上面東風戰同一套驗證，改用半莊（東南風，8 局，含可能的連莊會更長）——`isMatchOver` 判斷本身
     * 通用於 `RiichiGameLength` 任何 `totalRounds`（見 `TableState.advanceRound`），這裡只是把「真的
     * 連續打完好幾局、含場風輪轉」這條路徑也走一次自動測試，不是另外寫一套邏輯。
     */
    @Test
    fun `test full room to game to room to game lifecycle for two-winds`() = runTest {
        testFullLifecycle(RiichiGameLength.TwoWinds, matchSeeds = testMatchSeed(3) to testMatchSeed(4))
    }

    /**
     * 開局一提交，另一個自動推進就接著執行：第一個動作是局前流程，不是 AI 莊家先行動。
     * 規則在每局開始時開一個不需玩家輸入的步驟；房主坐最後，莊家是 AI。
     * 開局的那一次提交本身就帶著局前視窗，其他推進在提交之後任何時刻讀到的都是已開視窗的對局。
     */
    @Test
    fun `an advance right after the opening handles the round start window first`() = runTest {
        val fixtures = Fixtures(historyRecordingEnabled = true, resolverRegistry = singleResolverRegistry(RoundStartAutoResolver))
        val (roomId, hostId, aiIds) = fixtures.openRoomWithAi()
        fixtures.recordCommits()

        assertTrue(fixtures.startGameUseCase(roomId, hostId, seatOrder = aiIds + hostId, matchSeed = testMatchSeed(5)) is Outcome.Success)
        assertEquals(RuleDecisionTiming.ROUND_START, fixtures.firstCommitted(roomId) { true }.pendingRuleDecision?.timing)
        assertTrue(fixtures.gameRepo.getGame(roomId)?.tableState?.dealerPlayerId in aiIds)
        fixtures.coordinator.advanceAutomatedPlayerStep(roomId)

        assertRoundStartHandledBeforeActions(fixtures.store.snapshot().historyRecordingState.pendingEvents.map { it.fact })
    }

    /**
     * 換局用例從獨立入口提交新局後，另一個自動推進接著執行：新局的第一個動作是局前流程，不是 AI 莊家先行動。
     * 正常的換局經協調器的轉移鎖序列化，這裡直接呼叫用例，驗證新局的那一次提交本身就帶著局前視窗。
     */
    @Test
    fun `an advance right after the next round handles the round start window first`() = runTest {
        val fixtures = Fixtures(historyRecordingEnabled = true, resolverRegistry = singleResolverRegistry(RoundStartAutoResolver))
        val (roomId, hostId, aiIds) = fixtures.openRoomWithAi()
        assertTrue(fixtures.startGameUseCase(roomId, hostId, seatOrder = aiIds + hostId, matchSeed = testMatchSeed(6)) is Outcome.Success)
        // 協調器在續打和牌呈現期間不接續換局，讓第一局停在待換局。
        fixtures.presentationBusyGate.setPresentingContinuingWin(roomId, true)
        fixtures.playUntilRoundTransition(roomId, hostId)
        fixtures.presentationBusyGate.setPresentingContinuingWin(roomId, false)
        val waiting = checkNotNull(fixtures.gameRepo.getGame(roomId))
        val firstRound = waiting.tableState.roundSerial
        fixtures.recordCommits()

        assertTrue(fixtures.advanceRoundUseCase(waiting) is Outcome.Success)
        val nextRound = fixtures.firstCommitted(roomId) { it.tableState.roundSerial != firstRound }
        assertEquals(RuleDecisionTiming.ROUND_START, nextRound.pendingRuleDecision?.timing)
        assertTrue(fixtures.gameRepo.getGame(roomId)?.tableState?.roundSerial != firstRound)
        assertTrue(fixtures.gameRepo.getGame(roomId)?.tableState?.dealerPlayerId in aiIds)
        fixtures.coordinator.advanceAutomatedPlayerStep(roomId)

        val facts = fixtures.store.snapshot().historyRecordingState.pendingEvents.map { it.fact }
        assertRoundStartHandledBeforeActions(facts.drop(facts.indexOfFirst { it is HistoryFact.RoundStarted }))
    }

    /**
     * 結束本局的和牌補摘要的寫入採用之後，和牌呈現在仍持有場地時同步排入。排入當下開始的同一場地換場寫入要等這次持有結束，
     * 所以舊的一場的和牌呈現一定在換場採用之前排入；之後舊的換局排定讀到新的一場，不改變它。
     */
    @Test
    fun `a concluded win is presented before a replacement queued at its hand off is adopted`() = runTest {
        val fixtures = Fixtures()
        val gameId = Uuid.random()
        val winnerId = Uuid.random()
        val seeded = Game(tableState = daisangenTsumoTable(gameId, winnerId), flowConfig = GameFlowConfig(), matchSeed = testMatchSeed(0))
        fixtures.store.updateVenue(gameId) { state -> AuthoritativeStateUpdate(state.copy(games = state.games + (gameId to seeded)), Unit) }
        fixtures.recordCommits()
        val events = mutableListOf<String>()
        var replacement: Deferred<Game>? = null
        var replacementWaitedAtHandOff: Boolean? = null
        fixtures.presentationPublisher.onPresented = { operation, presentedGameId ->
            if (operation == "publishWinPresentation" && presentedGameId == gameId) {
                events += "presented"
                // 排入當下另起一筆同一場地的換場寫入，執行到第一次掛起為止。
                val replacing = async(start = CoroutineStart.UNDISPATCHED) {
                    fixtures.store.updateVenue(gameId) { state ->
                        val replaced = checkNotNull(state.games[gameId]).copy(matchId = Uuid.random())
                        AuthoritativeStateUpdate(state.copy(games = state.games + (gameId to replaced)), replaced)
                    }.also { events += "replaced" }
                }
                replacementWaitedAtHandOff = !replacing.isCompleted
                replacement = replacing
            }
        }

        val result = fixtures.coordinator.dispatch(gameId, winnerId, GameCommand.Tsumo)

        assertTrue(result.applied)
        assertEquals(true, replacementWaitedAtHandOff, "The replacement should wait for the venue held at the hand off")
        val replaced = assertNotNull(replacement).await()
        assertEquals(listOf("presented", "replaced"), events)
        assertEquals(listOf(seeded.matchId), fixtures.presentationPublisher.getPresentedMatches(gameId).filter { it.operation == "publishWinPresentation" }.map { it.matchId })
        // 換場提交之後沒有任何寫入改變新的一場。
        assertEquals(fixtures.firstCommitted(gameId) { it.matchId == replaced.matchId }, fixtures.store.getGame(gameId))
        assertEquals(0, fixtures.store.venueWrites.registeredVenueCount)
    }

    /**
     * 東家輪到自己、摸到紅中可自摸大三元的四人桌，東風戰。
     *
     * @param tableId 桌子。
     * @param winnerId 東家。
     * @return 桌況。
     */
    private fun daisangenTsumoTable(tableId: Uuid, winnerId: Uuid): TableState {
        // 中中、發發發、白白白、123m、55p，摸到中。
        val tiles = listOf(
            Tile.Honor.Red, Tile.Honor.Red,
            Tile.Honor.Green, Tile.Honor.Green, Tile.Honor.Green,
            Tile.Honor.White, Tile.Honor.White, Tile.Honor.White,
            Tile.Numeric(Tile.Suit.Character, 1),
            Tile.Numeric(Tile.Suit.Character, 2),
            Tile.Numeric(Tile.Suit.Character, 3),
            Tile.Numeric(Tile.Suit.Dot, 5),
            Tile.Numeric(Tile.Suit.Dot, 5),
        )
        val winner = FakeMahjongPlayerFactory.create(
            id = winnerId,
            initialSeat = Wind.EAST,
            hand = Hand(tiles = tiles.map { FakeIdentifiedTileFactory.create(it) }, lastDrawn = FakeIdentifiedTileFactory.create(Tile.Honor.Red)),
            discardPile = FakeDiscardPile().discardTile(FakeIdentifiedTileFactory.create(Tile.Honor.South)),
            components = riichiDeclarationComponents(),
        ).copy(score = 25000)
        val others = listOf(Wind.SOUTH, Wind.WEST, Wind.NORTH).map { wind ->
            FakeMahjongPlayerFactory.create(initialSeat = wind, components = riichiDeclarationComponents()).copy(score = 25000)
        }
        return FakeRiichiTableStateFactory.create(
            id = tableId,
            players = listOf(winner) + others,
            config = RiichiRuleConfig(gameLength = RiichiGameLength.East),
            currentPlayerIndex = 0,
        )
    }

    /**
     * 回房流程在回房前的等待點停住時，同一場地照常換上另一場同樣排定回房的對局：等待不佔住場地，換場立刻完成；等待結束後舊的回房
     * 不把新的一場轉回房間，也不留下回房事實或清桌。先以沒有換場的同一流程確認等待結束後會回房。
     */
    @Test
    fun `a return held before it runs neither delays nor returns a replacement match`() = runTest {
        for (replaces in listOf(false, true)) {
            val case = "replaces: $replaces"
            val fixtures = Fixtures(historyRecordingEnabled = true)
            val gameId = Uuid.random()
            fixtures.seed(roundEndGame(gameId, Uuid.random(), Uuid.random()).copy(isMatchOver = true, pendingTransition = PendingGameTransition.ReturnToRoom))
            fixtures.recordCommits()
            val entered = CompletableDeferred<Unit>()
            val release = CompletableDeferred<Unit>()
            fixtures.onReturnHold = {
                entered.complete(Unit)
                release.await()
            }

            val advancing = async { fixtures.coordinator.advanceAutomatedPlayerStep(gameId) }
            entered.await()
            var replacement: Game? = null
            var historyAfterReplacement: List<Any>? = null
            if (replaces) {
                val current = checkNotNull(fixtures.store.getGame(gameId))
                val replacing = async(start = CoroutineStart.UNDISPATCHED) { fixtures.seed(current.copy(matchId = Uuid.random())) }
                assertTrue(replacing.isCompleted, "The held return does not hold the venue: $case")
                replacement = fixtures.store.getGame(gameId)
                historyAfterReplacement = fixtures.store.snapshot().historyRecordingState.pendingEvents.toList()
            }
            val clearsBefore = fixtures.presentationPublisher.getRemovedMatchClears(gameId)
            val commitsBefore = fixtures.commits.size
            release.complete(Unit)
            advancing.await()

            if (!replaces) {
                assertNull(fixtures.store.getGame(gameId), case)
                assertNotNull(fixtures.store.getRoom(gameId), case)
                continue
            }
            val replaced = assertNotNull(replacement, case)
            assertEquals(replaced, fixtures.store.getGame(gameId), case)
            assertNull(fixtures.store.getRoom(gameId), case)
            assertEquals(commitsBefore, fixtures.commits.size, "Nothing is adopted after the hold ends: $case")
            assertEquals(replaced, fixtures.commits.last().games[gameId], "The replacement is the last adopted write: $case")
            assertEquals(historyAfterReplacement, fixtures.store.snapshot().historyRecordingState.pendingEvents.toList(), case)
            assertEquals(clearsBefore, fixtures.presentationPublisher.getRemovedMatchClears(gameId), case)
            assertEquals(0, fixtures.store.venueWrites.registeredVenueCount, case)
        }
    }

    /**
     * 舊的一場掛著本局結算後的待完成流程，自動推進在恢復鎖內讀到它、取得收斂依據之後，同一場地換上新的一場。新的一場是下列任一種局面：
     *
     * - 掛著本局結算後的待完成流程，規則不開選擇：照常推進時會排定換局。
     * - 同上，規則會開一個等真人確認的選擇：照常推進時會開窗。
     * - 同上，規則開選擇時丟出失敗：照常推進時會要求中止這一場。
     * - 已開著只等真人確認的選擇：照常推進時本來就不行動，是沒有回應者的情形。
     *
     * 每種局面先以沒有換場的推進確認上面的行為，再驗證舊的推進不改變新的一場、不要求中止，也不留下任何呈現、清除或歷史事實；
     * 換場是最後一筆採用的寫入。
     */
    @Test
    fun `an advance whose recovery basis is captured on an earlier match leaves every shape of a new match alone`() = runTest {
        for (shape in ReplacementShape.entries) {
            val case = "shape: $shape"
            val humanId = Uuid.random()
            val aiId = Uuid.random()
            assertFreshAdvance(shape, shape.replace(roundEndGame(Uuid.random(), aiId, humanId).copy(matchId = Uuid.random()), humanId), case)

            val gate = ReplacingGate(FakeGamePresentationBusyGate())
            val fixtures = Fixtures(historyRecordingEnabled = true, resolverRegistry = shape.resolvers(humanId), busyGate = gate)
            val gameId = Uuid.random()
            fixtures.seed(roundEndGame(gameId, aiId, humanId))
            fixtures.recordCommits()
            var replacement: Game? = null
            var historyAfterReplacement: List<Any>? = null
            gate.onContinuingWinCheck = {
                // 恢復鎖內、讀到收斂依據之後的那一次檢查。
                if (fixtures.coordinator.recoveryLockUsers(gameId) == 1) {
                    gate.onContinuingWinCheck = null
                    val current = checkNotNull(fixtures.store.published.value.snapshot.games[gameId])
                    val next = shape.replace(current.copy(matchId = Uuid.random()), humanId)
                    val replacing = async(start = CoroutineStart.UNDISPATCHED) { fixtures.seed(next) }
                    check(replacing.isCompleted) { "The replacement should commit while the advance only holds its read" }
                    replacement = fixtures.store.published.value.snapshot.games[gameId]
                    historyAfterReplacement = fixtures.store.published.value.snapshot.historyRecordingState.pendingEvents.toList()
                }
            }
            val presentedBefore = fixtures.presentationPublisher.getPresentedMatches(gameId)
            val clearsBefore = fixtures.presentationPublisher.getRemovedMatchClears(gameId)

            assertFalse(fixtures.coordinator.advanceAutomatedPlayerStep(gameId), case)

            val replaced = assertNotNull(replacement, case)
            assertEquals(replaced, fixtures.store.getGame(gameId), case)
            assertEquals(replaced, fixtures.commits.last().games[gameId], "The replacement is the last adopted write: $case")
            assertEquals(historyAfterReplacement, fixtures.store.snapshot().historyRecordingState.pendingEvents.toList(), case)
            assertEquals(presentedBefore, fixtures.presentationPublisher.getPresentedMatches(gameId), case)
            assertEquals(clearsBefore, fixtures.presentationPublisher.getRemovedMatchClears(gameId), case)
            assertEquals(emptyList(), fixtures.ruleAbortRequests, case)
            assertEquals(0, fixtures.store.venueWrites.registeredVenueCount, case)
        }
    }

    /**
     * 沒有換場時，以 [shape] 的規則推進 [game] 一步，確認這種局面在照常推進時的行為。
     *
     * @param shape 局面。
     * @param game 這種局面的對局。
     * @param case 斷言訊息。
     */
    private suspend fun assertFreshAdvance(shape: ReplacementShape, game: Game, case: String) {
        val humanId = game.tableState.players[1].id
        val fixtures = Fixtures(historyRecordingEnabled = true, resolverRegistry = shape.resolvers(humanId))
        fixtures.seed(game)
        val seeded = assertNotNull(fixtures.store.getGame(game.id), case)
        fixtures.coordinator.advanceAutomatedPlayerStep(game.id)
        val advanced = fixtures.store.getGame(game.id)
        when (shape) {
            ReplacementShape.PENDING_WORK -> assertNotEquals(seeded.pendingTransition, assertNotNull(advanced, case).pendingTransition, "fresh: $case")
            ReplacementShape.OPENABLE_WINDOW -> assertEquals(RuleDecisionTiming.ROUND_END, assertNotNull(advanced, case).pendingRuleDecision?.timing, "fresh: $case")
            ReplacementShape.THROWING_RESOLVER -> assertEquals(listOf(GameAbortReasonIds.RULE_EXECUTION_FAILED), fixtures.ruleAbortRequests, "fresh: $case")
            ReplacementShape.WINDOW_WITHOUT_RESPONDER -> assertEquals(seeded, advanced, "fresh: $case")
        }
    }

    /**
     * 以新的一場寫入 [game]，帶開場的歷史事實。
     *
     * @param game 對局。
     */
    private suspend fun Fixtures.seed(game: Game) {
        store.updateVenue(game.id) { state ->
            AuthoritativeStateUpdate(
                state = state.copy(games = state.games + (game.id to game)),
                result = Unit,
                historyDraftsByVenueId = mapOf(game.id to listOf(matchStarted(game))),
            )
        }
    }

    /** 舊的推進取得收斂依據之後換上的新的一場的局面，見 `an advance whose recovery basis is captured on an earlier match leaves every shape of a new match alone`。 */
    private enum class ReplacementShape {
        PENDING_WORK,
        OPENABLE_WINDOW,
        WINDOW_WITHOUT_RESPONDER,
        THROWING_RESOLVER,
        ;

        /**
         * 新的一場使用的規則選擇流程。
         *
         * @param humanId 新的一場裡的真人玩家。
         * @return 規則選擇流程。
         */
        fun resolvers(humanId: Uuid): RuleDecisionResolverRegistry = when (this) {
            PENDING_WORK, WINDOW_WITHOUT_RESPONDER -> emptyRuleDecisionResolverRegistry()
            OPENABLE_WINDOW -> singleResolverRegistry(RoundEndConfirmationResolver(humanId, fails = false))
            THROWING_RESOLVER -> singleResolverRegistry(RoundEndConfirmationResolver(humanId, fails = true))
        }

        /**
         * 由換了場次的對局做出這個局面。
         *
         * @param base 換了場次、其餘與舊的一場相同的對局。
         * @param humanId 真人玩家。
         * @return 新的一場。
         */
        fun replace(base: Game, humanId: Uuid): Game = when (this) {
            WINDOW_WITHOUT_RESPONDER -> base.copy(
                pendingRuleDecision = PendingRuleDecision.open(
                    step = RuleDecisionStep(stepId = "test:human_only", stepIndex = 0, inputSpecsByPlayerId = mapOf(humanId to RuleDecisionInputSpec.Confirmation)),
                    timing = RuleDecisionTiming.ROUND_START,
                ),
            )

            else -> {
                val next = base.nextDecisionRevision()
                base.copy(pendingTransition = PendingGameTransition.BeginRoundEndDecision(instance = next), decisionRevision = next)
            }
        }
    }

    /**
     * 本局結算後請 [humanId] 確認的規則選擇流程。
     *
     * @property humanId 要確認的真人玩家。
     * @property fails 開選擇時是否丟出可隔離的失敗。
     */
    private class RoundEndConfirmationResolver(private val humanId: Uuid, private val fails: Boolean) : RuleDecisionResolver {
        override val ruleModuleId: String = RiichiRuleModuleIds.RIICHI

        override fun ruleDecisionConfig(ruleConfig: MahjongRuleConfig): RuleDecisionConfig = RuleDecisionConfig(30.seconds)

        override fun begin(timing: RuleDecisionTiming, tableState: TableState, ruleModule: MahjongRuleModule<*>): RuleDecisionStep? {
            if (timing != RuleDecisionTiming.ROUND_END) return null
            check(!fails) { "broken round end window" }
            return RuleDecisionStep(stepId = "test:round_end", stepIndex = 0, inputSpecsByPlayerId = mapOf(humanId to RuleDecisionInputSpec.Confirmation))
        }

        override fun resolve(tableState: TableState, decision: PendingRuleDecision, ruleModule: MahjongRuleModule<*>) = RuleDecisionResolution(tableState, nextStep = null)
    }

    /**
     * 待完成流程的檢查時執行 [onContinuingWinCheck] 的呈現忙碌查詢，其餘照 [delegate]。
     *
     * @property delegate 實際回答的查詢。
     */
    private class ReplacingGate(private val delegate: FakeGamePresentationBusyGate) : GamePresentationBusyGate by delegate {
        /** 下一次檢查時執行的動作。 */
        var onContinuingWinCheck: (() -> Unit)? = null

        override fun isPresentingContinuingWin(gameId: Uuid): Boolean {
            onContinuingWinCheck?.invoke()
            return delegate.isPresentingContinuingWin(gameId)
        }
    }

    /**
     * 本局以途中流局結束、掛著本局結算後待完成流程的四人桌，規則選擇有時間設定。
     *
     * @param gameId 場地。
     * @param aiId 莊家，由 [FakeAiStrategy] 操控。
     * @param humanId 南家，真人。
     * @return 對局。
     */
    private fun roundEndGame(gameId: Uuid, aiId: Uuid, humanId: Uuid): Game {
        val table = FakeRiichiTableStateFactory.create(
            id = gameId,
            players = listOf(
                FakeMahjongPlayerFactory.create(id = aiId, initialSeat = Wind.EAST),
                FakeMahjongPlayerFactory.create(id = humanId, initialSeat = Wind.SOUTH),
                FakeMahjongPlayerFactory.create(initialSeat = Wind.WEST),
                FakeMahjongPlayerFactory.create(initialSeat = Wind.NORTH),
            ),
            config = RiichiRuleConfig(),
            currentPlayerIndex = 0,
        )
        val roundEnd = PendingGameTransition.BeginRoundEndDecision(instance = 1L)
        return Game(
            tableState = table.copy(turnPhase = TurnPhase.RoundOver(RoundConclusion.AbortiveDraw(RiichiExhaustiveDrawReason.SuuchaRiichi))),
            flowConfig = GameFlowConfig(ruleDecision = RuleDecisionConfig(30.seconds)),
            matchSeed = testMatchSeed(0),
            aiPlayerStrategyKeys = mapOf(aiId to FakeAiStrategy.KEY),
            pendingTransition = roundEnd,
            decisionRevision = roundEnd.instance,
        )
    }

    /**
     * 新的一場開始的歷史事實。
     *
     * @param game 新的一場。
     * @return 歷史事件。
     */
    private fun matchStarted(game: Game): HistoryEventDraft = HistoryEventDraft(
        actorPlayerId = null,
        fact = HistoryFact.MatchStarted(game.tableState, game.flowConfig, game.aiPlayerStrategyKeys),
    )

    /**
     * 讓 AI 與房主行動，直到這一局結束、等著換局。
     *
     * @param gameId 對局。
     * @param hostId 房主。
     */
    private suspend fun Fixtures.playUntilRoundTransition(gameId: Uuid, hostId: Uuid) {
        val strategy = FakeAiStrategy()
        repeat(MAX_HOST_TURNS) {
            coordinator.driveAutomatedPlayers(gameId)
            if (gameRepo.getGame(gameId)?.pendingTransition == PendingGameTransition.AdvanceRound) return
            check(driveHostTurn(gameId, hostId, strategy)) { "Nobody could act before the round ended" }
        }
        error("The round did not end after $MAX_HOST_TURNS host turns")
    }

    /**
     * 台灣桌的開門牌是花時，莊家在局前補花步驟裡摸到它，並在第一輪補花時把它連同其他起手花一起補掉；
     * 即使開局一提交就有另一個自動推進接著執行，也不會先以一般摸牌摸到它。
     */
    @Test
    fun `a Taiwan opening flower is drawn and replaced in the round start step`() = runTest {
        val fixtures = Fixtures(historyRecordingEnabled = true, resolverRegistry = singleResolverRegistry(TaiwanFlowerRuleDecisionResolver))
        val config = GameConfig(ruleConfig = TaiwanRuleConfig(), flowConfig = GameFlowConfig(ruleDecision = RuleDecisionConfig(30.seconds)))
        val (roomId, hostId, aiIds) = fixtures.openRoomWithAi(config)
        val room = checkNotNull(fixtures.roomRepo.getRoom(roomId))
        // 找一副莊家是 AI、開門牌是花、起手也有花，而且沒有人湊到七張以上花（不會進入花胡選擇）的牌。
        val prepared = (0 until OPENING_FLOWER_SEED_SEARCH).firstNotNullOfOrNull { index ->
            val start = (fixtures.startGameUseCase.prepare(room, hostId, testMatchSeed(index), aiIds + hostId) as? Outcome.Success)?.value
            val table = start?.initializationResult?.tableState ?: return@firstNotNullOfOrNull null
            val openingTile = table.tileWall.draw().tile ?: return@firstNotNullOfOrNull null
            val flowersInHands = table.players.map { player -> player.hand.tiles.count { TaiwanTileTypes.isFlower(it.tile) } }
            start.takeIf {
                table.dealerPlayerId in aiIds &&
                    table.currentPlayer.id == table.dealerPlayerId &&
                    table.turnPhase == TurnPhase.AwaitingDraw &&
                    TaiwanTileTypes.isFlower(openingTile.tile) &&
                    flowersInHands.sum() > 0 &&
                    flowersInHands.max() + 1 < FLOWER_WIN_THRESHOLD
            }
        }
        val start = assertNotNull(prepared, "No seed below $OPENING_FLOWER_SEED_SEARCH deals a Taiwan opening flower to an AI dealer")
        val table = start.initializationResult.tableState
        val dealerId = table.dealerPlayerId
        val openingFlowerId = checkNotNull(table.tileWall.draw().tile).id

        fixtures.recordCommits()
        assertTrue(fixtures.startGameUseCase(roomId, hostId, preparedStart = start) is Outcome.Success)
        assertEquals(TaiwanFlowerRuleDecisionIds.PROCESS_FLOWERS, fixtures.firstCommitted(roomId) { true }.pendingRuleDecision?.stepId)
        val window = assertNotNull(fixtures.gameRepo.getGame(roomId)?.pendingRuleDecision)
        assertEquals(RuleDecisionTiming.ROUND_START, window.timing)
        assertEquals(TaiwanFlowerRuleDecisionIds.PROCESS_FLOWERS, window.stepId)
        fixtures.coordinator.advanceAutomatedPlayerStep(roomId)

        assertNull(assertNotNull(fixtures.gameRepo.getGame(roomId)).pendingRuleDecision)
        // 推進到第一個一般動作，確認它真的發生而且排在局前補花之後。
        repeat(MAX_STEPS_TO_FIRST_ACTION) {
            if (fixtures.store.snapshot().historyRecordingState.pendingEvents.any { it.fact is HistoryFact.ActionAccepted }) return@repeat
            fixtures.coordinator.advanceAutomatedPlayerStep(roomId)
        }
        val facts = fixtures.store.snapshot().historyRecordingState.pendingEvents.map { it.fact }
        val replacements = facts.filterIsInstance<HistoryFact.TileReplacementRoundResolved>().filter { it.timing == RuleDecisionTiming.ROUND_START }
        val firstRound = assertNotNull(replacements.firstOrNull { it.round.round == 1 }, "The round start flower replacement has a first round: $facts").round
        assertEquals(dealerId, firstRound.removals.first().playerId, "The dealer replaces first")
        assertTrue(openingFlowerId in firstRound.removals.first().tileIds, "The opening flower is replaced in the dealer's first round")
        assertTrue(facts.none { it is HistoryFact.ActionAccepted && it.action == GameAction.Draw }, "The opening tile is not taken by an ordinary draw: $facts")
        val lastReplacement = facts.indexOfLast { it is HistoryFact.TileReplacementRoundResolved }
        val firstAction = facts.indexOfFirst { it is HistoryFact.ActionAccepted }
        assertTrue(firstAction != -1, "The dealer acts after the round start flowers are replaced: $facts")
        assertTrue(lastReplacement < firstAction, "No player acts before the round start flowers are replaced")
    }

    /**
     * 開房並加入三位 AI。
     *
     * @param config 房間的遊戲設定。
     * @return 房間、房主與 AI 玩家。
     */
    private suspend fun Fixtures.openRoomWithAi(
        config: GameConfig = GameConfig(ruleConfig = RiichiRuleConfig(gameLength = RiichiGameLength.East)),
    ): Triple<Uuid, Uuid, List<Uuid>> {
        val hostId = Uuid.random()
        val roomId = Uuid.random()
        assertTrue(createRoomUseCase(roomId, hostId, config) is Outcome.Success)
        val aiIds = List(3) { (addAiPlayerUseCase(roomId, hostId, FakeAiStrategy.KEY) as Outcome.Success).value.aiId }
        return Triple(roomId, hostId, aiIds)
    }

    /** 開始記錄之後每次提交的權威狀態，見 [Fixtures.commits]。 */
    private suspend fun Fixtures.recordCommits() = store.installRecordingSaveTarget { commits += it }

    /**
     * 開始記錄之後，第一次提交出符合 [condition] 的 [venueId] 對局時的對局內容。
     *
     * @param venueId 場地。
     * @param condition 對局要符合的條件。
     * @return 那次提交的對局。
     */
    private fun Fixtures.firstCommitted(venueId: Uuid, condition: (Game) -> Boolean): Game = commits.firstNotNullOf { state -> state.games[venueId]?.takeIf(condition) }

    /**
     * 一局開始的事實之後，局前選擇視窗先開啟並自動結算，之後才有玩家動作。
     *
     * @param facts 從這一局開始的事實。
     */
    private fun assertRoundStartHandledBeforeActions(facts: List<HistoryFact>) {
        val started = facts.indexOfFirst { it is HistoryFact.RuleDecisionStarted }
        val resolved = facts.indexOfFirst { it is HistoryFact.RuleDecisionAutomaticallyResolved }
        val firstAction = facts.indexOfFirst { it is HistoryFact.ActionAccepted }
        assertTrue(started in 0 until resolved, "The round start window opens and resolves: $facts")
        assertTrue(firstAction == -1 || resolved < firstAction, "No player acts before the round start window resolves: ${facts.take(firstAction + 1)}")
    }

    /**
     * 執行兩場完整對局並收集各場的待寫歷史事件。每次呼叫都是新洗的牌，用來統計容量分布。
     *
     * @param gameLength 兩場對局使用的賽程長度。
     * @return 依對局完成順序排列的事件清單。
     */
    internal suspend fun measureFullLifecycle(gameLength: RiichiGameLength): List<List<HistoryOutboxEvent>> {
        val measurements = mutableListOf<List<HistoryOutboxEvent>>()
        testFullLifecycle(gameLength, matchSeeds = null to null) { measurements += it }
        return measurements
    }

    /**
     * 驗證同一房間連續完成兩場對局後仍可恢復房間狀態。
     *
     * @param gameLength 對局使用的賽程長度。
     * @param matchSeeds 第一場與第二場的對局種子。null 時以安全亂數產生。
     * @param recordMatch 每場結束後接收待寫歷史事件。null 表示不啟用歷史記錄。
     */
    private suspend fun testFullLifecycle(
        gameLength: RiichiGameLength,
        matchSeeds: Pair<MatchSeed?, MatchSeed?>,
        recordMatch: ((List<HistoryOutboxEvent>) -> Unit)? = null,
    ) {
        val fixtures = Fixtures(historyRecordingEnabled = recordMatch != null)
        val hostId = Uuid.random()
        val roomId = Uuid.random()
        val config = GameConfig(ruleConfig = RiichiRuleConfig(gameLength = gameLength))

        val createResult = fixtures.createRoomUseCase(roomId, hostId, config)
        assertTrue(createResult is Outcome.Success, "Room creation should succeed: $createResult")

        val aiIds = (1..3).map { index ->
            val addResult = fixtures.addAiPlayerUseCase(roomId, hostId, FakeAiStrategy.KEY)
            assertTrue(addResult is Outcome.Success, "Adding AI #$index should succeed: $addResult")
            addResult.value.aiId
        }.toSet()

        val room = fixtures.roomRepo.getRoom(roomId)
        assertNotNull(room)
        assertTrue(room.canStart, "Room should be startable once the host has 3 ready AI players.")

        val startResult = fixtures.startGameUseCase(roomId, hostId, matchSeed = matchSeeds.first)
        assertTrue(startResult is Outcome.Success, "Starting the game should succeed: $startResult")
        val gameId = startResult.value
        val firstMatchId = fixtures.store.getGame(gameId)!!.matchId
        assertEquals(roomId, gameId, "The game must reuse the room's own ID.")
        assertNull(fixtures.store.getRoom(roomId), "Room record must be gone once the game starts.")

        // 打完整場東風戰（4 局，含可能的連莊）——房主是真人身分（不是 AI），driveAutomatedPlayers
        // 不會替他行動，這裡用 playFullMatch 額外替房主套用跟 AI 完全相同的固定決策邏輯，交錯呼叫
        // driveAutomatedPlayers（推進 3 個 AI）與房主自己的回合，直到整場對局結束、場地真的退回房間。
        fixtures.playFullMatch(gameId, hostId)
        recordMatch?.invoke(fixtures.store.snapshot().historyRecordingState.pendingEvents.filter { it.matchId == firstMatchId })

        assertNull(fixtures.store.getGame(gameId), "Game record must be removed once the match ends.")
        assertEquals(listOf(Triple(roomId, firstMatchId, true)), fixtures.returnHolds, "The return hold runs once, while the venue is still the match.")
        val roomAfterMatch = fixtures.store.getRoom(roomId)
        assertNotNull(roomAfterMatch, "The venue must hold a Room again once the match ends.")
        assertEquals(hostId, roomAfterMatch.hostId, "Original host must be preserved across the round trip.")
        assertEquals(setOf(hostId) + aiIds, roomAfterMatch.playerIds.toSet(), "All 4 original players must still be seated in the room.")
        assertEquals(aiIds, roomAfterMatch.readyPlayerIds.toSet(), "AI players must stay ready; only the human host isn't auto-readied.")
        assertTrue(roomAfterMatch.canStart, "Room must be immediately startable again (AI already ready, host doesn't need to ready).")

        // 重新開第二場對局，驗證真的能再打一次，不是卡在某個殘留狀態
        val secondStartResult = fixtures.startGameUseCase(roomId, hostId, matchSeed = matchSeeds.second)
        assertTrue(secondStartResult is Outcome.Success, "Starting a second game at the same venue should succeed: $secondStartResult")
        val secondGameId = secondStartResult.value
        assertEquals(roomId, secondGameId)

        val secondGame = fixtures.store.getGame(secondGameId)
        assertNotNull(secondGame)
        val secondMatchId = secondGame.matchId
        assertTrue(secondGame.tableState.players.all { it.score == config.ruleConfig.scoreConfig.initialScore }, "The second match must start with fresh initial scores, not carry over the first match's final scores.")
        assertEquals(1, secondGame.tableState.roundNumber, "The second match must start from round 1 again.")

        fixtures.playFullMatch(secondGameId, hostId)
        recordMatch?.invoke(fixtures.store.snapshot().historyRecordingState.pendingEvents.filter { it.matchId == secondMatchId })

        assertNull(fixtures.store.getGame(secondGameId), "Second match's game record must also be removed once it ends.")
        assertEquals(Triple(roomId, secondMatchId, true), fixtures.returnHolds.last(), "The return hold also runs before the second match returns.")
        assertNotNull(fixtures.store.getRoom(roomId), "The venue must hold a Room again after the second match too.")
    }

    /**
     * 交錯呼叫 [GameFlowCoordinator.driveAutomatedPlayers]（推進所有 AI 玩家）與 [driveHostTurn]
     * （替真人房主套用跟 AI 完全相同的固定決策邏輯），直到整場對局結束、場地從 Game 轉回 Room 為止。
     *
     * 房主在 [Fixtures] 這一層是真正的真人身分（不是透過 `AddAiPlayerUseCase` 加入的 AI），
     * `driveAutomatedPlayers` 不會替他行動——這正是端對端測試「真的有一個人類玩家」這件事，不能
     * 跳過。
     *
     * @param gameId 要推進的遊戲識別碼。
     * @param hostId 由測試策略代為操作的真人房主識別碼。
     * @throws IllegalStateException AI 推進後房主無可執行決策，或超過 [MAX_HOST_TURNS] 仍未結束。
     */
    private suspend fun Fixtures.playFullMatch(gameId: Uuid, hostId: Uuid) {
        val strategy = FakeAiStrategy()
        repeat(MAX_HOST_TURNS) {
            coordinator.driveAutomatedPlayers(gameId)
            if (gameRepo.getGame(gameId) == null) return // 已經退回房間，對局結束
            if (!driveHostTurn(gameId, hostId, strategy)) {
                error("playFullMatch: neither the AI players nor the host had anything to do for game $gameId, but the match hasn't ended.")
            }
        }
        error("playFullMatch did not converge for game $gameId after $MAX_HOST_TURNS host turns.")
    }

    /**
     * 替 [hostId] 解出目前是否有反應／自己回合的決策要做，有的話比照 [AiTurnDriver] 的判斷順序
     * （搶槓反應 → 捨牌反應 → 自己回合）用 [strategy] 決定命令並透過測試用的 [dispatchThenDrive] 送出。
     *
     * @param gameId 要查詢與操作的遊戲識別碼。
     * @param hostId 真人房主識別碼。
     * @param strategy 替房主選擇動作的策略。
     * @return 是否已送出命令。不代表命令執行成功。無決策或遊戲不存在時為 false。
     */
    private suspend fun Fixtures.driveHostTurn(gameId: Uuid, hostId: Uuid, strategy: MahjongAiStrategy): Boolean {
        val game = gameRepo.getGame(gameId) ?: return false
        val state = game.tableState
        val visibilityPolicy = GameVisibilityPolicyImpl(moduleRegistry, componentRegistry = bundledCoreExtensionRegistries().componentRegistry)

        val pendingRobbingReaction = state.pendingRobbingReaction
        if (pendingRobbingReaction != null && hostId in pendingRobbingReaction.eligiblePlayerIds && hostId !in pendingRobbingReaction.responses) {
            val command = decideFor(gameId, game, hostId, AiDecisionPhase.RespondingToRobbing, strategy, visibilityPolicy)
            coordinator.dispatchThenDrive(gameId, hostId, command)
            return true
        }

        val pendingReaction = state.pendingReaction
        if (pendingReaction != null && hostId in pendingReaction.eligiblePlayerIds && hostId !in pendingReaction.responses) {
            val command = decideFor(gameId, game, hostId, AiDecisionPhase.RespondingToDiscard, strategy, visibilityPolicy)
            coordinator.dispatchThenDrive(gameId, hostId, command)
            return true
        }

        if (pendingRobbingReaction == null && pendingReaction == null && state.currentPlayer.id == hostId) {
            val current = state.currentPlayer
            val command = if (state.turnPhase == TurnPhase.AwaitingDraw) {
                GameCommand.Draw
            } else {
                decideFor(gameId, game, hostId, AiDecisionPhase.OwnTurn, strategy, visibilityPolicy)
            }
            coordinator.dispatchThenDrive(gameId, hostId, command)
            return true
        }

        return false
    }

    /**
     * 以指定快照及另外查詢的合法動作建立決策情境，直接呼叫策略。
     *
     * 此測試輔助函式不經 AI 決策執行器，也不提供正式驅動器的逾時與條件式提交保護。
     *
     * @param gameId 查詢合法動作的遊戲識別碼。
     * @param game 用於建立觀察者快照的遊戲。
     * @param playerId 要代為決策的玩家。
     * @param phase 本次決策階段。
     * @param strategy 選擇命令的策略。
     * @param visibilityPolicy 建立玩家可見快照的政策。
     * @return 策略選擇的命令。
     */
    private suspend fun Fixtures.decideFor(
        gameId: Uuid,
        game: Game,
        playerId: Uuid,
        phase: AiDecisionPhase,
        strategy: MahjongAiStrategy,
        visibilityPolicy: GameVisibilityPolicyImpl,
    ): GameCommand {
        val legalActionsResult = getLegalActionsUseCase(gameId, playerId)
        val legalActions = (legalActionsResult as? Outcome.Success)?.value ?: emptyList()
        val context = AiDecisionContext(
            snapshot = visibilityPolicy.snapshotFor(game, playerId),
            selfId = playerId,
            phase = phase,
            legalActions = legalActions,
            reactionId = game.tableState.pendingReaction?.id ?: game.tableState.pendingRobbingReaction?.id,
        )
        return strategy.decideGameCommand(context)
    }

    /** 測試推進的安全上限。 */
    private companion object {
        /** [playFullMatch] 的最大輪次上限，避免測試真的卡住時無限迴圈。 */
        const val MAX_HOST_TURNS = 2000

        /** 尋找開門牌是花的台灣牌局時，最多試幾個種子。 */
        const val OPENING_FLOWER_SEED_SEARCH = 500

        /** 補完花之後推進到第一個一般動作，最多推進幾步。 */
        const val MAX_STEPS_TO_FIRST_ACTION = 10

        /** 一家起手的花達到這個張數時，局前補花會先問花胡；測試挑選的牌局低於它。 */
        const val FLOWER_WIN_THRESHOLD = 7
    }

    /**
     * 整場對局測試用的固定策略：
     *
     * - 有自摸或榮和機會時和牌；他家反應無法榮和時跳過。
     * - 自己回合無法自摸時打出剛摸入的牌，沒有時打出第一張立牌。
     */
    private class FakeAiStrategy : MahjongAiStrategy {
        /** 策略註冊用識別碼。 */
        companion object {
            /** 生命週期測試使用的固定決策策略。 */
            const val KEY = "test:deterministic-lifecycle"
        }

        override suspend fun decideGameCommand(context: AiDecisionContext): GameCommand = when (context.phase) {
            AiDecisionPhase.RespondingToDiscard ->
                GameCommand.RespondToDiscard(
                    action = context.legalActions.firstOrNull { it is GameAction.Ron } ?: GameAction.Pass,
                    reactionId = checkNotNull(context.reactionId),
                )

            AiDecisionPhase.RespondingToRobbing ->
                GameCommand.RespondToRobbing(
                    action = context.legalActions.firstOrNull { it is GameAction.Ron } ?: GameAction.Pass,
                    reactionId = checkNotNull(context.reactionId),
                )

            AiDecisionPhase.OwnTurn -> {
                if (context.legalActions.contains(GameAction.Tsumo)) {
                    GameCommand.Tsumo
                } else {
                    val hand = context.snapshot.players.first { it.id == context.selfId }.hand
                    val tileId = hand.lastDrawn?.id ?: hand.standingTiles.first().id
                    GameCommand.Discard(tileId)
                }
            }
        }
    }
}
