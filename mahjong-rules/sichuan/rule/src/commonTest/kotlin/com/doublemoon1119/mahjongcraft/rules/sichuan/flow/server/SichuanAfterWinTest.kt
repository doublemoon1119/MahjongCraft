package com.doublemoon1119.mahjongcraft.rules.sichuan.flow.server

import com.doublemoon1119.mahjongcraft.flow.common.game.model.ContinuingWinSettlementDetail
import com.doublemoon1119.mahjongcraft.flow.common.game.model.PendingRuleDecision
import com.doublemoon1119.mahjongcraft.flow.common.game.model.RuleDecisionTiming
import com.doublemoon1119.mahjongcraft.flow.common.game.model.WinRoundContinuationContext
import com.doublemoon1119.mahjongcraft.flow.common.game.model.WinRoundDirective
import com.doublemoon1119.mahjongcraft.logic.base.GameAction
import com.doublemoon1119.mahjongcraft.logic.base.Hand
import com.doublemoon1119.mahjongcraft.logic.base.IdentifiedTile
import com.doublemoon1119.mahjongcraft.logic.base.Tile
import com.doublemoon1119.mahjongcraft.logic.base.Wind
import com.doublemoon1119.mahjongcraft.logic.table.MahjongPlayer
import com.doublemoon1119.mahjongcraft.logic.table.RoundCompletionClassification
import com.doublemoon1119.mahjongcraft.logic.table.RoundTransitionContext
import com.doublemoon1119.mahjongcraft.logic.table.RoundTransitionDirective
import com.doublemoon1119.mahjongcraft.logic.table.TableState
import com.doublemoon1119.mahjongcraft.logic.table.WinnerHand
import com.doublemoon1119.mahjongcraft.logic.table.WinnerHandAudience
import com.doublemoon1119.mahjongcraft.logic.table.WinnerHandPose
import com.doublemoon1119.mahjongcraft.rules.sichuan.logic.SichuanRuleModule
import com.doublemoon1119.mahjongcraft.rules.sichuan.logic.component.SichuanDiscardPile
import com.doublemoon1119.mahjongcraft.rules.sichuan.logic.component.SichuanTableComponents
import com.doublemoon1119.mahjongcraft.rules.sichuan.logic.config.SichuanAfterWin
import com.doublemoon1119.mahjongcraft.rules.sichuan.logic.config.SichuanExhaustiveDrawReason
import com.doublemoon1119.mahjongcraft.rules.sichuan.logic.config.SichuanPlayerTileAreaIds
import com.doublemoon1119.mahjongcraft.rules.sichuan.logic.config.SichuanRuleConfig
import com.doublemoon1119.mahjongcraft.rules.sichuan.logic.config.SichuanRuleModuleIds
import com.doublemoon1119.mahjongcraft.testing.logic.base.FakeIdentifiedTileFactory
import com.doublemoon1119.mahjongcraft.testing.logic.table.FakeMahjongPlayerFactory
import com.doublemoon1119.mahjongcraft.testing.logic.table.FakeTableStateFactory
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNull
import kotlin.uuid.Uuid

/** 四川麻將和牌後本局是否繼續、下一局莊家與和牌張的牌區。 */
class SichuanAfterWinTest {
    /** 血戰到底：和牌者離開，由和牌者的下一位繼續。 */
    @Test
    fun `blood battle finishes the winner and continues after them`() {
        val state = table()
        val winner = state.players[1].id

        val directive = resolve(SichuanAfterWin.BLOOD_BATTLE, state, winners = setOf(winner), discarderId = state.players[0].id)

        assertEquals(WinRoundDirective.ContinueRound(setOf(winner), state.players[2].id, ContinuingWinSettlementDetail.DETAILS_AT_ROUND_END, revealsWinnerHands = true, winnerHand = WinnerHand(WinnerHandPose.CONCEALED, WinnerHandAudience.EVERYONE)), directive)
    }

