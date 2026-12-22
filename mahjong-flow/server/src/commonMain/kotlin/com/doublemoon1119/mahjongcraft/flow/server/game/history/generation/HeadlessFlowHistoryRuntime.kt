package com.doublemoon1119.mahjongcraft.flow.server.game.history.generation

import com.doublemoon1119.mahjongcraft.ai.MahjongAiStrategyRegistry
import com.doublemoon1119.mahjongcraft.flow.common.game.model.Game
import com.doublemoon1119.mahjongcraft.flow.common.game.model.GameConfig
import com.doublemoon1119.mahjongcraft.flow.common.game.model.GameFlowConfig
import com.doublemoon1119.mahjongcraft.flow.common.game.random.MatchSeed
import com.doublemoon1119.mahjongcraft.flow.common.result.Outcome
import com.doublemoon1119.mahjongcraft.flow.server.game.automation.AiDecisionExecutor
import com.doublemoon1119.mahjongcraft.flow.server.game.history.HistoryTilePresentationResolverImpl
import com.doublemoon1119.mahjongcraft.flow.server.game.policy.GameVisibilityPolicy
import com.doublemoon1119.mahjongcraft.flow.server.game.random.RoundRandomnessSource
import com.doublemoon1119.mahjongcraft.flow.server.game.repository.ExpectedGameResult
import com.doublemoon1119.mahjongcraft.flow.server.game.repository.GameReading
import com.doublemoon1119.mahjongcraft.flow.server.game.repository.GameRepository
import com.doublemoon1119.mahjongcraft.flow.server.game.repository.GameRepositoryImpl
import com.doublemoon1119.mahjongcraft.flow.server.game.repository.VersionedGameReader
import com.doublemoon1119.mahjongcraft.flow.server.game.repository.getGameVersioned
import com.doublemoon1119.mahjongcraft.flow.server.game.repository.withExpectedDecision
import com.doublemoon1119.mahjongcraft.flow.server.headless.HeadlessFlowInstrumentation
import com.doublemoon1119.mahjongcraft.flow.server.headless.HeadlessFlowRegistries
import com.doublemoon1119.mahjongcraft.flow.server.headless.HeadlessFlowSession
import com.doublemoon1119.mahjongcraft.flow.server.state.AuthoritativeStateStore
import com.doublemoon1119.mahjongcraft.flow.server.state.venue.RawAuthoritativeWrite
import com.doublemoon1119.mahjongcraft.flow.server.state.venue.VersionedGame
import kotlin.uuid.Uuid

/**
 * 不依賴平台或測試 fixture 的單場 Flow 對局執行環境，用來以正式流程驗證歷史記錄與封存管線。
 *
 * 從已完成登記的 [HeadlessFlowRegistries] 建立對局；使用呼叫端提供的權威儲存，另建快照儲存，不向平台送出通知。
 *
 * @property scenario 生成情境。
 * @property store 隔離權威狀態儲存。
 * @property venueId 場地識別碼。
 * @property session 執行這一局的完整伺服器流程。
 * @property gameId 目前對局識別碼。
 * @property match 場次識別碼。
 */
