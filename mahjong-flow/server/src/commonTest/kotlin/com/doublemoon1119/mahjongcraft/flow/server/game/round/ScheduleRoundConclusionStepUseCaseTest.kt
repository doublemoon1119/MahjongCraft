package com.doublemoon1119.mahjongcraft.flow.server.game.round

import com.doublemoon1119.mahjongcraft.flow.common.error.platform.ExtensionFailurePolicy
import com.doublemoon1119.mahjongcraft.flow.common.game.history.HistoryFact
import com.doublemoon1119.mahjongcraft.flow.common.game.model.Game
import com.doublemoon1119.mahjongcraft.flow.common.game.model.GameFlowConfig
import com.doublemoon1119.mahjongcraft.flow.common.game.model.PendingGameTransition
import com.doublemoon1119.mahjongcraft.flow.common.game.model.PendingRuleDecision
import com.doublemoon1119.mahjongcraft.flow.common.game.model.RuleDecisionInputSpec
import com.doublemoon1119.mahjongcraft.flow.common.game.model.RuleDecisionStep
import com.doublemoon1119.mahjongcraft.flow.common.game.model.RuleDecisionTiming
import com.doublemoon1119.mahjongcraft.flow.common.game.model.platform.GameAbortReasonIds
import com.doublemoon1119.mahjongcraft.flow.server.api.extension.v0.RuleDecisionResolution
import com.doublemoon1119.mahjongcraft.flow.server.api.extension.v0.RuleDecisionResolver
import com.doublemoon1119.mahjongcraft.flow.server.game.abort.GameAbortHandler
import com.doublemoon1119.mahjongcraft.flow.server.game.conclusion.RoundConclusionCredential
import com.doublemoon1119.mahjongcraft.flow.server.game.repository.FakeGameRepository
import com.doublemoon1119.mahjongcraft.flow.server.game.round.ScheduleRoundConclusionStepUseCase.Result
import com.doublemoon1119.mahjongcraft.flow.server.game.round.ScheduleRoundConclusionStepUseCase.Step
import com.doublemoon1119.mahjongcraft.flow.server.game.ruledecision.RuleDecisionResolverRegistry
import com.doublemoon1119.mahjongcraft.logic.module.MahjongRuleModule
import com.doublemoon1119.mahjongcraft.logic.registry.platform.MahjongModuleRegistryImpl
import com.doublemoon1119.mahjongcraft.logic.table.RoundCompletionClassification
import com.doublemoon1119.mahjongcraft.logic.table.RoundCompletionSummary
import com.doublemoon1119.mahjongcraft.logic.table.RoundConclusion
import com.doublemoon1119.mahjongcraft.logic.table.RoundTransitionDirective
import com.doublemoon1119.mahjongcraft.logic.table.TableState
import com.doublemoon1119.mahjongcraft.logic.table.TurnPhase
import com.doublemoon1119.mahjongcraft.rules.riichi.logic.config.RiichiRuleConfig
import com.doublemoon1119.mahjongcraft.rules.riichi.logic.config.RiichiRuleModuleIds
import com.doublemoon1119.mahjongcraft.rules.riichi.testing.FakeRiichiTableStateFactory
import com.doublemoon1119.mahjongcraft.rules.testing.registerBundledRuleModules
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.test.runTest
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFails
import kotlin.test.assertIs
import kotlin.test.assertNotNull
import kotlin.test.assertNull
import kotlin.test.assertTrue
import kotlin.uuid.Uuid

/** [ScheduleRoundConclusionStepUseCase] 的本局收尾排定測試。 */
class ScheduleRoundConclusionStepUseCaseTest {
    private val moduleRegistry = MahjongModuleRegistryImpl().also(::registerBundledRuleModules)

    /** 規則需要選擇時，每一步都在同一筆寫入開啟該時間點的視窗、排定步驟並記錄開啟事實。 */
    @Test
    fun `each step opens its window together with the scheduled transition`() = runTest {
        steps.forEach { step ->
            val repository = FakeGameRepository()
            val game = waitingGame(step)
            repository.setGame(game)

            val result = invoke(
                repository = repository,
                resolvers = RuleDecisionResolverRegistry().apply { register(AutoResolver) },
                round = game,
                step = step,
            )

            assertEquals(Result.Opened, result, "step $step")
            val opened = assertNotNull(repository.getGame(testGameId))
            assertEquals(step.sample.timing, assertNotNull(opened.pendingRuleDecision).timing, "step $step")
            assertEquals(step.sample.scheduled, opened.pendingTransition, "step $step")
            assertEquals(1, repository.writeCount, "step $step")
            val started = assertIs<HistoryFact.RuleDecisionStarted>(repository.historyDrafts.single().fact)
            assertEquals(step.sample.timing, started.timing, "step $step")
        }
    }

