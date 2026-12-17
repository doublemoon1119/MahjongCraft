package com.doublemoon1119.mahjongcraft.platform.minecraft.achievement

import com.doublemoon1119.mahjongcraft.flow.api.event.v0.CommittedMatchEventBatch
import com.doublemoon1119.mahjongcraft.flow.common.game.history.HistoryActionResult
import com.doublemoon1119.mahjongcraft.flow.common.game.history.HistoryEventDraft
import com.doublemoon1119.mahjongcraft.flow.common.game.history.HistoryFact
import com.doublemoon1119.mahjongcraft.flow.common.game.history.HistoryWinDetails
import com.doublemoon1119.mahjongcraft.flow.common.game.history.platform.CommittedGameFacts
import com.doublemoon1119.mahjongcraft.flow.common.game.model.Game
import com.doublemoon1119.mahjongcraft.flow.common.game.model.GameFlowConfig
import com.doublemoon1119.mahjongcraft.flow.common.game.model.platform.BuiltInRoundOutcomeIds
import com.doublemoon1119.mahjongcraft.logic.base.GameAction
import com.doublemoon1119.mahjongcraft.logic.base.Wind
import com.doublemoon1119.mahjongcraft.logic.table.MahjongPlayer
import com.doublemoon1119.mahjongcraft.logic.table.RoundCompletionClassification
import com.doublemoon1119.mahjongcraft.logic.table.RoundCompletionSummary
import com.doublemoon1119.mahjongcraft.logic.table.RoundTransitionDirective
import com.doublemoon1119.mahjongcraft.platform.minecraft.api.achievement.v0.GameAchievementResolver
import com.doublemoon1119.mahjongcraft.rules.riichi.logic.config.RiichiRuleConfig
import com.doublemoon1119.mahjongcraft.rules.riichi.logic.config.RiichiRuleModuleIds
import com.doublemoon1119.mahjongcraft.rules.riichi.testing.FakeRiichiTableStateFactory
import com.doublemoon1119.mahjongcraft.rules.taiwan.logic.config.TaiwanRuleModuleIds
import com.doublemoon1119.mahjongcraft.rules.testing.bundledMatchRanks
import com.doublemoon1119.mahjongcraft.testing.logic.table.FakeMahjongPlayerFactory
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertTrue
import kotlin.uuid.Uuid
/** 驗證提交事實投影為公開批次後，[GameAchievementDetector] 的通用成果與規則專屬成果分派。 */
class GameAchievementDetectorTest {
    /** 自摸的贏家取得胡牌與自摸。 */
    @Test
    fun `self-draw winner gets win and self-draw achievements`() {
        val game = fourPlayerGame()
        val (winner) = game.tableState.players

        val result = detector().detect(facts(game, HistoryFact.WinSettled(BuiltInRoundOutcomeIds.TSUMO, listOf(winDetails(winner.id)))))

        assertEquals(
            expected = mapOf(winner.id to setOf(BuiltInAchievementIds.WIN, BuiltInAchievementIds.SELF_DRAW_WIN)),
            actual = result.associate { it.playerId to it.achievementIds },
        )
    }

    /** 胡別人打出的牌時，贏家取得胡牌，放槍的人取得放槍。 */
    @Test
    fun `discard win credits the winner and the player who dealt in`() {
        val game = fourPlayerGame()
        val (winner, dealer) = game.tableState.players

        val result = detector().detect(
            facts = facts(game, HistoryFact.WinSettled(BuiltInRoundOutcomeIds.RON, listOf(winDetails(winner.id)), listOf(dealer.id))),
        )

        assertEquals(
            expected = mapOf(
                winner.id to setOf(BuiltInAchievementIds.WIN, BuiltInAchievementIds.DISCARD_WIN),
                dealer.id to setOf(BuiltInAchievementIds.DEAL_IN),
            ),
            actual = result.associate { it.playerId to it.achievementIds },
        )
    }

