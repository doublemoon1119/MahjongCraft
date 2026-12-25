package com.doublemoon1119.mahjongcraft.rules.hongkong.flow.server

import com.doublemoon1119.mahjongcraft.flow.api.extension.v0.TableStepEvent
import com.doublemoon1119.mahjongcraft.flow.common.game.event.PublicGameActionIds
import com.doublemoon1119.mahjongcraft.flow.common.game.model.PendingRuleDecision
import com.doublemoon1119.mahjongcraft.flow.common.game.model.RuleDecisionSubmission
import com.doublemoon1119.mahjongcraft.flow.common.game.model.RuleDecisionTiming
import com.doublemoon1119.mahjongcraft.flow.common.game.model.accepts
import com.doublemoon1119.mahjongcraft.flow.server.api.extension.v0.RuleDecisionResolution
import com.doublemoon1119.mahjongcraft.logic.base.GameAction
import com.doublemoon1119.mahjongcraft.logic.base.Hand
import com.doublemoon1119.mahjongcraft.logic.base.IdentifiedTile
import com.doublemoon1119.mahjongcraft.logic.base.RelativeDirection
import com.doublemoon1119.mahjongcraft.logic.base.Wind
import com.doublemoon1119.mahjongcraft.logic.module.BuiltInPaymentReasonIds
import com.doublemoon1119.mahjongcraft.logic.table.MahjongPlayer
import com.doublemoon1119.mahjongcraft.logic.table.RoundConclusion
import com.doublemoon1119.mahjongcraft.logic.table.TableState
import com.doublemoon1119.mahjongcraft.logic.table.TurnPhase
import com.doublemoon1119.mahjongcraft.rules.hongkong.flow.HongKongFlowerWinDetail
import com.doublemoon1119.mahjongcraft.rules.hongkong.flow.HongKongRoundOutcomeIds
import com.doublemoon1119.mahjongcraft.rules.hongkong.flow.HongKongWinCelebrationCueIds
import com.doublemoon1119.mahjongcraft.rules.hongkong.logic.HongKongFlowerWin
import com.doublemoon1119.mahjongcraft.rules.hongkong.logic.HongKongRuleModule
import com.doublemoon1119.mahjongcraft.rules.hongkong.logic.HongKongTestTables.flower
import com.doublemoon1119.mahjongcraft.rules.hongkong.logic.HongKongTestTables.hand
import com.doublemoon1119.mahjongcraft.rules.hongkong.logic.HongKongTestTables.player
import com.doublemoon1119.mahjongcraft.rules.hongkong.logic.HongKongTestTables.table
import com.doublemoon1119.mahjongcraft.rules.hongkong.logic.HongKongTestTables.tile
import com.doublemoon1119.mahjongcraft.rules.hongkong.logic.HongKongTestTables.tiles
import com.doublemoon1119.mahjongcraft.rules.hongkong.logic.HongKongTestTables.with
import com.doublemoon1119.mahjongcraft.rules.hongkong.logic.action.HONG_KONG_REVEAL_FLOWER_ACTION
import com.doublemoon1119.mahjongcraft.rules.hongkong.logic.component.HongKongLiability
import com.doublemoon1119.mahjongcraft.rules.hongkong.logic.component.HongKongLiabilityKind
import com.doublemoon1119.mahjongcraft.rules.hongkong.logic.component.HongKongPlayerComponents
import com.doublemoon1119.mahjongcraft.rules.hongkong.logic.component.HongKongTableComponents
import com.doublemoon1119.mahjongcraft.rules.hongkong.logic.config.HongKongExhaustiveDrawReason
import com.doublemoon1119.mahjongcraft.rules.hongkong.logic.config.HongKongRuleConfig
import com.doublemoon1119.mahjongcraft.rules.hongkong.logic.config.HongKongRuleModuleIds
import com.doublemoon1119.mahjongcraft.rules.hongkong.logic.flower.HongKongFlowerReplacement
import com.doublemoon1119.mahjongcraft.rules.hongkong.logic.flower.HongKongFlowerRuleDecisionIds
import com.doublemoon1119.mahjongcraft.rules.hongkong.logic.tile.HongKongTileTypes
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertIs
import kotlin.test.assertNotNull
import kotlin.test.assertNull
import kotlin.test.assertTrue
import kotlin.uuid.Uuid