    /** 血戰到底自摸：自摸的和牌者是目前玩家，離開後由他的下一位繼續。 */
    @Test
    fun `blood battle self draw by the current player continues after them`() {
        val state = table().copy(currentPlayerIndex = 2)
        val winner = state.players[2].id

        val directive = resolve(SichuanAfterWin.BLOOD_BATTLE, state, winners = setOf(winner), discarderId = null)

        assertEquals(WinRoundDirective.ContinueRound(setOf(winner), state.players[3].id, ContinuingWinSettlementDetail.DETAILS_AT_ROUND_END), directive)
    }

    /** 血戰到底只剩一人時本局結束。 */
    @Test
    fun `blood battle ends when one player is left`() {
        val base = table()
        val state = base.copy(finishedPlayerIds = setOf(base.players[3].id))

        val directive = resolve(SichuanAfterWin.BLOOD_BATTLE, state, winners = setOf(state.players[1].id, state.players[2].id), discarderId = state.players[0].id)

        assertEquals(WinRoundDirective.EndRound, directive)
    }

    /** 一炮多響時由依點炮者順序最後一位和牌者的下一位繼續；血流成河的和牌者留在牌局中，不倒牌，手牌只給自己看，結算只列分數變化。 */
    @Test
    fun `blood flow keeps the winners and continues after the last one`() {
        val state = table()
        val winners = setOf(state.players[1].id, state.players[2].id)

        val directive = resolve(SichuanAfterWin.BLOOD_FLOW, state, winners = winners, discarderId = state.players[0].id)

        assertEquals(
            expected = WinRoundDirective.ContinueRound(
                newlyFinishedPlayerIds = emptySet(),
                nextPlayerId = state.players[3].id,
                settlementDetail = ContinuingWinSettlementDetail.DETAILS_AT_ROUND_END,
                revealsWinnerHands = false,
                winnerHand = WinnerHand(WinnerHandPose.STANDING, WinnerHandAudience.OWNER),
            ),
            actual = directive,
        )
    }

    /** 本局繼續時，和下的牌放在四川麻將自己的和牌張牌區。 */
    @Test
    fun `won tiles go to the sichuan won tile area`() {
        assertEquals(SichuanPlayerTileAreaIds.WON_TILES, SichuanWinContinuationResolver.wonTileAreaId)
    }

    /** 設定為一人和牌即結束時本局結束。 */
    @Test
    fun `round ends at the first win when chosen`() {
        val state = table()

        assertEquals(WinRoundDirective.EndRound, resolve(SichuanAfterWin.ROUND_ENDS, state, winners = setOf(state.players[1].id), discarderId = null))
    }

    /** 自摸後記下和牌者為下一局莊家。0.4.0 的存檔停在這一步時，還在摸牌位的和牌張移到面前。再套用一次不會改變。 */
    @Test
    fun `the self drawn winner deals next and a tile left in the drawn slot is set aside`() {
        val won = tile(Tile.Suit.Dot, 5)
        val base = table()
        val winner = base.players[2].let { it.copy(hand = it.hand.copy(lastDrawn = won)).recordAction(GameAction.Tsumo) }
        val state = base.copy(players = base.players.map { if (it.id == winner.id) winner else it })

        val after = afterWin(state)

        val updated = after.players.first { it.id == winner.id }
        assertNull(updated.hand.lastDrawn)
        assertEquals(listOf(won), updated.tileAreas[SichuanPlayerTileAreaIds.WON_TILES]?.tiles)
        assertEquals(winner.id, after.components[SichuanTableComponents.NEXT_DEALER])
        assertEquals(after, afterWin(after))
    }

    /** 第一次和牌是一炮多響時由點炮者坐莊；再套用一次不會改變。 */
    @Test
    fun `multiple wins on one discard make the discarder deal next`() {
        val discarded = tile(Tile.Suit.Dot, 5)
        val base = table()
        val discarder = base.players[0].let { it.copy(discardPile = it.discardPile.discardTile(discarded)) }
        val players = listOf(discarder) + base.players.drop(1).take(2).map { it.recordAction(GameAction.Ron(discarded.id)) } + base.players[3]
        val state = base.copy(players = players, discardOrder = listOf(discarded.id))

        val after = afterWin(state)

        assertEquals(discarder.id, after.components[SichuanTableComponents.NEXT_DEALER])
        assertEquals(after, afterWin(after))
    }

