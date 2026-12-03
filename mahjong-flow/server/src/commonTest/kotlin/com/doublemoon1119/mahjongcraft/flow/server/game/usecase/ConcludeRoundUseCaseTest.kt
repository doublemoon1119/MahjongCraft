package com.doublemoon1119.mahjongcraft.flow.server.game.usecase

import com.doublemoon1119.mahjongcraft.flow.common.game.history.HistoryFact
import com.doublemoon1119.mahjongcraft.flow.common.game.model.ConcludedWinBasis
import com.doublemoon1119.mahjongcraft.flow.common.game.model.ContinuingWinSettlementDetail
import com.doublemoon1119.mahjongcraft.flow.common.game.model.Game
import com.doublemoon1119.mahjongcraft.flow.common.game.model.GameFlowConfig
import com.doublemoon1119.mahjongcraft.flow.common.game.model.PendingGameTransition
import com.doublemoon1119.mahjongcraft.flow.common.game.model.PendingRuleDecision
import com.doublemoon1119.mahjongcraft.flow.common.game.model.RuleDecisionInputSpec
import com.doublemoon1119.mahjongcraft.flow.common.game.model.RuleDecisionStep
import com.doublemoon1119.mahjongcraft.flow.common.game.model.RuleDecisionTiming
import com.doublemoon1119.mahjongcraft.flow.common.game.model.RuleDecisionWinOutcome
import com.doublemoon1119.mahjongcraft.flow.common.game.model.WinRoundContinuationContext
import com.doublemoon1119.mahjongcraft.flow.common.game.model.WinRoundDirective
import com.doublemoon1119.mahjongcraft.flow.common.game.model.internal.GameAbortReasonIds
import com.doublemoon1119.mahjongcraft.flow.server.api.extension.RuleDecisionResolution
import com.doublemoon1119.mahjongcraft.flow.server.api.extension.RuleDecisionResolver
import com.doublemoon1119.mahjongcraft.flow.server.api.extension.WinRoundContinuationResolver
import com.doublemoon1119.mahjongcraft.flow.server.game.orchestration.RuleDecisionResolverRegistry
import com.doublemoon1119.mahjongcraft.flow.server.game.orchestration.WinRoundContinuationResolverRegistry
import com.doublemoon1119.mahjongcraft.flow.server.game.policy.GameVisibilityPolicyImpl
import com.doublemoon1119.mahjongcraft.flow.server.game.repository.FakeGameRepository
import com.doublemoon1119.mahjongcraft.flow.server.game.service.GameAbortHandler
import com.doublemoon1119.mahjongcraft.flow.server.game.service.GameSnapshotSynchronizer
import com.doublemoon1119.mahjongcraft.flow.server.game.usecase.ConcludeRoundUseCase.Result
import com.doublemoon1119.mahjongcraft.logic.module.BuiltInRuleModuleIds
import com.doublemoon1119.mahjongcraft.logic.module.MahjongModuleDefinition
import com.doublemoon1119.mahjongcraft.logic.module.MahjongModuleRegistry
import com.doublemoon1119.mahjongcraft.logic.module.MahjongRuleModule
import com.doublemoon1119.mahjongcraft.logic.module.internal.MahjongModuleRegistryImpl
import com.doublemoon1119.mahjongcraft.logic.rules.riichi.RiichiExhaustiveDrawReason
import com.doublemoon1119.mahjongcraft.logic.rules.riichi.RiichiRuleConfig
import com.doublemoon1119.mahjongcraft.logic.rules.riichi.RiichiRuleModule
import com.doublemoon1119.mahjongcraft.logic.rules.taiwan.TaiwanExhaustiveDrawReason
import com.doublemoon1119.mahjongcraft.logic.rules.taiwan.TaiwanRuleConfig
import com.doublemoon1119.mahjongcraft.logic.table.RoundCompletionClassification
import com.doublemoon1119.mahjongcraft.logic.table.RoundConclusion
import com.doublemoon1119.mahjongcraft.logic.table.RoundTransitionContext
import com.doublemoon1119.mahjongcraft.logic.table.RoundTransitionDirective
import com.doublemoon1119.mahjongcraft.logic.table.TableState
import com.doublemoon1119.mahjongcraft.logic.table.TurnPhase
import com.doublemoon1119.mahjongcraft.logic.table.Wind
import com.doublemoon1119.mahjongcraft.testing.flow.bundled.bundledCoreExtensionRegistries
import com.doublemoon1119.mahjongcraft.testing.flow.bundled.registerBundledRuleModules
import com.doublemoon1119.mahjongcraft.testing.flow.common.game.repository.FakeGameSnapshotRepository
import com.doublemoon1119.mahjongcraft.testing.logic.table.FakeMahjongPlayerFactory
import com.doublemoon1119.mahjongcraft.testing.logic.table.FakeTableStateFactory
import kotlinx.coroutines.test.runTest
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertIs
import kotlin.test.assertNotEquals
import kotlin.test.assertNull
import kotlin.test.assertTrue
import kotlin.uuid.Uuid