    /** 自訂和牌結果也會取得通用胡牌成果，但沒有明確語意時不猜測自摸或放銃。 */
    @Test
    fun `custom win outcome credits only the generic win achievement`() {
        val game = fourPlayerGame()
        val (winner, responsible) = game.tableState.players

        val result = detector().detect(
            facts = facts(
                game = game,
                fact = HistoryFact.WinSettled(
                    outcomeId = "example:custom_win",
                    winDetails = listOf(winDetails(winner.id)),
                    responsiblePlayerIds = listOf(responsible.id),
                ),
            ),
        )

        assertEquals(setOf(BuiltInAchievementIds.WIN), result.single { it.playerId == winner.id }.achievementIds)
        assertTrue(result.none { it.playerId == responsible.id })
    }

    /** 自訂結果搭配明確自摸動作時，會細分為自摸成果。 */
    @Test
    fun `custom win with accepted tsumo credits self draw`() {
        val game = fourPlayerGame()
        val (winner) = game.tableState.players
        val result = detector().detect(
            facts = CommittedGameFacts(
                venueId = game.id,
                previousGame = game,
                game = game,
                facts = listOf(
                    HistoryEventDraft(
                        actorPlayerId = winner.id,
                        fact = HistoryFact.ActionAccepted(
                            action = GameAction.Tsumo,
                            result = HistoryActionResult(emptyList(), emptyList(), 0, emptyList(), emptyMap(), winner.id),
                        ),
                    ),
                    HistoryEventDraft(null, HistoryFact.WinSettled("example:custom_tsumo", listOf(winDetails(winner.id)))),
                ),
            ),
        )

        assertEquals(setOf(BuiltInAchievementIds.WIN, BuiltInAchievementIds.SELF_DRAW_WIN), result.single().achievementIds)
    }

    /** 自訂結果搭配明確榮和裁定時，會細分贏家與放銃者成果。 */
    @Test
    fun `custom win with resolved ron credits discard win`() {
        val game = fourPlayerGame()
        val (dealer, winner) = game.tableState.players
        val result = detector().detect(
            facts = CommittedGameFacts(
                venueId = game.id,
                previousGame = game,
                game = game,
                facts = listOf(
                    HistoryEventDraft(winner.id, HistoryFact.ReactionResolved(GameAction.Ron(Uuid.random()), winner.id)),
                    HistoryEventDraft(
                        actorPlayerId = dealer.id,
                        fact = HistoryFact.WinSettled("example:custom_ron", listOf(winDetails(winner.id)), listOf(dealer.id)),
                    ),
                ),
            ),
        ).associate { it.playerId to it.achievementIds }

        assertEquals(setOf(BuiltInAchievementIds.WIN, BuiltInAchievementIds.DISCARD_WIN), result.getValue(winner.id))
        assertEquals(setOf(BuiltInAchievementIds.DEAL_IN), result.getValue(dealer.id))
    }

    /** 同筆交易拆成多筆和牌事實時，仍依合併後的贏家數判定一炮多響。 */
    @Test
    fun `multiple win settlements are merged for double deal in`() {
        val game = fourPlayerGame()
        val (dealer, first, second) = game.tableState.players

        val result = detector().detect(
            facts = CommittedGameFacts(
                venueId = game.id,
                previousGame = game,
                game = game,
                facts = listOf(
                    HistoryEventDraft(first.id, HistoryFact.ReactionResolved(GameAction.Ron(Uuid.random()), first.id)),
                    HistoryEventDraft(
                        actorPlayerId = dealer.id,
                        fact = HistoryFact.WinSettled("example:ron", listOf(winDetails(first.id)), listOf(dealer.id)),
                    ),
                    HistoryEventDraft(
                        actorPlayerId = dealer.id,
                        fact = HistoryFact.WinSettled("example:ron", listOf(winDetails(second.id)), listOf(dealer.id)),
                    ),
                ),
            ),
        ).associate { it.playerId to it.achievementIds }

        assertEquals(setOf(BuiltInAchievementIds.DOUBLE_DEAL_IN, BuiltInAchievementIds.DEAL_IN), result.getValue(dealer.id))
    }

