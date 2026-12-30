package com.doublemoon1119.mahjongcraft.flow.common.game.statistics

import com.doublemoon1119.mahjongcraft.flow.api.extension.v0.PlayerStatisticsItem
import com.doublemoon1119.mahjongcraft.flow.api.extension.v0.PlayerStatisticsItemsDefinition
import com.doublemoon1119.mahjongcraft.flow.api.extension.v0.StatisticsActionType
import com.doublemoon1119.mahjongcraft.flow.api.extension.v0.StatisticsWinPatterns
import com.doublemoon1119.mahjongcraft.flow.common.game.history.HistoryActionResult
import com.doublemoon1119.mahjongcraft.flow.common.game.history.HistoryEventDraft
import com.doublemoon1119.mahjongcraft.flow.common.game.history.HistoryFact
import com.doublemoon1119.mahjongcraft.flow.common.game.history.HistoryWinDetails
import com.doublemoon1119.mahjongcraft.flow.common.game.history.HistoryWinningHand
import com.doublemoon1119.mahjongcraft.flow.common.game.history.platform.CommittedGameFacts
import com.doublemoon1119.mahjongcraft.flow.common.game.model.Game
import com.doublemoon1119.mahjongcraft.flow.common.game.model.GameFlowConfig
import com.doublemoon1119.mahjongcraft.flow.common.game.model.WinSettlementDetailEntry
import com.doublemoon1119.mahjongcraft.flow.common.game.model.WinSettlementDetailField
import com.doublemoon1119.mahjongcraft.flow.common.game.model.WinSettlementDetailValue
import com.doublemoon1119.mahjongcraft.flow.common.game.model.platform.BuiltInRoundOutcomeIds
import com.doublemoon1119.mahjongcraft.flow.common.game.statistics.platform.CommonStatisticsItems
import com.doublemoon1119.mahjongcraft.flow.common.game.statistics.platform.MatchStatisticsEnding
import com.doublemoon1119.mahjongcraft.flow.common.game.statistics.platform.MatchStatisticsProjector
import com.doublemoon1119.mahjongcraft.flow.common.game.statistics.platform.MatchStatisticsUpdate
import com.doublemoon1119.mahjongcraft.flow.common.game.statistics.platform.PlayerStatisticsItemEvaluator
import com.doublemoon1119.mahjongcraft.flow.common.game.statistics.platform.PlayerStatisticsItemKind
import com.doublemoon1119.mahjongcraft.flow.common.game.statistics.platform.PlayerStatisticsItemRegistry
import com.doublemoon1119.mahjongcraft.flow.common.game.statistics.platform.RoundWinRecord
import com.doublemoon1119.mahjongcraft.flow.common.game.statistics.platform.StatisticsContribution
import com.doublemoon1119.mahjongcraft.flow.common.game.statistics.platform.StatisticsParticipant
import com.doublemoon1119.mahjongcraft.logic.base.GameAction
import com.doublemoon1119.mahjongcraft.logic.base.IdentifiedTile
import com.doublemoon1119.mahjongcraft.logic.base.Tile
import com.doublemoon1119.mahjongcraft.logic.base.Wind
import com.doublemoon1119.mahjongcraft.logic.module.MahjongModuleDefinition
import com.doublemoon1119.mahjongcraft.logic.registry.ComponentRegistryImpl
import com.doublemoon1119.mahjongcraft.logic.registry.platform.MahjongModuleRegistryImpl
import com.doublemoon1119.mahjongcraft.logic.table.BuiltInComponentOwners
import com.doublemoon1119.mahjongcraft.logic.table.PendingReaction
import com.doublemoon1119.mahjongcraft.logic.table.PendingRobbingReaction
import com.doublemoon1119.mahjongcraft.logic.table.RoundCompletionClassification
import com.doublemoon1119.mahjongcraft.logic.table.RoundCompletionSummary
import com.doublemoon1119.mahjongcraft.logic.table.RoundTransitionDirective
import com.doublemoon1119.mahjongcraft.logic.table.TurnPhase
import com.doublemoon1119.mahjongcraft.logic.table.resolution.registerBuiltInPlayerComponents
import com.doublemoon1119.mahjongcraft.logic.tile.component.resolution.registerBuiltInTileComponents
import com.doublemoon1119.mahjongcraft.rules.riichi.flow.RiichiRoundOutcomeIds
import com.doublemoon1119.mahjongcraft.rules.riichi.logic.RiichiRuleModule
import com.doublemoon1119.mahjongcraft.rules.riichi.logic.config.RiichiRuleConfig
import com.doublemoon1119.mahjongcraft.rules.riichi.testing.FakeRiichiTableStateFactory
import com.doublemoon1119.mahjongcraft.testing.logic.table.FakeMahjongPlayerFactory
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNull
import kotlin.uuid.Uuid

