package com.doublemoon1119.mahjongcraft.rules.sichuan.flow.server

import com.doublemoon1119.mahjongcraft.flow.api.extension.v0.TableStepEvent
import com.doublemoon1119.mahjongcraft.flow.common.game.model.PendingRuleDecision
import com.doublemoon1119.mahjongcraft.flow.common.game.model.RuleDecisionInputSpec
import com.doublemoon1119.mahjongcraft.flow.common.game.model.RuleDecisionStep
import com.doublemoon1119.mahjongcraft.flow.common.game.model.RuleDecisionSubmission
import com.doublemoon1119.mahjongcraft.flow.common.game.model.RuleDecisionTiming
import com.doublemoon1119.mahjongcraft.logic.base.DiceRollResult
import com.doublemoon1119.mahjongcraft.logic.base.Hand
import com.doublemoon1119.mahjongcraft.logic.base.IdentifiedTile
import com.doublemoon1119.mahjongcraft.logic.base.OpeningDiceRoll
import com.doublemoon1119.mahjongcraft.logic.base.Tile
import com.doublemoon1119.mahjongcraft.logic.base.Wind
import com.doublemoon1119.mahjongcraft.logic.table.MahjongPlayer
import com.doublemoon1119.mahjongcraft.logic.table.TableState
import com.doublemoon1119.mahjongcraft.logic.table.TurnPhase
import com.doublemoon1119.mahjongcraft.rules.sichuan.logic.SichuanRuleModule
import com.doublemoon1119.mahjongcraft.rules.sichuan.logic.component.SichuanDiscardPile
import com.doublemoon1119.mahjongcraft.rules.sichuan.logic.component.SichuanPlayerComponents
import com.doublemoon1119.mahjongcraft.rules.sichuan.logic.config.SichuanExchangeDirection
import com.doublemoon1119.mahjongcraft.rules.sichuan.logic.config.SichuanPlayerTileAreaIds
import com.doublemoon1119.mahjongcraft.rules.sichuan.logic.config.SichuanPublicIndicatorIds
import com.doublemoon1119.mahjongcraft.rules.sichuan.logic.config.SichuanRuleConfig
import com.doublemoon1119.mahjongcraft.rules.sichuan.logic.config.SichuanRuleModuleIds
import com.doublemoon1119.mahjongcraft.testing.logic.base.FakeIdentifiedTileFactory
import com.doublemoon1119.mahjongcraft.testing.logic.table.FakeMahjongPlayerFactory
import com.doublemoon1119.mahjongcraft.testing.logic.table.FakeTableStateFactory
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertNull
import kotlin.test.assertTrue
import kotlin.uuid.Uuid

/** 四川麻將開局的換三張、棄三張與定缺。 */
class SichuanRuleDecisionResolverTest {
    private val resolver = SichuanRuleDecisionResolver

    /** 開啟換三張時從換三張開始，沒有開啟時從定缺開始；兩者都沒有開啟時沒有選擇。 */
    @Test
    fun `the first step follows the exchange and void suit settings`() {
        val state = table()

        assertEquals(SichuanRuleDecisionResolver.EXCHANGE_STEP, begin(SichuanRuleConfig(), state)?.stepId)
        assertEquals(SichuanRuleDecisionResolver.VOID_SUIT_STEP, begin(SichuanRuleConfig(exchangeThree = false), state)?.stepId)
        assertNull(begin(SichuanRuleConfig(exchangeThree = false, voidSuit = false), state))
        assertNull(resolver.ruleDecisionConfig(SichuanRuleConfig(exchangeThree = false, voidSuit = false)))
    }

    /** 只接受三張同花色的牌。 */
    @Test
    fun `exchange accepts exactly three tiles of one suit`() {
        val state = table()
        val decision = decision(state, SichuanRuleConfig(), emptyMap())
        val player = state.players[0]
        val bamboo = player.hand.standingTiles.filter { suit(it) == Tile.Suit.Bamboo }.map { it.id }
        val dots = player.hand.standingTiles.filter { suit(it) == Tile.Suit.Dot }.map { it.id }
        val module = module(SichuanRuleConfig())

        assertTrue(resolver.accepts(state, decision, player.id, RuleDecisionSubmission.Tiles(bamboo.toSet()), module))
        assertFalse(resolver.accepts(state, decision, player.id, RuleDecisionSubmission.Tiles((bamboo.take(2) + dots.first()).toSet()), module))
        assertFalse(resolver.accepts(state, decision, player.id, RuleDecisionSubmission.Tiles(dots.take(2).toSet()), module))
    }