/** [ConcludeRoundUseCase] 補上本局結算摘要與和牌後續局判定的測試。 */
class ConcludeRoundUseCaseTest {
    /** 已註冊內建規則的模組註冊中心。 */
    private val moduleRegistry = MahjongModuleRegistryImpl().apply { registerBundledRuleModules() }

    /** 測試規則模組的識別碼。 */
    private val ruleModuleId = moduleRegistry.getModule(RiichiRuleConfig()).id

    /** 流局結束的本局寫入流局摘要，同一筆寫入換成本局結算後的待完成流程，實例取提交後的決策修訂。 */
    @Test
    fun `a drawn round gets its summary and the round end decision`() = runTest {
        val repository = FakeGameRepository()
        val game = concludedGame(conclusion = RoundConclusion.AbortiveDraw(RiichiExhaustiveDrawReason.SuuchaRiichi), winBasis = null)
        repository.setGame(game)

        val result = assertIs<Result.Ended>(invoke(repository, game))

        val ended = repository.peekGame(testGameId)!!
        assertEquals(PendingGameTransition.BeginRoundEndDecision(ended.decisionRevision), ended.pendingTransition)
        assertEquals(ended.pendingTransition, result.roundEnd)
        assertEquals(game.decisionRevision + 1L, ended.decisionRevision)
        val summary = ended.roundCompletion!!
        assertEquals(RoundCompletionClassification.ABORTIVE_DRAW, summary.classification)
        assertEquals(RiichiExhaustiveDrawReason.SuuchaRiichi.id, summary.outcomeId)
        assertEquals(game.tableState, ended.tableState)
        assertTrue(repository.historyDrafts.isEmpty())
    }

    /** 台灣規則補牌不足以途中流局結束時，同樣寫入途中流局摘要並換成本局結算後的待完成流程。 */
    @Test
    fun `a round without a supplemental tile gets an abortive draw summary`() = runTest {
        val repository = FakeGameRepository()
        val table = FakeTableStateFactory.create(id = testGameId, config = TaiwanRuleConfig()).copy(roundSerial = 2)
        val game = concludedGame(
            conclusion = RoundConclusion.AbortiveDraw(TaiwanExhaustiveDrawReason.NoSupplementalTile),
            winBasis = null,
            previous = table,
        )
        repository.setGame(game)

        assertIs<Result.Ended>(invoke(repository, game))

        val ended = repository.peekGame(testGameId)!!
        assertEquals(PendingGameTransition.BeginRoundEndDecision(ended.decisionRevision), ended.pendingTransition)
        val summary = ended.roundCompletion!!
        assertEquals(RoundCompletionClassification.ABORTIVE_DRAW, summary.classification)
        assertEquals(TaiwanExhaustiveDrawReason.NoSupplementalTile.id, summary.outcomeId)
        assertTrue(summary.beneficiaryPlayerIds.isEmpty())
    }

    /** 同一次待完成流程只被接手一次：第二個持有同一份舊依據的呼叫者回報過期，事實只記錄一次。 */
    @Test
    fun `a second caller with the same transition is stale`() = runTest {
        val repository = FakeGameRepository()
        val game = concludedWinGame()
        repository.setGame(game)

        assertIs<Result.Ended>(invoke(repository, game))
        val ended = repository.peekGame(testGameId)!!

        assertEquals(Result.Stale, invoke(repository, game))
        assertEquals(ended, repository.peekGame(testGameId))
        assertEquals(1, repository.historyDrafts.size)
    }