/** 驗證 [MatchStatisticsProjector] 由交易的事實取得對局數據內容。 */
class MatchStatisticsProjectorTest {
    private val east = Uuid.random()
    private val south = Uuid.random()
    private val west = Uuid.random()
    private val north = Uuid.random()
    private val failures = mutableListOf<String>()
    private val projector = MatchStatisticsProjector(
        moduleRegistry = MahjongModuleRegistryImpl().apply {
            register(MahjongModuleDefinition(RiichiRuleConfig::class, RULE_MODULE_ID) { config, id -> RiichiRuleModule(id, config) })
        },
        evaluator = PlayerStatisticsItemEvaluator(
            registry = PlayerStatisticsItemRegistry().apply {
                register(
                    definition = PlayerStatisticsItemsDefinition(
                        ruleModuleId = RULE_MODULE_ID,
                        items = listOf(
                            PlayerStatisticsItem.RoundShare(SELF_KAN) { it.type == StatisticsActionType.SELF_KAN },
                            PlayerStatisticsItem.WinAverage(WIN_POINTS) { it.scoreChange },
                            PlayerStatisticsItem.WinCount(GAINING_WINS) { it.scoreChange > 0 },
                            PlayerStatisticsItem.MatchShare(BUSTED) { it.finalScore < 0 },
                            PlayerStatisticsItem.WinAverage(FAILING) { error("broken rule") },
                        ),
                        winPatterns = StatisticsWinPatterns(detailFieldId = PATTERN_FIELD, excludedEntryIds = setOf(BONUS)),
                        winSize = { WIN_SIZE },
                    ),
                )
            },
            failureReporter = { _, itemId, _ -> failures += itemId },
        ),
        componentRegistry = ComponentRegistryImpl().apply {
            BuiltInComponentOwners.ALL.forEach(::registerOwner)
            registerBuiltInTileComponents(this)
            registerBuiltInPlayerComponents(this)
        },
    )

    /** 開局的更新列出全部玩家，並標明開局時由誰以 AI 操控。 */
    @Test
    fun `the start lists every participant`() {
        val game = game(aiPlayerIds = setOf(south))

        val update = project(null, game, HistoryFact.MatchStarted(game.tableState, GameFlowConfig(), game.aiPlayerStrategyKeys))

        assertEquals(
            expected = MatchStatisticsUpdate(
                matchId = game.matchId,
                ruleModuleId = RULE_MODULE_ID,
                revision = REVISION,
                participants = listOf(east, south, west, north).map { StatisticsParticipant(playerId = it, isAi = it == south) },
            ),
            actual = update,
        )
    }

    /** 碰牌以裁定結果列入執行者；等待回應時接受的動作只是回應，不列入。 */
    @Test
    fun `a call counts for the player whose reaction was resolved`() {
        val game = game()
        val waiting = game.copy(
            tableState = game.tableState.copy(
                turnPhase = TurnPhase.AwaitingDiscardReaction(
                    reaction = PendingReaction(discarderId = north, tileId = Uuid.random(), eligiblePlayerIds = setOf(west), ronPlayerIds = emptySet(), id = Uuid.random()),
                ),
            ),
        )

        val update = project(waiting, game, accepted(KAN), HistoryFact.ReactionResolved(resolvedAction = KAN, actorPlayerId = west))

        assertEquals(listOf(StatisticsContribution(west, CommonStatisticsItems.CALL_RATE, ROUND_SERIAL)), update?.contributions)
    }

    /** 沒有人搶槓時裁定的加槓在宣告時已經列入，不算鳴牌。 */
    @Test
    fun `an added kan nobody robbed is not a call`() {
        val game = game()
        val waiting = game.copy(
            tableState = game.tableState.copy(
                turnPhase = TurnPhase.AwaitingRobbingReaction(
                    reaction = PendingRobbingReaction(
                        declarerId = east,
                        declaredAction = KAN,
                        robbedTile = IdentifiedTile(Uuid.random(), Tile.Numeric(Tile.Suit.Dot, 5)),
                        eligiblePlayerIds = setOf(west),
                        id = Uuid.random(),
                    ),
                ),
            ),
        )

        val update = project(waiting, game, accepted(GameAction.Pass), HistoryFact.ReactionResolved(resolvedAction = KAN, actorPlayerId = east))

        assertEquals(emptyList(), update?.contributions.orEmpty())
    }