/** 香港麻將的補花與花糊。 */
class HongKongFlowerRuleDecisionResolverTest {
    private val module = HongKongRuleModule(HongKongRuleModuleIds.HONG_KONG, HongKongRuleConfig())
    private val flowers = HongKongTileTypes.ALL.map(::flower)

    /** 開局由莊家起輪流補花，補到的花等下一輪。閒家補到的牌併入立牌，最後各家理牌。 */
    @Test
    fun `opening flowers are replaced in rounds from the dealer`() {
        val east = player(Wind.EAST, holding("123456789m123p", flowers.take(1)))
        val south = player(Wind.SOUTH, holding("123456789s123p", flowers.subList(1, 2)))
        // 牌牆尾端依序補出：第三張花、五筒、四筒。
        val wall = tiles("9p") + tiles("C") + tiles("46p") + flowers[2] + tiles("5p")

        val resolution = begin(table(east, south, wall = wall), RuleDecisionTiming.ROUND_START)

        val (dealer, other) = resolution.tableState.players
        assertEquals(listOf(flowers[0], flowers[2]), HongKongFlowerReplacement.flowersOf(resolution.tableState, dealer.id))
        assertEquals(tile("4p").tile, dealer.hand.lastDrawn?.tile)
        assertNull(other.hand.lastDrawn)
        assertEquals(tile("5p").tile, other.hand.tiles.last().tile)
        assertEquals(listOf(listOf(dealer.id, other.id), listOf(dealer.id)), resolution.replacementRounds.map { round -> round.removals.map { it.playerId } })
        assertIs<TableStepEvent.HandsSorted>(resolution.steps.last().events.single())
        assertNull(resolution.nextStep)
    }

    /** 沒有人拿到花時，開局不需要這個步驟。 */
    @Test
    fun `no step is opened without flowers`() {
        assertNull(HongKongFlowerRuleDecisionResolver.begin(RuleDecisionTiming.ROUND_START, table(player(Wind.EAST, hand("123456789m123p"))), module))
        assertNull(HongKongFlowerRuleDecisionResolver.begin(RuleDecisionTiming.DRAW_FOLLOW_UP, table(), module))
    }

    /** 牌局中摸到第一張花時直接補牌，補到花就再補。 */
    @Test
    fun `a drawn flower is replaced without a question`() {
        val resolution = begin(drawn(revealed = 0, wall = tiles("9p") + flowers[7] + tiles("5p")), RuleDecisionTiming.DRAW_FOLLOW_UP)

        val player = resolution.tableState.currentPlayer
        assertEquals(tile("5p").tile, player.hand.lastDrawn?.tile)
        assertEquals(2, HongKongFlowerReplacement.flowersOf(resolution.tableState, player.id).size)
        assertNull(resolution.nextStep)
        assertNull(resolution.tableState.components[HongKongTableComponents.PENDING_FLOWER])
    }