    /** 規則不需要選擇時直接排定步驟，不開視窗，也不記錄事實。 */
    @Test
    fun `each step is scheduled directly when the rule needs no choice`() = runTest {
        steps.forEach { step ->
            val repository = FakeGameRepository()
            val game = waitingGame(step)
            repository.setGame(game)

            val result = invoke(repository = repository, resolvers = RuleDecisionResolverRegistry(), round = game, step = step)

            val scheduled = assertNotNull(repository.getGame(testGameId))
            assertEquals(Result.Scheduled(scheduled), result, "step $step")
            assertNull(scheduled.pendingRuleDecision, "step $step")
            assertEquals(game.copy(pendingTransition = step.sample.scheduled, decisionRevision = scheduled.decisionRevision), scheduled, "step $step")
            assertTrue(repository.historyDrafts.isEmpty(), "step $step")
        }
    }

    /** 對局已換成別的局、別的開局或別的場次，或掛著的不是預期的待完成流程時，不改變對局。 */
    @Test
    fun `a stale round or another transition is left unchanged`() = runTest {
        steps.forEach { step ->
            val game = waitingGame(step)
            val staleRounds = mapOf(
                "next round" to game.copy(tableState = game.tableState.copy(roundSerial = game.tableState.roundSerial + 1)),
                "next opening" to game.copy(openingGeneration = game.openingGeneration + 1L),
                "another match" to game.copy(matchId = Uuid.random()),
            )
            staleRounds.forEach { (label, round) ->
                val repository = FakeGameRepository()
                repository.setGame(game)

                val result = invoke(repository, RuleDecisionResolverRegistry().apply { register(AutoResolver) }, round = round, step = step)

                assertEquals(Result.NotApplicable, result, "$step $label")
                assertEquals(game, repository.getGame(testGameId), "$step $label")
                assertTrue(repository.historyDrafts.isEmpty(), "$step $label")
            }
            val otherTransitions = listOf(
                null,
                PendingGameTransition.SettleExhaustiveDraw,
                roundEnd,
                PendingGameTransition.BeginRoundEndDecision(instance = roundEnd.instance - 1L),
                exhaustedWall,
                PendingGameTransition.ResolveExhaustedWall(instance = exhaustedWall.instance - 1L),
                PendingGameTransition.AdvanceRound,
                PendingGameTransition.ReturnToRoom,
            )
            otherTransitions.filter { it != step.expectedTransition }.forEach { transition ->
                val repository = FakeGameRepository()
                val other = game.copy(pendingTransition = transition)
                repository.setGame(other)

                val result = invoke(repository, RuleDecisionResolverRegistry().apply { register(AutoResolver) }, round = other, step = step)

                assertEquals(Result.NotApplicable, result, "$step with $transition")
                assertEquals(other, repository.getGame(testGameId), "$step with $transition")
            }
        }
    }

    /** 一般流局結算只接手同一次載入的同一次牌山已摸完，而且本局還沒有結算摘要；換局不比較決策修訂。 */
    @Test
    fun `a draw settlement needs the same exhausted wall and no summary`() = runTest {
        val waiting = waitingGame(StepKind.EXHAUSTIVE_DRAW_SETTLEMENT)
        val summary = RoundCompletionSummary(
            outcomeId = "test:summary",
            classification = RoundCompletionClassification.EXHAUSTIVE_DRAW,
            beneficiaryPlayerIds = emptySet(),
            transitionDirective = RoundTransitionDirective.PassToNextSeat,
            settledScoresByPlayerId = waiting.tableState.players.associate { it.id to it.score },
            nextComboCountOverride = null,
        )
        val cases = mapOf(
            "another exhausted wall" to (waiting.copy(pendingTransition = PendingGameTransition.ResolveExhaustedWall(exhaustedWall.instance - 1L)) to waiting),
            "summary written" to (waiting.copy(roundCompletion = summary) to waiting.copy(roundCompletion = summary)),
        )
        val reloaded = FakeGameRepository().apply {
            setGame(waiting)
            reload()
        }

        assertEquals(Result.NotApplicable, invoke(reloaded, RuleDecisionResolverRegistry(), round = waiting, step = StepKind.EXHAUSTIVE_DRAW_SETTLEMENT), "reloaded")
        assertEquals(waiting, reloaded.getGame(testGameId), "reloaded")
        cases.forEach { (label, games) ->
            val (stored, round) = games
            val repository = FakeGameRepository()
            repository.setGame(stored)

            val result = invoke(repository, RuleDecisionResolverRegistry(), round = round, step = StepKind.EXHAUSTIVE_DRAW_SETTLEMENT)

            assertEquals(Result.NotApplicable, result, label)
            assertEquals(stored, repository.getGame(testGameId), label)
        }
        val roundChange = waitingGame(StepKind.ROUND_CHANGE)
        val repository = FakeGameRepository()
        repository.setGame(roundChange)

        val result = invoke(repository, RuleDecisionResolverRegistry(), round = roundChange.copy(decisionRevision = roundChange.decisionRevision - 1), step = StepKind.ROUND_CHANGE)

        assertIs<Result.Scheduled>(result)
    }