    /** 在自己的回合宣告的槓不算鳴牌，規則可以另外計算。 */
    @Test
    fun `a kan declared in the own turn is not a call`() {
        val game = game()

        assertEquals(listOf(StatisticsContribution(east, SELF_KAN, ROUND_SERIAL)), project(game, game, accepted(KAN))?.contributions)
    }

    /** 和牌記下巡數、分數與符合的和牌次數，規則的項目失敗時只略過那一項並回報。 */
    @Test
    fun `a failing item does not lose the other items`() {
        val game = game()
        val settled = game.copy(
            tableState = game.tableState.copy(players = game.tableState.players.map { if (it.id == west) it.copy(score = it.score + 8_000) else it }),
        )

        val update = project(game, settled, HistoryFact.WinSettled(BuiltInRoundOutcomeIds.TSUMO, winDetails = listOf(HistoryWinDetails(west, emptyList()))))

        assertEquals(
            expected = listOf(
                StatisticsContribution(west, CommonStatisticsItems.WIN_TURN, ROUND_SERIAL, amount = 1),
                StatisticsContribution(west, WIN_POINTS, ROUND_SERIAL, amount = 8_000),
                StatisticsContribution(west, GAINING_WINS, ROUND_SERIAL),
            ),
            actual = update?.contributions,
        )
        assertEquals(listOf(FAILING), failures)
    }

    /** 和牌記下規則判斷的大小、扣掉不累計條目的和牌條目，與依牌序排列的牌面。 */
    @Test
    fun `a win records its size, patterns and sorted hand`() {
        val hand = listOf(5, 1, 3).map { IdentifiedTile(Uuid.random(), Tile.Numeric(Tile.Suit.Dot, it)) }
        val winningTile = IdentifiedTile(Uuid.random(), Tile.Numeric(Tile.Suit.Dot, 9))
        val game = game().let { game ->
            game.copy(
                tableState = game.tableState.copy(
                    players = game.tableState.players.map { if (it.id == west) it.copy(hand = it.hand.copy(tiles = hand + winningTile), score = it.score + 8_000) else it },
                ),
            )
        }
        val fields = listOf(
            element = WinSettlementDetailField(PATTERN_FIELD, WinSettlementDetailValue.Entries(listOf(PATTERN, PATTERN, BONUS).map { WinSettlementDetailEntry(it) })),
        )
        val details = HistoryWinDetails(west, fields, HistoryWinningHand(standingTileIds = hand.map { it.id }, winningTileId = winningTile.id))

        val record = project(game(), game, HistoryFact.WinSettled(BuiltInRoundOutcomeIds.TSUMO, winDetails = listOf(details)))?.winRecords?.single()

        assertEquals(west, record?.playerId)
        assertEquals(setOf(PATTERN), record?.patternIds)
        assertEquals(WIN_SIZE, record?.hand?.size)
        assertEquals(8_000, record?.hand?.points)
        assertEquals(listOf(1, 3, 5), record?.hand?.standingTiles?.map { (it.tile as Tile.Numeric).value })
        assertEquals(winningTile.tile, record?.hand?.winningTile?.tile)
        assertEquals(fields, record?.hand?.detailFields)
    }

    /** 一炮多響合併成一筆，放銃者只有一位。 */
    @Test
    fun `a multiple ron is one record with every winner`() {
        val win = projectWin(ron(west), ron(east))

        assertEquals(RoundWinRecord(roundSerial = ROUND_SERIAL, winnerIds = setOf(west, east), selfDrawnWinnerIds = emptySet(), discarderIds = setOf(north)), win)
    }

    /** 自摸列為自摸和牌，沒有放銃者。 */
    @Test
    fun `a self-drawn win has no discarder`() {
        val win = projectWin(
            HistoryFact.WinSettled(outcomeId = BuiltInRoundOutcomeIds.TSUMO, winDetails = listOf(HistoryWinDetails(west, emptyList()))),
        )

        assertEquals(RoundWinRecord(roundSerial = ROUND_SERIAL, winnerIds = setOf(west), selfDrawnWinnerIds = setOf(west), discarderIds = emptySet()), win)
    }

