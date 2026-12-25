package com.doublemoon1119.mahjongcraft.flow.server.game.round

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
import com.doublemoon1119.mahjongcraft.flow.common.game.model.WonTileMove
import com.doublemoon1119.mahjongcraft.flow.common.game.model.platform.GameAbortReasonIds
import com.doublemoon1119.mahjongcraft.flow.server.api.extension.v0.ContinuingWinTileAreaProvider
import com.doublemoon1119.mahjongcraft.flow.server.api.extension.v0.RuleDecisionResolution
import com.doublemoon1119.mahjongcraft.flow.server.api.extension.v0.RuleDecisionResolver
import com.doublemoon1119.mahjongcraft.flow.server.api.extension.v0.WinRoundContinuationResolver
import com.doublemoon1119.mahjongcraft.flow.server.game.abort.GameAbortHandler
import com.doublemoon1119.mahjongcraft.flow.server.game.preference.HandSortPreferenceStore
import com.doublemoon1119.mahjongcraft.flow.server.game.repository.FakeGameRepository
import com.doublemoon1119.mahjongcraft.flow.server.game.round.ConcludeRoundUseCase.Result
import com.doublemoon1119.mahjongcraft.flow.server.game.ruledecision.RuleDecisionResolverRegistry
import com.doublemoon1119.mahjongcraft.logic.base.Hand
import com.doublemoon1119.mahjongcraft.logic.base.Tile
import com.doublemoon1119.mahjongcraft.logic.base.Wind
import com.doublemoon1119.mahjongcraft.logic.module.MahjongModuleDefinition
import com.doublemoon1119.mahjongcraft.logic.module.MahjongRuleModule
import com.doublemoon1119.mahjongcraft.logic.registry.MahjongModuleRegistry
import com.doublemoon1119.mahjongcraft.logic.registry.platform.MahjongModuleRegistryImpl
import com.doublemoon1119.mahjongcraft.logic.table.RoundCompletionClassification
import com.doublemoon1119.mahjongcraft.logic.table.RoundConclusion
import com.doublemoon1119.mahjongcraft.logic.table.RoundTransitionContext
import com.doublemoon1119.mahjongcraft.logic.table.RoundTransitionDirective
import com.doublemoon1119.mahjongcraft.logic.table.TableState
import com.doublemoon1119.mahjongcraft.logic.table.TileWall
import com.doublemoon1119.mahjongcraft.logic.table.TurnPhase
import com.doublemoon1119.mahjongcraft.rules.riichi.logic.RiichiRuleModule
import com.doublemoon1119.mahjongcraft.rules.riichi.logic.config.RiichiExhaustiveDrawReason
import com.doublemoon1119.mahjongcraft.rules.riichi.logic.config.RiichiRuleConfig
import com.doublemoon1119.mahjongcraft.rules.riichi.logic.config.RiichiRuleModuleIds
import com.doublemoon1119.mahjongcraft.rules.riichi.testing.FakeRiichiTableStateFactory
import com.doublemoon1119.mahjongcraft.rules.taiwan.logic.config.TaiwanExhaustiveDrawReason
import com.doublemoon1119.mahjongcraft.rules.taiwan.logic.config.TaiwanRuleConfig
import com.doublemoon1119.mahjongcraft.rules.testing.bundledCoreExtensionRegistries
import com.doublemoon1119.mahjongcraft.rules.testing.registerBundledRuleModules
import com.doublemoon1119.mahjongcraft.testing.logic.base.FakeIdentifiedTileFactory
import com.doublemoon1119.mahjongcraft.testing.logic.table.FakeMahjongPlayerFactory
import kotlinx.coroutines.test.runTest
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertIs
import kotlin.test.assertNull
import kotlin.test.assertTrue
import kotlin.uuid.Uuid

/** [ConcludeRoundUseCase] 補上本局結算摘要與和牌後續局判定的測試。 */
class ConcludeRoundUseCaseTest {
    /** 已註冊內建規則的模組註冊中心。 */
    private val moduleRegistry = MahjongModuleRegistryImpl().also(::registerBundledRuleModules)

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
        val table = FakeRiichiTableStateFactory.create(id = testGameId, config = TaiwanRuleConfig()).copy(roundSerial = 2)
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