    /** 不同責任玩家的和牌結算各自計算，不會誤合併成雙響。 */
    @Test
    fun `win settlements with different responsible players are not merged`() {
        val game = fourPlayerGame()
        val (firstDealer, secondDealer, firstWinner, secondWinner) = game.tableState.players

        val result = detector().detect(
            facts = CommittedGameFacts(
                venueId = game.id,
                previousGame = game,
                game = game,
                facts = listOf(
                    HistoryEventDraft(firstWinner.id, HistoryFact.ReactionResolved(GameAction.Ron(Uuid.random()), firstWinner.id)),
                    HistoryEventDraft(
                        actorPlayerId = firstDealer.id,
                        fact = HistoryFact.WinSettled("example:ron", listOf(winDetails(firstWinner.id)), listOf(firstDealer.id)),
                    ),
                    HistoryEventDraft(
                        actorPlayerId = secondDealer.id,
                        fact = HistoryFact.WinSettled("example:ron", listOf(winDetails(secondWinner.id)), listOf(secondDealer.id)),
                    ),
                ),
            ),
        ).associate { it.playerId to it.achievementIds }

        assertTrue(BuiltInAchievementIds.DOUBLE_DEAL_IN !in result.getValue(firstDealer.id))
        assertTrue(BuiltInAchievementIds.DOUBLE_DEAL_IN !in result.getValue(secondDealer.id))
        assertEquals(setOf(BuiltInAchievementIds.DEAL_IN), result.getValue(firstDealer.id))
        assertEquals(setOf(BuiltInAchievementIds.DEAL_IN), result.getValue(secondDealer.id))
    }

    /** 帶有 WIN 回合摘要的規則效果會把受益者計入通用胡牌成果。 */
    @Test
    fun `win rule effect credits beneficiaries`() {
        val game = fourPlayerGame()
        val (winner, responsible) = game.tableState.players
        val summary = roundSummary(game, RoundCompletionClassification.WIN).copy(
            beneficiaryPlayerIds = setOf(winner.id),
            responsiblePlayerIds = setOf(responsible.id),
        )

        val result = detector().detect(
            facts = facts(
                game = game,
                fact = HistoryFact.RuleEffectResolved(
                    reasonId = "example:custom_win",
                    roundCompletion = summary,
                    winDetails = emptyList(),
                ),
            ),
        )

        assertEquals(setOf(BuiltInAchievementIds.WIN), result.single { it.playerId == winner.id }.achievementIds)
        assertTrue(result.none { it.playerId == responsible.id })
    }

    /** WIN 以外的規則效果分類不會產生通用胡牌成果。 */
    @Test
    fun `non-win rule effects do not credit win`() {
        val game = fourPlayerGame()
        val (winner) = game.tableState.players
        val summary = roundSummary(game, RoundCompletionClassification.EXTENSION).copy(
            beneficiaryPlayerIds = setOf(winner.id),
        )

        val result = detector().detect(
            facts = facts(
                game = game,
                fact = HistoryFact.RuleEffectResolved("example:extension", summary, listOf(winDetails(winner.id))),
            ),
        )

        assertTrue(result.isEmpty())
    }

    /** 重複的和牌詳情不會增加放銃者的多響成果。 */
    @Test
    fun `duplicate win settlements do not become double deal in`() {
        val game = fourPlayerGame()
        val (dealer, winner) = game.tableState.players
        val result = detector().detect(
            facts = CommittedGameFacts(
                venueId = game.id,
                previousGame = game,
                game = game,
                facts = listOf(
                    HistoryEventDraft(winner.id, HistoryFact.ReactionResolved(GameAction.Ron(Uuid.random()), winner.id)),
                    HistoryEventDraft(
                        actorPlayerId = dealer.id,
                        fact = HistoryFact.WinSettled("example:ron", listOf(winDetails(winner.id)), listOf(dealer.id)),
                    ),
                    HistoryEventDraft(
                        actorPlayerId = dealer.id,
                        fact = HistoryFact.WinSettled("example:ron", listOf(winDetails(winner.id)), listOf(dealer.id)),
                    ),
                ),
            ),
        ).associate { it.playerId to it.achievementIds }

        assertEquals(setOf(BuiltInAchievementIds.DEAL_IN), result.getValue(dealer.id))
        assertEquals(setOf(BuiltInAchievementIds.WIN, BuiltInAchievementIds.DISCARD_WIN), result.getValue(winner.id))
    }

