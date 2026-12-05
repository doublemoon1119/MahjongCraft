package com.doublemoon1119.mahjongcraft.flow.server.game.usecase

import com.doublemoon1119.mahjongcraft.flow.common.game.history.HistoryFact
import com.doublemoon1119.mahjongcraft.flow.common.game.model.Game
import com.doublemoon1119.mahjongcraft.flow.common.game.model.GameError
import com.doublemoon1119.mahjongcraft.flow.common.game.model.GameFlowConfig
import com.doublemoon1119.mahjongcraft.flow.common.game.model.PendingGameTransition
import com.doublemoon1119.mahjongcraft.flow.common.game.model.PendingRuleDecision
import com.doublemoon1119.mahjongcraft.flow.common.game.model.RoundDecisionBasis
import com.doublemoon1119.mahjongcraft.flow.common.game.model.RuleDecisionConfig
import com.doublemoon1119.mahjongcraft.flow.common.game.model.RuleDecisionInputSpec
import com.doublemoon1119.mahjongcraft.flow.common.game.model.RuleDecisionStep
import com.doublemoon1119.mahjongcraft.flow.common.game.model.RuleDecisionTimeSource
import com.doublemoon1119.mahjongcraft.flow.common.game.model.RuleDecisionTiming
import com.doublemoon1119.mahjongcraft.flow.common.result.Outcome
import com.doublemoon1119.mahjongcraft.flow.server.api.extension.RuleDecisionResolution
import com.doublemoon1119.mahjongcraft.flow.server.api.extension.RuleDecisionResolver
import com.doublemoon1119.mahjongcraft.flow.server.game.orchestration.RuleDecisionResolverRegistry
import com.doublemoon1119.mahjongcraft.flow.server.game.policy.GameVisibilityPolicyImpl
import com.doublemoon1119.mahjongcraft.flow.server.game.repository.FakeGameRepository
import com.doublemoon1119.mahjongcraft.flow.server.game.repository.MatchReplacedException
import com.doublemoon1119.mahjongcraft.flow.server.game.repository.withExpectedMatch
import com.doublemoon1119.mahjongcraft.flow.server.game.service.GameAbortHandler
import com.doublemoon1119.mahjongcraft.flow.server.game.service.GameSnapshotSynchronizer
import com.doublemoon1119.mahjongcraft.logic.config.MahjongRuleConfig
import com.doublemoon1119.mahjongcraft.logic.module.BuiltInRuleModuleIds
import com.doublemoon1119.mahjongcraft.logic.module.MahjongRuleModule
import com.doublemoon1119.mahjongcraft.logic.module.internal.MahjongModuleRegistryImpl
import com.doublemoon1119.mahjongcraft.logic.rules.riichi.RiichiRuleConfig
import com.doublemoon1119.mahjongcraft.logic.table.TableState
import com.doublemoon1119.mahjongcraft.testing.flow.bundled.bundledCoreExtensionRegistries
import com.doublemoon1119.mahjongcraft.testing.flow.bundled.registerBundledRuleModules
import com.doublemoon1119.mahjongcraft.testing.flow.common.game.repository.FakeGameSnapshotRepository
import com.doublemoon1119.mahjongcraft.testing.logic.table.FakeTableStateFactory
import kotlinx.coroutines.test.runTest
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFailsWith
import kotlin.test.assertIs
import kotlin.test.assertNull
import kotlin.test.assertSame
import kotlin.time.Duration.Companion.seconds
import kotlin.uuid.Uuid

/** [BeginRuleDecisionUseCase] 的規則選擇設定與契約測試。 */
class BeginRuleDecisionUseCaseTest {
    /** 規則沒有登記選擇流程時，不修改對局。 */
    @Test
    fun `no resolver leaves game unchanged`() = runTest {
        val repository = FakeGameRepository()
        val game = game()
        repository.setGame(game)

        invoke(repository, RuleDecisionResolverRegistry())

        assertEquals(game, repository.getGame(game.tableState.id))
    }