    /** 記下的莊家換莊，包含和牌後才摸完牌牆；沒有人和牌就流局時連莊；一人和牌即結束時由和牌者坐莊。 */
    @Test
    fun `round transition follows the recorded dealer`() {
        val module = SichuanRuleModule(SichuanRuleModuleIds.SICHUAN, SichuanRuleConfig())
        val state = table()
        val recorded = state.copy(components = state.components.with(SichuanTableComponents.NEXT_DEALER, state.players[2].id))

        assertEquals(RoundTransitionDirective.PassTo(state.players[2].id), module.resolveRoundTransition(transition(recorded, RoundCompletionClassification.WIN, setOf(state.players[3].id))))
        assertEquals(RoundTransitionDirective.PassTo(state.players[1].id), module.resolveRoundTransition(transition(state, RoundCompletionClassification.WIN, setOf(state.players[1].id))))
        assertEquals(RoundTransitionDirective.RepeatDealer, module.resolveRoundTransition(transition(state, RoundCompletionClassification.EXHAUSTIVE_DRAW, emptySet())))
        val afterWins = transition(recorded, RoundCompletionClassification.WALL_EXHAUSTED_AFTER_WINS, emptySet())
        assertEquals(RoundTransitionDirective.PassTo(state.players[2].id), module.resolveRoundTransition(afterWins))
    }

    /**
     * 以指定的和牌後玩法判斷本局是否繼續。
     *
     * @param afterWin 和牌後玩法。
     * @param state 結算後的桌況。
     * @param winners 這次和牌的玩家。
     * @param discarderId 點炮者。自摸為 null。
     * @return 判斷結果。
     */
    private fun resolve(afterWin: SichuanAfterWin, state: TableState, winners: Set<Uuid>, discarderId: Uuid?): WinRoundDirective? = SichuanWinContinuationResolver.resolve(
        context = WinRoundContinuationContext(
            previousTableState = state,
            settledTableState = state,
            winnerPlayerIds = winners,
            ronDiscarderId = discarderId,
            winningTileId = Uuid.random(),
        ),
        ruleModule = SichuanRuleModule(SichuanRuleModuleIds.SICHUAN, SichuanRuleConfig(afterWin = afterWin)),
    )

    /**
     * 經由規則選擇套用和牌後的自動步驟。
     *
     * @param state 和牌後繼續的桌況。
     * @return 套用後的桌況。
     */
    private fun afterWin(state: TableState): TableState {
        val module = SichuanRuleModule(SichuanRuleModuleIds.SICHUAN, SichuanRuleConfig(afterWin = SichuanAfterWin.BLOOD_FLOW))
        val step = requireNotNull(SichuanRuleDecisionResolver.begin(RuleDecisionTiming.WIN_CONTINUES, state, module))
        val decision = PendingRuleDecision(id = Uuid.random(), timing = RuleDecisionTiming.WIN_CONTINUES, step = step)
        return SichuanRuleDecisionResolver.resolve(state, decision, module).tableState
    }

    /** 建立結束本局的情境。 */
    private fun transition(state: TableState, classification: RoundCompletionClassification, beneficiaries: Set<Uuid>): RoundTransitionContext = RoundTransitionContext(
        tableState = state,
        outcomeId = "mahjongcraft:test_outcome",
        classification = classification,
        beneficiaryPlayerIds = beneficiaries,
        responsiblePlayerIds = emptySet(),
        exhaustiveDrawReason = if (classification == RoundCompletionClassification.WIN) null else SichuanExhaustiveDrawReason.Normal,
    )

    /** 建立四人桌況。 */
    private fun table(): TableState = FakeTableStateFactory.create(players = Wind.entries.map(::player), config = SichuanRuleConfig())

    /** 建立空手牌玩家。 */
    private fun player(wind: Wind): MahjongPlayer = FakeMahjongPlayerFactory.create(wind, hand = Hand(), discardPile = SichuanDiscardPile())

    /** 建立數牌。 */
    private fun tile(suit: Tile.Suit, value: Int): IdentifiedTile = FakeIdentifiedTileFactory.create(Tile.Numeric(suit, value))
}