    /** 一張牌被兩家或三家同時胡時，放槍的人另外取得對應的成果。 */
    @Test
    fun `multiple winners on one discard credit the player who dealt in`() {
        val game = fourPlayerGame()
        val (dealer, first, second, third) = game.tableState.players

        val double = detector().detect(
            facts = facts(game, HistoryFact.WinSettled(BuiltInRoundOutcomeIds.RON, listOf(winDetails(first.id), winDetails(second.id)), listOf(dealer.id))),
        )
        val triple = detector().detect(
            facts = facts(
                game = game,
                fact = HistoryFact.WinSettled(
                    outcomeId = BuiltInRoundOutcomeIds.RON,
                    winDetails = listOf(winDetails(first.id), winDetails(second.id), winDetails(third.id)),
                    responsiblePlayerIds = listOf(dealer.id),
                ),
            ),
        )

        assertEquals(
            expected = setOf(BuiltInAchievementIds.DEAL_IN, BuiltInAchievementIds.DOUBLE_DEAL_IN),
            actual = double.single { it.playerId == dealer.id }.achievementIds,
        )
        assertEquals(
            expected = setOf(BuiltInAchievementIds.DEAL_IN, BuiltInAchievementIds.TRIPLE_DEAL_IN),
            actual = triple.single { it.playerId == dealer.id }.achievementIds,
        )
    }

    /** 牌山摸完的流局讓所有人取得流局。途中流局不算。 */
    @Test
    fun `only exhaustive draws count as draws`() {
        val game = fourPlayerGame()

        val exhaustive = detector().detect(facts(game, HistoryFact.RoundCompleted(roundSummary(game, RoundCompletionClassification.EXHAUSTIVE_DRAW))))
        val abortive = detector().detect(facts(game, HistoryFact.RoundCompleted(roundSummary(game, RoundCompletionClassification.ABORTIVE_DRAW))))

        assertEquals(game.tableState.players.map { it.id }.toSet(), exhaustive.map { it.playerId }.toSet())
        assertTrue(exhaustive.all { it.achievementIds == setOf(BuiltInAchievementIds.EXHAUSTIVE_DRAW) })
        assertTrue(abortive.isEmpty())
    }

    /** 終局時所有人取得完成對局，名次依規則排名，分數最高第一、最低最後。 */
    @Test
    fun `match completion ranks players with the rule ranking`() {
        val base = fourPlayerGame()
        val scores = listOf(25_000, 40_000, 10_000, 25_000)
        val players = base.tableState.players.mapIndexed { index, player -> player.copy(score = scores[index]) }
        val game = base.copy(tableState = base.tableState.copy(players = players))
        val (_, top, bottom) = players

        val result = detector()
            .detect(facts(game, HistoryFact.MatchCompleted("mahjongcraft:completed", players.associate { it.id to it.score }, bundledMatchRanks(game.tableState))))
            .associate { it.playerId to it.achievementIds }

        assertTrue(result.values.all { BuiltInAchievementIds.MATCH_COMPLETED in it })
        assertEquals(listOf(top.id), result.filterValues { BuiltInAchievementIds.FIRST_PLACE in it }.keys.toList())
        assertEquals(listOf(bottom.id), result.filterValues { BuiltInAchievementIds.LAST_PLACE in it }.keys.toList())
    }

    /** 中途終止不視為完成對局，也不產生完成或名次成果。 */
    @Test
    fun `aborted match produces no match completion achievements`() {
        val game = fourPlayerGame()

        val result = detector().detect(facts(game, HistoryFact.MatchAborted("mahjongcraft:table_missing")))

        assertTrue(result.isEmpty())
    }

    /** AI 玩家不產生成果。 */
    @Test
    fun `ai players get no achievements`() {
        val players = listOf(Wind.EAST, Wind.SOUTH, Wind.WEST, Wind.NORTH).map { wind ->
            FakeMahjongPlayerFactory.create(initialSeat = wind)
        }
        val game = gameOf(players).copy(aiPlayerStrategyKeys = mapOf(players.first().id to "mahjongcraft:beginner"))
        val (aiWinner) = players

        val result = detector().detect(facts(game, HistoryFact.WinSettled(BuiltInRoundOutcomeIds.TSUMO, listOf(winDetails(aiWinner.id)))))

        assertTrue(result.isEmpty())
    }