    /** 和牌後本局結束時，摘要只取保存的和牌依據，同筆清除規則選擇成立的和牌，並記錄判定。 */
    @Test
    fun `an ending win is summarised from the stored win basis`() = runTest {
        val repository = FakeGameRepository()
        val game = concludedWinGame().withRuleDecisionWin()
        val basis = assertIs<PendingGameTransition.ConcludeRound>(game.pendingTransition).winBasis!!
        repository.setGame(game)

        assertIs<Result.Ended>(invoke(repository, game))

        val ended = repository.peekGame(testGameId)!!
        assertEquals(PendingGameTransition.BeginRoundEndDecision(ended.decisionRevision), ended.pendingTransition)
        assertNull(ended.ruleDecisionWin)
        val summary = ended.roundCompletion!!
        assertEquals(RoundCompletionClassification.WIN, summary.classification)
        assertEquals(basis.outcomeId, summary.outcomeId)
        assertEquals(basis.winnerPlayerIds, summary.beneficiaryPlayerIds)
        assertEquals(basis.responsiblePlayerIds, summary.responsiblePlayerIds)
        assertEquals(WinRoundDirective.EndRound, assertIs<HistoryFact.WinContinuationResolved>(repository.historyDrafts.single().fact).directive)
    }

    /** 續局判定收到的和牌張、反應來源與前後桌況都取自保存的資料，不從當前桌況重新推導。 */
    @Test
    fun `the continuation context comes from the stored transition`() = runTest {
        val repository = FakeGameRepository()
        val game = concludedWinGame()
        val transition = assertIs<PendingGameTransition.ConcludeRound>(game.pendingTransition)
        repository.setGame(game)
        var observed: WinRoundContinuationContext? = null

        invoke(repository, game, resolution = resolvers(directive = WinRoundDirective.EndRound) { observed = it })

        val context = observed!!
        val winBasis = transition.winBasis!!
        assertEquals(transition.previousTableState, context.previousTableState)
        assertEquals(game.tableState, context.settledTableState)
        assertEquals(winBasis.winnerPlayerIds, context.winnerPlayerIds)
        assertEquals(winBasis.winningTileId, context.winningTileId)
        assertEquals(winBasis.reactionSourcePlayerId, context.ronDiscarderId)
    }

    /** 和牌後本局繼續時，同一筆寫入套用後續桌況、移除待完成流程並開啟續打時的規則選擇。 */
    @Test
    fun `a continuing win resumes the round and opens its window in one write`() = runTest {
        val repository = FakeGameRepository()
        val game = concludedWinGame().withRuleDecisionWin()
        val (winner, next) = game.tableState.players
        repository.setGame(game)
        val snapshots = FakeGameSnapshotRepository()
        synchronizer(repository, snapshots).sync(testGameId, winner.id)
        val snapshotBefore = snapshots.getSnapshot(testGameId, winner.id)
        val directive = WinRoundDirective.ContinueRound(
            newlyFinishedPlayerIds = setOf(winner.id),
            nextPlayerId = next.id,
            settlementDetail = ContinuingWinSettlementDetail.WINNER_DETAILS,
        )

        val result = assertIs<Result.Continued>(
            value = invoke(repository, game, resolution = resolvers(directive), windows = RuleDecisionResolverRegistry().apply { register(AutoResolver) }, snapshots = snapshots),
        )

        assertEquals(directive, result.directive)
        val continued = repository.peekGame(testGameId)!!
        assertEquals(PendingGameTransition.AwaitContinuationPresentation(instance = game.nextDecisionRevision()), result.wait)
        assertEquals(result.wait, continued.pendingTransition)
        assertNull(continued.roundCompletion)
        assertNull(continued.ruleDecisionWin)
        assertNotEquals(snapshotBefore, snapshots.getSnapshot(testGameId, winner.id), "The observer snapshot must follow the continued round.")
        assertEquals(setOf(winner.id), continued.tableState.finishedPlayerIds)
        assertTrue(continued.tableState.turnPhase !is TurnPhase.RoundOver)
        assertEquals(RuleDecisionTiming.WIN_CONTINUES, continued.pendingRuleDecision?.timing)
        assertEquals(1, repository.writeCount)
        assertEquals(
            expected = listOf(HistoryFact.WinContinuationResolved::class, HistoryFact.RuleDecisionStarted::class),
            actual = repository.historyDrafts.map { it.fact::class },
        )
    }

