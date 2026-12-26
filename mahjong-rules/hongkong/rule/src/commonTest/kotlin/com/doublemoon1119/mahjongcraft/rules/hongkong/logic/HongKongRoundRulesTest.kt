package com.doublemoon1119.mahjongcraft.rules.hongkong.logic

import com.doublemoon1119.mahjongcraft.logic.base.GameAction
import com.doublemoon1119.mahjongcraft.logic.base.MeldType
import com.doublemoon1119.mahjongcraft.logic.base.Tile
import com.doublemoon1119.mahjongcraft.logic.base.Wind
import com.doublemoon1119.mahjongcraft.logic.judgment.WaitingTileAvailabilityIds
import com.doublemoon1119.mahjongcraft.logic.module.DeclinedClaimContext
import com.doublemoon1119.mahjongcraft.logic.module.DeclinedWinContext
import com.doublemoon1119.mahjongcraft.logic.module.MeldCompletedContext
import com.doublemoon1119.mahjongcraft.logic.table.BuiltInComponentOwners
import com.doublemoon1119.mahjongcraft.logic.table.MahjongPlayer
import com.doublemoon1119.mahjongcraft.logic.table.MatchProgressionContext
import com.doublemoon1119.mahjongcraft.logic.table.MatchProgressionDecision
import com.doublemoon1119.mahjongcraft.logic.table.MatchRoundTransition
import com.doublemoon1119.mahjongcraft.logic.table.RoundCompletionClassification
import com.doublemoon1119.mahjongcraft.logic.table.RoundCompletionSummary
import com.doublemoon1119.mahjongcraft.logic.table.RoundTransitionContext
import com.doublemoon1119.mahjongcraft.logic.table.RoundTransitionDirective
import com.doublemoon1119.mahjongcraft.rules.hongkong.logic.HongKongTestTables.flower
import com.doublemoon1119.mahjongcraft.rules.hongkong.logic.HongKongTestTables.hand
import com.doublemoon1119.mahjongcraft.rules.hongkong.logic.HongKongTestTables.player
import com.doublemoon1119.mahjongcraft.rules.hongkong.logic.HongKongTestTables.table
import com.doublemoon1119.mahjongcraft.rules.hongkong.logic.HongKongTestTables.tile
import com.doublemoon1119.mahjongcraft.rules.hongkong.logic.HongKongTestTables.tiles
import com.doublemoon1119.mahjongcraft.rules.hongkong.logic.component.HongKongPlayerComponents
import com.doublemoon1119.mahjongcraft.rules.hongkong.logic.config.HongKongExhaustiveDrawReason
import com.doublemoon1119.mahjongcraft.rules.hongkong.logic.config.HongKongRuleConfig
import com.doublemoon1119.mahjongcraft.rules.hongkong.logic.config.HongKongRuleModuleIds
import com.doublemoon1119.mahjongcraft.rules.hongkong.logic.tile.HongKongTileTypes
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertIs
import kotlin.test.assertNotNull
import kotlin.test.assertNull
import kotlin.uuid.Uuid

/** 香港麻將的過水、食換、換莊與完場。 */
class HongKongRoundRulesTest {
    private val module = HongKongRuleModule(HongKongRuleModuleIds.HONG_KONG, HongKongRuleConfig())

    /** 放過食糊後記住這種牌，自己摸牌後解除。 */
    @Test
    fun `a passed win lasts until the next draw`() {
        val player = player(Wind.SOUTH)
        val first = player.passing("9p", isTsumo = false)
        val second = first.passing("6p", isTsumo = false)

        assertEquals(setOf(tile("6p").tile, tile("9p").tile), second.passed())
        assertEquals(emptySet(), module.onPlayerDrew(second).applyTo(second.components, BuiltInComponentOwners.PLAYER)[HongKongPlayerComponents.PASSED_WINS]?.tiles.orEmpty())
    }

    /** 放過自摸後把那張牌打出才算過水，打出別的牌就不算。上、碰後打牌不會解除過水。 */
    @Test
    fun `a declined self-draw counts only when that tile is discarded`() {
        fun afterDiscard(face: String, vararg before: GameAction): Set<Tile> {
            val discarded = player(Wind.SOUTH, discards = tiles(face), actions = before.toList() + GameAction.Discard(Uuid.random())).passing("9p", isTsumo = true)
            return discarded.copy(components = module.onPlayerDiscarded(discarded).applyTo(discarded.components, BuiltInComponentOwners.PLAYER)).passed()
        }

        assertEquals(setOf(tile("9p").tile), afterDiscard("9p", GameAction.Draw))
        assertEquals(emptySet(), afterDiscard("1m", GameAction.Draw))
        assertEquals(setOf(tile("9p").tile), afterDiscard("1m", GameAction.Pon(Uuid.random(), emptyList())))
    }