    /** 讀到待補摘要之後權威狀態以同樣內容重新載入：重現的相同待辦不接手，對局不變、不記錄事實。 */
    @Test
    fun `a transition reappearing after a reload is stale`() = runTest {
        val repository = FakeGameRepository()
        val game = concludedWinGame()
        repository.setGame(game)
        val readGeneration = repository.loadGeneration()
        repository.reload()

        val result = ConcludeRoundUseCase(
            gameRepository = repository,
            moduleRegistry = moduleRegistry,
            resolution = resolvers(WinRoundDirective.EndRound),
            ruleDecisionResolverRegistry = RuleDecisionResolverRegistry(),
            handSortPreferenceStore = HandSortPreferenceStore(),
            componentRegistry = bundledCoreExtensionRegistries().componentRegistry,
            abortGameHandler = GameAbortHandler { _, _, _ -> true },
        )(game, assertIs<PendingGameTransition.ConcludeRound>(game.pendingTransition), readGeneration)

        assertEquals(Result.Stale, result)
        assertEquals(game, repository.peekGame(testGameId))
        assertTrue(repository.historyDrafts.isEmpty())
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
        val directive = WinRoundDirective.ContinueRound(
            newlyFinishedPlayerIds = setOf(winner.id),
            nextPlayerId = next.id,
            settlementDetail = ContinuingWinSettlementDetail.WINNER_DETAILS,
        )

        val result = assertIs<Result.Continued>(
            value = invoke(repository, game, resolution = resolvers(directive), windows = RuleDecisionResolverRegistry().apply { register(AutoResolver) }),
        )

        assertEquals(directive, result.directive)
        val continued = repository.peekGame(testGameId)!!
        assertEquals(PendingGameTransition.AwaitContinuationPresentation(instance = game.nextDecisionRevision()), result.wait)
        assertEquals(result.wait, continued.pendingTransition)
        assertNull(continued.roundCompletion)
        assertNull(continued.ruleDecisionWin)
        assertEquals(setOf(winner.id), continued.tableState.finishedPlayerIds)
        assertTrue(continued.tableState.turnPhase !is TurnPhase.RoundOver)
        assertEquals(RuleDecisionTiming.WIN_CONTINUES, continued.pendingRuleDecision?.timing)
        assertEquals(1, repository.writeCount)
        assertEquals(
            expected = listOf(HistoryFact.WinContinuationResolved::class, HistoryFact.RuleDecisionStarted::class),
            actual = repository.historyDrafts.map { it.fact::class },
        )
    }

    /**
     * 搶槓和牌後本局繼續時，被和的牌從宣告者的手牌移到牌河並接在打牌順序最後，另一張剛摸的牌併入手牌，動作紀錄不變。
     * 本局結束時手牌與牌河維持原樣。
     */
    @Test
    fun `a claimed declaration tile leaves the hand when the round continues`() = runTest {
        val claimed = FakeIdentifiedTileFactory.create(Tile.Numeric(Tile.Suit.Dot, 5))
        val other = FakeIdentifiedTileFactory.create(Tile.Numeric(Tile.Suit.Dot, 9))
        val kept = FakeIdentifiedTileFactory.create(Tile.Numeric(Tile.Suit.Bamboo, 1))
        val cases = mapOf(
            "drawn" to (Hand(tiles = listOf(kept, other), lastDrawn = claimed) to listOf(kept, other)),
            "held" to (Hand(tiles = listOf(kept, claimed), lastDrawn = other) to listOf(kept, other)),
        )
        cases.forEach { (label, case) ->
            val (hand, expectedTiles) = case
            val base = concludedWinGame()
            val transition = assertIs<PendingGameTransition.ConcludeRound>(base.pendingTransition)
            val (winner, declarer, next) = base.tableState.players
            val game = base.copy(
                tableState = base.tableState.copy(players = base.tableState.players.map { if (it.id == declarer.id) it.copy(hand = hand) else it }),
                pendingTransition = transition.copy(winBasis = transition.winBasis!!.copy(winningTileId = claimed.id)),
            )
            val directive = WinRoundDirective.ContinueRound(
                newlyFinishedPlayerIds = setOf(winner.id),
                nextPlayerId = next.id,
                settlementDetail = ContinuingWinSettlementDetail.WINNER_DETAILS,
            )
            val continuing = FakeGameRepository().apply { setGame(game) }
            val ending = FakeGameRepository().apply { setGame(game) }

            assertIs<Result.Continued>(invoke(continuing, game, resolution = resolvers(directive)), label)
            assertIs<Result.Ended>(invoke(ending, game), label)

            val state = continuing.peekGame(testGameId)!!.tableState
            val updated = state.players.first { it.id == declarer.id }
            assertEquals(expectedTiles, updated.hand.tiles, label)
            assertNull(updated.hand.lastDrawn, label)
            assertEquals(listOf(claimed), updated.discardPile.entries.map { it.tile }, label)
            assertEquals(declarer.actionHistory, updated.actionHistory, label)
            assertEquals(listOf(claimed.id), state.discardOrder, label)
            assertEquals(game.tableState, ending.peekGame(testGameId)!!.tableState, label)
        }
    }