    /** 被搶槓的玩家算放銃。 */
    @Test
    fun `a robbed player dealt in`() {
        val win = projectWin(
            HistoryFact.ReactionResolved(resolvedAction = GameAction.Ron(Uuid.random()), actorPlayerId = west),
            ron(west),
        )

        assertEquals(setOf(north), win?.discarderIds)
    }

    /** 規則選擇成立的和牌有付款者但沒有打出牌的人，付款者不算放銃，例如台灣麻將的七搶一。 */
    @Test
    fun `the payer of a rule decision win did not deal in`() {
        val win = projectWin(
            HistoryFact.WinSettled(
                outcomeId = "test:special_flower_win",
                winDetails = listOf(HistoryWinDetails(west, emptyList())),
                responsiblePlayerIds = listOf(north),
            ),
        )

        assertEquals(RoundWinRecord(roundSerial = ROUND_SERIAL, winnerIds = setOf(west), selfDrawnWinnerIds = emptySet(), discarderIds = emptySet()), win)
    }

    /** 流局滿貫以和牌類別結束本局，但不算和牌。 */
    @Test
    fun `a special round result is not a win`() {
        val game = game()
        val summary = RoundCompletionSummary(
            outcomeId = RiichiRoundOutcomeIds.NAGASHI_MANGAN,
            classification = RoundCompletionClassification.WIN,
            beneficiaryPlayerIds = setOf(south),
            transitionDirective = RoundTransitionDirective.PassToNextSeat,
            settledScoresByPlayerId = game.tableState.players.associate { it.id to it.score },
            nextComboCountOverride = null,
        )

        assertNull(project(game, game, HistoryFact.RuleEffectResolved(RiichiRoundOutcomeIds.NAGASHI_MANGAN, summary)))
    }

    /** 打完的對局取最終名次、分數與局數。 */
    @Test
    fun `a completed match has its results and round count`() {
        val game = game()
        val ranks = mapOf(east to 2, south to 1, west to 4, north to 3)
        val scores = mapOf(east to 25_000, south to 40_000, west to -10_000, north to 25_000)

        val update = project(game, game.copy(isMatchOver = true), HistoryFact.MatchCompleted("test:end", finalScoresByPlayerId = scores, finalRanksByPlayerId = ranks))

        assertEquals(
            expected = MatchStatisticsEnding.Completed(roundCount = ROUND_SERIAL + 1, finalRanksByPlayerId = ranks, finalScoresByPlayerId = scores, itemKinds = ITEM_KINDS),
            actual = update?.ending,
        )
        assertEquals(listOf(StatisticsContribution(west, BUSTED, ROUND_SERIAL)), update?.contributions)
    }

    /** 進行中的對局被移除時為中途終止；已經打完的對局之後移除時不再產生更新。 */
    @Test
    fun `only an unfinished match is aborted`() {
        val game = game()

        val update = project(game, null, HistoryFact.MatchAborted("test:removed"))

        assertEquals(MatchStatisticsEnding.Aborted, update?.ending)
        assertEquals(game.decisionRevision + 1L, update?.revision, "restoring the save made before the removal withdraws it")
        assertNull(project(game.copy(isMatchOver = true), null, HistoryFact.MatchAborted("test:removed")))
    }

    /** 與對局數據無關的交易不產生更新。 */
    @Test
    fun `other transactions produce no update`() {
        val game = game()

        assertNull(project(game, game, HistoryFact.RoundStarted(game.tableState)))
        assertNull(project(game, game, accepted(GameAction.Pass)))
    }

    /**
     * 取得一筆交易的和牌結算。
     *
     * @param facts 交易的事實。
     * @return 和牌結算。沒有時為 null。
     */
    private fun projectWin(vararg facts: HistoryFact): RoundWinRecord? = game().let { game -> project(game, game, *facts)?.win }

    /**
     * 取得一筆交易的對局數據更新。
     *
     * @param previous 交易前的對局。
     * @param game 交易後的對局。
     * @param facts 交易的事實。
     * @return 對局數據更新。沒有時為 null。
     */
    private fun project(previous: Game?, game: Game?, vararg facts: HistoryFact): MatchStatisticsUpdate? = projector.project(
        facts = CommittedGameFacts(venueId = VENUE_ID, previousGame = previous, game = game, facts = facts.map { HistoryEventDraft(east, it) }),
    )