    /** 換三張以花色分組，讓玩家一次只能選同一花色的牌。 */
    @Test
    fun `exchange tile choices are grouped by suit`() {
        val state = table()
        val step = checkNotNull(begin(SichuanRuleConfig(), state))
        val player = state.players[0]
        val spec = step.inputSpecsByPlayerId.getValue(player.id) as RuleDecisionInputSpec.TileSelection

        assertEquals(player.hand.standingTiles.associate { it.id to suit(it).name }, spec.groupByTileId)
    }

    /** 換給下家時，每位玩家拿到上家選出的三張，接著定缺。 */
    @Test
    fun `exchange to the next player then choose void suits`() {
        val config = SichuanRuleConfig(exchangeDirection = SichuanExchangeDirection.NEXT_PLAYER)
        val state = table()
        val selected = state.players.associate { player -> player.id to bambooOf(state, player.id) }

        val resolution = resolver.resolve(state, decision(state, config, selected.mapValues { RuleDecisionSubmission.Tiles(it.value) }), module(config))

        val receiver = resolution.tableState.players[1]
        assertTrue(receiver.hand.standingTiles.map { it.id }.containsAll(selected.getValue(state.players[0].id)))
        assertTrue(receiver.hand.standingTiles.none { it.id in selected.getValue(receiver.id) })
        assertEquals(13, receiver.hand.standingTiles.size)
        assertEquals(SichuanRuleDecisionResolver.VOID_SUIT_STEP, resolution.nextStep?.stepId)
    }

    /** 換牌途中先把牌放到自己面前，再移到收牌玩家面前，最後收進手牌最右邊，之後才一起理牌；換牌後面前不留牌。 */
    @Test
    fun `exchange lays the tiles down, passes them and takes them into the hand before sorting`() {
        val config = SichuanRuleConfig(exchangeDirection = SichuanExchangeDirection.NEXT_PLAYER)
        val state = table()
        val selected = state.players.associate { player -> player.id to bambooOf(state, player.id) }

        val resolution = resolver.resolve(state, decision(state, config, selected.mapValues { RuleDecisionSubmission.Tiles(it.value) }), module(config))

        val (laid, passed, received, sorted) = resolution.steps
        state.players.forEachIndexed { index, player ->
            val laidPlayer = laid.tableState.players[index]
            assertEquals(selected.getValue(player.id).toList(), exchangeArea(laidPlayer))
            assertEquals(10, laidPlayer.hand.standingTiles.size)
            assertTrue(laidPlayer.hand.standingTiles.none { it.id in selected.getValue(player.id) })
            val giver = state.players[(index + state.players.size - 1) % state.players.size]
            assertEquals(selected.getValue(giver.id).toList(), exchangeArea(passed.tableState.players[index]))
            val receivedPlayer = received.tableState.players[index]
            assertEquals(selected.getValue(giver.id).toList(), receivedPlayer.hand.standingTiles.takeLast(3).map { it.id })
            assertTrue(receivedPlayer.tileAreas.allTiles.isEmpty())
        }
        assertEquals(4, resolution.steps.size)
        assertEquals(emptyList(), laid.events)
        assertEquals(emptyList(), passed.events)
        assertEquals(emptyList(), received.events, "The received tiles wait at the right end before anyone sorts.")
        assertEquals(received.tableState, sorted.tableState)
        assertEquals(listOf(TableStepEvent.HandsSorted(state.players.mapTo(mutableSetOf()) { it.id })), sorted.events)
        assertTrue(resolution.tableState.players.all { it.tileAreas.allTiles.isEmpty() })
    }

