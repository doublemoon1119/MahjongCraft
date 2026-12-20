package com.doublemoon1119.mahjongcraft.flow.server.game.round

import com.doublemoon1119.mahjongcraft.flow.common.error.platform.ExtensionFailurePolicy
import com.doublemoon1119.mahjongcraft.flow.common.game.history.HistoryFact
import com.doublemoon1119.mahjongcraft.flow.common.game.model.ActionTimeControl
import com.doublemoon1119.mahjongcraft.flow.common.game.model.Game
import com.doublemoon1119.mahjongcraft.flow.common.game.model.GameError
import com.doublemoon1119.mahjongcraft.flow.common.game.model.GameFlowConfig
import com.doublemoon1119.mahjongcraft.flow.common.game.model.MatchSettlementPresentationRequest
import com.doublemoon1119.mahjongcraft.flow.common.game.model.PendingGameTransition
import com.doublemoon1119.mahjongcraft.flow.common.game.model.PendingRuleDecision
import com.doublemoon1119.mahjongcraft.flow.common.game.model.RoundPlayerActivity
import com.doublemoon1119.mahjongcraft.flow.common.game.model.RuleDecisionStep
import com.doublemoon1119.mahjongcraft.flow.common.game.model.RuleDecisionTiming
import com.doublemoon1119.mahjongcraft.flow.common.game.model.platform.BuiltInRoundOutcomeIds
import com.doublemoon1119.mahjongcraft.flow.common.game.model.platform.GameAbortReasonIds
import com.doublemoon1119.mahjongcraft.flow.common.game.random.MatchSeed
import com.doublemoon1119.mahjongcraft.flow.common.game.service.GamePresentationPublisher
import com.doublemoon1119.mahjongcraft.flow.common.result.Outcome
import com.doublemoon1119.mahjongcraft.flow.server.api.extension.v0.RuleContractViolationException
import com.doublemoon1119.mahjongcraft.flow.server.game.abort.GameAbortHandler
import com.doublemoon1119.mahjongcraft.flow.server.game.preference.HandSortPreferenceStore
import com.doublemoon1119.mahjongcraft.flow.server.game.presence.MatchAbsenceSettings
import com.doublemoon1119.mahjongcraft.flow.server.game.repository.CommandCompletionMark
import com.doublemoon1119.mahjongcraft.flow.server.game.repository.ExplicitDecisionAdoption
import com.doublemoon1119.mahjongcraft.flow.server.game.repository.FakeGameRepository
import com.doublemoon1119.mahjongcraft.flow.server.game.repository.runGuardedCommand
import com.doublemoon1119.mahjongcraft.flow.server.game.ruledecision.RuleDecisionResolverRegistry
import com.doublemoon1119.mahjongcraft.flow.server.game.start.RoundStartAutoResolver
import com.doublemoon1119.mahjongcraft.flow.server.game.start.RoundStartUntimedResolver
import com.doublemoon1119.mahjongcraft.flow.server.game.start.singleResolverRegistry
import com.doublemoon1119.mahjongcraft.flow.server.state.AuthoritativeStateFailureReporter
import com.doublemoon1119.mahjongcraft.flow.server.state.AuthoritativeStateStore
import com.doublemoon1119.mahjongcraft.flow.server.state.AuthoritativeStateUpdate
import com.doublemoon1119.mahjongcraft.flow.server.state.CommitCallback
import com.doublemoon1119.mahjongcraft.flow.server.state.result.MatchResultFactSink
import com.doublemoon1119.mahjongcraft.logic.base.GameAction
import com.doublemoon1119.mahjongcraft.logic.base.Wind
import com.doublemoon1119.mahjongcraft.logic.component.ComponentSet
import com.doublemoon1119.mahjongcraft.logic.component.definition.ComponentEffectContext
import com.doublemoon1119.mahjongcraft.logic.config.GameLength
import com.doublemoon1119.mahjongcraft.logic.registry.ComponentRegistry
import com.doublemoon1119.mahjongcraft.logic.registry.platform.MahjongModuleRegistryImpl
import com.doublemoon1119.mahjongcraft.logic.table.BuiltInComponentOwners
import com.doublemoon1119.mahjongcraft.logic.table.BuiltInMatchEndReasonIds
import com.doublemoon1119.mahjongcraft.logic.table.RoundCompletionClassification
import com.doublemoon1119.mahjongcraft.logic.table.RoundCompletionSummary
import com.doublemoon1119.mahjongcraft.logic.table.RoundTransitionDirective
import com.doublemoon1119.mahjongcraft.logic.table.TableState
import com.doublemoon1119.mahjongcraft.rules.riichi.logic.component.RIICHI_STICK_POINTS
import com.doublemoon1119.mahjongcraft.rules.riichi.logic.component.riichiPotPoints
import com.doublemoon1119.mahjongcraft.rules.riichi.logic.config.RiichiExhaustiveDrawReason
import com.doublemoon1119.mahjongcraft.rules.riichi.logic.config.RiichiGameLength
import com.doublemoon1119.mahjongcraft.rules.riichi.logic.config.RiichiRuleConfig
import com.doublemoon1119.mahjongcraft.rules.riichi.logic.config.RiichiRuleModuleIds
import com.doublemoon1119.mahjongcraft.rules.riichi.logic.wall.RiichiWallFactory
import com.doublemoon1119.mahjongcraft.rules.riichi.testing.FakeRiichiTableStateFactory
import com.doublemoon1119.mahjongcraft.rules.riichi.testing.riichiTableComponents
import com.doublemoon1119.mahjongcraft.rules.testing.bundledCoreExtensionRegistries
import com.doublemoon1119.mahjongcraft.rules.testing.registerBundledRuleModules
import com.doublemoon1119.mahjongcraft.testing.flow.common.game.repository.componentValidatedGameRepository
import com.doublemoon1119.mahjongcraft.testing.flow.common.game.service.FakeGamePresentationPublisher
import com.doublemoon1119.mahjongcraft.testing.flow.common.game.testMatchSeed
import com.doublemoon1119.mahjongcraft.testing.flow.server.emptyRuleDecisionResolverRegistry
import com.doublemoon1119.mahjongcraft.testing.logic.table.FakeMahjongPlayerFactory
import kotlinx.coroutines.CoroutineStart
import kotlinx.coroutines.Job
import kotlinx.coroutines.launch
import kotlinx.coroutines.test.TestScope
import kotlinx.coroutines.test.runTest
import kotlinx.coroutines.withContext
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertIs
import kotlin.test.assertNotNull
import kotlin.test.assertNull
import kotlin.test.assertTrue
import kotlin.time.Duration
import kotlin.time.Duration.Companion.milliseconds
import kotlin.time.Duration.Companion.seconds
import kotlin.uuid.Uuid

/**
 * [AdvanceRoundUseCase] 的單元測試類別。
 *
 * 驗證連莊與過莊指示的套用、開下一局、整場對局結束時的過渡行為，以及快照與事件的同步行為。
 */
class AdvanceRoundUseCaseTest {

    /** 各測試共用的對局識別碼。 */
    private val gameId = Uuid.random()

    /** 記下每次中止的對局與原因，並回報已中止。 */
    private class AbortRecorder {
        /** 依呼叫順序記下的中止對局與原因。 */
        val calls = mutableListOf<Pair<Game, String>>()

        /** 記錄中止的處理者。 */
        val handler = GameAbortHandler { expected, reasonId, _ ->
            calls += expected to reasonId
            true
        }
    }