    /** 已不是讀到的同一次待完成流程時不改變對局，也不呼叫規則。 */
    @Test
    fun `a stale transition leaves the game unchanged`() = runTest {
        val game = concludedWinGame()
        val transition = assertIs<PendingGameTransition.ConcludeRound>(game.pendingTransition)
        val cases = mapOf(
            "another instance" to game.copy(pendingTransition = transition.copy(instance = transition.instance - 1L)),
            "already concluded" to game.copy(pendingTransition = PendingGameTransition.BeginRoundEndDecision(transition.instance)),
            "next round" to game.copy(tableState = game.tableState.copy(roundSerial = game.tableState.roundSerial + 1)),
            "next opening" to game.copy(openingGeneration = game.openingGeneration + 1L),
            "another match" to game.copy(matchId = Uuid.random()),
            "window open" to game.copy(pendingRuleDecision = PendingRuleDecision.open(RuleDecisionStep("test:open", 0, emptyMap()), RuleDecisionTiming.ROUND_END)),
            "round in progress" to game.copy(tableState = transition.previousTableState),
        )
        cases.forEach { (label, current) ->
            val repository = FakeGameRepository()
            repository.setGame(current)
            var resolved = false

            val result = invoke(repository, game, resolution = resolvers(WinRoundDirective.EndRound) { resolved = true })

            assertEquals(Result.Stale, result, label)
            assertEquals(current, repository.peekGame(testGameId), label)
            assertTrue(repository.historyDrafts.isEmpty(), label)
            assertTrue(!resolved, label)
        }
        val missing = FakeGameRepository()
        assertEquals(Result.Stale, invoke(missing, game))
    }

    /** 和牌依據與結束方式不符，或規則讓本局繼續的判定無法套用時，以交易讀到的對局中止一次，不寫入。 */
    @Test
    fun `a contract violation aborts the read game once`() = runTest {
        val win = concludedWinGame()
        val winTransition = assertIs<PendingGameTransition.ConcludeRound>(win.pendingTransition)
        val (winner, next) = win.tableState.players
        val invalidContinuation = object : WinRoundContinuationResolver {
            override val id: String = "test:invalid_continuation"
            override val ruleModuleId: String = this@ConcludeRoundUseCaseTest.ruleModuleId
            override val priority: Int = 0

            override fun resolve(context: WinRoundContinuationContext, ruleModule: MahjongRuleModule<*>): WinRoundDirective = WinRoundDirective.ContinueRound(
                newlyFinishedPlayerIds = setOf(winner.id),
                nextPlayerId = winner.id,
                settlementDetail = ContinuingWinSettlementDetail.WINNER_DETAILS,
            )
        }
        val cases = mapOf(
            "win basis on a draw" to (
                win.copy(tableState = win.tableState.copy(turnPhase = TurnPhase.RoundOver(RoundConclusion.AbortiveDraw(RiichiExhaustiveDrawReason.SuuchaRiichi)))) to
                    resolvers(WinRoundDirective.EndRound)
                ),
            "win without win basis" to (win.copy(pendingTransition = winTransition.copy(winBasis = null)) to resolvers(WinRoundDirective.EndRound)),
            "win basis with other winners" to (
                win.copy(pendingTransition = winTransition.copy(winBasis = winTransition.winBasis!!.copy(winnerPlayerIds = setOf(next.id), reactionSourcePlayerId = null, responsiblePlayerIds = emptySet()))) to
                    resolvers(WinRoundDirective.EndRound)
                ),
            "continuation to a finished player" to (
                win to WinRoundContinuationResolverRegistry().apply {
                    register(invalidContinuation)
                    freeze()
                }
                ),
        )
        cases.forEach { (label, case) ->
            val (game, resolution) = case
            val repository = FakeGameRepository()
            repository.setGame(game)
            val aborted = mutableListOf<Pair<Game, String>>()
            val handler = GameAbortHandler { expected, reasonId, _ ->
                aborted += expected to reasonId
                repository.removeTableState(expected.id)
                true
            }

            val result = invoke(repository, game, resolution = resolution, abortHandler = handler)

            assertEquals(Result.Aborted(GameAbortReasonIds.INVALID_PROGRESSION), result, label)
            assertEquals(listOf(game to GameAbortReasonIds.INVALID_PROGRESSION), aborted, label)
            assertTrue(repository.historyDrafts.isEmpty(), label)
        }
    }