    /** 選好三張就背面朝上放到自己面前，依手牌中的順序排列，其他玩家不受影響；全部選完後從放好的桌況接著傳牌。 */
    @Test
    fun `an exchange submission lays the tiles down at once`() {
        val config = SichuanRuleConfig(exchangeDirection = SichuanExchangeDirection.NEXT_PLAYER)
        val state = table()
        val selected = state.players.associate { player -> player.id to bambooOf(state, player.id) }
        val first = state.players[0]
        // 依相反順序提交，放到面前時仍依手牌中的順序排列。
        val reversed = RuleDecisionSubmission.Tiles(selected.getValue(first.id).reversed().toSet())

        val laid = checkNotNull(resolver.applySubmission(state, decision(state, config, mapOf(first.id to reversed)), first.id, reversed, module(config)))

        assertEquals(selected.getValue(first.id).toList(), exchangeArea(laid.players[0]))
        assertEquals(10, laid.players[0].hand.standingTiles.size)
        assertEquals(state.players.drop(1), laid.players.drop(1))
        val allLaid = state.players.fold(state) { table, player ->
            val submission = RuleDecisionSubmission.Tiles(selected.getValue(player.id))
            checkNotNull(resolver.applySubmission(table, decision(table, config, emptyMap()), player.id, submission, module(config)))
        }
        val resolution = resolver.resolve(allLaid, decision(state, config, selected.mapValues { RuleDecisionSubmission.Tiles(it.value) }), module(config))
        assertEquals(3, resolution.steps.size, "The tiles already lie in front of their owners, so the exchange starts by passing them.")
        assertEquals(selected.getValue(state.players[3].id).toList(), exchangeArea(resolution.steps.first().tableState.players[0]))
        val void = RuleDecisionSubmission.Choice(SichuanPublicIndicatorIds.voidSuitOption(Tile.Suit.Dot))
        assertNull(resolver.applySubmission(state, decision(state, config, emptyMap(), SichuanRuleDecisionResolver.VOID_SUIT_STEP), first.id, void, module(config)))
    }

    /** 莊家還留著摸到的牌時，換牌把它併入立牌，不會同時留在摸牌位。 */
    @Test
    fun `exchange merges the dealer's drawn tile into the standing tiles`() {
        val config = SichuanRuleConfig(exchangeDirection = SichuanExchangeDirection.NEXT_PLAYER)
        val drawn = tile(Tile.Suit.Character, 7)
        val state = table().let { table ->
            val dealer = table.players[0]
            table.copy(
                players = listOf(dealer.copy(hand = dealer.hand.copy(lastDrawn = drawn))) + table.players.drop(1),
                currentPlayerIndex = 0,
                turnPhase = TurnPhase.AwaitingAction,
            )
        }
        val selected = state.players.associate { player -> player.id to bambooOf(state, player.id) }

        val resolution = resolver.resolve(state, decision(state, config, selected.mapValues { RuleDecisionSubmission.Tiles(it.value) }), module(config))

        val dealerAfter = resolution.tableState.players[0]
        assertNull(dealerAfter.hand.lastDrawn)
        assertEquals(14, dealerAfter.hand.standingTiles.size)
        assertEquals(1, dealerAfter.hand.standingTiles.count { it.id == drawn.id })
        resolution.steps.forEach { step -> assertNull(step.tableState.players[0].hand.lastDrawn) }
    }

    /** 隨機方向依開局骰子點數除以 3 的餘數：點數 7 換給對家。 */
    @Test
    fun `random direction follows the opening dice`() {
        val config = SichuanRuleConfig()
        val state = table().let { it.copy(openingDiceRolls = listOf(OpeningDiceRoll(0, it.players[0].id, DiceRollResult.of(listOf(3, 4))))) }
        val selected = state.players.associate { player -> player.id to bambooOf(state, player.id) }

        val resolution = resolver.resolve(state, decision(state, config, selected.mapValues { RuleDecisionSubmission.Tiles(it.value) }), module(config))

        assertTrue(resolution.tableState.players[2].hand.standingTiles.map { it.id }.containsAll(selected.getValue(state.players[0].id)))
    }