    /** 打過與放過的牌一起記住，自己摸牌或開槓後解除，上、碰不解除。 */
    @Test
    fun `tiles let go are remembered until the next draw`() {
        val player = player(Wind.SOUTH, discards = tiles("1m"), actions = listOf(GameAction.Draw, GameAction.Discard(Uuid.random())))
        val discarded = player.copy(components = module.onPlayerDiscarded(player).applyTo(player.components, BuiltInComponentOwners.PLAYER))
        val context = DeclinedClaimContext(table(discarded), discarded, tile("5m"), Uuid.random())
        val declined = discarded.copy(components = module.onPlayerDeclinedClaim(context).applyTo(discarded.components, BuiltInComponentOwners.PLAYER))
        fun afterMeld(type: MeldType) = module.onMeldCompleted(MeldCompletedContext(listOf(declined), listOf(declined), declined.id, type))[declined.id]?.applyTo(declined.components, BuiltInComponentOwners.PLAYER)

        assertEquals(setOf(tile("1m").tile, tile("5m").tile), declined.components[HongKongPlayerComponents.PASSED_CLAIMS]?.tiles)
        assertNull(module.onPlayerDrew(declined).applyTo(declined.components, BuiltInComponentOwners.PLAYER)[HongKongPlayerComponents.PASSED_CLAIMS])
        assertNull(assertNotNull(afterMeld(MeldType.ClosedKan))[HongKongPlayerComponents.PASSED_CLAIMS])
        assertNull(afterMeld(MeldType.Pon))
    }

    /** 開槓後會補牌，因此解除過水。上、碰不解除。 */
    @Test
    fun `a kong clears the passed wins`() {
        val player = player(Wind.SOUTH).passing("9p", isTsumo = false)
        fun changed(type: MeldType) = module.onMeldCompleted(MeldCompletedContext(listOf(player), listOf(player), player.id, type))[player.id]?.applyTo(player.components, BuiltInComponentOwners.PLAYER)

        assertNull(changed(MeldType.Pon))
        listOf(MeldType.OpenKan, MeldType.ClosedKan, MeldType.AddedKan).forEach { assertNull(assertNotNull(changed(it))[HongKongPlayerComponents.PASSED_WINS]) }
    }

    /** 上牌後不能打出同一張牌或另一端的牌。沒有上、碰時不限制。 */
    @Test
    fun `swapping is not allowed after a claim`() {
        val hand = hand("1m4m9p", melds = listOf("chi 231m"))
        val meld = hand.melds.single()
        val source = assertNotNull(meld.sourceTile)
        val claimed = player(Wind.SOUTH, hand, actions = listOf(GameAction.Chi(source.id, meld.tiles.take(2).map { it.id })))

        assertEquals(setOf(hand.tiles.last().id), module.discardableTileIds(table(claimed), claimed))
        assertNull(module.discardableTileIds(table(), player(Wind.SOUTH, hand)))
    }

    /** 預設每局換莊。可以連莊時，只有莊家食糊才續莊，流局仍換莊。 */
    @Test
    fun `the dealer stays only when repeats are enabled`() {
        val repeating = HongKongRuleModule(HongKongRuleModuleIds.HONG_KONG, HongKongRuleConfig(dealerRepeats = true))
        val state = table()
        fun win(winner: Int) = RoundTransitionContext(state, "mahjongcraft:test", RoundCompletionClassification.WIN, setOf(state.players[winner].id), emptySet())

        assertEquals(RoundTransitionDirective.PassToNextSeat, module.resolveRoundTransition(win(0)))
        assertEquals(RoundTransitionDirective.RepeatDealer, repeating.resolveRoundTransition(win(0)))
        assertEquals(RoundTransitionDirective.PassToNextSeat, repeating.resolveRoundTransition(win(1)))
        val draw = RoundTransitionContext(state, "mahjongcraft:test", RoundCompletionClassification.EXHAUSTIVE_DRAW, emptySet(), emptySet(), HongKongExhaustiveDrawReason.Normal)
        assertEquals(RoundTransitionDirective.PassToNextSeat, repeating.resolveRoundTransition(draw))
    }