    /**
     * 組成換局用例與同步、呈現替身的測試環境。
     *
     * @property gameRepo 保存測試對局的權威倉庫。
     * @property moduleRegistry 內建規則模組註冊中心。
     * @property handSortPreferenceStore 玩家手牌排序偏好。
     * @property presentationPublisher 記錄呈現要求的替身。
     * @property useCase 受測換局用例。
     * @param absenceSettings 無人操作時結束對局的設定。
     * @param resolverRegistry 規則提供的局前選擇流程。
     * @param abortGameHandler 開窗時規則違反契約的中止處理。
     * @param componentRegistry 換局使用的組件定義。
     */
    private class Fixtures(
        absenceSettings: MatchAbsenceSettings = MatchAbsenceSettings.DISABLED,
        resolverRegistry: RuleDecisionResolverRegistry = emptyRuleDecisionResolverRegistry(),
        abortGameHandler: GameAbortHandler = GameAbortHandler { _, _, _ -> false },
        componentRegistry: ComponentRegistry = bundledCoreExtensionRegistries().componentRegistry,
    ) {
        val gameRepo = FakeGameRepository()
        val moduleRegistry = MahjongModuleRegistryImpl().also(::registerBundledRuleModules)
        val handSortPreferenceStore = HandSortPreferenceStore()
        val presentationPublisher = FakeGamePresentationPublisher()
        val useCase = AdvanceRoundUseCase(
            gameRepository = gameRepo,
            moduleRegistry = moduleRegistry,
            handSortPreferenceStore = handSortPreferenceStore,
            presentationPublisher = presentationPublisher,
            componentRegistry = componentRegistry,
            resolverRegistry = resolverRegistry,
            abortGameHandler = abortGameHandler,
            absenceSettings = absenceSettings,
            failurePolicy = ExtensionFailurePolicy.Default,
        )

        /**
         * 依測試桌況的動作紀錄建立本局摘要，再寫入測試倉庫。不重新計算和牌或流局結算。
         *
         * @param tableState 含有本局結算動作的桌況。
         * @param remainingReserveByPlayerId 要保留的玩家思考時間。null 時沿用預設值。
         * @param enabledAutomaticControlIdsByPlayerId 玩家目前啟用的自動控制項目。
         * @param flowConfig 對局流程設定。
         * @param aiPlayerStrategyKeys AI 座位與策略。
         * @param roundActivity 真人玩家在這一局怎麼完成決策。
         * @param inactiveRoundStreak 之前連續幾局無人主動操作。
         */
        fun setCompletedState(
            tableState: TableState,
            remainingReserveByPlayerId: Map<Uuid, Duration>? = null,
            enabledAutomaticControlIdsByPlayerId: Map<Uuid, Set<String>> = emptyMap(),
            flowConfig: GameFlowConfig = GameFlowConfig(),
            aiPlayerStrategyKeys: Map<Uuid, String> = emptyMap(),
            roundActivity: RoundPlayerActivity = RoundPlayerActivity(),
            inactiveRoundStreak: Int = 0,
        ) {
            val winners = tableState.players.filter { player ->
                player.actionHistory.any { it is GameAction.Tsumo || it is GameAction.Ron }
            }.mapTo(mutableSetOf()) { it.id }
            val drawPlayers = tableState.players.filter { player ->
                player.actionHistory.any { it is GameAction.ExhaustiveDraw }
            }.mapTo(mutableSetOf()) { it.id }
            val directive = if (tableState.dealerPlayerId in winners || tableState.dealerPlayerId in drawPlayers) {
                RoundTransitionDirective.RepeatDealer
            } else {
                RoundTransitionDirective.PassToNextSeat
            }
            val drawReason = tableState.players.asSequence()
                .flatMap { it.actionHistory.asSequence() }
                .filterIsInstance<GameAction.ExhaustiveDraw>()
                .firstOrNull()?.reason
            val completion = RoundCompletionSummary(
                outcomeId = when {
                    drawReason != null -> drawReason.id
                    tableState.players.any { player -> player.actionHistory.any { it is GameAction.Ron } } -> BuiltInRoundOutcomeIds.RON
                    else -> BuiltInRoundOutcomeIds.TSUMO
                },
                classification = if (drawReason == null) {
                    RoundCompletionClassification.WIN
                } else {
                    RoundCompletionClassification.EXHAUSTIVE_DRAW
                },
                beneficiaryPlayerIds = winners + drawPlayers,
                transitionDirective = directive,
                settledScoresByPlayerId = tableState.players.associate { it.id to it.score },
                nextComboCountOverride = null,
            )
            gameRepo.setGame(
                game = Game(
                    tableState = tableState,
                    flowConfig = flowConfig,
                    remainingReserveByPlayerId = remainingReserveByPlayerId
                        ?: tableState.players.associate { it.id to flowConfig.timeControl.reserve },
                    enabledAutomaticControlIdsByPlayerId = enabledAutomaticControlIdsByPlayerId,
                    aiPlayerStrategyKeys = aiPlayerStrategyKeys,
                    roundActivity = roundActivity,
                    inactiveRoundStreak = inactiveRoundStreak,
                    roundCompletion = completion,
                    pendingTransition = PendingGameTransition.AdvanceRound,
                    matchSeed = testMatchSeed(0),
                ),
            )
        }

        /**
         * 以倉庫目前的對局作為讀到的對局執行換局。
         *
         * @param gameId 對局識別碼。
         * @return 換局結果。
         */
        suspend fun advance(gameId: Uuid): Outcome<AdvanceRoundUseCase.AdvanceRoundResult, GameError> = useCase(checkNotNull(gameRepo.peekGame(gameId)))
    }

    /** 驗證不是待換局的同一局時不換局、不改變對局，回報找不到待換局的對局。 */
    @Test
    fun `a stale or unscheduled round change leaves the game unchanged`() = runTest {
        val fixtures = Fixtures()
        val table = FakeRiichiTableStateFactory.create(
            id = gameId,
            players = listOf(Wind.EAST, Wind.SOUTH, Wind.WEST, Wind.NORTH).map { FakeMahjongPlayerFactory.create(it) },
            config = RiichiRuleConfig(gameLength = RiichiGameLength.East),
        )
        fixtures.setCompletedState(table)
        val scheduled = checkNotNull(fixtures.gameRepo.peekGame(gameId))
        val cases = listOf(
            "no pending round change" to (scheduled.copy(pendingTransition = null) to scheduled.copy(pendingTransition = null)),
            "round end still pending" to (scheduled.copy(pendingTransition = PendingGameTransition.BeginRoundEndDecision(instance = 1L)) to scheduled),
            "next round" to (scheduled to scheduled.copy(tableState = table.copy(roundSerial = table.roundSerial + 1))),
            "next opening" to (scheduled to scheduled.copy(openingGeneration = scheduled.openingGeneration + 1L)),
            "another match" to (scheduled to scheduled.copy(matchId = Uuid.random())),
            "round end choice still open" to (
                scheduled.copy(
                    pendingRuleDecision = PendingRuleDecision.open(
                        step = RuleDecisionStep(stepId = "test:round_end", stepIndex = 0, inputSpecsByPlayerId = emptyMap()),
                        timing = RuleDecisionTiming.ROUND_END,
                    ),
                ) to scheduled
                ),
        )
        cases.forEach { (label, games) ->
            val (stored, read) = games
            fixtures.gameRepo.setGame(stored)

            assertEquals(Outcome.Error(GameError.GameNotFound(gameId)), fixtures.useCase(read), label)

            assertEquals(stored, fixtures.gameRepo.peekGame(gameId), label)
        }
        assertTrue(fixtures.gameRepo.historyDrafts.isEmpty())
    }