    /** 讀到換局待辦之後權威狀態以同樣內容重新載入：重現的相同待辦不排定，對局不變。 */
    @Test
    fun `a round change reappearing after a reload is not scheduled`() = runTest {
        val roundChange = waitingGame(StepKind.ROUND_CHANGE)
        val repository = FakeGameRepository()
        repository.setGame(roundChange)
        repository.reload()

        // 步驟帶的是重新載入前讀到的代數。
        val result = invoke(repository, RuleDecisionResolverRegistry(), round = roundChange, step = StepKind.ROUND_CHANGE)

        assertEquals(Result.NotApplicable, result)
        assertEquals(roundChange, repository.getGame(testGameId))
    }

    /** 本局已以其他方式結束時不排定一般流局結算，也不改變對局；換局本來就在本局結束後排定，不受影響。 */
    @Test
    fun `a draw settlement is not scheduled once the round has ended another way`() = runTest {
        steps.forEach { step ->
            val repository = FakeGameRepository()
            val waiting = waitingGame(step)
            val game = waiting.copy(tableState = waiting.tableState.copy(turnPhase = TurnPhase.RoundOver(RoundConclusion.Win(setOf(waiting.tableState.players.first().id)))))
            repository.setGame(game)

            val result = invoke(repository, RuleDecisionResolverRegistry(), round = game, step = step)

            if (step.sample.requiresRoundInProgress) {
                assertEquals(Result.NotApplicable, result, "step $step")
                assertEquals(game, repository.getGame(testGameId), "step $step")
            } else {
                assertEquals(Result.Scheduled(assertNotNull(repository.getGame(testGameId))), result, "step $step")
            }
        }
    }

    /** 選擇視窗仍開著時不再開一個，也不改變對局。 */
    @Test
    fun `an open window blocks the step`() = runTest {
        steps.forEach { step ->
            val repository = FakeGameRepository()
            val game = waitingGame(step)
            repository.setGame(game)
            invoke(repository, RuleDecisionResolverRegistry().apply { register(AutoResolver) }, round = game, step = step)
            val withWindow = assertNotNull(repository.getGame(testGameId)).copy(pendingTransition = step.expectedTransition)
            repository.setGame(withWindow)
            val draftsBefore = repository.historyDrafts.size

            val result = invoke(repository, RuleDecisionResolverRegistry().apply { register(AutoResolver) }, round = withWindow, step = step)

            assertEquals(Result.NotApplicable, result, "step $step")
            assertEquals(withWindow, repository.getGame(testGameId), "step $step")
            assertEquals(draftsBefore, repository.historyDrafts.size, "step $step")
        }
    }

    /** 開窗時規則違反契約，以交易讀到的對局中止並回報中止，不寫入排定的步驟。 */
    @Test
    fun `a contract violation aborts the read game and reports it`() = runTest {
        val repository = FakeGameRepository()
        val game = waitingGame(StepKind.ROUND_CHANGE)
        repository.setGame(game)
        var abortedBasis: Game? = null
        val abortHandler = GameAbortHandler { expected, _, _ ->
            abortedBasis = expected
            repository.removeTableState(expected.id)
            true
        }

        val result = invoke(repository, RuleDecisionResolverRegistry().apply { register(PlayerResolver) }, round = game, step = StepKind.ROUND_CHANGE, abortHandler = abortHandler)

        assertIs<Result.Aborted>(result)
        assertEquals(game, abortedBasis)
        assertNull(repository.getGame(testGameId))
    }