    /**
     * 判定本局繼續的 resolver 指定了和牌張的牌區時，等待記下要移的牌與從反應來源下家起算的第一位贏家；這筆寫入還不移牌。
     * 下一位已摸不到牌時也一樣。判定本局結束時牌留在原處。
     */
    @Test
    fun `a provided area schedules the won tile for the first winner`() = runTest {
        val won = FakeIdentifiedTileFactory.create(Tile.Numeric(Tile.Suit.Dot, 5))
        val base = concludedWinGame()
        val transition = assertIs<PendingGameTransition.ConcludeRound>(base.pendingTransition)
        val (first, source, second) = base.tableState.players
        val river = base.tableState.copy(players = base.tableState.players.map { if (it.id == source.id) it.copy(discardPile = it.discardPile.discardTile(won)) else it }, discardOrder = base.tableState.discardOrder + won.id)
        val winners = setOf(first.id, second.id)
        val next = base.tableState.players.last()
        val continues = WinRoundDirective.ContinueRound(
            newlyFinishedPlayerIds = emptySet(),
            nextPlayerId = next.id,
            settlementDetail = ContinuingWinSettlementDetail.WINNER_DETAILS,
        )
        listOf(river, river.copy(tileWall = TileWall(emptyList()), physicalWallLayout = null)).forEach { table ->
            val game = base.copy(
                tableState = table.copy(turnPhase = TurnPhase.RoundOver(RoundConclusion.Win(winners))),
                pendingTransition = transition.copy(winBasis = transition.winBasis!!.copy(winningTileId = won.id, winnerPlayerIds = winners, reactionSourcePlayerId = source.id, responsiblePlayerIds = setOf(source.id))),
            )
            val repository = FakeGameRepository().apply { setGame(game) }

            val result = assertIs<Result.Continued>(invoke(repository, game, resolution = resolvers(continues, wonTileAreaId = "test:won_tiles")))

            assertEquals(WonTileMove(tileId = won.id, winnerPlayerId = second.id, areaId = "test:won_tiles"), result.wait.wonTile)
            val continued = repository.peekGame(testGameId)!!
            assertEquals(result.wait, continued.pendingTransition)
            assertEquals(listOf(won), continued.tableState.players.first { it.id == source.id }.discardPile.entries.filterNot { it.isTaken }.map { it.tile })

            val ending = FakeGameRepository().apply { setGame(game) }
            assertIs<Result.Ended>(invoke(ending, game, resolution = resolvers(WinRoundDirective.EndRound, wonTileAreaId = "test:won_tiles")))
            assertEquals(game.tableState, ending.peekGame(testGameId)!!.tableState)
        }
    }

    /**
     * 歷史記下這次胡牌是否倒牌，與胡牌演出相同：
     *
     * - 規則選擇直接成立的和牌照該規則選擇的決定，不看本局是否繼續。
     * - 其他和牌在本局繼續時照續局判定，本局結束時一律倒牌。
     */
    @Test
    fun `the history records whether the winner hands were laid down`() = runTest {
        val win = concludedWinGame()
        val decided = win.withRuleDecisionWin()
        val (winner, next) = win.tableState.players
        val hidden = WinRoundDirective.ContinueRound(
            newlyFinishedPlayerIds = setOf(winner.id),
            nextPlayerId = next.id,
            settlementDetail = ContinuingWinSettlementDetail.DETAILS_AT_ROUND_END,
            revealsWinnerHands = false,
        )
        fun decidedBy(reveals: Boolean) = decided.copy(ruleDecisionWin = decided.ruleDecisionWin!!.copy(revealsWinnerHands = reveals))
        val cases = listOf(
            Triple(win, hidden, false),
            Triple(win, hidden.copy(revealsWinnerHands = true), true),
            Triple(win, WinRoundDirective.EndRound, true),
            Triple(decidedBy(reveals = true), hidden, true),
            Triple(decidedBy(reveals = false), hidden.copy(revealsWinnerHands = true), false),
            Triple(decidedBy(reveals = false), WinRoundDirective.EndRound, false),
        )
        cases.forEach { (game, directive, expected) ->
            val repository = FakeGameRepository()
            repository.setGame(game)

            invoke(repository, game, resolution = resolvers(directive))

            val recorded = assertIs<HistoryFact.WinContinuationResolved>(repository.historyDrafts.first().fact)
            assertEquals(directive, recorded.directive)
            assertEquals(expected, recorded.revealsWinnerHands, "$directive for rule decision ${game.ruleDecisionWin?.revealsWinnerHands}")
        }
    }