    /** 純自動選擇步驟不需要玩家思考時間設定。 */
    @Test
    fun `automatic rule decision may start without timing configuration`() = runTest {
        val repository = FakeGameRepository()
        val game = game()
        repository.setGame(game)
        val resolvers = RuleDecisionResolverRegistry().apply { register(AutoResolver) }

        invoke(repository, resolvers)

        assertEquals("test:auto", repository.getGame(game.tableState.id)?.pendingRuleDecision?.stepId)
    }

    /** 開啟的視窗與牌譜事實都記錄開啟時的時間點。 */
    @Test
    fun `the opened window and its history fact keep the timing`() = runTest {
        val repository = FakeGameRepository()
        val game = game()
        repository.setGame(game)
        val resolvers = RuleDecisionResolverRegistry().apply { register(AutoResolver) }

        invoke(repository, resolvers, timing = RuleDecisionTiming.ROUND_END)

        assertEquals(RuleDecisionTiming.ROUND_END, repository.getGame(game.tableState.id)?.pendingRuleDecision?.timing)
        val started = assertIs<HistoryFact.RuleDecisionStarted>(repository.historyDrafts.single().fact)
        assertEquals(RuleDecisionTiming.ROUND_END, started.timing)
    }

    /** 缺少規則選擇時間時，以發現問題的對局快照中止並回報已中止，不保留可繼續遊玩的對局。 */
    @Test
    fun `player rule decision without timing configuration aborts using the transaction basis`() = runTest {
        val repository = FakeGameRepository()
        val game = game()
        repository.setGame(game)
        val resolvers = RuleDecisionResolverRegistry().apply { register(PlayerResolver) }
        var abortedBasis: Game? = null
        val abortHandler = GameAbortHandler { expected, _, _ ->
            abortedBasis = expected
            repository.removeTableState(expected.id)
            true
        }

        val result = invoke(repository, resolvers, abortHandler)

        assertIs<GameError.MatchAborted>(assertIs<Outcome.Error<GameError>>(result).error)
        assertEquals(game, abortedBasis)
        assertNull(repository.getGame(game.tableState.id))
    }

    /** 有明確規則選擇時間時，可建立需要玩家輸入的步驟。 */
    @Test
    fun `player rule decision with timing configuration starts successfully`() = runTest {
        val repository = FakeGameRepository()
        val game = game(flowConfig = GameFlowConfig(ruleDecision = RuleDecisionConfig(30.seconds)))
        repository.setGame(game)
        val resolvers = RuleDecisionResolverRegistry().apply { register(PlayerResolver) }

        invoke(repository, resolvers)

        assertEquals("test:player", repository.getGame(game.tableState.id)?.pendingRuleDecision?.stepId)
    }

    /** 在另一場的預期場次範圍內不開窗：交易拒絕寫入，對局維持原物件。 */
    @Test
    fun `a window for another match is not opened`() = runTest {
        val repository = FakeGameRepository()
        val game = game(flowConfig = GameFlowConfig(ruleDecision = RuleDecisionConfig(30.seconds)))
        repository.setGame(game)
        val resolvers = RuleDecisionResolverRegistry().apply { register(PlayerResolver) }

        assertFailsWith<MatchReplacedException> { withExpectedMatch(game.id, Uuid.random()) { invoke(repository, resolvers) } }

        assertSame(game, repository.getGame(game.tableState.id))
        assertEquals(Outcome.Success(true), withExpectedMatch(game.id, game.matchId) { invoke(repository, resolvers) })
    }