    /** 第七張花先詢問，放棄後補牌。補到第八張花再問一次。 */
    @Test
    fun `the seventh and the eighth flower both ask`() {
        val seventh = begin(drawn(revealed = 6, wall = tiles("9p") + flowers[7] + tiles("5p")), RuleDecisionTiming.DRAW_FOLLOW_UP)
        val asked = seventh.tableState.currentPlayer.id
        assertEquals(setOf(asked), assertNotNull(seventh.nextStep).inputSpecsByPlayerId.keys)
        assertNull(seventh.tableState.currentPlayer.hand.lastDrawn)

        val eighth = answer(seventh, HongKongFlowerRuleDecisionIds.PASS_FLOWER_WIN, RuleDecisionTiming.DRAW_FOLLOW_UP)
        assertEquals(setOf(asked), assertNotNull(eighth.nextStep).inputSpecsByPlayerId.keys)
        assertEquals(8, HongKongFlowerReplacement.flowersOf(eighth.tableState, asked).size)

        val finished = answer(eighth, HongKongFlowerRuleDecisionIds.PASS_FLOWER_WIN, RuleDecisionTiming.DRAW_FOLLOW_UP)
        assertNull(finished.nextStep)
        assertEquals(tile("5p").tile, finished.tableState.currentPlayer.hand.lastDrawn?.tile)

        val win = assertNotNull(answer(eighth, PublicGameActionIds.TSUMO, RuleDecisionTiming.DRAW_FOLLOW_UP).win)
        assertEquals(256 * 3, win.scoreDeltas[asked])
        assertEquals(mapOf(asked to HongKongWinCelebrationCueIds.cuesOf(bigFlowerWin(eighth))), win.celebrationCueIds)
    }

    /** 花糊和自摸一樣宣告、付分並結束本局，有人包牌時由包牌者支付。 */
    @Test
    fun `a flower win is paid like a self-draw`() {
        val state = drawn(revealed = 6)
        val winner = state.currentPlayer.id
        val asked = begin(state, RuleDecisionTiming.DRAW_FOLLOW_UP)

        val resolution = answer(asked, PublicGameActionIds.TSUMO, RuleDecisionTiming.DRAW_FOLLOW_UP)
        val win = assertNotNull(resolution.win)

        assertEquals(listOf<TableStepEvent>(TableStepEvent.ActionDeclared(winner, GameAction.Tsumo)), resolution.steps.flatMap { it.events })
        assertEquals(TurnPhase.RoundOver(RoundConclusion.Win(setOf(winner))), resolution.tableState.turnPhase)
        assertNull(resolution.tableState.components[HongKongTableComponents.PENDING_FLOWER])
        assertEquals(0, win.scoreDeltas.values.sum())
        assertEquals(1, win.scoreDeltas.filterKeys { it != winner }.values.toSet().size)
        assertTrue(win.outcome.responsiblePlayerIds.isEmpty())
        assertEquals(win.scoreDeltas, resolution.tableState.players.associate { it.id to it.score })

        val liability = HongKongLiability(HongKongLiabilityKind.TWELVE_TILES, RelativeDirection.Left)
        val liableState = state.copy(players = state.players.map { if (it.id == winner) it.with(HongKongPlayerComponents.LIABILITY, liability) else it })
        val liableWin = assertNotNull(answer(begin(liableState, RuleDecisionTiming.DRAW_FOLLOW_UP), PublicGameActionIds.TSUMO, RuleDecisionTiming.DRAW_FOLLOW_UP).win)
        val payer = state.players.first().id
        assertTrue(liableWin.outcome.responsiblePlayerIds.isEmpty())
        assertEquals(mapOf(payer to BuiltInPaymentReasonIds.PAO), assertIs<HongKongFlowerWinDetail>(liableWin.extensionDetail).paymentReasonIdsByPlayerId)
        assertEquals(-assertNotNull(win.scoreDeltas[winner]), liableWin.scoreDeltas[payer])
    }

    /** 沒有牌可以補時，仍先詢問花糊，放棄後才流局。 */
    @Test
    fun `an empty wall still offers the flower win first`() {
        val asked = begin(drawn(revealed = 6, wall = emptyList()), RuleDecisionTiming.DRAW_FOLLOW_UP)
        val ended = answer(asked, HongKongFlowerRuleDecisionIds.PASS_FLOWER_WIN, RuleDecisionTiming.DRAW_FOLLOW_UP)

        assertNotNull(asked.nextStep)
        assertEquals(TurnPhase.RoundOver(RoundConclusion.AbortiveDraw(HongKongExhaustiveDrawReason.NoReplacementTile)), ended.tableState.turnPhase)
        assertNull(ended.tableState.components[HongKongTableComponents.PENDING_FLOWER])
    }