    /** 規則把詳情留到本局結束時，同一筆寫入把這次保存的結算接在已保存的結算之後；其他詳情範圍不保存。兩種情況都清除這次的結算。 */
    @Test
    fun `a continuing win keeps its settlement for the round end only when the rule asks for it`() = runTest {
        val earlier = testWinSettlement(baseTable, ruleModuleId, outcomeId = "test:earlier")
        val current = testWinSettlement(baseTable, ruleModuleId, outcomeId = "test:current")
        ContinuingWinSettlementDetail.entries.forEach { detail ->
            val repository = FakeGameRepository()
            val game = concludedWinGame().copy(deferredWinSettlements = listOf(earlier), concludedWinSettlement = current)
            val (winner, next) = game.tableState.players
            repository.setGame(game)
            val directive = WinRoundDirective.ContinueRound(newlyFinishedPlayerIds = setOf(winner.id), nextPlayerId = next.id, settlementDetail = detail)

            assertIs<Result.Continued>(
                value = ConcludeRoundUseCase(
                    gameRepository = repository,
                    moduleRegistry = moduleRegistry,
                    resolution = resolvers(directive),
                    ruleDecisionResolverRegistry = RuleDecisionResolverRegistry(),
                    handSortPreferenceStore = HandSortPreferenceStore(),
                    componentRegistry = bundledCoreExtensionRegistries().componentRegistry,
                    abortGameHandler = { _, _, _ -> true },
                )(
                    round = game,
                    transition = assertIs<PendingGameTransition.ConcludeRound>(game.pendingTransition),
                    loadGeneration = repository.loadGeneration(),
                ),
                message = detail.name,
            )

            val keeps = detail == ContinuingWinSettlementDetail.DETAILS_AT_ROUND_END
            val shown = current.shownAs(revealsWinnerHands = directive.revealsWinnerHands, includesWinnerDetails = true)
            val continued = repository.peekGame(testGameId)!!
            assertEquals(if (keeps) listOf(earlier, shown) else listOf(earlier), continued.deferredWinSettlements, detail.name)
            assertNull(continued.concludedWinSettlement, detail.name)
        }
    }

    /** 下一位已摸不到牌時，不論規則要求的詳情範圍，這次的結算都留到本局結束。 */
    @Test
    fun `a continuing win on the last tile keeps its settlement for the round end`() = runTest {
        val current = testWinSettlement(baseTable, ruleModuleId, outcomeId = "test:current")
        ContinuingWinSettlementDetail.entries.forEach { detail ->
            val repository = FakeGameRepository()
            val concluded = concludedWinGame()
            val game = concluded.copy(
                tableState = concluded.tableState.copy(tileWall = TileWall(emptyList()), physicalWallLayout = null),
                concludedWinSettlement = current,
            )
            val (winner, next) = game.tableState.players
            repository.setGame(game)
            val directive = WinRoundDirective.ContinueRound(newlyFinishedPlayerIds = setOf(winner.id), nextPlayerId = next.id, settlementDetail = detail)

            val result = assertIs<Result.Continued>(
                value = ConcludeRoundUseCase(
                    gameRepository = repository,
                    moduleRegistry = moduleRegistry,
                    resolution = resolvers(directive),
                    ruleDecisionResolverRegistry = RuleDecisionResolverRegistry(),
                    handSortPreferenceStore = HandSortPreferenceStore(),
                    componentRegistry = bundledCoreExtensionRegistries().componentRegistry,
                    abortGameHandler = { _, _, _ -> true },
                )(
                    round = game,
                    transition = assertIs<PendingGameTransition.ConcludeRound>(game.pendingTransition),
                    loadGeneration = repository.loadGeneration(),
                ),
                message = detail.name,
            )

            assertTrue(result.wallExhausted, detail.name)
            val shown = current.shownAs(
                revealsWinnerHands = directive.revealsWinnerHands,
                includesWinnerDetails = detail != ContinuingWinSettlementDetail.SCORE_CHANGES_ONLY,
            )
            assertEquals(listOf(shown), repository.peekGame(testGameId)!!.deferredWinSettlements, detail.name)
        }
    }