    /**
     * 驗證莊家胡牌時，連莊：本場數 +1、莊家不變、局數不變，且確實重新發了一手新牌、清空了
     * 每局狀態。
     */
    @Test
    fun `test advance round repeats dealer when dealer won`() = runTest {
        val fixtures = Fixtures()
        val dealerId = Uuid.random()
        val dealer = FakeMahjongPlayerFactory.create(Wind.EAST, id = dealerId)
            .copy(actionHistory = listOf(GameAction.Tsumo))
        val p2 = FakeMahjongPlayerFactory.create(Wind.SOUTH)
        val p3 = FakeMahjongPlayerFactory.create(Wind.WEST)
        val p4 = FakeMahjongPlayerFactory.create(Wind.NORTH)
        val players = listOf(dealer, p2, p3, p4)
        // 使用東風戰，避免單局模式在第一局完成時直接終局，讓測試能檢查連莊後的新局狀態。
        val config = RiichiRuleConfig(gameLength = RiichiGameLength.East)
        val table = FakeRiichiTableStateFactory.create(
            id = gameId,
            players = players,
            config = config,
            roundNumber = 1,
            comboCount = 0,
            prevalentWind = Wind.EAST,
        )
        val remainingReserveByPlayerId = players.associate { it.id to 12_345.milliseconds }
        fixtures.setCompletedState(
            tableState = table,
            remainingReserveByPlayerId = remainingReserveByPlayerId,
            enabledAutomaticControlIdsByPlayerId = mapOf(dealerId to setOf("example:auto_action")),
        )
        val stored = checkNotNull(fixtures.gameRepo.getGame(gameId))
        fixtures.gameRepo.setGame(stored.copy(deferredWinSettlements = listOf(testWinSettlement(table, RiichiRuleModuleIds.RIICHI, "test:earlier"))))
        val completed = checkNotNull(fixtures.gameRepo.getGame(gameId))

        val result = fixtures.advance(gameId)

        assertTrue(result is Outcome.Success, "Expected Success but got $result")
        val advanceResult = result.value
        assertEquals(false, advanceResult.isMatchOver)
        val newState = advanceResult.tableState
        assertEquals(1, newState.comboCount)
        val roll = newState.openingDiceRolls.single()
        assertEquals(dealerId, roll.playerId)
        assertEquals(0, roll.rollIndex)
        assertEquals(listOf(roll), fixtures.presentationPublisher.getPublishedOpeningRolls(gameId))
        val recorded = fixtures.gameRepo.historyDrafts.filter { it.fact is HistoryFact.DiceRolled }
        assertEquals(listOf(roll), recorded.map { (it.fact as HistoryFact.DiceRolled).roll })
        assertEquals(listOf(dealerId), recorded.map { it.actorPlayerId })
        assertTrue(fixtures.gameRepo.historyDrafts[1].fact is HistoryFact.RoundStarted)
        assertTrue(fixtures.gameRepo.historyDrafts[2].fact is HistoryFact.DiceRolled)
        assertEquals(1, newState.roundNumber)
        assertEquals(Wind.EAST, newState.prevalentWind)
        assertEquals(
            expected = remainingReserveByPlayerId,
            actual = fixtures.gameRepo.getGame(gameId)?.remainingReserveByPlayerId,
        )
        assertTrue(fixtures.gameRepo.getGame(gameId)?.enabledAutomaticControlIdsByPlayerId.isNullOrEmpty())
        assertEquals(1L, fixtures.gameRepo.getGame(gameId)?.automaticControlRevision)
        assertTrue(fixtures.gameRepo.getGame(gameId)?.deferredWinSettlements.isNullOrEmpty(), "The next round starts without earlier win settlements")
        val repeated = checkNotNull(fixtures.gameRepo.getGame(gameId))
        assertEquals(completed.tableState.roundSerial + 1, repeated.tableState.roundSerial)
        assertEquals(completed.openingGeneration, repeated.openingGeneration, "A dealer repeat keeps the opening generation")
        assertTrue(repeated.decisionRevision > completed.decisionRevision, "A new round is a new decision")
        assertEquals(
            expected = dealerId,
            actual = newState.dealerPlayerId,
            message = "Dealer should stay the same on a repeat.",
        )
        newState.players.forEach { player ->
            assertEquals(
                expected = config.initialHandSize,
                actual = player.hand.tiles.size,
                message = "A fresh hand should be dealt for the new round.",
            )
            assertTrue(player.actionHistory.isEmpty(), "actionHistory should be reset for the new round.")
        }
        assertNull(newState.pendingReaction)
        val layout = assertNotNull(fixtures.presentationPublisher.getPublishedWallStructure(gameId))
        val assemblyStructure = assertNotNull(fixtures.presentationPublisher.getPublishedWallAssemblyStructure(gameId))
        assertEquals(136, layout.placements.size)
        assertEquals(layout.placements.keys, assemblyStructure.keys)
        val dealtTileIds = newState.players.flatMap { player -> player.hand.tiles }.mapTo(mutableSetOf()) { it.id }
        assertTrue(layout.placements.keys.containsAll(dealtTileIds))
    }

    /**
     * 驗證非莊家胡牌時，過莊：本場數歸零、局數 +1、莊家換成座位順序中的下一位。
     */
    @Test
    fun `test advance round rotates dealer when dealer did not win`() = runTest {
        val fixtures = Fixtures()
        val dealer = FakeMahjongPlayerFactory.create(Wind.EAST)
        val nextDealerId = Uuid.random()
        val p2 = FakeMahjongPlayerFactory.create(Wind.SOUTH, id = nextDealerId)
            .copy(actionHistory = listOf(GameAction.Ron(Uuid.random())))
        val p3 = FakeMahjongPlayerFactory.create(Wind.WEST)
        val p4 = FakeMahjongPlayerFactory.create(Wind.NORTH)
        val table = FakeRiichiTableStateFactory.create(
            id = gameId,
            players = listOf(dealer, p2, p3, p4),
            config = RiichiRuleConfig(gameLength = RiichiGameLength.East),
            roundNumber = 1,
            comboCount = 2,
            prevalentWind = Wind.EAST,
        )
        fixtures.setCompletedState(table)

        val result = fixtures.advance(gameId)

        assertTrue(result is Outcome.Success, "Expected Success but got $result")
        val advanceResult = result.value
        assertEquals(false, advanceResult.isMatchOver)
        val newState = advanceResult.tableState
        assertEquals(0, newState.comboCount)
        assertEquals(2, newState.roundNumber)
        assertEquals(Wind.EAST, newState.prevalentWind)
        assertEquals(
            expected = nextDealerId,
            actual = newState.dealerPlayerId,
            message = "P2 (South) should become the new dealer.",
        )
    }

    /**
     * 建立一局已結算、下一局繼續的對局。
     *
     * @param fixtures 測試環境。
     * @param buildsWall 下一局是否砌實體牌牆。
     * @return 寫入的對局。
     */
    private suspend fun completedRoundThatContinues(fixtures: Fixtures, buildsWall: Boolean = true): Game {
        val winner = FakeMahjongPlayerFactory.create(Wind.SOUTH).copy(actionHistory = listOf(GameAction.Ron(Uuid.random())))
        val table = FakeRiichiTableStateFactory.create(
            id = gameId,
            players = listOf(FakeMahjongPlayerFactory.create(Wind.EAST), winner, FakeMahjongPlayerFactory.create(Wind.WEST), FakeMahjongPlayerFactory.create(Wind.NORTH)),
            config = RiichiRuleConfig(gameLength = RiichiGameLength.East, buildsWall = buildsWall),
            roundNumber = 1,
            prevalentWind = Wind.EAST,
        ).copy(roundSerial = 2)
        fixtures.setCompletedState(table)
        return checkNotNull(fixtures.gameRepo.getGame(gameId))
    }

    /** 新局與局前選擇視窗在同一筆交易寫入，事實接在擲骰之後；開局呈現的預備在寫入前取得、開局發牌排入後才釋放。 */
    @Test
    fun `the round start window is committed with the next round`() = runTest {
        val fixtures = Fixtures(resolverRegistry = singleResolverRegistry(RoundStartAutoResolver))
        val completed = completedRoundThatContinues(fixtures)
        val writesBefore = fixtures.gameRepo.writeCount
        var writesAtReservation: Int? = null
        fixtures.presentationPublisher.onReserveOpening = { writesAtReservation = fixtures.gameRepo.writeCount }

        assertTrue(fixtures.advance(gameId) is Outcome.Success)

        val next = checkNotNull(fixtures.gameRepo.getGame(gameId))
        assertEquals(RuleDecisionTiming.ROUND_START, next.pendingRuleDecision?.timing)
        val commit = fixtures.gameRepo.committedFacts.single { it.game?.tableState?.roundSerial == next.tableState.roundSerial }
        assertEquals(completed, commit.previousGame)
        assertTrue(commit.facts[0].fact is HistoryFact.RoundCompleted)
        assertTrue(commit.facts[1].fact is HistoryFact.RoundStarted)
        assertEquals(RoundStartAutoResolver.STEP_ID, (commit.facts.last().fact as HistoryFact.RuleDecisionStarted).stepId)
        assertEquals(writesBefore, writesAtReservation)
        assertEquals(
            expected = listOf(FakeGamePresentationPublisher.RESERVED, FakeGamePresentationPublisher.RELEASED_AFTER_DEAL),
            actual = fixtures.presentationPublisher.getOpeningReservationEvents(gameId),
        )
    }

    /**
     * 開窗時規則違反契約：不寫入新局，以交易讀到的對局中止一次並回報已中止，診斷帶有違反的類別與訊息；開局呈現的預備仍會釋放。
     */
    @Test
    fun `a rule contract violation at the round start aborts the read game once`() = runTest {
        val aborted = mutableListOf<Game>()
        val diagnostics = mutableListOf<String>()
        val fixtures = Fixtures(
            resolverRegistry = singleResolverRegistry(RoundStartUntimedResolver),
            abortGameHandler = GameAbortHandler { expected, _, diagnostic ->
                aborted += expected
                diagnostics += diagnostic
                true
            },
        )
        val completed = completedRoundThatContinues(fixtures)

        val result = fixtures.advance(gameId)

        assertIs<GameError.MatchAborted>((result as Outcome.Error).error)
        assertEquals(listOf(completed), aborted)
        assertTrue(diagnostics.single().startsWith("${RuleContractViolationException::class.simpleName}: "), diagnostics.single())
        assertEquals(completed, fixtures.gameRepo.getGame(gameId))
        assertNull(fixtures.presentationPublisher.getPublishedInitialDeal(gameId))
        assertEquals(
            expected = listOf(FakeGamePresentationPublisher.RESERVED, FakeGamePresentationPublisher.RELEASED),
            actual = fixtures.presentationPublisher.getOpeningReservationEvents(gameId),
        )
    }