    /** 打完最後一局完場，最後一局莊家續莊時重打。 */
    @Test
    fun `the last round is replayed while the dealer stays`() {
        val policy = HongKongMatchProgressionPolicy(totalRounds = 1)
        val state = table()
        fun decide(directive: RoundTransitionDirective): MatchProgressionDecision {
            val completion = RoundCompletionSummary(
                outcomeId = "mahjongcraft:test",
                classification = RoundCompletionClassification.WIN,
                beneficiaryPlayerIds = setOf(state.players.first().id),
                transitionDirective = directive,
                settledScoresByPlayerId = state.players.associate { it.id to 0 },
                nextComboCountOverride = null,
            )
            return policy.decide(MatchProgressionContext(state, completion, state.players.map { it.id }))
        }

        assertIs<MatchProgressionDecision.EndMatch>(decide(RoundTransitionDirective.PassToNextSeat))
        assertEquals(MatchProgressionDecision.ContinueMatch(MatchRoundTransition.RepeatCurrentRound), decide(RoundTransitionDirective.RepeatDealer))
    }

    /** 提示標出番數不足、只能自摸與過水的牌。摸到能食的牌又打出時，同種牌標為過水。 */
    @Test
    fun `waits show why a tile cannot be claimed`() {
        val ids = HongKongDiscardReadinessAnalyzer.StatusIds

        assertEquals(setOf(ids.WIN_TSUMO_ONLY), availability(minimumFan = 3).values.toSet())
        assertEquals(setOf(WaitingTileAvailabilityIds.WIN_AVAILABLE), availability(minimumFan = 1).values.toSet())
        assertEquals(setOf(ids.WIN_BELOW_MINIMUM), availability(minimumFan = 3, flowers = 1).values.toSet())
        assertEquals(ids.WIN_PASSED, availability(minimumFan = 1, passed = "9p")[tile("9p").tile])
        assertEquals(WaitingTileAvailabilityIds.WIN_AVAILABLE, availability(minimumFan = 1, passed = "9p")[tile("6p").tile])

        val drawn = tile("9p")
        val state = table(player(Wind.SOUTH, hand(WAIT, drawn = drawn)), current = Wind.SOUTH)
        val analysis = HongKongDiscardReadinessAnalyzer(HongKongRuleConfig(minimumWinConstraint = 1)).analyze(state, state.players[1], emptyList()).single { it.discardTileId == drawn.id }
        assertEquals(mapOf(tile("6p").tile to WaitingTileAvailabilityIds.WIN_AVAILABLE, drawn.tile to ids.WIN_PASSED), analysis.waitingTiles.associate { it.tile to it.winAvailability })
    }

    /** 取得兩番聽牌每張牌的食糊資格。 */
    private fun availability(minimumFan: Int, flowers: Int = 0, passed: String? = null): Map<Tile, String> {
        val config = HongKongRuleConfig(minimumWinConstraint = minimumFan)
        val waiting = player(Wind.SOUTH, hand(WAIT), flowers = List(flowers) { flower(HongKongTileTypes.SPRING) })
        val state = table(passed?.let { waiting.passing(it, isTsumo = false) } ?: waiting, config = config)
        return assertNotNull(HongKongDiscardReadinessAnalyzer(config).analyzeCurrentHand(state, state.players[1], emptyList())).waitingTiles.associate { it.tile to it.winAvailability }
    }

    /** 放過食糊後的玩家。 */
    private fun MahjongPlayer.passing(face: String, isTsumo: Boolean): MahjongPlayer {
        val state = table()
        val context = DeclinedWinContext(state, this, tile(face), discarderId = if (isTsumo) null else state.players[2].id, isRobbingKan = false)
        return copy(components = module.onPlayerDeclinedWin(context).applyTo(components, BuiltInComponentOwners.PLAYER))
    }

    /** 過水的牌。 */
    private fun MahjongPlayer.passed(): Set<Tile> = components[HongKongPlayerComponents.PASSED_WINS]?.tiles.orEmpty()

    private companion object {
        /** 平糊加無花，食別人打出的牌兩番，自摸三番。 */
        const val WAIT = "123456789m11p78p"
    }
}