    /** 規則給的換局指示不成立（下一任莊家不在本桌）時視為違反契約，以交易讀到的對局中止，不寫入摘要。 */
    @Test
    fun `an invalid next dealer aborts the read game`() = runTest {
        val repository = FakeGameRepository()
        val game = concludedGame(conclusion = RoundConclusion.AbortiveDraw(RiichiExhaustiveDrawReason.SuuchaRiichi), winBasis = null)
        repository.setGame(game)
        val aborted = mutableListOf<Game>()

        val result = invoke(
            repository = repository,
            round = game,
            modules = invalidDealerModules(),
            abortHandler = GameAbortHandler { expected, _, _ ->
                aborted += expected
                true
            },
        )

        assertEquals(Result.Aborted(GameAbortReasonIds.INVALID_PROGRESSION), result)
        assertEquals(listOf(game), aborted)
        assertEquals(game, repository.peekGame(testGameId))
        assertTrue(repository.historyDrafts.isEmpty())
    }

    /** 換局指示不成立而交易讀到的對局在中止前已被同一場的新狀態取代時，回報過期並保留新狀態。 */
    @Test
    fun `an invalid next dealer after a newer write is stale`() = runTest {
        val repository = FakeGameRepository()
        val game = concludedGame(conclusion = RoundConclusion.AbortiveDraw(RiichiExhaustiveDrawReason.SuuchaRiichi), winBasis = null)
        repository.setGame(game)
        val newer = game.copy(forcedAutoPlayPlayerIds = setOf(game.tableState.players.first().id), decisionRevision = game.decisionRevision + 1L)
        val handler = GameAbortHandler { expected, _, _ ->
            repository.setGame(newer)
            repository.peekGame(expected.id) == expected
        }

        val result = invoke(repository, game, modules = invalidDealerModules(), abortHandler = handler)

        assertEquals(Result.Stale, result)
        assertEquals(newer, repository.peekGame(testGameId))
        assertTrue(repository.historyDrafts.isEmpty())
    }

    /** 本局繼續後要請玩家選擇卻沒有時間設定時，不寫入續局，也不記錄事實，只中止一次。 */
    @Test
    fun `a continuing win whose window lacks a time configuration aborts without writing`() = runTest {
        val repository = FakeGameRepository()
        val game = concludedWinGame()
        val (winner, next) = game.tableState.players
        repository.setGame(game)
        val directive = WinRoundDirective.ContinueRound(
            newlyFinishedPlayerIds = setOf(winner.id),
            nextPlayerId = next.id,
            settlementDetail = ContinuingWinSettlementDetail.WINNER_DETAILS,
        )
        val aborted = mutableListOf<Game>()

        val result = invoke(
            repository = repository,
            round = game,
            resolution = resolvers(directive),
            windows = RuleDecisionResolverRegistry().apply { register(InputResolver(next.id)) },
            abortHandler = GameAbortHandler { expected, _, _ ->
                aborted += expected
                true
            },
        )

        assertEquals(Result.Aborted(GameAbortReasonIds.RULE_EXECUTION_FAILED), result)
        assertEquals(listOf(game), aborted)
        assertEquals(game, repository.peekGame(testGameId))
        assertTrue(repository.historyDrafts.isEmpty())
    }

    /** 契約違反時這一場已被替換而沒有中止，回報過期，不改變對局。 */
    @Test
    fun `a contract violation on a replaced game is reported as stale`() = runTest {
        val repository = FakeGameRepository()
        val win = concludedWinGame()
        val game = win.copy(pendingTransition = assertIs<PendingGameTransition.ConcludeRound>(win.pendingTransition).copy(winBasis = null))
        repository.setGame(game)

        val result = invoke(repository, game, abortHandler = GameAbortHandler { _, _, _ -> false })

        assertEquals(Result.Stale, result)
        assertEquals(game, repository.peekGame(testGameId))
    }