    /** 開局只詢問莊家。放棄後補完剩下的牌。閒家有七張花時不詢問。 */
    @Test
    fun `only the dealer can win during the opening`() {
        val wall = tiles("9p11112222s")
        val dealer = table(player(Wind.EAST, holding("123456m", flowers.take(7))), wall = wall)
        val asked = begin(dealer, RuleDecisionTiming.ROUND_START)
        assertEquals(setOf(dealer.dealerPlayerId), assertNotNull(asked.nextStep).inputSpecsByPlayerId.keys)
        val finished = answer(asked, HongKongFlowerRuleDecisionIds.PASS_FLOWER_WIN, RuleDecisionTiming.ROUND_START)
        assertNull(finished.nextStep)
        assertEquals(14, finished.tableState.players.first().hand.standingTiles.size)
        assertEquals(HongKongRoundOutcomeIds.FLOWER_WIN, answer(asked, PublicGameActionIds.TSUMO, RuleDecisionTiming.ROUND_START).win?.outcome?.outcomeId)

        val other = begin(table(player(Wind.EAST, hand("123456789m123p")), player(Wind.SOUTH, holding("123456m", flowers.take(7))), wall = wall), RuleDecisionTiming.ROUND_START)
        assertNull(other.nextStep)
        assertEquals(13, other.tableState.players[1].hand.standingTiles.size)
    }

    /** 閒家開局後已有七張以上的花牌時，第一次摸牌前詢問。鳴過牌、打過牌、莊家、六張花，或已摸牌時不詢問。 */
    @Test
    fun `a player with opening flowers is asked before the first draw`() {
        fun asks(state: TableState) = HongKongFlowerRuleDecisionResolver.begin(RuleDecisionTiming.DRAW_FOLLOW_UP, state, module) != null
        fun waiting(player: MahjongPlayer) = table(player, current = player.seatWind).copy(turnPhase = TurnPhase.AwaitingDraw)
        val south = player(Wind.SOUTH, hand("123456789m1234p"), flowers = flowers.take(7), actions = listOf(GameAction.Draw))

        assertTrue(asks(waiting(south)))
        assertTrue(asks(waiting(player(Wind.WEST, hand("123456789m1234p"), flowers = flowers))))
        assertFalse(asks(waiting(south).copy(turnPhase = TurnPhase.AwaitingAction)))
        assertFalse(asks(waiting(player(Wind.EAST, hand("123456789m1234p"), flowers = flowers.take(7)))))
        assertFalse(asks(waiting(player(Wind.SOUTH, hand("123456789m1234p"), flowers = flowers.take(6)))))
        assertFalse(asks(waiting(player(Wind.SOUTH, hand("123456789m1p", listOf("pon EEE")), flowers = flowers.take(7)))))
        assertFalse(asks(waiting(player(Wind.SOUTH, hand("123456789m1234p"), discards = tiles("9s"), flowers = flowers.take(7)))))
    }

    /** 第一次摸牌前可以花糊，放棄後不再詢問，手牌與牌牆不變。 */
    @Test
    fun `the opening flower win is offered once`() {
        val south = player(Wind.SOUTH, hand("123456789m1234p"), flowers = flowers.take(7))
        val state = table(south, current = Wind.SOUTH).copy(turnPhase = TurnPhase.AwaitingDraw)
        val asked = RuleDecisionResolution(state, HongKongFlowerRuleDecisionResolver.begin(RuleDecisionTiming.DRAW_FOLLOW_UP, state, module))

        val won = answer(asked, PublicGameActionIds.TSUMO, RuleDecisionTiming.DRAW_FOLLOW_UP)
        assertEquals(TurnPhase.RoundOver(RoundConclusion.Win(setOf(south.id))), won.tableState.turnPhase)
        assertEquals(HongKongRoundOutcomeIds.FLOWER_WIN, won.win?.outcome?.outcomeId)
        val passed = answer(asked, HongKongFlowerRuleDecisionIds.PASS_FLOWER_WIN, RuleDecisionTiming.DRAW_FOLLOW_UP)
        assertNull(passed.nextStep)
        assertEquals(state.tileWall, passed.tableState.tileWall)
        assertEquals(south.hand, passed.tableState.currentPlayer.hand)
        assertNull(HongKongFlowerRuleDecisionResolver.begin(RuleDecisionTiming.DRAW_FOLLOW_UP, passed.tableState, module))
    }