    /** 定缺後記下每位玩家的花色，選擇結束。 */
    @Test
    fun `void suit choices are recorded`() {
        val config = SichuanRuleConfig(exchangeThree = false)
        val state = table()
        val choices = state.players.associate { it.id to RuleDecisionSubmission.Choice(SichuanPublicIndicatorIds.voidSuitOption(Tile.Suit.Dot)) }

        val resolution = resolver.resolve(state, decision(state, config, choices, SichuanRuleDecisionResolver.VOID_SUIT_STEP), module(config))

        assertTrue(resolution.tableState.players.all { it.components[SichuanPlayerComponents.VOID_SUIT] == Tile.Suit.Dot })
        assertNull(resolution.nextStep)
    }

    /** 預設選擇：換牌選張數最少但至少三張的花色，定缺選張數最少的花色。 */
    @Test
    fun `fallback picks the shortest suit`() {
        val config = SichuanRuleConfig()
        val state = table()
        val player = state.players[0]
        val exchange = resolver.fallbackSubmission(state, decision(state, config, emptyMap()), player.id, module(config))
        val void = resolver.fallbackSubmission(state, decision(state, config, emptyMap(), SichuanRuleDecisionResolver.VOID_SUIT_STEP), player.id, module(config))

        assertEquals(RuleDecisionSubmission.Tiles(bambooOf(state, player.id)), exchange)
        assertEquals(RuleDecisionSubmission.Choice(SichuanPublicIndicatorIds.voidSuitOption(Tile.Suit.Bamboo)), void)
    }

    /**
     * 每位玩家 3 張條子、4 張筒子與 6 張萬子的桌況。
     *
     * @return 桌況。
     */
    private fun table(): TableState = FakeTableStateFactory.create(
        players = Wind.entries.map { wind ->
            val tiles = (1..3).map { tile(Tile.Suit.Bamboo, it) } + (1..4).map { tile(Tile.Suit.Dot, it) } + (1..6).map { tile(Tile.Suit.Character, it) }
            FakeMahjongPlayerFactory.create(wind, hand = Hand(tiles = tiles), discardPile = SichuanDiscardPile())
        },
        config = SichuanRuleConfig(),
    )

    /**
     * 建立選擇視窗。
     *
     * @param state 桌況。
     * @param config 規則設定。
     * @param submissions 已提交的選擇。
     * @param stepId 步驟。
     * @return 選擇視窗。
     */
    private fun decision(
        state: TableState,
        config: SichuanRuleConfig,
        submissions: Map<Uuid, RuleDecisionSubmission>,
        stepId: String = SichuanRuleDecisionResolver.EXCHANGE_STEP,
    ): PendingRuleDecision {
        val step = requireNotNull(begin(config.copy(exchangeThree = stepId == SichuanRuleDecisionResolver.EXCHANGE_STEP, voidSuit = true), state))
        return PendingRuleDecision(id = Uuid.random(), timing = RuleDecisionTiming.ROUND_START, step = step, submissionsByPlayerId = submissions)
    }

    /** 以指定設定開始開局選擇。 */
    private fun begin(config: SichuanRuleConfig, state: TableState): RuleDecisionStep? = resolver.begin(RuleDecisionTiming.ROUND_START, state, module(config))

    /** 取得玩家面前換三張途中的牌。 */
    private fun exchangeArea(player: MahjongPlayer): List<Uuid> = player.tileAreas[SichuanPlayerTileAreaIds.EXCHANGE]?.tiles.orEmpty().map { it.id }

    /** 建立規則模組。 */
    private fun module(config: SichuanRuleConfig): SichuanRuleModule = SichuanRuleModule(SichuanRuleModuleIds.SICHUAN, config)

    /** 取得玩家手上條子的識別碼。 */
    private fun bambooOf(state: TableState, playerId: Uuid): Set<Uuid> = state.players.first { it.id == playerId }.hand.standingTiles
        .filter { suit(it) == Tile.Suit.Bamboo }
        .mapTo(linkedSetOf()) { it.id }

    /** 取得花色。 */
    private fun suit(tile: IdentifiedTile): Tile.Suit = (tile.tile as Tile.Numeric).suit

    /** 建立數牌。 */
    private fun tile(suit: Tile.Suit, value: Int): IdentifiedTile = FakeIdentifiedTileFactory.create(Tile.Numeric(suit, value))
}