    /** 下一局的牌牆、擲骰與發牌呈現都帶寫入的新局所屬的開局世代與局。 */
    @Test
    fun `the next round presents the opening generation of the written round`() = runTest {
        val fixtures = Fixtures()
        completedRoundThatContinues(fixtures)
        fixtures.gameRepo.setGame(checkNotNull(fixtures.gameRepo.getGame(gameId)).copy(openingGeneration = 5L))

        fixtures.advance(gameId)

        val openings = fixtures.presentationPublisher.getPresentedOpenings(gameId)
        assertTrue(openings.any { it.operation == "publishInitialDeal" })
        assertEquals(setOf(5L), openings.mapTo(mutableSetOf()) { it.openingGeneration })
        val nextRound = checkNotNull(fixtures.gameRepo.getGame(gameId)).tableState.roundSerial
        assertEquals(
            expected = listOf("publishWallStructure", "publishOpeningRolls", "publishInitialDeal").map { it to nextRound },
            actual = openings.filter { it.roundSerial != null }.map { it.operation to it.roundSerial },
        )
        assertTrue(nextRound > 0, "The next round has its own round serial")
    }

    /**
     * 解析牌的效果時丟錯的組件定義，其餘委派給 [delegate]。查詢開局就公開的牌牆牌會解析每張牌的效果。
     *
     * @property delegate 實際的組件定義。
     */
    private class FailingTileEffects(private val delegate: ComponentRegistry) : ComponentRegistry by delegate {
        /** 解析牌的效果的次數。 */
        var tileEffectCalls = 0
            private set

        override fun resolveEffects(context: ComponentEffectContext<*>): ComponentSet {
            if (context.ownerType == BuiltInComponentOwners.TILE) {
                tileEffectCalls++
                error("Tile effect failed")
            }
            return delegate.resolveEffects(context)
        }
    }

    /** 查詢下一局開局就公開的牌牆牌時擴充丟錯：以規則執行失敗中止讀到的對局，不寫入新局，沒有開局呈現。 */
    @Test
    fun `a failing public wall tile lookup aborts the round change`() = runTest {
        val aborted = mutableListOf<Pair<Game, String>>()
        val fixtures = Fixtures(
            abortGameHandler = GameAbortHandler { expected, reasonId, _ ->
                aborted += expected to reasonId
                true
            },
            componentRegistry = FailingTileEffects(bundledCoreExtensionRegistries().componentRegistry),
        )
        val completed = completedRoundThatContinues(fixtures)

        val result = fixtures.advance(gameId)

        assertEquals(GameError.MatchAborted(gameId, GameAbortReasonIds.RULE_EXECUTION_FAILED), (result as Outcome.Error).error)
        assertEquals(listOf(completed to GameAbortReasonIds.RULE_EXECUTION_FAILED), aborted)
        assertEquals(completed, fixtures.gameRepo.getGame(gameId))
        assertNull(fixtures.presentationPublisher.getPublishedWallStructureContext(gameId))
        assertNull(fixtures.presentationPublisher.getPublishedInitialDeal(gameId))
    }

    /** 規則不砌實體牌牆時不查詢下一局開局就公開的牌牆牌，換局照常。 */
    @Test
    fun `a wallless round change does not look up public wall tiles`() = runTest {
        val componentRegistry = FailingTileEffects(bundledCoreExtensionRegistries().componentRegistry)
        val fixtures = Fixtures(componentRegistry = componentRegistry)
        completedRoundThatContinues(fixtures, buildsWall = false)

        assertTrue(fixtures.advance(gameId) is Outcome.Success)

        assertEquals(0, componentRegistry.tileEffectCalls)
    }

    /** 規則不砌實體牌牆時，下一局仍發布沒有牌牆的牌牆步驟，排在發牌之前。 */
    @Test
    fun `a wallless next round still publishes its wall step`() = runTest {
        val fixtures = Fixtures()
        completedRoundThatContinues(fixtures, buildsWall = false)

        assertTrue(fixtures.advance(gameId) is Outcome.Success)

        val operations = fixtures.presentationPublisher.getPresentedOpenings(gameId).map { it.operation }
        assertTrue(operations.indexOf("publishWallStructure") in 0 until operations.indexOf("publishInitialDeal"), operations.toString())
        assertNull(fixtures.presentationPublisher.getPublishedWallStructure(gameId))
    }

    /** 同一桌之前的局已經發過牌：這次開窗違反契約、沒有發新的牌就釋放預備時，不記成發牌之後才釋放。 */
    @Test
    fun `an earlier deal does not count as dealt for a later reservation`() = runTest {
        val fixtures = Fixtures(resolverRegistry = singleResolverRegistry(RoundStartUntimedResolver))
        completedRoundThatContinues(fixtures)
        val earlier = checkNotNull(fixtures.gameRepo.getGame(gameId))
        fixtures.presentationPublisher.publishInitialDeal(gameId, earlier.matchId, earlier.openingGeneration, earlier.tableState, emptyMap(), emptyList(), emptyList())

        fixtures.advance(gameId)

        assertEquals(
            expected = listOf(FakeGamePresentationPublisher.RESERVED, FakeGamePresentationPublisher.RELEASED),
            actual = fixtures.presentationPublisher.getOpeningReservationEvents(gameId),
        )
    }

    /** 開窗時規則違反契約，但這一場已不是交易讀到的對局而沒有中止：回報找不到對局。 */
    @Test
    fun `a rule contract violation without an abort reports the game as gone`() = runTest {
        val fixtures = Fixtures(resolverRegistry = singleResolverRegistry(RoundStartUntimedResolver))
        completedRoundThatContinues(fixtures)

        val result = fixtures.advance(gameId)

        assertIs<GameError.GameNotFound>((result as Outcome.Error).error)
    }

    /**
     * 驗證下一局的牌山由對局種子與下一局的局序號衍生，讓每一局都使用不同的亂數。
     */
    @Test
    fun `test advance round deals the next round from the match seed`() = runTest {
        val fixtures = Fixtures()
        val config = RiichiRuleConfig(gameLength = RiichiGameLength.East)
        val winner = FakeMahjongPlayerFactory.create(Wind.SOUTH).copy(actionHistory = listOf(GameAction.Ron(Uuid.random())))
        val table = FakeRiichiTableStateFactory.create(
            id = gameId,
            players = listOf(FakeMahjongPlayerFactory.create(Wind.EAST), winner, FakeMahjongPlayerFactory.create(Wind.WEST), FakeMahjongPlayerFactory.create(Wind.NORTH)),
            config = config,
            roundNumber = 1,
            prevalentWind = Wind.EAST,
        ).copy(roundSerial = 2)
        fixtures.setCompletedState(table)
        val seed = MatchSeed.fromByteArray(ByteArray(MatchSeed.SIZE_BYTES) { 9 })
        fixtures.gameRepo.setGame(checkNotNull(fixtures.gameRepo.getGame(gameId)).copy(matchSeed = seed))

        val result = fixtures.advance(gameId)

        assertTrue(result is Outcome.Success, "Expected Success but got $result")
        val newState = result.value.tableState
        val dealtTileIds = (newState.tileWall.getAllTiles() + newState.reservedWallTiles + newState.players.flatMap { it.hand.allTiles }).map { it.id }.toSet()
        val expectedTileIds = RiichiWallFactory(config).create(seed.roundRandomness(roundOrdinal = 3).wall).getAllTiles().map { it.id }.toSet()
        assertEquals(expectedTileIds, dealtTileIds)
        assertEquals(3, newState.roundSerial)
        assertEquals(seed, fixtures.gameRepo.getGame(gameId)?.matchSeed)
    }

    /**
     * 驗證莊家一般流局時聽牌（`actionHistory` 有 `ExhaustiveDraw`）：連莊、本場數 +1、莊家不變，
     * 上一局流局時公開的手牌在新的一局不再公開。
     */
    @Test
    fun `test advance round repeats dealer when dealer was tenpai at exhaustive draw`() = runTest {
        val fixtures = Fixtures()
        val dealerId = Uuid.random()
        val dealer = FakeMahjongPlayerFactory.create(Wind.EAST, id = dealerId)
            .copy(actionHistory = listOf(GameAction.ExhaustiveDraw(RiichiExhaustiveDrawReason.Normal)))
        val p2 = FakeMahjongPlayerFactory.create(Wind.SOUTH)
        val p3 = FakeMahjongPlayerFactory.create(Wind.WEST)
        val p4 = FakeMahjongPlayerFactory.create(Wind.NORTH)
        val table = FakeRiichiTableStateFactory.create(
            id = gameId,
            players = listOf(dealer, p2, p3, p4),
            // 用 East（4 局）而非預設的 OneGame，理由同上一個連莊測試。
            config = RiichiRuleConfig(gameLength = RiichiGameLength.East),
            roundNumber = 1,
            comboCount = 0,
            prevalentWind = Wind.EAST,
        ).copy(publicTileEvidenceIds = setOf(Uuid.random()))
        fixtures.setCompletedState(table)

        val result = fixtures.advance(gameId)

        assertTrue(result is Outcome.Success, "Expected Success but got $result")
        val advanceResult = result.value
        assertEquals(false, advanceResult.isMatchOver)
        val newState = advanceResult.tableState
        assertEquals(1, newState.comboCount)
        assertEquals(1, newState.roundNumber)
        assertEquals(
            expected = dealerId,
            actual = newState.dealerPlayerId,
            message = "Dealer should stay the same when tenpai at exhaustive draw.",
        )
        assertEquals(emptySet(), newState.publicTileEvidenceIds, "Hands revealed at the draw are concealed again in the new round.")
    }