    /** 逾時當成放棄。只接受被詢問的玩家送出的兩種選項。 */
    @Test
    fun `an unanswered question passes`() {
        val asked = begin(drawn(revealed = 6), RuleDecisionTiming.DRAW_FOLLOW_UP)
        val decision = PendingRuleDecision(id = Uuid.random(), timing = RuleDecisionTiming.DRAW_FOLLOW_UP, step = assertNotNull(asked.nextStep))
        val (other, winner) = asked.tableState.players.map { it.id }
        fun accepts(playerId: Uuid, option: String) = HongKongFlowerRuleDecisionResolver.accepts(asked.tableState, decision, playerId, RuleDecisionSubmission.Choice(option), module)

        assertEquals(RuleDecisionSubmission.Choice(HongKongFlowerRuleDecisionIds.PASS_FLOWER_WIN), HongKongFlowerRuleDecisionResolver.fallbackSubmission(asked.tableState, decision, winner, module))
        assertTrue(accepts(winner, PublicGameActionIds.TSUMO))
        assertFalse(accepts(winner, "mahjongcraft:hongkong/unknown"))
        assertFalse(accepts(other, PublicGameActionIds.TSUMO))
    }

    /** 大花糊的計番結果。 */
    private fun bigFlowerWin(asked: RuleDecisionResolution) = HongKongFlowerWin.resolve(asked.tableState, asked.tableState.currentPlayer.id, isOpening = false).handValue

    /** 立牌加上花牌。 */
    private fun holding(standing: String, held: List<IdentifiedTile>): Hand = hand(standing).let { it.copy(tiles = it.tiles + held) }

    /** 南家已亮出若干花牌，又摸到一張花並亮出後的桌況。 */
    private fun drawn(revealed: Int, wall: List<IdentifiedTile> = tiles("99998888s")): TableState {
        val south = player(Wind.SOUTH, hand("123456789m1234p", drawn = flowers[revealed]), flowers = flowers.take(revealed), actions = listOf(GameAction.Draw))
        val state = table(south, wall = wall, current = Wind.SOUTH)
        return assertNotNull(module.applyTileSetAsideAction(state, south.id, HONG_KONG_REVEAL_FLOWER_ACTION))
    }

    /** 開始流程並處理第一個步驟。 */
    private fun begin(state: TableState, timing: RuleDecisionTiming): RuleDecisionResolution {
        val step = assertNotNull(HongKongFlowerRuleDecisionResolver.begin(timing, state, module))
        return HongKongFlowerRuleDecisionResolver.resolve(state, PendingRuleDecision(id = Uuid.random(), timing = timing, step = step), module)
    }

    /** 被詢問的玩家送出一個選項。 */
    private fun answer(asked: RuleDecisionResolution, option: String, timing: RuleDecisionTiming): RuleDecisionResolution {
        val step = assertNotNull(asked.nextStep)
        val decision = PendingRuleDecision(
            id = Uuid.random(),
            timing = timing,
            step = step,
            submissionsByPlayerId = step.inputSpecsByPlayerId.keys.associateWith { RuleDecisionSubmission.Choice(option) },
        )
        return HongKongFlowerRuleDecisionResolver.resolve(asked.tableState, decision, module)
    }
}
