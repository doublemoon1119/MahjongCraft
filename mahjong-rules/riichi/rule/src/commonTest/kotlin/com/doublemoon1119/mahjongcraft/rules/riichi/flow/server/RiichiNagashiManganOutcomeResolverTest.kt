package com.doublemoon1119.mahjongcraft.rules.riichi.flow.server

import com.doublemoon1119.mahjongcraft.flow.common.game.model.RoundOutcomePresentationClassification
import com.doublemoon1119.mahjongcraft.flow.server.api.extension.v0.RuleContractViolationException
import com.doublemoon1119.mahjongcraft.logic.base.Tile
import com.doublemoon1119.mahjongcraft.logic.base.Wind
import com.doublemoon1119.mahjongcraft.logic.table.RoundTransitionDirective
import com.doublemoon1119.mahjongcraft.rules.riichi.flow.RiichiRoundOutcomeIds
import com.doublemoon1119.mahjongcraft.rules.riichi.logic.RiichiRuleModule
import com.doublemoon1119.mahjongcraft.rules.riichi.logic.component.RIICHI_STICK_POINTS
import com.doublemoon1119.mahjongcraft.rules.riichi.logic.component.RiichiDiscardPile
import com.doublemoon1119.mahjongcraft.rules.riichi.logic.component.riichiPotPoints
import com.doublemoon1119.mahjongcraft.rules.riichi.logic.config.RiichiRuleConfig
import com.doublemoon1119.mahjongcraft.rules.riichi.testing.FakeRiichiTableStateFactory
import com.doublemoon1119.mahjongcraft.rules.riichi.testing.riichiTableComponents
import com.doublemoon1119.mahjongcraft.testing.logic.base.FakeIdentifiedTileFactory
import com.doublemoon1119.mahjongcraft.testing.logic.table.FakeMahjongPlayerFactory
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFailsWith
import kotlin.test.assertNull

/** [RiichiNagashiManganOutcomeResolver] 的付款、供託與連莊決策測試。 */
class RiichiNagashiManganOutcomeResolverTest {
    /** 日麻規則模組。 */
    private val module = RiichiRuleModule("mahjongcraft:riichi", RiichiRuleConfig())

    /** 驗證莊家成立時收下供託、走 win-equivalent 並明確連莊。 */
    @Test
    fun `dealer achiever collects stick pot and repeats`() {
        val dealer = FakeMahjongPlayerFactory.create(
            initialSeat = Wind.EAST,
            discardPile = allYaochuuDiscardPile(),
        ).copy(score = 25000)
        val others = listOf(Wind.SOUTH, Wind.WEST, Wind.NORTH).map { wind ->
            FakeMahjongPlayerFactory.create(initialSeat = wind).copy(score = 25000)
        }
        val table = FakeRiichiTableStateFactory.create(
            players = listOf(dealer) + others,
            config = module.config,
            components = riichiTableComponents(potPoints = 2000),
        )

        val outcome = RiichiNagashiManganOutcomeResolver().resolve(table, module)!!

        assertEquals(RiichiRoundOutcomeIds.NAGASHI_MANGAN, outcome.id)
        assertEquals(RoundOutcomePresentationClassification.WIN_EQUIVALENT, outcome.presentationClassification)
        assertEquals(RoundTransitionDirective.RepeatDealer, outcome.transitionDirective)
        assertEquals(setOf(dealer.id), outcome.stickPotCollectorPlayerIds)
        assertEquals(14000, outcome.scoreDeltas.getValue(dealer.id))
        others.forEach { assertEquals(-4000, outcome.scoreDeltas.getValue(it.id)) }
        assertEquals(0, (outcome.settledTableState.riichiPotPoints() / RIICHI_STICK_POINTS))
    }

    /** 驗證流局滿貫比照自摸收取本場：其他每家各付 本場數 × 100，歸成立者所有。 */
    @Test
    fun `achiever collects combo bonus like a tsumo`() {
        val dealer = FakeMahjongPlayerFactory.create(initialSeat = Wind.EAST).copy(score = 25000)
        val achiever = FakeMahjongPlayerFactory.create(
            initialSeat = Wind.SOUTH,
            discardPile = allYaochuuDiscardPile(),
        ).copy(score = 25000)
        val others = listOf(Wind.WEST, Wind.NORTH).map { wind ->
            FakeMahjongPlayerFactory.create(initialSeat = wind).copy(score = 25000)
        }
        val table = FakeRiichiTableStateFactory.create(
            players = listOf(dealer, achiever) + others,
            config = module.config,
            comboCount = 3,
            components = riichiTableComponents(potPoints = 0),
        )

        val outcome = RiichiNagashiManganOutcomeResolver().resolve(table, module)!!

        assertEquals(RoundTransitionDirective.PassToNextSeat, outcome.transitionDirective)
        assertEquals(8000 + 900, outcome.scoreDeltas.getValue(achiever.id))
        assertEquals(-4000 - 300, outcome.scoreDeltas.getValue(dealer.id))
        others.forEach { assertEquals(-2000 - 300, outcome.scoreDeltas.getValue(it.id)) }
        assertEquals(25000 + 8900, outcome.settledTableState.players.first { it.id == achiever.id }.score)
    }

    /** 驗證流局滿貫讓莊家的分數超出整數範圍時以規則錯誤中止，不把繞回的分數寫進桌況。 */
    @Test
    fun `a payment that overflows the score is a rule contract violation`() {
        val dealer = FakeMahjongPlayerFactory.create(
            initialSeat = Wind.EAST,
            discardPile = allYaochuuDiscardPile(),
        ).copy(score = Int.MAX_VALUE - 5_000)
        val others = listOf(Wind.SOUTH, Wind.WEST, Wind.NORTH).map { wind ->
            FakeMahjongPlayerFactory.create(initialSeat = wind).copy(score = 0)
        }
        val table = FakeRiichiTableStateFactory.create(
            players = listOf(dealer) + others,
            config = module.config,
            // 莊家再收滿貫 12,000 點後超出整數範圍。
            components = riichiTableComponents(potPoints = 0),
        )

        assertFailsWith<RuleContractViolationException> { RiichiNagashiManganOutcomeResolver().resolve(table, module) }
    }

    /** 驗證牌河曾被鳴走時不成立。 */
    @Test
    fun `taken discard prevents outcome`() {
        val player = FakeMahjongPlayerFactory.create(discardPile = allYaochuuDiscardPile().takeLast())
        val table = FakeRiichiTableStateFactory.create(players = listOf(player), config = module.config)

        assertNull(RiichiNagashiManganOutcomeResolver().resolve(table, module))
    }

    /**
     * 建立全部由么九牌構成、且未被鳴走的牌河。
     *
     * @return 依序打出東風、一萬及九筒的牌河。
     */
    private fun allYaochuuDiscardPile(): RiichiDiscardPile = RiichiDiscardPile()
        .discardTile(FakeIdentifiedTileFactory.create(Tile.Honor.East))
        .discardTile(FakeIdentifiedTileFactory.create(Tile.Numeric(Tile.Suit.Character, 1)))
        .discardTile(FakeIdentifiedTileFactory.create(Tile.Numeric(Tile.Suit.Dot, 9)))
}