    /**
     * 執行接手。
     *
     * @param repository 保存測試對局的 repository。
     * @param round 讀到待完成流程時的對局。
     * @param resolution 和牌後續局判定。
     * @param windows 規則選擇流程。
     * @param abortHandler 契約違反時接收中止請求的處理器。
     * @param modules 提供規則模組的註冊中心。
     * @param snapshots 保存同步後觀看者快照的 repository。
     * @return 接手的結果。
     */
    private suspend fun invoke(
        repository: FakeGameRepository,
        round: Game,
        resolution: WinRoundContinuationResolverRegistry = resolvers(WinRoundDirective.EndRound),
        windows: RuleDecisionResolverRegistry = RuleDecisionResolverRegistry(),
        abortHandler: GameAbortHandler = GameAbortHandler { _, _, _ -> true },
        modules: MahjongModuleRegistry = moduleRegistry,
        snapshots: FakeGameSnapshotRepository = FakeGameSnapshotRepository(),
    ): Result = ConcludeRoundUseCase(
        gameRepository = repository,
        moduleRegistry = modules,
        resolution = resolution,
        ruleDecisionResolverRegistry = windows,
        snapshotSynchronizer = synchronizer(repository, snapshots),
        abortGameHandler = abortHandler,
    )(round, assertIs<PendingGameTransition.ConcludeRound>(round.pendingTransition))

    /**
     * 建立寫入 [snapshots] 的快照同步。
     *
     * @param repository 權威對局來源。
     * @param snapshots 觀看者快照。
     * @return 快照同步。
     */
    private fun synchronizer(repository: FakeGameRepository, snapshots: FakeGameSnapshotRepository) = GameSnapshotSynchronizer(
        gameRepository = repository,
        snapshotRepository = snapshots,
        visibilityPolicy = GameVisibilityPolicyImpl(moduleRegistry, componentRegistry = bundledCoreExtensionRegistries().componentRegistry),
    )

    /**
     * 只註冊一個日麻模組，它的換局指示把莊家交給不在桌上的玩家。
     *
     * @return 模組註冊中心。
     */
    private fun invalidDealerModules(): MahjongModuleRegistry = MahjongModuleRegistryImpl().apply {
        register(
            definition = MahjongModuleDefinition(RiichiRuleConfig::class, "test:invalid-dealer") { config, id ->
                InvalidDealerRuleModule(RiichiRuleModule(id, config))
            },
        )
    }

    /**
     * 加上與保存的和牌依據一致的規則選擇和牌。
     *
     * @receiver 掛著和牌 [PendingGameTransition.ConcludeRound] 的對局。
     * @return 帶規則選擇和牌的對局。
     */
    private fun Game.withRuleDecisionWin(): Game {
        val basis = assertIs<PendingGameTransition.ConcludeRound>(pendingTransition).winBasis!!
        return copy(
            ruleDecisionWin = RuleDecisionWinOutcome(
                outcomeId = basis.outcomeId,
                winnerPlayerIds = basis.winnerPlayerIds,
                responsiblePlayerIds = basis.responsiblePlayerIds,
                winningTileId = basis.winningTileId,
                revealsWinnerHands = true,
            ),
        )
    }

    /**
     * 建立固定回傳 [directive] 的續局判定。
     *
     * @param directive 判定結果。
     * @param onResolve 收到續局情境時呼叫。
     * @return 已凍結的判定登記表。
     */
    private fun resolvers(directive: WinRoundDirective, onResolve: (WinRoundContinuationContext) -> Unit = {}): WinRoundContinuationResolverRegistry = WinRoundContinuationResolverRegistry().apply {
        register(
            resolver = object : WinRoundContinuationResolver {
                override val id: String = "test:fixed"
                override val ruleModuleId: String = this@ConcludeRoundUseCaseTest.ruleModuleId
                override val priority: Int = 0

                override fun resolve(context: WinRoundContinuationContext, ruleModule: MahjongRuleModule<*>): WinRoundDirective {
                    onResolve(context)
                    return directive
                }
            },
        )
        freeze()
    }