    /** 帶開窗依據時，對局已推進決策修訂就不開窗，結果為局面已改變，對局維持原物件；仍是同一局面時照常開窗。 */
    @Test
    fun `a window for a changed decision basis is not opened`() = runTest {
        val repository = FakeGameRepository()
        val game = game(flowConfig = GameFlowConfig(ruleDecision = RuleDecisionConfig(30.seconds)))
        val changed = game.copy(decisionRevision = game.decisionRevision + 1)
        repository.setGame(changed)
        val resolvers = RuleDecisionResolverRegistry().apply { register(PlayerResolver) }

        assertEquals(Outcome.Error(GameError.Superseded(game.id)), invoke(repository, resolvers, expectedBasis = RoundDecisionBasis.of(game)))
        assertSame(changed, repository.getGame(game.tableState.id))
        assertEquals(Outcome.Success(true), invoke(repository, resolvers, expectedBasis = RoundDecisionBasis.of(changed)))
    }

    /** 已排定一般流局結算時，即使規則會請玩家選擇也不開窗，對局維持原物件。 */
    @Test
    fun `a scheduled transition keeps other rule decisions closed`() = runTest {
        val repository = FakeGameRepository()
        val game = game(flowConfig = GameFlowConfig(ruleDecision = RuleDecisionConfig(30.seconds)))
            .copy(pendingTransition = PendingGameTransition.SettleExhaustiveDraw)
        repository.setGame(game)
        val resolvers = RuleDecisionResolverRegistry().apply { register(PlayerResolver) }

        invoke(repository, resolvers, timing = RuleDecisionTiming.DRAW_FOLLOW_UP)

        assertSame(game, repository.getGame(game.tableState.id))
    }

    /** 比照一般遊戲動作計時的規則選擇，不需要另外提供規則選擇時間。 */
    @Test
    fun `action timed rule decision starts without separate timing configuration`() = runTest {
        val repository = FakeGameRepository()
        val game = game()
        repository.setGame(game)
        val resolvers = RuleDecisionResolverRegistry().apply { register(ActionTimedResolver) }

        invoke(repository, resolvers)

        assertEquals("test:action_timed", repository.getGame(game.tableState.id)?.pendingRuleDecision?.stepId)
    }

    /** 規則設定停用玩家選擇時，即使殘留舊時間也會拒絕玩家步驟，以契約違反中止。 */
    @Test
    fun `disabled rule decision rejects stale timing configuration`() = runTest {
        val repository = FakeGameRepository()
        val game = Game(
            tableState = FakeTableStateFactory.create(
                id = testGameId,
                config = RiichiRuleConfig(redDoraCount = 0),
            ),
            flowConfig = GameFlowConfig(ruleDecision = RuleDecisionConfig(30.seconds)),
        )
        repository.setGame(game)
        val resolvers = RuleDecisionResolverRegistry().apply { register(PlayerResolver) }

        assertIs<GameError.MatchAborted>(assertIs<Outcome.Error<GameError>>(invoke(repository, resolvers)).error)
        assertNull(repository.getGame(game.tableState.id)?.pendingRuleDecision)
    }

    /** 開窗違反契約、但中止依據已過期（中止沒有被採用）時，回報找不到對局，不丟出違反。 */
    @Test
    fun `a stale contract violation reports game not found`() = runTest {
        val repository = FakeGameRepository()
        repository.setGame(game())
        val resolvers = RuleDecisionResolverRegistry().apply { register(PlayerResolver) }

        val result = invoke(repository, resolvers, GameAbortHandler { _, _, _ -> false })

        assertEquals(GameError.GameNotFound(testGameId), assertIs<Outcome.Error<GameError>>(result).error)
    }