    /**
     * 建立在第 [ROUND_SERIAL] 局的日麻對局。
     *
     * @param aiPlayerIds 由 AI 操控的玩家。
     * @return 對局。
     */
    private fun game(aiPlayerIds: Set<Uuid> = emptySet()): Game = Game(
        tableState = FakeRiichiTableStateFactory.create(
            id = VENUE_ID,
            players = listOf(east to Wind.EAST, south to Wind.SOUTH, west to Wind.WEST, north to Wind.NORTH).map { (id, wind) ->
                FakeMahjongPlayerFactory.create(id = id, initialSeat = wind)
            },
            config = RiichiRuleConfig(),
        ).copy(roundSerial = ROUND_SERIAL),
        flowConfig = GameFlowConfig(),
        aiPlayerStrategyKeys = aiPlayerIds.associateWith { "test:ai" },
        matchId = MATCH_ID,
        decisionRevision = REVISION,
    )

    /**
     * 建立由北家放銃的榮和。
     *
     * @param winner 和牌的玩家。
     * @return 和牌結算事實。
     */
    private fun ron(winner: Uuid) = HistoryFact.WinSettled(
        outcomeId = BuiltInRoundOutcomeIds.RON,
        winDetails = listOf(HistoryWinDetails(winner, emptyList())),
        responsiblePlayerIds = listOf(north),
    )

    /**
     * 建立已接受 [action] 的事實。
     *
     * @param action 動作。
     * @return 動作事實。
     */
    private fun accepted(action: GameAction) = HistoryFact.ActionAccepted(
        action = action,
        result = HistoryActionResult(
            affectedTileIds = emptyList(),
            newlyRevealedTileIds = emptyList(),
            remainingWallTileCount = 0,
            reservedWallTileIds = emptyList(),
            scoresByPlayerId = emptyMap(),
            nextPlayerId = east,
        ),
    )

    private companion object {
        /** 測試對局的規則模組 ID。 */
        const val RULE_MODULE_ID = "mahjongcraft:riichi"

        /** 列出和牌條目的詳情欄位。 */
        const val PATTERN_FIELD = "test:patterns"

        /** 累計的和牌條目。 */
        const val PATTERN = "test:pattern"

        /** 不累計的和牌條目。 */
        const val BONUS = "test:bonus"

        /** 測試規則判斷的和牌大小。 */
        const val WIN_SIZE = 13

        /** 計算自己宣告的槓的項目。 */
        const val SELF_KAN = "test:self_kan"

        /** 計算和牌分數的項目。 */
        const val WIN_POINTS = "test:win_points"

        /** 計算得分為正的和牌次數的項目。 */
        const val GAINING_WINS = "test:gaining_wins"

        /** 計算分數低於零的項目。 */
        const val BUSTED = "test:busted"

        /** 一定失敗的項目。 */
        const val FAILING = "test:failing"

        /** 測試用的槓。 */
        val KAN = GameAction.Kan(GameAction.KanType.CLOSED_KAN, tileId = Uuid.random(), withTiles = emptyList())

        /** 測試規則全部項目的累計方式。 */
        val ITEM_KINDS = mapOf(
            CommonStatisticsItems.CALL_RATE to PlayerStatisticsItemKind.ROUND_SHARE,
            CommonStatisticsItems.WIN_TURN to PlayerStatisticsItemKind.WIN_AVERAGE,
            SELF_KAN to PlayerStatisticsItemKind.ROUND_SHARE,
            WIN_POINTS to PlayerStatisticsItemKind.WIN_AVERAGE,
            GAINING_WINS to PlayerStatisticsItemKind.WIN_COUNT,
            BUSTED to PlayerStatisticsItemKind.MATCH_SHARE,
            FAILING to PlayerStatisticsItemKind.WIN_AVERAGE,
        )

        /** 測試對局進行到的局。 */
        const val ROUND_SERIAL = 5

        /** 測試對局的決策修訂。 */
        const val REVISION = 42L

        /** 測試對局的場地 UUID。 */
        val VENUE_ID: Uuid = Uuid.random()

        /** 測試對局的場次 UUID。 */
        val MATCH_ID: Uuid = Uuid.random()
    }
}