    /**
     * 驗證莊家一般流局時不聽（`actionHistory` 沒有 Tsumo/Ron/ExhaustiveDraw）：過莊、換下一位當莊家。
     */
    @Test
    fun `test advance round rotates dealer when dealer was noten at exhaustive draw`() = runTest {
        val fixtures = Fixtures()
        val dealer = FakeMahjongPlayerFactory.create(Wind.EAST)
        val nextDealerId = Uuid.random()
        // 莊家不聽時 actionHistory 完全空白（DeclareExhaustiveDrawUseCase 只把 ExhaustiveDraw
        // 記錄進聽牌玩家），p2 是否記錄跟這個判斷式無關，這裡刻意留空模擬「p2 也不聽」的情境。
        val p2 = FakeMahjongPlayerFactory.create(Wind.SOUTH, id = nextDealerId)
        val p3 = FakeMahjongPlayerFactory.create(Wind.WEST)
        val p4 = FakeMahjongPlayerFactory.create(Wind.NORTH)
        val table = FakeRiichiTableStateFactory.create(
            id = gameId,
            players = listOf(dealer, p2, p3, p4),
            config = RiichiRuleConfig(gameLength = RiichiGameLength.East),
            roundNumber = 1,
            comboCount = 2,
            prevalentWind = Wind.EAST,
        )
        fixtures.setCompletedState(table)

        val result = fixtures.advance(gameId)

        assertTrue(result is Outcome.Success, "Expected Success but got $result")
        val advanceResult = result.value
        assertEquals(false, advanceResult.isMatchOver)
        val newState = advanceResult.tableState
        assertEquals(0, newState.comboCount)
        assertEquals(2, newState.roundNumber)
        assertEquals(
            expected = nextDealerId,
            actual = newState.dealerPlayerId,
            message = "P2 (South) should become the new dealer.",
        )
    }

    /**
     * 驗證局數已達 [GameLength.totalRounds] 上限時，
     * 回報整場對局已結束，且不會開新的一局（回傳與寫回的桌況都與呼叫前完全相同）。
     */
    @Test
    fun `test advance round reports match over without starting a new round`() = runTest {
        val fixtures = Fixtures()
        val dealer = FakeMahjongPlayerFactory.create(Wind.EAST)
        val p2 = FakeMahjongPlayerFactory.create(Wind.SOUTH)
        val p3 = FakeMahjongPlayerFactory.create(Wind.WEST)
        val p4 = FakeMahjongPlayerFactory.create(Wind.NORTH)
        val table = FakeRiichiTableStateFactory.create(
            id = gameId,
            players = listOf(dealer, p2, p3, p4),
            config = RiichiRuleConfig(gameLength = RiichiGameLength.OneGame),
            roundNumber = 1,
            comboCount = 0,
            prevalentWind = Wind.EAST,
        )
        fixtures.setCompletedState(table)
        val matchId = checkNotNull(fixtures.gameRepo.getGame(gameId)).matchId

        val result = fixtures.advance(gameId)

        assertTrue(result is Outcome.Success, "Expected Success but got $result")
        val advanceResult = result.value
        assertEquals(true, advanceResult.isMatchOver)
        val matchSettlement = assertNotNull(fixtures.presentationPublisher.getPublishedMatchSettlement(gameId))
        assertEquals(RiichiRuleModuleIds.RIICHI, matchSettlement.ruleModuleId)
        assertEquals(
            expected = listOf(matchId),
            actual = fixtures.presentationPublisher.getPresentedMatches(gameId).filter { it.operation == "publishMatchSettlement" }.map { it.matchId },
        )
        assertEquals(advanceResult.tableState.players.size, matchSettlement.players.size)
        assertEquals(
            expected = advanceResult.tableState.players.map { it.score },
            actual = matchSettlement.players.map { it.finalScore },
        )
        assertEquals(
            expected = (1..advanceResult.tableState.players.size).toList(),
            actual = matchSettlement.players.map { it.finalRank }.sorted(),
        )
        // 四家同分：名次照規則的同分決勝（起家順位），牌譜記下與終局畫面相同的名次。
        val completed = fixtures.gameRepo.historyDrafts.mapNotNull { it.fact as? HistoryFact.MatchCompleted }.single()
        assertEquals(mapOf(dealer.id to 1, p2.id to 2, p3.id to 3, p4.id to 4), completed.finalRanksByPlayerId)
        assertEquals(matchSettlement.players.associate { it.playerId to it.finalRank }, completed.finalRanksByPlayerId)
        // 終局結果在提交時固定，名次與牌譜相同。
        val matchResult = assertNotNull(fixtures.gameRepo.getGame(gameId)?.matchResult)
        assertEquals(matchId, matchResult.matchId)
        assertEquals(completed.finalRanksByPlayerId, matchResult.players.associate { it.playerId to it.rank })
        assertEquals(listOf(1, 2, 3, 4), matchResult.players.map { it.rank })
        assertEquals(
            expected = table,
            actual = advanceResult.tableState,
            message = "Table state should be left completely untouched when the match is over.",
        )
        assertEquals(table, fixtures.gameRepo.getTableState(gameId), "Repository should not have been mutated either.")
    }

    /**
     * 經由權威儲存區結束整場，寫入被採用之後呼叫端才被取消：
     *
     * - 終局事實已在採用時登記，對局保存終局結果；
     * - 整場結算仍交給呈現，交出時交易鎖已釋放：另一筆不等待的寫入取得鎖。
     */
    @Test
    fun `a final write adopted before cancellation still registers the result and hands off the settlement`() = runTest {
        val fixtures = Fixtures()
        val store = storeWithCompletedOneGameMatch(fixtures)
        val matchId = checkNotNull(store.getGame(gameId)).matchId
        val captured = mutableListOf<Uuid>()
        lateinit var writer: Job
        store.setMatchResultFactSink(
            sink = object : MatchResultFactSink {
                override fun capture(venueId: Uuid, game: Game): Any {
                    captured += game.matchId
                    writer.cancel()
                    return Unit
                }

                override fun available() = Unit
            },
        )
        val lockFreeAtSettlement = mutableListOf<Boolean>()
        val probing = object : GamePresentationPublisher by fixtures.presentationPublisher {
            override fun publishMatchSettlement(gameId: Uuid, matchId: Uuid, request: MatchSettlementPresentationRequest) {
                lockFreeAtSettlement += tryWriteWithoutWaiting(store)
                fixtures.presentationPublisher.publishMatchSettlement(gameId = gameId, matchId = matchId, request = request)
            }
        }
        val useCase = storeBackedUseCase(fixtures, store, probing)

        writer = launch { useCase(checkNotNull(store.getGame(gameId))) }
        writer.join()

        assertTrue(writer.isCancelled)
        assertEquals(listOf(matchId), captured)
        assertEquals(listOf(true), lockFreeAtSettlement)
        assertEquals(matchId, store.oldestPendingMatchResult(gameId)?.result?.matchId)
        assertEquals(matchId, store.getGame(gameId)?.matchResult?.matchId)
        assertEquals(
            expected = listOf(matchId),
            actual = fixtures.presentationPublisher.getPresentedMatches(gameId).filter { it.operation == "publishMatchSettlement" }.map { it.matchId },
        )
    }

    /** 經由權威儲存區結束整場時呈現拒絕整場結算：寫入照樣完成，終局事實已登記，拒絕回報為鎖釋放後動作的失敗。 */
    @Test
    fun `a refused match settlement presentation keeps the final write and its result`() = runTest {
        val fixtures = Fixtures()
        val failures = mutableListOf<CommitCallback>()
        val store = storeWithCompletedOneGameMatch(
            fixtures = fixtures,
            failureReporter = object : AuthoritativeStateFailureReporter {
                override fun onHistoryRecordingFailed(matchId: Uuid, failure: Throwable) = Unit

                override fun onHistoryTableChangeUnavailable(matchId: Uuid, failure: Throwable) = Unit

                override fun onCommitCallbackFailed(callback: CommitCallback, failure: Throwable) {
                    failures += callback
                }
            },
        )
        store.setMatchResultFactSink(
            sink = object : MatchResultFactSink {
                override fun capture(venueId: Uuid, game: Game): Any = Unit

                override fun available() = Unit
            },
        )
        val refusing = object : GamePresentationPublisher by fixtures.presentationPublisher {
            override fun publishMatchSettlement(gameId: Uuid, matchId: Uuid, request: MatchSettlementPresentationRequest): Unit = throw IllegalStateException("presentation queue refused")
        }

        val result = storeBackedUseCase(fixtures, store, refusing)(checkNotNull(store.getGame(gameId)))

        assertTrue(assertIs<Outcome.Success<AdvanceRoundUseCase.AdvanceRoundResult>>(result).value.isMatchOver)
        assertEquals(listOf(CommitCallback.AFTER_RELEASED), failures)
        assertNotNull(store.oldestPendingMatchResult(gameId))
        assertNotNull(store.getGame(gameId)?.matchResult)
    }

