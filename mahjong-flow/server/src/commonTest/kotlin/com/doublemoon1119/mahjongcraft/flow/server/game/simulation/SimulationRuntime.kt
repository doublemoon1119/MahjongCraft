package com.doublemoon1119.mahjongcraft.flow.server.game.simulation

import com.doublemoon1119.mahjongcraft.ai.ExtensionGameActionAiRegistry
import com.doublemoon1119.mahjongcraft.ai.MahjongAiStrategyRegistryImpl
import com.doublemoon1119.mahjongcraft.ai.RegisteredAiStrategyServices
import com.doublemoon1119.mahjongcraft.ai.RuleDecisionAiRegistry
import com.doublemoon1119.mahjongcraft.ai.expectation.OpponentModelRegistry
import com.doublemoon1119.mahjongcraft.flow.common.error.platform.ExtensionFailurePolicy
import com.doublemoon1119.mahjongcraft.flow.common.game.model.Game
import com.doublemoon1119.mahjongcraft.flow.common.game.model.PendingGameTransition
import com.doublemoon1119.mahjongcraft.flow.common.game.model.RuleDecisionConfig
import com.doublemoon1119.mahjongcraft.flow.common.game.model.RuleDecisionTiming
import com.doublemoon1119.mahjongcraft.flow.common.game.random.MatchSeed
import com.doublemoon1119.mahjongcraft.flow.server.game.abort.GameAbortHandler
import com.doublemoon1119.mahjongcraft.flow.server.game.automation.AiDecisionExecutor
import com.doublemoon1119.mahjongcraft.flow.server.game.automation.AiTurnDriver
import com.doublemoon1119.mahjongcraft.flow.server.game.automation.AutomaticGameCommandResolver
import com.doublemoon1119.mahjongcraft.flow.server.game.automation.ForcedAutoPlayDriver
import com.doublemoon1119.mahjongcraft.flow.server.game.automation.RuleDecisionAiDriver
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
import com.doublemoon1119.mahjongcraft.flow.server.game.presentation.ExhaustiveDrawSettlementPresentationService
import com.doublemoon1119.mahjongcraft.flow.server.game.presentation.RuleDecisionWinPresentationStager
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
import com.doublemoon1119.mahjongcraft.flow.server.game.round.ScheduleRoundConclusionStepUseCase
import com.doublemoon1119.mahjongcraft.flow.server.game.round.WinRoundContinuationResolverRegistry
import com.doublemoon1119.mahjongcraft.flow.server.game.ruledecision.AdvanceAutomaticRuleDecisionUseCase
import com.doublemoon1119.mahjongcraft.flow.server.game.ruledecision.BeginRuleDecisionUseCase
import com.doublemoon1119.mahjongcraft.flow.server.game.ruledecision.RuleDecisionResolverRegistry
import com.doublemoon1119.mahjongcraft.flow.server.game.ruledecision.SubmitRuleDecisionUseCase
import com.doublemoon1119.mahjongcraft.flow.server.game.start.ReturnToRoomHold
import com.doublemoon1119.mahjongcraft.flow.server.game.start.ReturnToRoomUseCase
import com.doublemoon1119.mahjongcraft.flow.server.game.step.GameplayAdmission
import com.doublemoon1119.mahjongcraft.flow.server.game.step.PostActionExhaustiveDrawResolverRegistry
import com.doublemoon1119.mahjongcraft.flow.server.game.turn.DiscardTileUseCase
import com.doublemoon1119.mahjongcraft.flow.server.game.turn.DrawTileUseCase
import com.doublemoon1119.mahjongcraft.flow.server.state.AuthoritativeStateStore
import com.doublemoon1119.mahjongcraft.flow.server.time.MonotonicClockImpl
import com.doublemoon1119.mahjongcraft.logic.registry.platform.MahjongModuleRegistryImpl
import com.doublemoon1119.mahjongcraft.logic.table.TableState
import com.doublemoon1119.mahjongcraft.rules.guobiao.extension.GuobiaoMahjongExtension
import com.doublemoon1119.mahjongcraft.rules.hongkong.extension.HongKongMahjongExtension
import com.doublemoon1119.mahjongcraft.rules.riichi.extension.RiichiMahjongExtension
import com.doublemoon1119.mahjongcraft.rules.sichuan.extension.SichuanMahjongExtension
import com.doublemoon1119.mahjongcraft.rules.taiwan.extension.TaiwanMahjongExtension
import com.doublemoon1119.mahjongcraft.rules.testing.bundledCoreExtensionRegistries
import com.doublemoon1119.mahjongcraft.rules.testing.bundledWinCelebrationCueResolverRegistry
import com.doublemoon1119.mahjongcraft.rules.testing.registerBundledRuleModules
import com.doublemoon1119.mahjongcraft.testing.flow.common.game.service.FakeGamePresentationBusyGate
import com.doublemoon1119.mahjongcraft.testing.flow.common.game.service.FakeGamePresentationPublisher
import com.doublemoon1119.mahjongcraft.testing.flow.server.observer.RecordingObserverVenueSynchronizer
import kotlinx.coroutines.Dispatchers
import kotlin.time.Duration
import kotlin.time.Duration.Companion.seconds
import kotlin.uuid.Uuid