    /** 本局結束時不加入保存的結算，留給本局結束的結算呈現取用；這次的結算清除。 */
    @Test
    fun `an ending win keeps the saved settlements for the round end presentation`() = runTest {
        val repository = FakeGameRepository()
        val earlier = testWinSettlement(baseTable, ruleModuleId, outcomeId = "test:earlier")
        val game = concludedWinGame().copy(
            deferredWinSettlements = listOf(earlier),
            concludedWinSettlement = testWinSettlement(baseTable, ruleModuleId, outcomeId = "test:current"),
        )
        repository.setGame(game)

        val result = assertIs<Result.Ended>(
            value = ConcludeRoundUseCase(
                gameRepository = repository,
                moduleRegistry = moduleRegistry,
                resolution = resolvers(WinRoundDirective.EndRound),
                ruleDecisionResolverRegistry = RuleDecisionResolverRegistry(),
                handSortPreferenceStore = HandSortPreferenceStore(),
                componentRegistry = bundledCoreExtensionRegistries().componentRegistry,
                abortGameHandler = { _, _, _ -> true },
            )(
                round = game,
                transition = assertIs<PendingGameTransition.ConcludeRound>(game.pendingTransition),
                loadGeneration = repository.loadGeneration(),
            ),
        )

        assertEquals(listOf(earlier), result.game.deferredWinSettlements)
        assertNull(result.game.concludedWinSettlement)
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
     * @return 接手的結果。
     */
    private suspend fun invoke(
        repository: FakeGameRepository,
        round: Game,
        resolution: WinRoundContinuationResolverRegistry = resolvers(WinRoundDirective.EndRound),
        windows: RuleDecisionResolverRegistry = RuleDecisionResolverRegistry(),
        abortHandler: GameAbortHandler = GameAbortHandler { _, _, _ -> true },
        modules: MahjongModuleRegistry = moduleRegistry,
    ): Result = ConcludeRoundUseCase(
        gameRepository = repository,
        moduleRegistry = modules,
        resolution = resolution,
        ruleDecisionResolverRegistry = windows,
        handSortPreferenceStore = HandSortPreferenceStore(),
        componentRegistry = bundledCoreExtensionRegistries().componentRegistry,
        abortGameHandler = abortHandler,
    )(round, assertIs<PendingGameTransition.ConcludeRound>(round.pendingTransition), repository.loadGeneration())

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
     * @param wonTileAreaId resolver 指定的和牌張牌區。沒有指定時為 null。
     * @param onResolve 收到續局情境時呼叫。
     * @return 已凍結的判定登記表。
     */
    private fun resolvers(
        directive: WinRoundDirective,
        wonTileAreaId: String? = null,
        onResolve: (WinRoundContinuationContext) -> Unit = {},
    ): WinRoundContinuationResolverRegistry = WinRoundContinuationResolverRegistry().apply {
        val fixed = object : WinRoundContinuationResolver {
            override val id: String = "test:fixed"
            override val ruleModuleId: String = this@ConcludeRoundUseCaseTest.ruleModuleId
            override val priority: Int = 0

            override fun resolve(context: WinRoundContinuationContext, ruleModule: MahjongRuleModule<*>): WinRoundDirective {
                onResolve(context)
                return directive
            }
        }
        register(if (wonTileAreaId == null) fixed else SetAsideResolver(fixed, wonTileAreaId))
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
        val baseTable: TableState = FakeRiichiTableStateFactory.create(
            id = testGameId,
            players = Wind.entries.map { FakeMahjongPlayerFactory.create(it) },
            config = RiichiRuleConfig(),
        ).copy(roundSerial = 2)

        /** 不需要玩家輸入、立即可推進的規則選擇。 */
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
         * 每個時間點都請 [participantId] 確認一次的規則選擇。
         *
         * @property participantId 要確認的玩家。
         */
        class InputResolver(private val participantId: Uuid) : RuleDecisionResolver {
            override val ruleModuleId: String = RiichiRuleModuleIds.RIICHI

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

/**
 * 另外指定和牌張牌區的 resolver。
 *
 * @param resolver 判定的來源。
 * @property wonTileAreaId 和牌張的牌區。
 */
private class SetAsideResolver(resolver: WinRoundContinuationResolver, override val wonTileAreaId: String) :
    WinRoundContinuationResolver by resolver,
    ContinuingWinTileAreaProvider