    /**
     * 不等待鎖寫入一次（不改變狀態）。在呼叫端的協程中立即執行到第一次掛起，鎖被占用時立即失敗。
     *
     * @param store 權威儲存區。
     * @return 取得鎖時為 true。
     */
    private fun TestScope.tryWriteWithoutWaiting(store: AuthoritativeStateStore): Boolean {
        var acquired = false
        launch(start = CoroutineStart.UNDISPATCHED) {
            acquired = runCatching { store.update(waitForLock = false) { state -> AuthoritativeStateUpdate(state, Unit) } }.isSuccess
        }
        return acquired
    }

    /**
     * 建立一場已完成最後一局、等待換局的對局，放進新的權威儲存區。
     *
     * @param fixtures 建立對局的測試環境。
     * @param failureReporter 儲存區回報失敗的對象。
     * @return 保存這場對局的權威儲存區。
     */
    private suspend fun storeWithCompletedOneGameMatch(
        fixtures: Fixtures,
        failureReporter: AuthoritativeStateFailureReporter = AuthoritativeStateFailureReporter.NONE,
    ): AuthoritativeStateStore {
        fixtures.setCompletedState(
            tableState = FakeRiichiTableStateFactory.create(
                id = gameId,
                players = Wind.entries.map { FakeMahjongPlayerFactory.create(it) },
                config = RiichiRuleConfig(gameLength = RiichiGameLength.OneGame),
                roundNumber = 1,
                comboCount = 0,
                prevalentWind = Wind.EAST,
            ),
        )
        val game = checkNotNull(fixtures.gameRepo.peekGame(gameId))
        val store = AuthoritativeStateStore(failureReporter = failureReporter)
        store.update { state -> AuthoritativeStateUpdate(state.copy(games = state.games + (gameId to game)), Unit) }
        return store
    }

    /**
     * 以權威儲存區與正式的對局倉庫建立換局用例。
     *
     * @param fixtures 提供規則模組與其他元件的測試環境。
     * @param store 權威儲存區。
     * @param presentationPublisher 呈現層。
     * @return 換局用例。
     */
    private fun storeBackedUseCase(fixtures: Fixtures, store: AuthoritativeStateStore, presentationPublisher: GamePresentationPublisher) = AdvanceRoundUseCase(
        gameRepository = componentValidatedGameRepository(store, bundledCoreExtensionRegistries().componentRegistry),
        moduleRegistry = fixtures.moduleRegistry,
        handSortPreferenceStore = fixtures.handSortPreferenceStore,
        presentationPublisher = presentationPublisher,
        componentRegistry = bundledCoreExtensionRegistries().componentRegistry,
        resolverRegistry = emptyRuleDecisionResolverRegistry(),
        abortGameHandler = GameAbortHandler { _, _, _ -> false },
        absenceSettings = MatchAbsenceSettings.DISABLED,
        failurePolicy = ExtensionFailurePolicy.Default,
    )

    /**
     * 驗證連續無人主動操作的局數到達設定時，以 [BuiltInMatchEndReasonIds.PLAYERS_INACTIVE] 正常終局並保留成績。
     */
    @Test
    fun `test advance round ends the match after the configured number of inactive rounds`() = runTest {
        val fixtures = Fixtures(absenceSettings(inactiveRoundLimit = 2))
        val table = continuingTable()
        fixtures.setCompletedState(table, roundActivity = allTimedOut(table), inactiveRoundStreak = 1)

        val result = fixtures.advance(gameId)

        assertTrue(result is Outcome.Success, "Expected Success but got $result")
        assertTrue(result.value.isMatchOver)
        val game = assertNotNull(fixtures.gameRepo.getGame(gameId))
        assertEquals(BuiltInMatchEndReasonIds.PLAYERS_INACTIVE, game.matchEndReasonId)
        assertEquals(2, game.inactiveRoundStreak)
        val completed = fixtures.gameRepo.historyDrafts.mapNotNull { it.fact as? HistoryFact.MatchCompleted }.single()
        assertEquals(BuiltInMatchEndReasonIds.PLAYERS_INACTIVE, completed.reasonId)
        assertNotNull(fixtures.presentationPublisher.getPublishedMatchSettlement(gameId))
    }

    /** 驗證規則本來就要結束整場時，即使這一局無人操作也保留規則的終局原因。 */
    @Test
    fun `test advance round keeps the rule's end reason when the schedule ends the match anyway`() = runTest {
        val fixtures = Fixtures(absenceSettings(inactiveRoundLimit = 1))
        val table = continuingTable().copy(config = RiichiRuleConfig(gameLength = RiichiGameLength.OneGame))
        fixtures.setCompletedState(table, roundActivity = allTimedOut(table))

        val result = fixtures.advance(gameId)

        assertTrue(result is Outcome.Success, "Expected Success but got $result")
        assertTrue(result.value.isMatchOver)
        val game = assertNotNull(fixtures.gameRepo.getGame(gameId))
        assertEquals(BuiltInMatchEndReasonIds.SCHEDULE_COMPLETED, game.matchEndReasonId)
        assertEquals(1, game.inactiveRoundStreak)
    }

    /** 驗證未到達設定局數時照常開下一局，累計局數並清空這一局的活動紀錄。 */
    @Test
    fun `test advance round counts an inactive round below the limit and continues`() = runTest {
        val fixtures = Fixtures(absenceSettings(inactiveRoundLimit = 2))
        val table = continuingTable()
        fixtures.setCompletedState(table, roundActivity = allTimedOut(table))

        val result = fixtures.advance(gameId)

        assertTrue(result is Outcome.Success, "Expected Success but got $result")
        assertEquals(false, result.value.isMatchOver)
        val game = assertNotNull(fixtures.gameRepo.getGame(gameId))
        assertEquals(1, game.inactiveRoundStreak)
        assertEquals(RoundPlayerActivity(), game.roundActivity)
    }

    /** 驗證連續無人操作的局數停在上限，不會繞回；不設局數限制時照常開下一局。 */
    @Test
    fun `test advance round keeps the inactive round streak at its limit`() = runTest {
        val fixtures = Fixtures(absenceSettings(inactiveRoundLimit = 0))
        val table = continuingTable()
        fixtures.setCompletedState(table, roundActivity = allTimedOut(table), inactiveRoundStreak = TableState.MAX_ROUND_COUNT)

        val result = fixtures.advance(gameId)

        assertTrue(result is Outcome.Success, "Expected Success but got $result")
        assertEquals(TableState.MAX_ROUND_COUNT, fixtures.gameRepo.getGame(gameId)?.inactiveRoundStreak)
    }

    /** 驗證局序號到達上限時，不開下一局，以換局的契約違反中止一次，不寫入繞回的局數。 */
    @Test
    fun `test advance round reports an invalid progression when the round serial is at its limit`() = runTest {
        val aborts = AbortRecorder()
        val fixtures = Fixtures(abortGameHandler = aborts.handler)
        val table = continuingTable().copy(roundSerial = TableState.MAX_ROUND_COUNT - 1)
        fixtures.setCompletedState(table)
        val before = checkNotNull(fixtures.gameRepo.getGame(gameId))

        val result = fixtures.advance(gameId)

        assertEquals(GameError.MatchAborted(gameId, GameAbortReasonIds.INVALID_PROGRESSION), (result as Outcome.Error).error)
        assertEquals(listOf(before to GameAbortReasonIds.INVALID_PROGRESSION), aborts.calls)
        assertEquals(before, fixtures.gameRepo.getGame(gameId))
    }

    /** 驗證自動操作 revision 已用完時，不開下一局，以換局的契約違反中止一次。 */
    @Test
    fun `test advance round reports an invalid progression when the automatic control revision is exhausted`() = runTest {
        val aborts = AbortRecorder()
        val fixtures = Fixtures(abortGameHandler = aborts.handler)
        fixtures.setCompletedState(continuingTable())
        val before = checkNotNull(fixtures.gameRepo.getGame(gameId)).copy(automaticControlRevision = Long.MAX_VALUE)
        fixtures.gameRepo.setGame(before)

        val result = fixtures.advance(gameId)

        assertEquals(GameError.MatchAborted(gameId, GameAbortReasonIds.INVALID_PROGRESSION), (result as Outcome.Error).error)
        assertEquals(listOf(before to GameAbortReasonIds.INVALID_PROGRESSION), aborts.calls)
        assertEquals(before, fixtures.gameRepo.getGame(gameId))
    }