/**
 * 以正式規則模組與遊戲流程組裝、不經過任何平台層的對局環境，供整場對局測試與 AI 對局模擬共用。
 *
 * - 內建規則模組、日麻的立直命令、立直 AI handler、流局滿貫與途中流局判定、胡牌詳情皆已登記。
 * - AI 策略 registry 建立時是空的，由呼叫端登記要使用的策略。
 * - 呈現相關的 publisher 使用測試替身，呈現閘門永遠閒置。因此 [driveLikeServer] 會一路推進到需要真人操作或整場結束為止。
 * - [ReturnToRoomUseCase] 接的是獨立的權威狀態，整場結束後的 Game → Room 轉移不會生效，只停在
 *   `PendingGameTransition.ReturnToRoom`。
 *
 * @param defaultStrategyKey AI 策略 registry 遇到未知 key 時的退回 key。
 * @param onGameWritten 每次寫入對局後收到寫入後的對局。
 * @param aiDecisionTimeout 等待 AI 決策的上限。超過時改用固定命令，與伺服器相同。null 時一律等到策略回傳。
 */
internal class SimulationRuntime(
    defaultStrategyKey: String,
    onGameWritten: (Game) -> Unit = {},
    aiDecisionTimeout: Duration? = null,
) {
    /** AI 回合與規則決策共用的決策執行器。 */
    private val decisionExecutor = aiDecisionTimeout?.let { timeout ->
        AiDecisionExecutor(
            dispatcher = Dispatchers.Unconfined,
            capacity = Int.MAX_VALUE,
            failurePolicy = ExtensionFailurePolicy.Default,
            timeout = timeout,
        )
    } ?: AiDecisionExecutor.direct(failurePolicy = ExtensionFailurePolicy.Default)

    /** 登記內建規則的模組 registry。 */
    val moduleRegistry = MahjongModuleRegistryImpl().also(::registerBundledRuleModules)

    /** 記錄每一局開局與最終桌況的對局倉庫。 */
    val gameRepository = RoundRecordingGameRepository(onGameWritten = onGameWritten)

    /** 登記日麻立直 handler 的擴充動作 AI registry。 */
    val extensionActionRegistry = ExtensionGameActionAiRegistry(moduleRegistry).apply {
        RiichiMahjongExtension.registerGameActionAiHandlers(this)
        TaiwanMahjongExtension.registerGameActionAiHandlers(this)
        GuobiaoMahjongExtension.registerGameActionAiHandlers(this)
        HongKongMahjongExtension.registerGameActionAiHandlers(this)
    }

    /** 登記日麻對手模型的 registry。 */
    val opponentModelRegistry = OpponentModelRegistry().apply {
        RiichiMahjongExtension.registerOpponentModels(this)
        TaiwanMahjongExtension.registerOpponentModels(this)
        SichuanMahjongExtension.registerOpponentModels(this)
        GuobiaoMahjongExtension.registerOpponentModels(this)
        HongKongMahjongExtension.registerOpponentModels(this)
    }

    /** 使用上面登記表的 AI 策略執行期服務。 */
    val aiStrategyServices = RegisteredAiStrategyServices(
        moduleRegistry = moduleRegistry,
        extensionActionRegistry = extensionActionRegistry,
        opponentModelRegistry = opponentModelRegistry,
        ruleDecisionAiRegistry = RuleDecisionAiRegistry().apply {
            SichuanMahjongExtension.registerRuleDecisionAiHandlers(this)
            HongKongMahjongExtension.registerRuleDecisionAiHandlers(this)
        },
    )

    /** 由呼叫端登記策略的 AI 策略 registry。 */
    val aiStrategyRegistry = MahjongAiStrategyRegistryImpl(defaultKey = defaultStrategyKey, services = aiStrategyServices)

    /** 最近一次中止對局的原因與診斷。沒有中止時為 null。 */
    var abortDiagnostic: String? = null
        private set

    /** 捨牌後的途中流局判定。 */
    private val postActionExhaustiveDrawResolverRegistry = PostActionExhaustiveDrawResolverRegistry().apply {
        RiichiMahjongExtension.registerPostActionExhaustiveDrawResolvers(this)
        TaiwanMahjongExtension.registerPostActionExhaustiveDrawResolvers(this)
        GuobiaoMahjongExtension.registerPostActionExhaustiveDrawResolvers(this)
        HongKongMahjongExtension.registerPostActionExhaustiveDrawResolvers(this)
        freeze()
    }

    /** 胡牌詳情。 */
    private val winSettlementDetailResolverRegistry = WinSettlementDetailResolverRegistry(bundledCoreExtensionRegistries().componentRegistry, ExtensionFailurePolicy.Default, WinSettlementDetailFailureReporter.NONE).apply {
        RiichiMahjongExtension.registerWinSettlementDetailResolvers(this)
        TaiwanMahjongExtension.registerWinSettlementDetailResolvers(this)
        SichuanMahjongExtension.registerWinSettlementDetailResolvers(this)
        GuobiaoMahjongExtension.registerWinSettlementDetailResolvers(this)
        HongKongMahjongExtension.registerWinSettlementDetailResolvers(this)
        freeze()
    }

    /** 規則選擇流程，例如台灣麻將的補花與花胡選擇。 */
    private val ruleDecisionResolverRegistry = RuleDecisionResolverRegistry().apply {
        RiichiMahjongExtension.registerRuleDecisionResolvers(this)
        TaiwanMahjongExtension.registerRuleDecisionResolvers(this)
        SichuanMahjongExtension.registerRuleDecisionResolvers(this)
        GuobiaoMahjongExtension.registerRuleDecisionResolvers(this)
        HongKongMahjongExtension.registerRuleDecisionResolvers(this)
        freeze()
    }

    /** 中止對局時記錄原因並移除對局。 */
    private val abortHandler = GameAbortHandler { expectedGame, reasonId, diagnostic ->
        if (gameRepository.getGame(expectedGame.id) != expectedGame) {
            false
        } else {
            abortDiagnostic = "$reasonId: $diagnostic"
            gameRepository.removeTableState(expectedGame.id)
            true
        }
    }

    /** 最終捨牌後的特殊結果，例如流局滿貫。 */
    private val postReactionRoundOutcomeResolverRegistry = PostReactionRoundOutcomeResolverRegistry().apply {
        RiichiMahjongExtension.registerPostReactionRoundOutcomeResolvers(this)
        freeze()
    }

    /** 手牌排序偏好。 */
    private val handSortPreferenceStore = HandSortPreferenceStore()

    /** 呈現請求的測試替身。 */
    private val presentationPublisher = FakeGamePresentationPublisher()

    /** 胡牌呈現的交接。 */
    private val winPresentationHandoff = WinPresentationHandoff()

    /** 永遠閒置的呈現閘門。 */
    private val presentationBusyGate = FakeGamePresentationBusyGate()

    /** 以這個 runtime 的流程服務執行日麻立直命令。 */
    private val extensionCommandExecutor = ExtensionGameCommandExecutor(
        registry = ExtensionGameCommandExecutorRegistry().apply {
            RiichiMahjongExtension.registerGameCommandHandlers(this)
            TaiwanMahjongExtension.registerGameCommandHandlers(this)
            freeze()
        },
        context = DefaultExtensionGameCommandContext(
            gameRepository = gameRepository,
            moduleRegistry = moduleRegistry,
            handSortPreferenceStore = handSortPreferenceStore,
            postActionExhaustiveDrawResolverRegistry = postActionExhaustiveDrawResolverRegistry,
            presentationPublisher = presentationPublisher,
            componentRegistry = bundledCoreExtensionRegistries().componentRegistry,
        ),
    )

    /** 把命令分派給各 use case。 */
    private val router = GameActionRouter(
        drawTileUseCase = DrawTileUseCase(gameRepository, moduleRegistry, ruleDecisionResolverRegistry, presentationPublisher, componentRegistry = bundledCoreExtensionRegistries().componentRegistry),
        discardTileUseCase = DiscardTileUseCase(
            gameRepository = gameRepository,
            moduleRegistry = moduleRegistry,
            handSortPreferenceStore = handSortPreferenceStore,
            postActionExhaustiveDrawResolverRegistry = postActionExhaustiveDrawResolverRegistry,
            presentationPublisher = presentationPublisher,
            componentRegistry = bundledCoreExtensionRegistries().componentRegistry,
        ),
        declareTsumoUseCase = DeclareTsumoUseCase(
            gameRepository = gameRepository,
            moduleRegistry = moduleRegistry,
            presentationPublisher = presentationPublisher,
            winPresentationHandoff = winPresentationHandoff,
            winCelebrationCueResolverRegistry = bundledWinCelebrationCueResolverRegistry(),
            winSettlementDetailResolverRegistry = winSettlementDetailResolverRegistry,
            componentRegistry = bundledCoreExtensionRegistries().componentRegistry,
        ),
        declareKanUseCase = DeclareKanUseCase(gameRepository, moduleRegistry, presentationPublisher, componentRegistry = bundledCoreExtensionRegistries().componentRegistry),
        respondToDiscardUseCase = RespondToDiscardUseCase(
            gameRepository = gameRepository,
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
            gameRepository = gameRepository,
            moduleRegistry = moduleRegistry,
            presentationPublisher = presentationPublisher,
            winPresentationHandoff = winPresentationHandoff,
            winCelebrationCueResolverRegistry = bundledWinCelebrationCueResolverRegistry(),
            winSettlementDetailResolverRegistry = winSettlementDetailResolverRegistry,
            componentRegistry = bundledCoreExtensionRegistries().componentRegistry,
        ),
        declareAbortiveDrawUseCase = DeclareAbortiveDrawUseCase(gameRepository, moduleRegistry, presentationPublisher, ExhaustiveDrawSettlementPresentationService(presentationPublisher, moduleRegistry)),
        extensionCommandExecutor = extensionCommandExecutor,
        submitRuleDecisionUseCase = SubmitRuleDecisionUseCase(
            gameRepository = gameRepository,
            moduleRegistry = moduleRegistry,
            resolverRegistry = ruleDecisionResolverRegistry,
            presentationPublisher = presentationPublisher,
            winPresentationStager = RuleDecisionWinPresentationStager(winPresentationHandoff, winSettlementDetailResolverRegistry),
            handSortPreferenceStore = handSortPreferenceStore,
        ),
    )

    /** 在指定時間點開啟規則選擇視窗。 */
    val beginRuleDecisionUseCase = BeginRuleDecisionUseCase(gameRepository, moduleRegistry, ruleDecisionResolverRegistry, abortHandler)
    val scheduleRoundConclusionStepUseCase = ScheduleRoundConclusionStepUseCase(gameRepository, moduleRegistry, ruleDecisionResolverRegistry, abortHandler, ExtensionFailurePolicy.Default)

    /** 決策計時使用的時鐘。 */
    private val clock = MonotonicClockImpl()

    /** 決策計時器。 */
    private val decisionTimerManager = GameDecisionTimerManager(
        gameRepository = gameRepository,
        authorityResolver = GameDecisionAuthorityResolver(),
        timerFactory = PlayerDecisionTimerFactory(clock),
        clock = clock,
    )

    /** 依呈現狀態暫停或恢復決策計時。 */
    private val decisionAvailabilityService = GameDecisionAvailabilityService(
        busyGate = presentationBusyGate,
        timerManager = decisionTimerManager,
        synchronizer = RecordingObserverVenueSynchronizer(),
    )

    /** 一般流程登記的本局收尾。 */
    val roundConclusionClaims = RoundConclusionClaims()

    /** 驅動 AI 與系統銜接的遊戲流程協調器。 */
    val coordinator = GameFlowCoordinator(
        gameplayAdmission = GameplayAdmission.ALWAYS,
        humanCommandObserver = HumanCommandObserver.NONE,
        claims = roundConclusionClaims,
        returnToRoomHold = ReturnToRoomHold.NONE,
        gameActionRouter = router,
        gameRepository = gameRepository,
        roundConclusionFollowUp = RoundConclusionFollowUp(
            gameRepository = gameRepository,
            declareExhaustiveDrawUseCase = DeclareExhaustiveDrawUseCase(
                gameRepository = gameRepository,
                moduleRegistry = moduleRegistry,
                abortGameHandler = abortHandler,
                failurePolicy = ExtensionFailurePolicy.Default,
            ),
            resolvePostReactionRoundOutcomeUseCase = ResolvePostReactionRoundOutcomeUseCase(
                gameRepository = gameRepository,
                moduleRegistry = moduleRegistry,
                resolverRegistry = postReactionRoundOutcomeResolverRegistry,
                winSettlementDetailResolverRegistry = winSettlementDetailResolverRegistry,
                abortGameHandler = abortHandler,
                failurePolicy = ExtensionFailurePolicy.Default,
            ),
            beginRuleDecisionUseCase = beginRuleDecisionUseCase,
            scheduleRoundConclusionStepUseCase = scheduleRoundConclusionStepUseCase,
            concludeRoundUseCase = ConcludeRoundUseCase(
                gameRepository = gameRepository,
                moduleRegistry = moduleRegistry,
                resolution = WinRoundContinuationResolverRegistry().apply {
                    SichuanMahjongExtension.registerWinRoundContinuationResolvers(this)
                    freeze()
                },
                ruleDecisionResolverRegistry = ruleDecisionResolverRegistry,
                handSortPreferenceStore = handSortPreferenceStore,
                componentRegistry = bundledCoreExtensionRegistries().componentRegistry,
                abortGameHandler = abortHandler,
            ),
            endContinuationPresentationWaitUseCase = EndContinuationPresentationWaitUseCase(gameRepository, decisionTimerManager, presentationPublisher),
            exhaustiveDrawSettlementPresentationService = ExhaustiveDrawSettlementPresentationService(presentationPublisher, moduleRegistry),
            winPresentationHandoff = winPresentationHandoff,
            presentationPublisher = presentationPublisher,
            diagnostics = GameFailureDiagnosticsReporter.NONE,
            failurePolicy = ExtensionFailurePolicy.Default,
        ),
        advanceRoundUseCase = AdvanceRoundUseCase(
            gameRepository = gameRepository,
            moduleRegistry = moduleRegistry,
            handSortPreferenceStore = handSortPreferenceStore,
            presentationPublisher = presentationPublisher,
            componentRegistry = bundledCoreExtensionRegistries().componentRegistry,
            resolverRegistry = ruleDecisionResolverRegistry,
            abortGameHandler = abortHandler,
            absenceSettings = MatchAbsenceSettings.DISABLED,
            failurePolicy = ExtensionFailurePolicy.Default,
        ),
        returnToRoomUseCase = ReturnToRoomUseCase(
            authoritativeStateStore = AuthoritativeStateStore(enforcesVenueWriteProofs = true),
            presentationPublisher = presentationPublisher,
            diagnostics = GameFailureDiagnosticsReporter.NONE,
            failurePolicy = ExtensionFailurePolicy.Default,
        ),
        aiTurnDriver = AiTurnDriver(
            getLegalActionsUseCase = GetLegalActionsUseCase(gameRepository, moduleRegistry),
            aiStrategyRegistry = aiStrategyRegistry,
            visibilityPolicy = GameVisibilityPolicyImpl(moduleRegistry, componentRegistry = bundledCoreExtensionRegistries().componentRegistry),
            moduleRegistry = moduleRegistry,
            decisionExecutor = decisionExecutor,
            commandResolver = AutomaticGameCommandResolver(moduleRegistry),
        ),
        forcedAutoPlayDriver = ForcedAutoPlayDriver(
            commandResolver = AutomaticGameCommandResolver(moduleRegistry),
        ),
        decisionAvailabilityService = decisionAvailabilityService,
        presentationBusyGate = presentationBusyGate,
        abortGameUseCase = abortHandler,
        automaticCommandResolver = AutomaticGameCommandResolver(moduleRegistry),
        diagnostics = GameFailureDiagnosticsReporter.NONE,
        ruleDecisionAiDriver = RuleDecisionAiDriver(
            moduleRegistry = moduleRegistry,
            resolverRegistry = ruleDecisionResolverRegistry,
            aiStrategyRegistry = aiStrategyRegistry,
            visibilityPolicy = GameVisibilityPolicyImpl(moduleRegistry, componentRegistry = bundledCoreExtensionRegistries().componentRegistry),
            decisionExecutor = decisionExecutor,
        ),
        advanceAutomaticRuleDecisionUseCase = AdvanceAutomaticRuleDecisionUseCase(
            gameRepository = gameRepository,
            moduleRegistry = moduleRegistry,
            resolverRegistry = ruleDecisionResolverRegistry,
            presentationPublisher = presentationPublisher,
            winPresentationStager = RuleDecisionWinPresentationStager(winPresentationHandoff, winSettlementDetailResolverRegistry),
            handSortPreferenceStore = handSortPreferenceStore,
        ),
        beginRuleDecisionUseCase = beginRuleDecisionUseCase,
        failurePolicy = ExtensionFailurePolicy.Default,
    )

    /**
     * 寫入開局桌況與 AI 玩家，給規則選擇一般時間設定，並在局首開啟規則選擇視窗，與正式開局流程相同。
     *
     * @param state 開局桌況。
     * @param aiPlayerStrategyKeys 玩家與策略 key 的對應。
     * @param matchSeed 產生開局桌況的種子，之後換局沿用。
     */
    suspend fun start(state: TableState, aiPlayerStrategyKeys: Map<Uuid, String>, matchSeed: MatchSeed) {
        gameRepository.setTableState(state, aiPlayerStrategyKeys)
        gameRepository.updateGame(state.id) { game ->
            checkNotNull(game).copy(flowConfig = game.flowConfig.copy(ruleDecision = RuleDecisionConfig(RULE_DECISION_TIME)), matchSeed = matchSeed) to Unit
        }
        beginRuleDecisionUseCase(state.id, RuleDecisionTiming.ROUND_START)
    }

    /**
     * 以伺服器的推進方式推進對局，直到沒有進展或整場結束待返回房間：每一輪先接手排定的流程（例如換局），沒有時才
     * 推進自動操作。伺服器的自動推進管理器每次推進都是這個順序。只呼叫一次自動推進時，規則選擇排定的換局會留給
     * 下一次推進。
     *
     * @param gameId 要推進的對局。
     */
    suspend fun driveLikeServer(gameId: Uuid) {
        repeat(MAX_ADVANCES) {
            val before = gameRepository.getGame(gameId) ?: return
            if (before.pendingTransition == PendingGameTransition.ReturnToRoom) return
            if (!coordinator.resumePendingGameTransition(gameId)) coordinator.driveAutomatedPlayers(gameId)
            if (gameRepository.getGame(gameId) == before) return
        }
    }

    /** 測試常數。 */
    private companion object {
        /** 規則選擇的一般時間設定。 */
        val RULE_DECISION_TIME = 30.seconds

        /** 推進輪數上限。每一輪都會讓對局前進，正常整場遠低於這個數字。 */
        const val MAX_ADVANCES = 10_000
    }
}