    /**
     * 以指定 resolver 和中止處理器執行規則選擇開始流程。
     *
     * @param repository 保存測試對局的 repository。
     * @param resolvers 提供測試規則選擇流程的 registry。
     * @param abortHandler 契約違反時接收中止請求的處理器。
     * @param timing 開啟選擇的時間點。
     * @param expectedBasis 開窗所依據的局面。
     * @return 開窗結果。
     */
    private suspend fun invoke(
        repository: FakeGameRepository,
        resolvers: RuleDecisionResolverRegistry,
        abortHandler: GameAbortHandler = GameAbortHandler { _, _, _ -> true },
        timing: RuleDecisionTiming = RuleDecisionTiming.ROUND_START,
        expectedBasis: RoundDecisionBasis? = null,
    ): Outcome<Boolean, GameError> {
        val moduleRegistry = MahjongModuleRegistryImpl().apply { registerBundledRuleModules() }
        return BeginRuleDecisionUseCase(
            gameRepository = repository,
            moduleRegistry = moduleRegistry,
            resolverRegistry = resolvers,
            snapshotSynchronizer = GameSnapshotSynchronizer(
                gameRepository = repository,
                snapshotRepository = FakeGameSnapshotRepository(),
                visibilityPolicy = GameVisibilityPolicyImpl(moduleRegistry, componentRegistry = bundledCoreExtensionRegistries().componentRegistry),
            ),
            abortGameHandler = abortHandler,
        )(repository.getGame(testGameId)!!.tableState.id, timing, expectedBasis)
    }

    /**
     * 建立使用內建日麻規則的測試對局。
     *
     * @param flowConfig 測試對局採用的流程設定。
     * @return 測試用對局。
     */
    private fun game(flowConfig: GameFlowConfig = GameFlowConfig()): Game = Game(
        tableState = FakeTableStateFactory.create(id = testGameId, config = RiichiRuleConfig()),
        flowConfig = flowConfig,
    )

    private companion object {
        /** 測試對局共用的桌面識別碼。 */
        val testGameId: Uuid = Uuid.random()

        /** 只建立自動步驟的測試解析器。 */
        object AutoResolver : RuleDecisionResolver {
            override val ruleModuleId: String = BuiltInRuleModuleIds.RIICHI

            override fun begin(timing: RuleDecisionTiming, tableState: TableState, ruleModule: MahjongRuleModule<*>) = RuleDecisionStep(
                stepId = "test:auto",
                stepIndex = 0,
                inputSpecsByPlayerId = emptyMap(),
            )

            override fun resolve(tableState: TableState, decision: PendingRuleDecision, ruleModule: MahjongRuleModule<*>) = RuleDecisionResolution(tableState, null)
        }

        /** 建立需要玩家輸入的測試解析器。 */
        object PlayerResolver : RuleDecisionResolver {
            override val ruleModuleId: String = BuiltInRuleModuleIds.RIICHI

            override fun ruleDecisionConfig(ruleConfig: MahjongRuleConfig): RuleDecisionConfig? = if ((ruleConfig as? RiichiRuleConfig)?.redDoraCount == 3) RuleDecisionConfig(30.seconds) else null

            override fun begin(timing: RuleDecisionTiming, tableState: TableState, ruleModule: MahjongRuleModule<*>) = RuleDecisionStep(
                stepId = "test:player",
                stepIndex = 0,
                inputSpecsByPlayerId = mapOf(tableState.players.first().id to RuleDecisionInputSpec.Confirmation),
            )

            override fun resolve(tableState: TableState, decision: PendingRuleDecision, ruleModule: MahjongRuleModule<*>) = RuleDecisionResolution(tableState, null)
        }

        /** 建立比照一般遊戲動作計時的玩家選擇。 */
        object ActionTimedResolver : RuleDecisionResolver {
            override val ruleModuleId: String = BuiltInRuleModuleIds.RIICHI

            override fun begin(timing: RuleDecisionTiming, tableState: TableState, ruleModule: MahjongRuleModule<*>) = RuleDecisionStep(
                stepId = "test:action_timed",
                stepIndex = 0,
                inputSpecsByPlayerId = mapOf(tableState.players.first().id to RuleDecisionInputSpec.Confirmation),
                timeSource = RuleDecisionTimeSource.ACTION_TIME,
            )

            override fun resolve(tableState: TableState, decision: PendingRuleDecision, ruleModule: MahjongRuleModule<*>) = RuleDecisionResolution(tableState, null)
        }
    }
}