    /** 規則專屬成果與通用成果併入同一組，只交給該對局規則登記的判定。 */
    @Test
    fun `rule achievements merge with generic achievements of the same transaction`() {
        val game = fourPlayerGame()
        val (winner) = game.tableState.players
        val registry = GameAchievementResolverRegistryImpl().apply {
            register(resolver(RiichiRuleModuleIds.RIICHI) { mapOf(winner.id to setOf("example:rule_win")) })
            register(resolver(TaiwanRuleModuleIds.TAIWAN) { error("Only the game rule's resolver may run") })
        }

        val result = detector(registry).detect(facts(game, HistoryFact.WinSettled(BuiltInRoundOutcomeIds.TSUMO, listOf(winDetails(winner.id)))))

        assertEquals(
            expected = setOf(BuiltInAchievementIds.WIN, BuiltInAchievementIds.SELF_DRAW_WIN, "example:rule_win"),
            actual = result.single().achievementIds,
        )
        assertEquals(RiichiRuleModuleIds.RIICHI, result.single().ruleModuleId)
        assertEquals(game.matchId, result.single().matchId)
    }

    /**
     * 建立使用指定成果 resolver registry 的 detector。
     *
     * @param registry 規則專屬成果 resolver registry。
     * @return 通用與規則成果合併 detector。
     */
    private fun detector(registry: GameAchievementResolverRegistry = GameAchievementResolverRegistryImpl()) = GameAchievementDetector(
        resolverRegistry = registry,
    )

    /**
     * 建立只回傳指定結果的測試 resolver。
     *
     * @param ruleModuleId resolver 支援的規則模組 ID。
     * @param resolve 測試用成果判定函式。
     * @return 測試 resolver。
     */
    private fun resolver(
        ruleModuleId: String,
        resolve: (CommittedMatchEventBatch) -> Map<Uuid, Set<String>>,
    ): GameAchievementResolver = object : GameAchievementResolver {
        override val ruleModuleId: String = ruleModuleId

        override fun resolve(batch: CommittedMatchEventBatch): Map<Uuid, Set<String>> = resolve(batch)
    }

    /**
     * 建立四人日麻測試對局。
     *
     * @return 使用四個不同座位玩家建立的測試對局。
     */
    private fun fourPlayerGame(): Game = gameOf(listOf(Wind.EAST, Wind.SOUTH, Wind.WEST, Wind.NORTH).map { FakeMahjongPlayerFactory.create(initialSeat = it) })

    /**
     * 將指定玩家組成日麻測試對局。
     *
     * @param players 對局玩家。
     * @return 測試對局。
     */
    private fun gameOf(players: List<MahjongPlayer>): Game = Game(FakeRiichiTableStateFactory.create(players = players, config = RiichiRuleConfig()), GameFlowConfig())

    /**
     * 將歷史事實包裝成成果 detector 輸入。
     *
     * @param game 事實所屬對局。
     * @param fact 要判定的歷史事實。
     * @return 已提交對局事實。
     */
    private fun facts(game: Game, fact: HistoryFact) = CommittedGameFacts(
        venueId = game.id,
        previousGame = game,
        game = game,
        facts = listOf(HistoryEventDraft(null, fact)),
    )

    /**
     * 建立沒有結算欄位的測試和牌明細。
     *
     * @param playerId 和牌者 UUID。
     * @return 對應的和牌明細。
     */
    private fun winDetails(playerId: Uuid) = HistoryWinDetails(playerId = playerId, detailFields = emptyList())

    /**
     * 建立指定流局分類的回合摘要。
     *
     * @param game 回合所屬對局。
     * @param classification 流局分類。
     * @return 使用目前玩家分數的回合摘要。
     */
    private fun roundSummary(game: Game, classification: RoundCompletionClassification) = RoundCompletionSummary(
        outcomeId = "mahjongcraft:test_draw",
        classification = classification,
        beneficiaryPlayerIds = emptySet(),
        transitionDirective = RoundTransitionDirective.PassToNextSeat,
        settledScoresByPlayerId = game.tableState.players.associate { it.id to it.score },
        nextComboCountOverride = null,
    )
}