    /** 驗證換局違反契約、但中止依據已過期（中止沒有被採用）時，回報找不到對局，不改變對局。 */
    @Test
    fun `test advance round reports a stale invalid progression as game not found`() = runTest {
        val fixtures = Fixtures()
        fixtures.setCompletedState(continuingTable())
        val before = checkNotNull(fixtures.gameRepo.getGame(gameId)).copy(automaticControlRevision = Long.MAX_VALUE)
        fixtures.gameRepo.setGame(before)

        val result = fixtures.advance(gameId)

        assertEquals(GameError.GameNotFound(gameId), (result as Outcome.Error).error)
        assertEquals(before, fixtures.gameRepo.getGame(gameId))
    }

    /** 驗證設定為 0 時不因無人操作結束對局。 */
    @Test
    fun `test advance round ignores inactive rounds when the limit is zero`() = runTest {
        val fixtures = Fixtures(absenceSettings(inactiveRoundLimit = 0))
        val table = continuingTable()
        fixtures.setCompletedState(table, roundActivity = allTimedOut(table), inactiveRoundStreak = 5)

        val result = fixtures.advance(gameId)

        assertTrue(result is Outcome.Success, "Expected Success but got $result")
        assertEquals(false, result.value.isMatchOver)
    }

    /** 驗證任何一位真人主動操作過，這一局就不算無人操作，累計局數歸零。 */
    @Test
    fun `test advance round resets the inactive streak when a player acted`() = runTest {
        val fixtures = Fixtures(absenceSettings(inactiveRoundLimit = 2))
        val table = continuingTable()
        val activity = allTimedOut(table).withActive(table.players.first().id)
        fixtures.setCompletedState(table, roundActivity = activity, inactiveRoundStreak = 1)

        val result = fixtures.advance(gameId)

        assertTrue(result is Outcome.Success, "Expected Success but got $result")
        assertEquals(false, result.value.isMatchOver)
        assertEquals(0, fixtures.gameRepo.getGame(gameId)?.inactiveRoundStreak)
    }

    /**
     * 玩家的命令採用決策的那一筆寫入已提交、命令還沒返回時，另一個工作接著換局：換局讀到這一筆寫入一併記下的活動。
     *
     * - 主動操作讓連續無人操作的局數歸零，對局繼續。
     * - 補上最後一位真人的逾時紀錄時，這一局算無人操作，到達設定局數而結束對局。
     */
    @Test
    fun `a round change right after an adopted decision reads its activity`() = runTest {
        listOf(false to false, true to true).forEach { (timedOut, matchOver) ->
            val fixtures = Fixtures(absenceSettings(inactiveRoundLimit = 2))
            val table = continuingTable()
            val actorId = table.players.first().id
            fixtures.setCompletedState(table, roundActivity = RoundPlayerActivity(timedOutPlayerIds = table.players.mapTo(mutableSetOf()) { it.id } - actorId), inactiveRoundStreak = 1)
            val completion = CommandCompletionMark(playerId = actorId, timedOut = timedOut, releasesForcedAutoPlay = timedOut, awaits = { true })
            var result: Outcome<AdvanceRoundUseCase.AdvanceRoundResult, GameError>? = null

            runGuardedCommand(gameId, ruleSubmission = true, completion = completion) {
                withContext(ExplicitDecisionAdoption(actorId)) {
                    fixtures.gameRepo.updateGame(gameId) { it!!.copy(automaticControlRevision = it.automaticControlRevision + 1) to Unit }
                }
                result = fixtures.advance(gameId)
            }

            val advanced = result
            assertTrue(advanced is Outcome.Success, "Expected Success but got $advanced")
            assertEquals(matchOver, advanced.value.isMatchOver, "timed out: $timedOut")
            assertEquals(if (matchOver) 2 else 0, fixtures.gameRepo.getGame(gameId)?.inactiveRoundStreak, "timed out: $timedOut")
        }
    }

    /** 驗證只要有一位真人這一局沒有逾時過，就不算無人操作。 */
    @Test
    fun `test advance round does not count a round where a player never timed out`() = runTest {
        val fixtures = Fixtures(absenceSettings(inactiveRoundLimit = 1))
        val table = continuingTable()
        val activity = RoundPlayerActivity(timedOutPlayerIds = table.players.drop(1).mapTo(mutableSetOf()) { it.id })
        fixtures.setCompletedState(table, roundActivity = activity)

        val result = fixtures.advance(gameId)

        assertTrue(result is Outcome.Success, "Expected Success but got $result")
        assertEquals(false, result.value.isMatchOver)
        assertEquals(0, fixtures.gameRepo.getGame(gameId)?.inactiveRoundStreak)
    }

    /** 驗證有 AI 座位的對局不因無人操作結束。 */
    @Test
    fun `test advance round never counts inactive rounds in a match with an AI seat`() = runTest {
        val fixtures = Fixtures(absenceSettings(inactiveRoundLimit = 1))
        val table = continuingTable()
        val aiId = table.players.last().id
        val humans = table.players.dropLast(1).mapTo(mutableSetOf()) { it.id }
        fixtures.setCompletedState(
            tableState = table,
            aiPlayerStrategyKeys = mapOf(aiId to "test:ai"),
            roundActivity = RoundPlayerActivity(timedOutPlayerIds = humans),
        )

        val result = fixtures.advance(gameId)

        assertTrue(result is Outcome.Success, "Expected Success but got $result")
        assertEquals(false, result.value.isMatchOver)
    }

    /** 驗證基本思考時間為 0 的對局不因無人操作結束。 */
    @Test
    fun `test advance round never counts inactive rounds without base thinking time`() = runTest {
        val fixtures = Fixtures(absenceSettings(inactiveRoundLimit = 1))
        val table = continuingTable()
        fixtures.setCompletedState(
            tableState = table,
            flowConfig = GameFlowConfig(timeControl = ActionTimeControl.Custom(base = Duration.ZERO, reserve = 10.seconds)),
            roundActivity = allTimedOut(table),
        )

        val result = fixtures.advance(gameId)

        assertTrue(result is Outcome.Success, "Expected Success but got $result")
        assertEquals(false, result.value.isMatchOver)
    }

    /**
     * 建立東風戰第一局、由非莊家和牌的桌況，規則本身會繼續對局。
     *
     * @return 規則會開下一局的桌況。
     */
    private fun continuingTable(): TableState = FakeRiichiTableStateFactory.create(
        id = gameId,
        players = listOf(
            FakeMahjongPlayerFactory.create(Wind.EAST),
            FakeMahjongPlayerFactory.create(Wind.SOUTH).copy(actionHistory = listOf(GameAction.Ron(Uuid.random()))),
            FakeMahjongPlayerFactory.create(Wind.WEST),
            FakeMahjongPlayerFactory.create(Wind.NORTH),
        ),
        config = RiichiRuleConfig(gameLength = RiichiGameLength.East),
        roundNumber = 1,
        comboCount = 0,
        prevalentWind = Wind.EAST,
    )

    /**
     * 建立所有玩家這一局都只有逾時代打的活動紀錄。
     *
     * @param table 這一局的桌況。
     * @return 每位玩家都逾時過、沒有人主動操作的紀錄。
     */
    private fun allTimedOut(table: TableState): RoundPlayerActivity = RoundPlayerActivity(
        timedOutPlayerIds = table.players.mapTo(mutableSetOf()) { it.id },
    )

    /**
     * 建立只設定無人操作局數上限的設定。
     *
     * @param inactiveRoundLimit 連續幾局無人主動操作就結束這場。
     * @return 測試用設定。
     */
    private fun absenceSettings(inactiveRoundLimit: Int): MatchAbsenceSettings = object : MatchAbsenceSettings {
        override val inactiveRoundLimit: Int = inactiveRoundLimit
        override val offlinePauseLimit: Duration = Duration.ZERO
    }