class HeadlessFlowHistoryRuntime private constructor(
    override val scenario: HeadlessHistoryScenario,
    override val store: AuthoritativeStateStore,
    override val venueId: Uuid,
    private val session: HeadlessFlowSession,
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
    override suspend fun step(): Boolean = session.step(gameId)

    /**
     * 取得目前對局。對局已移出權威狀態時為 null。
     *
     * @return 目前對局，或對局已移除時的 null。
     */
    override suspend fun currentGame(): Game? = session.gameRepository.getGame(gameId)

    /** 建立隔離且完整的全 AI 對局執行環境。 */
    companion object {
        /**
         * 建立一場使用真實 AI 策略的無頭對局。規則需要玩家選擇時（例如川麻定缺），使用規則預設的選擇時間。
         *
         * @param scenario 對局規則與場長情境。
         * @param registries 執行環境已完成登記的規則整合。
         * @param store 承載這場對局的權威來源。多場對局可共用同一個來源，如同正式伺服器上同時進行的多桌。
         * @param stepTimer 累計 AI 視角快照、策略思考與歷史記錄耗時，以及過期 AI 決策數的計時器，null 時不量測。
         *   歷史記錄耗時由 [store] 自己的觀察者量測。
         * @param decisionExecutor 呼叫 AI 策略的執行器，由呼叫端決定排程方式與擴充失敗判斷。
         * @param matchSeed 指定對局種子以重現同一場對局，null 時以安全亂數產生。
         * @param roundRandomnessSource 每一局的亂數來源。固定內容的對局可指定骰子與牌山排列。
         * @param aiStrategyKey 每個座位使用的 AI 策略，必須已登記在 [registries] 的策略登記中，而且適用這場的規則。null 時使用這條規則的預設策略。
         * @return 已開局且可逐步推進的 runtime。
         */
        suspend fun create(
            scenario: HeadlessHistoryScenario,
            registries: HeadlessFlowRegistries,
            store: AuthoritativeStateStore = AuthoritativeStateStore(
                historyRecordingEnabled = true,
                tilePresentationResolver = HistoryTilePresentationResolverImpl(registries.moduleRegistry, registries.componentRegistry),
                enforcesVenueWriteProofs = true,
            ),
            stepTimer: HeadlessStepTimer? = null,
            decisionExecutor: AiDecisionExecutor,
            matchSeed: MatchSeed? = null,
            roundRandomnessSource: RoundRandomnessSource = RoundRandomnessSource.SEEDED,
            aiStrategyKey: String? = null,
        ): HeadlessFlowHistoryRuntime {
            val instrumentation = stepTimer?.let(::StepTimerInstrumentation) ?: HeadlessFlowInstrumentation.NONE
            val session = HeadlessFlowSession(
                registries = registries,
                store = store,
                decisionExecutor = decisionExecutor,
                roundRandomnessSource = roundRandomnessSource,
                instrumentation = instrumentation,
            )
            val venueId = Uuid.random()
            val host = Uuid.random()
            val ruleModuleId = registries.moduleRegistry.getModule(scenario.ruleConfig).id
            val config = GameConfig(
                ruleConfig = scenario.ruleConfig,
                flowConfig = GameFlowConfig(ruleDecision = registries.ruleDecisionResolverRegistry.findDefaultConfig(ruleModuleId, scenario.ruleConfig)),
            )
            val strategyKey = aiStrategyKey ?: registries.aiStrategyRegistry.defaultKeyFor(ruleModuleId)
            check(session.createRoom(venueId, host, config, hostAiStrategyKey = strategyKey) is Outcome.Success)
            repeat(scenario.ruleConfig.maxPlayers - 1) { check(session.addAiPlayer(venueId, host, strategyKey) is Outcome.Success) }
            val started = session.startGame(roomId = venueId, operatorId = host, matchSeed = matchSeed)
            check(started is Outcome.Success) { "Headless history runtime failed to start game: $started" }
            val id = started.value
            val game = checkNotNull(store.getGame(id))
            return HeadlessFlowHistoryRuntime(scenario, store, venueId, session, id, game.matchId)
        }
    }
}

/**
 * 以 [timer] 量測 AI 讀取局面、策略思考與過期決策的接點。
 *
 * @property timer 接收量測結果。
 */
private class StepTimerInstrumentation(private val timer: HeadlessStepTimer) : HeadlessFlowInstrumentation {
    override fun aiVisibilityPolicy(policy: GameVisibilityPolicy): GameVisibilityPolicy = TimedVisibilityPolicy(delegate = policy, timeSource = timer.timeSource, record = timer::addAiContext)

    override fun aiStrategies(registry: MahjongAiStrategyRegistry): MahjongAiStrategyRegistry = TimedAiStrategyRegistry(registry, timer)

    override fun coordinatorRepository(repository: GameRepositoryImpl): GameRepository = StaleCountingGameRepository(repository, timer)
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