    /** 開窗時規則違反契約、但這一場已不是交易讀到的對局時，不中止也不改變對局。 */
    @Test
    fun `a contract violation on a replaced game is not reported as an abort`() = runTest {
        val repository = FakeGameRepository()
        val game = waitingGame(StepKind.ROUND_CHANGE)
        repository.setGame(game)

        val result = invoke(
            repository = repository,
            resolvers = RuleDecisionResolverRegistry().apply { register(PlayerResolver) },
            round = game,
            step = StepKind.ROUND_CHANGE,
            abortHandler = GameAbortHandler { _, _, _ -> false },
        )

        assertEquals(Result.NotApplicable, result)
        assertEquals(game, repository.getGame(testGameId))
    }

    /** 開窗時規則丟出可隔離的失敗，視為違反契約：每一步都以交易讀到的對局中止，未被採用時不改變對局。 */
    @Test
    fun `a failing window rule aborts the read game`() = runTest {
        for (step in steps) {
            for (adopted in listOf(true, false)) {
                val repository = FakeGameRepository()
                val game = waitingGame(step)
                repository.setGame(game)
                val aborts = mutableListOf<Pair<Game, String>>()
                val abortHandler = GameAbortHandler { expected, reasonId, _ ->
                    aborts += expected to reasonId
                    if (adopted) repository.removeTableState(expected.id)
                    adopted
                }

                val result = invoke(
                    repository = repository,
                    resolvers = RuleDecisionResolverRegistry().apply { register(ThrowingResolver(IllegalStateException("broken window"))) },
                    round = game,
                    step = step,
                    abortHandler = abortHandler,
                )

                assertEquals(listOf(game to GameAbortReasonIds.RULE_EXECUTION_FAILED), aborts, "$step adopted=$adopted")
                if (adopted) {
                    assertEquals(Result.Aborted(GameAbortReasonIds.RULE_EXECUTION_FAILED), result, "$step")
                    assertNull(repository.getGame(testGameId), "$step")
                } else {
                    assertEquals(Result.NotApplicable, result, "$step")
                    assertEquals(game, repository.getGame(testGameId), "$step")
                }
            }
        }
    }

    /** 開窗時規則丟出取消或不可隔離的錯誤時原樣傳出，不中止也不寫入；取消即使失敗政策視為可隔離也一樣。 */
    @Test
    fun `cancellation and severe errors from the window rule propagate`() = runTest {
        val failures = listOf(
            CancellationException("cancelled window") to ExtensionFailurePolicy { true },
            AssertionError("severe window failure") to ExtensionFailurePolicy.Default,
        )
        for (step in steps) {
            for ((failure, policy) in failures) {
                val repository = FakeGameRepository()
                val game = waitingGame(step)
                repository.setGame(game)
                var abortCount = 0

                val thrown = assertFails {
                    invoke(
                        repository = repository,
                        resolvers = RuleDecisionResolverRegistry().apply { register(ThrowingResolver(failure)) },
                        round = game,
                        step = step,
                        abortHandler = GameAbortHandler { _, _, _ ->
                            abortCount++
                            true
                        },
                        failurePolicy = policy,
                    )
                }

                assertTrue(thrown === failure || thrown.cause === failure, "$step ${failure::class.simpleName}")
                assertEquals(0, abortCount, "$step")
                assertEquals(game, repository.getGame(testGameId), "$step")
            }
        }
    }

    /**
     * 以指定 resolver 執行排定。
     *
     * @param repository 保存測試對局的 repository。
     * @param resolvers 提供測試規則選擇流程的 registry。
     * @param round 決定進行這一步時讀到的對局。
     * @param step 要排定的步驟種類，依 [round] 建立步驟。
     * @param abortHandler 契約違反時接收中止請求的處理器。
     * @param failurePolicy 判斷開窗時規則丟出的失敗能否隔離。
     * @return 排定的結果。
     */
    private suspend fun invoke(
        repository: FakeGameRepository,
        resolvers: RuleDecisionResolverRegistry,
        round: Game,
        step: StepKind,
        abortHandler: GameAbortHandler = GameAbortHandler { _, _, _ -> true },
        failurePolicy: ExtensionFailurePolicy = ExtensionFailurePolicy.Default,
    ): Result = ScheduleRoundConclusionStepUseCase(
        gameRepository = repository,
        moduleRegistry = moduleRegistry,
        resolverRegistry = resolvers,
        abortGameHandler = abortHandler,
        failurePolicy = failurePolicy,
    )(round.id, step.at(round))

    /**
     * 建立掛著 [step] 排定前待完成流程的日麻對局。
     *
     * @param step 要排定的步驟。
     * @return 測試用對局。
     */
    private fun waitingGame(step: StepKind): Game = Game(
        tableState = FakeRiichiTableStateFactory.create(id = testGameId, config = RiichiRuleConfig()).copy(roundSerial = 2),
        flowConfig = GameFlowConfig(),
        pendingTransition = step.expectedTransition,
        openingGeneration = 1L,
        decisionRevision = roundEnd.instance,
    )