    /**
     * 驗證整場對局結束時，桌上未被任何人收下的立直棒歸給最終第一名（分數最高者）——這位玩家的分數
     * 應加上 `立直棒數 * 1000`，對局組件中的供託應歸零。
     */
    @Test
    fun `test advance round awards leftover stick pot to the top-ranked player at match end`() = runTest {
        val fixtures = Fixtures()
        val dealer = FakeMahjongPlayerFactory.create(Wind.EAST).copy(score = 20000)
        val topPlayer = FakeMahjongPlayerFactory.create(Wind.SOUTH).copy(score = 30000)
        val p3 = FakeMahjongPlayerFactory.create(Wind.WEST).copy(score = 25000)
        val p4 = FakeMahjongPlayerFactory.create(Wind.NORTH).copy(score = 22000)
        val table = FakeRiichiTableStateFactory.create(
            id = gameId,
            players = listOf(dealer, topPlayer, p3, p4),
            config = RiichiRuleConfig(gameLength = RiichiGameLength.OneGame),
            roundNumber = 1,
            comboCount = 0,
            prevalentWind = Wind.EAST,
            components = riichiTableComponents(potPoints = 2000),
        )
        fixtures.setCompletedState(table)

        val result = fixtures.advance(gameId)

        assertTrue(result is Outcome.Success, "Expected Success but got $result")
        val advanceResult = result.value
        assertEquals(true, advanceResult.isMatchOver)
        val finalTopPlayer = advanceResult.tableState.players.first { it.id == topPlayer.id }
        assertEquals(32000, finalTopPlayer.score, "The final 1st place player should collect all leftover riichi sticks (2 * 1000).")
        assertEquals(
            expected = 0,
            actual = (advanceResult.tableState.riichiPotPoints() / RIICHI_STICK_POINTS),
            message = "The stick pot should be reset once collected.",
        )
        assertEquals(advanceResult.tableState, fixtures.gameRepo.getTableState(gameId), "Repository should reflect the swept state.")
    }

    /**
     * 驗證終局排名同分決勝依 `initialSeatIndex`（起家順位）：A(南) 跟 B(西) 並列最高分 28000，A 起家順位
     * 較前（南 < 西），供託應該歸給 A，不是 B——用來確認 `compareForMatchRanking` 真的有在比
     * 起家順位，不是只比分數。
     */
    @Test
    fun `test advance round breaks tied match ranking by initialSeat when awarding leftover stick pot`() = runTest {
        val fixtures = Fixtures()
        val playerA = FakeMahjongPlayerFactory.create(Wind.SOUTH).copy(score = 28000)
        val playerB = FakeMahjongPlayerFactory.create(Wind.WEST).copy(score = 28000)
        val playerC = FakeMahjongPlayerFactory.create(Wind.EAST).copy(score = 24000)
        val playerD = FakeMahjongPlayerFactory.create(Wind.NORTH).copy(score = 20000)
        val table = FakeRiichiTableStateFactory.create(
            id = gameId,
            players = listOf(playerA, playerB, playerC, playerD),
            config = RiichiRuleConfig(gameLength = RiichiGameLength.OneGame),
            roundNumber = 1,
            comboCount = 0,
            prevalentWind = Wind.EAST,
            components = riichiTableComponents(potPoints = 1000),
        )
        fixtures.setCompletedState(table)

        val result = fixtures.advance(gameId)

        assertTrue(result is Outcome.Success, "Expected Success but got $result")
        val advanceResult = result.value
        val finalA = advanceResult.tableState.players.first { it.id == playerA.id }
        val finalB = advanceResult.tableState.players.first { it.id == playerB.id }
        assertEquals(29000, finalA.score, "A sits closer to the starting dealer (South before West) and should win the tie.")
        assertEquals(28000, finalB.score, "B should not receive the stick pot despite the tied score.")
    }

    /** 驗證終局收下供託後分數超出整數範圍時以規則錯誤中止，不寫入繞回的分數。 */
    @Test
    fun `test advance round rejects a leftover stick pot that overflows the top score`() = runTest {
        val aborts = AbortRecorder()
        val fixtures = Fixtures(abortGameHandler = aborts.handler)
        val topPlayer = FakeMahjongPlayerFactory.create(Wind.EAST).copy(score = Int.MAX_VALUE - 500)
        val others = listOf(Wind.SOUTH, Wind.WEST, Wind.NORTH).map { FakeMahjongPlayerFactory.create(it).copy(score = 0) }
        val table = FakeRiichiTableStateFactory.create(
            id = gameId,
            players = listOf(topPlayer) + others,
            config = RiichiRuleConfig(gameLength = RiichiGameLength.OneGame),
            roundNumber = 1,
            comboCount = 0,
            prevalentWind = Wind.EAST,
            components = riichiTableComponents(potPoints = 2000),
        )
        fixtures.setCompletedState(table)
        val before = checkNotNull(fixtures.gameRepo.getGame(gameId))

        val result = fixtures.advance(gameId)

        assertIs<GameError.MatchAborted>((result as Outcome.Error).error)
        assertEquals(listOf(before), aborts.calls.map { it.first })
        assertEquals(table, fixtures.gameRepo.getTableState(gameId))
    }

    /**
     * 驗證整場對局結束時，桌上沒有未被收下的立直棒，分數與桌況完全不受影響。
     */
    @Test
    fun `test advance round leaves scores untouched at match end when there is no leftover stick pot`() = runTest {
        val fixtures = Fixtures()
        val dealer = FakeMahjongPlayerFactory.create(Wind.EAST)
        val p2 = FakeMahjongPlayerFactory.create(Wind.SOUTH)
        val p3 = FakeMahjongPlayerFactory.create(Wind.WEST)
        val p4 = FakeMahjongPlayerFactory.create(Wind.NORTH)
        val table = FakeRiichiTableStateFactory.create(
            id = gameId,
            players = listOf(dealer, p2, p3, p4),
            config = RiichiRuleConfig(gameLength = RiichiGameLength.OneGame),
            roundNumber = 1,
            comboCount = 0,
            prevalentWind = Wind.EAST,
            components = riichiTableComponents(potPoints = 0),
        )
        fixtures.setCompletedState(table)

        val result = fixtures.advance(gameId)

        assertTrue(result is Outcome.Success, "Expected Success but got $result")
        val advanceResult = result.value
        assertEquals(true, advanceResult.isMatchOver)
        assertEquals(table, advanceResult.tableState, "No leftover stick pot means the table state should be left untouched.")
    }

    /**
     * 驗證 progression policy 的擊飛判定：即使局數遠未達
     * [GameLength.totalRounds] 上限，只要有玩家分數低於 0，整場對局也應該立即結束，不開新的一局。
     */
    @Test
    fun `test advance round reports match over when a player is bankrupt even before the final round`() = runTest {
        val fixtures = Fixtures()
        val dealer = FakeMahjongPlayerFactory.create(Wind.EAST).copy(score = -500)
        val p2 = FakeMahjongPlayerFactory.create(Wind.SOUTH).copy(score = 30500)
        val p3 = FakeMahjongPlayerFactory.create(Wind.WEST).copy(score = 25000)
        val p4 = FakeMahjongPlayerFactory.create(Wind.NORTH).copy(score = 25000)
        val table = FakeRiichiTableStateFactory.create(
            id = gameId,
            players = listOf(dealer, p2, p3, p4),
            config = RiichiRuleConfig(gameLength = RiichiGameLength.TwoWinds),
            roundNumber = 1,
            comboCount = 0,
            prevalentWind = Wind.EAST,
        )
        fixtures.setCompletedState(table)

        val result = fixtures.advance(gameId)

        assertTrue(result is Outcome.Success, "Expected Success but got $result")
        val advanceResult = result.value
        assertEquals(true, advanceResult.isMatchOver, "A negative score should end the match immediately (Tobi).")
        assertEquals(table, advanceResult.tableState, "Table state should be left completely untouched when the match is over.")
    }

    /**
     * 驗證開新的一局後，平台收到新一局的配牌演出。
     */
    @Test
    fun `test advance round publishes the deal`() = runTest {
        val fixtures = Fixtures()
        val dealerId = Uuid.random()
        val dealer = FakeMahjongPlayerFactory.create(Wind.EAST, id = dealerId)
            .copy(actionHistory = listOf(GameAction.Tsumo))
        val p2 = FakeMahjongPlayerFactory.create(Wind.SOUTH)
        val p3 = FakeMahjongPlayerFactory.create(Wind.WEST)
        val p4 = FakeMahjongPlayerFactory.create(Wind.NORTH)
        val table = FakeRiichiTableStateFactory.create(
            id = gameId,
            players = listOf(dealer, p2, p3, p4),
            // 用 East（4 局）而非預設的 OneGame——這裡要驗證的是「開下一局後的配牌演出」，
            // 用 OneGame 會讓這局直接結束對局，走進完全不同（也不會開新局）的分支。
            config = RiichiRuleConfig(gameLength = RiichiGameLength.East),
        )
        fixtures.setCompletedState(table)

        fixtures.advance(gameId)

        assertNotNull(fixtures.presentationPublisher.getPublishedInitialDeal(gameId))
        assertNull(fixtures.presentationPublisher.getPublishedMatchSettlement(gameId))
    }

    /**
     * 驗證對局不存在時回傳 [GameError.GameNotFound]。
     */
    @Test
    fun `test advance round fails when game not found`() = runTest {
        val fixtures = Fixtures()

        val result = fixtures.useCase(Game(tableState = FakeRiichiTableStateFactory.create(id = gameId), flowConfig = GameFlowConfig()))

        assertTrue(result is Outcome.Error)
        assertEquals(GameError.GameNotFound(gameId), result.error)
    }
}