    /**
     * 建立第一位玩家榮和第二位玩家捨牌、尚待補上結算摘要的對局。計分責任人是第三位玩家，與反應來源分開。
     *
     * @return 掛著 [PendingGameTransition.ConcludeRound] 的對局。
     */
    private fun concludedWinGame(): Game {
        val previous = previousTable()
        val (winner, discarder, responsible) = previous.players
        return concludedGame(
            conclusion = RoundConclusion.Win(setOf(winner.id)),
            winBasis = ConcludedWinBasis(
                outcomeId = "test:ron",
                winnerPlayerIds = setOf(winner.id),
                winningTileId = Uuid.random(),
                reactionSourcePlayerId = discarder.id,
                responsiblePlayerIds = setOf(responsible.id),
            ),
        )
    }

    /**
     * 建立以 [conclusion] 結束、尚待補上結算摘要的對局。
     *
     * @param conclusion 本局結束方式。
     * @param winBasis 和牌依據。流局時為 null。
     * @param previous 結束前的桌況。
     * @return 掛著實例編號等於決策修訂的 [PendingGameTransition.ConcludeRound] 的對局。
     */
    private fun concludedGame(conclusion: RoundConclusion, winBasis: ConcludedWinBasis?, previous: TableState = previousTable()): Game = Game(
        tableState = previous.copy(turnPhase = TurnPhase.RoundOver(conclusion)),
        flowConfig = GameFlowConfig(),
        pendingTransition = PendingGameTransition.ConcludeRound(instance = 5L, previousTableState = previous, winBasis = winBasis),
        openingGeneration = 1L,
        decisionRevision = 5L,
    )

    /**
     * 結束前的日麻桌況。每次呼叫回傳同一組玩家。
     *
     * @return 本局進行中的桌況。
     */
    private fun previousTable(): TableState = baseTable

    private companion object {
        /** 測試對局共用的桌面識別碼。 */
        val testGameId: Uuid = Uuid.random()

        /** 結束前的日麻桌況。 */
        val baseTable: TableState = FakeTableStateFactory.create(
            id = testGameId,
            players = Wind.entries.map { FakeMahjongPlayerFactory.create(it) },
            config = RiichiRuleConfig(),
        ).copy(roundSerial = 2)

        /** 不需要玩家輸入、立即可推進的規則選擇。 */
        object AutoResolver : RuleDecisionResolver {
            override val ruleModuleId: String = BuiltInRuleModuleIds.RIICHI

            override fun begin(timing: RuleDecisionTiming, tableState: TableState, ruleModule: MahjongRuleModule<*>) = RuleDecisionStep(
                stepId = "test:auto_${timing.name.lowercase()}",
                stepIndex = 0,
                inputSpecsByPlayerId = emptyMap(),
            )

            override fun resolve(tableState: TableState, decision: PendingRuleDecision, ruleModule: MahjongRuleModule<*>) = RuleDecisionResolution(tableState, null)
        }

        /**
         * 每個時間點都請 [participantId] 確認一次的規則選擇。
         *
         * @property participantId 要確認的玩家。
         */
        class InputResolver(private val participantId: Uuid) : RuleDecisionResolver {
            override val ruleModuleId: String = BuiltInRuleModuleIds.RIICHI

            override fun begin(timing: RuleDecisionTiming, tableState: TableState, ruleModule: MahjongRuleModule<*>) = RuleDecisionStep(
                stepId = "test:confirm_${timing.name.lowercase()}",
                stepIndex = 0,
                inputSpecsByPlayerId = mapOf(participantId to RuleDecisionInputSpec.Confirmation),
            )

            override fun resolve(tableState: TableState, decision: PendingRuleDecision, ruleModule: MahjongRuleModule<*>) = RuleDecisionResolution(tableState, null)
        }

        /**
         * 保留日麻其餘行為，換局時把莊家交給不在桌上的玩家。
         *
         * @property delegate 提供其餘正常日麻行為的規則模組。
         */
        class InvalidDealerRuleModule(private val delegate: RiichiRuleModule) : MahjongRuleModule<RiichiRuleConfig> by delegate {
            override fun resolveRoundTransition(context: RoundTransitionContext): RoundTransitionDirective = RoundTransitionDirective.PassTo(Uuid.random())
        }
    }
}