    /** 這一步要接手的待完成流程。 */
    private val StepKind.expectedTransition: PendingGameTransition?
        get() = when (this) {
            StepKind.EXHAUSTIVE_DRAW_SETTLEMENT -> exhaustedWall
            StepKind.ROUND_CHANGE -> roundEnd
        }

    /** 以這種步驟的等待中對局建立的步驟，用來讀取步驟的固定屬性。 */
    private val StepKind.sample: Step
        get() = at(waitingGame(this))

    /**
     * 依決定進行這一步時讀到的對局建立步驟。
     *
     * @param round 決定進行這一步時讀到的對局。
     * @return 要排定的步驟。
     */
    private fun StepKind.at(round: Game): Step = when (this) {
        StepKind.EXHAUSTIVE_DRAW_SETTLEMENT -> Step.ExhaustiveDrawSettlement(
            exhaustedWall = RoundConclusionCredential(
                venueId = round.id,
                matchId = round.matchId,
                roundSerial = round.tableState.roundSerial,
                openingGeneration = round.openingGeneration,
                loadGeneration = INITIAL_LOAD_GENERATION,
                transition = exhaustedWall,
            ),
        )
        StepKind.ROUND_CHANGE -> Step.RoundChange(round, roundEnd, loadGeneration = INITIAL_LOAD_GENERATION)
    }

    /** 受測的步驟種類。 */
    private enum class StepKind {
        /** 一般流局結算。 */
        EXHAUSTIVE_DRAW_SETTLEMENT,

        /** 換局。 */
        ROUND_CHANGE,
    }

    private companion object {
        /** 新建的測試倉庫的載入代數，步驟以它作為讀到的代數。 */
        const val INITIAL_LOAD_GENERATION = 0L

        /** 換局步驟要接手的本局結算後待完成流程。 */
        val roundEnd = PendingGameTransition.BeginRoundEndDecision(instance = 3L)

        /** 一般流局結算要接手的牌山已摸完，實例與等待中對局的決策修訂相同。 */
        val exhaustedWall = PendingGameTransition.ResolveExhaustedWall(instance = 3L)

        /** 所有步驟。 */
        val steps: List<StepKind> = StepKind.entries

        /** 測試對局共用的桌面識別碼。 */
        val testGameId: Uuid = Uuid.random()

        /** 在任何時間點都只建立自動步驟的測試解析器。 */
        object AutoResolver : RuleDecisionResolver {
            override val ruleModuleId: String = RiichiRuleModuleIds.RIICHI

            override fun begin(timing: RuleDecisionTiming, tableState: TableState, ruleModule: MahjongRuleModule<*>) = RuleDecisionStep(
                stepId = "test:auto_${timing.name.lowercase()}",
                stepIndex = 0,
                inputSpecsByPlayerId = emptyMap(),
            )

            override fun resolve(tableState: TableState, decision: PendingRuleDecision, ruleModule: MahjongRuleModule<*>) = RuleDecisionResolution(tableState, null)
        }

        /**
         * 開窗時丟出 [failure] 的測試解析器。
         *
         * @property failure 開窗時丟出的失敗。
         */
        class ThrowingResolver(private val failure: Throwable) : RuleDecisionResolver {
            override val ruleModuleId: String = RiichiRuleModuleIds.RIICHI

            override fun begin(timing: RuleDecisionTiming, tableState: TableState, ruleModule: MahjongRuleModule<*>): RuleDecisionStep = throw failure

            override fun resolve(tableState: TableState, decision: PendingRuleDecision, ruleModule: MahjongRuleModule<*>) = RuleDecisionResolution(tableState, null)
        }

        /** 建立需要玩家輸入、但規則沒有提供時間設定的測試解析器。 */
        object PlayerResolver : RuleDecisionResolver {
            override val ruleModuleId: String = RiichiRuleModuleIds.RIICHI

            override fun begin(timing: RuleDecisionTiming, tableState: TableState, ruleModule: MahjongRuleModule<*>) = RuleDecisionStep(
                stepId = "test:player",
                stepIndex = 0,
                inputSpecsByPlayerId = mapOf(tableState.players.first().id to RuleDecisionInputSpec.Confirmation),
            )

            override fun resolve(tableState: TableState, decision: PendingRuleDecision, ruleModule: MahjongRuleModule<*>) = RuleDecisionResolution(tableState, null)
        }
    }
}
