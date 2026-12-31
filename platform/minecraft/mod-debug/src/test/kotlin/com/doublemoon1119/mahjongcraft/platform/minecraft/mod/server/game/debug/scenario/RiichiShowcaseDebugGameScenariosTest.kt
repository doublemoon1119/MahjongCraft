package com.doublemoon1119.mahjongcraft.platform.minecraft.mod.server.game.debug.scenario

import com.doublemoon1119.mahjongcraft.logic.base.GameAction
import com.doublemoon1119.mahjongcraft.logic.base.Tile
import com.doublemoon1119.mahjongcraft.logic.judgment.ShantenResult
import com.doublemoon1119.mahjongcraft.logic.table.MahjongPlayer
import com.doublemoon1119.mahjongcraft.logic.table.TableState
import com.doublemoon1119.mahjongcraft.rules.riichi.logic.config.RiichiRuleConfig
import com.doublemoon1119.mahjongcraft.rules.riichi.logic.declaration.RiichiShantenCalculator
import com.doublemoon1119.mahjongcraft.rules.riichi.logic.declaration.riichiDeclaration
import com.doublemoon1119.mahjongcraft.rules.riichi.logic.tile.RiichiTileComponents
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertNotNull
import kotlin.test.assertNull
import kotlin.test.assertTrue

/** 驗證宣傳截圖情境的桌面像打到中盤，而且和牌情境可以自摸。 */
class RiichiShowcaseDebugGameScenariosTest {
    /** 提供宣傳截圖情境的登錄表。 */
    private val registry = DebugGameScenarioRegistry()

    /** 檢查情境結果是否符合對局約束。 */
    private val scenarioValidator = DebugGameScenarioValidator(scenarioModuleRegistry)

    /** 每個情境都登記在 registry 中，且在各種赤寶牌張數下都通過權威驗證。 */
    @Test
    fun `showcase scenarios are registered and valid`() {
        listOf(MIDGAME_ID, TSUMO_ID, REPEAT_TSUMO_ID, SPECTATE_ID).forEach { id ->
            RED_DORA_COUNTS.forEach { redDoraCount ->
                val context = createRiichiScenarioContext(config = RiichiRuleConfig(redDoraCount = redDoraCount))
                val result = assertNotNull(registry.get(id), id).build(context)

                scenarioValidator.validate(context, result.asNewMatch())
                assertEquals(context.invokingPlayerId, result.game.tableState.currentPlayer.id, id)
            }
        }
    }

    /** 每家牌河都有七張以上，對家立直並付出立直棒，呼叫者從上家碰了發。 */
    @Test
    fun `the midgame table has full rivers, a riichi and a pon`() {
        val state = build(MIDGAME_ID)

        assertEquals(listOf(8, 8, 8, 7), (0..3).map { offset -> state.seat(offset).discardPile.entries.size })
        assertNotNull(state.seat(2).riichiDeclaration)
        listOf(0, 1, 3).forEach { offset -> assertNull(state.seat(offset).riichiDeclaration, "seat $offset") }
        assertEquals(listOf(Tile.Honor.Green), state.currentPlayer.hand.melds.map { it.tiles.first().tile })
    }

    /** 全景情境剛摸到西風，還不能自摸。 */
    @Test
    fun `the midgame hand cannot win yet`() {
        val state = build(MIDGAME_ID)

        assertEquals(Tile.Honor.West, state.currentPlayer.hand.lastDrawn?.tile)
        assertFalse(GameAction.Tsumo in state.currentOwnTurnActions())
    }

    /** 全景情境的下一張牌是九筒，呼叫者有一對，下家摸切後可以碰。 */
    @Test
    fun `the next player draws a tile the midgame hand can pon`() {
        val state = build(MIDGAME_ID)

        val next = state.tileWall.draw().tile?.tile
        assertEquals(Tile.Numeric(Tile.Suit.Dot, 9), next)
        assertEquals(2, state.currentPlayer.hand.tiles.count { it.tile == next })
    }

    /** 宣傳圖的牌河裡，四萬與六萬不會相鄰。 */
    @Test
    fun `no river has a four and a six of characters next to each other`() {
        val pair = setOf<Tile>(Tile.Numeric(Tile.Suit.Character, 4), Tile.Numeric(Tile.Suit.Character, 6))
        listOf(MIDGAME_ID, TSUMO_ID, REPEAT_TSUMO_ID, SPECTATE_ID).forEach { id ->
            build(id).players.forEach { player ->
                val river = player.discardPile.entries.map { it.tile.tile }
                assertFalse(river.zipWithNext().any { (a, b) -> setOf(a, b) == pair }, "$id: $river")
            }
        }
    }

    /** 和牌情境剛摸到二條，可以自摸。 */
    @Test
    fun `the tsumo hands can win on the drawn tile`() {
        listOf(TSUMO_ID, REPEAT_TSUMO_ID).forEach { id ->
            val state = build(id)

            assertEquals(TWO_BAMBOO, state.currentPlayer.hand.lastDrawn?.tile, id)
            assertTrue(GameAction.Tsumo in state.currentOwnTurnActions(), id)
        }
    }

    /** 旁觀情境的牌河與全景情境相同，下家與對家的手牌都少一張就能和牌。 */
    @Test
    fun `the spectated table keeps the rivers and gives two opponents a waiting hand`() {
        val state = build(SPECTATE_ID)
        val midgame = build(MIDGAME_ID)

        (0..3).forEach { offset ->
            assertEquals(midgame.seat(offset).discardPile.entries.map { it.tile.tile }, state.seat(offset).discardPile.entries.map { it.tile.tile }, "seat $offset")
        }
        assertEquals(setOf<Tile>(Tile.Numeric(Tile.Suit.Dot, 3), Tile.Numeric(Tile.Suit.Dot, 6), Tile.Numeric(Tile.Suit.Dot, 9)), waits(state.seat(1)))
        assertEquals(setOf<Tile>(Tile.Numeric(Tile.Suit.Character, 2), Tile.Numeric(Tile.Suit.Character, 5), Tile.Numeric(Tile.Suit.Character, 8)), waits(state.seat(2)))
        assertEquals(emptySet(), waits(state.seat(3)))
    }

    /** 呼叫者手上的五筒固定是赤牌，寶牌指示牌與其他三家的五不是。 */
    @Test
    fun `the red five is always in the hand of the caller`() {
        listOf(MIDGAME_ID, TSUMO_ID, REPEAT_TSUMO_ID, SPECTATE_ID).forEach { id ->
            val state = build(id)
            val five = state.currentPlayer.hand.tiles.single { it.tile == Tile.Numeric(Tile.Suit.Dot, 5) }

            assertNotNull(five.components[RiichiTileComponents.RED_DORA], id)
            val others = state.reservedWallTiles.filter { it.tile == five.tile } + (1..3).flatMap { offset -> state.seat(offset).hand.tiles }.filter { it.tile == five.tile }
            assertTrue(others.none { it.components[RiichiTileComponents.RED_DORA] != null }, id)
        }
    }

    /** 只有一本場的和牌情境有本場數。 */
    @Test
    fun `only the repeat hand has a repeat counter`() {
        assertEquals(listOf(0, 0, 1), listOf(MIDGAME_ID, TSUMO_ID, REPEAT_TSUMO_ID).map { build(it).comboCount })
    }

    /**
     * 一家手牌聽的牌。
     *
     * @param player 玩家。
     * @return 聽的牌種。還沒聽牌時為空。
     */
    private fun waits(player: MahjongPlayer): Set<Tile> = (RiichiShantenCalculator().calculate(player.hand) as? ShantenResult.Tenpai)?.winningTiles.orEmpty().toSet()

    /**
     * 由 registry 建立指定情境的桌況。
     *
     * @param id 情境的完整識別碼。
     * @return 建立後的對局桌況。
     */
    private fun build(id: String): TableState = registry.get(id)!!.build(createRiichiScenarioContext()).game.tableState

    /** 宣傳截圖情境共用的識別碼與牌面。 */
    private companion object {
        /** 牌桌全景使用的情境。 */
        const val MIDGAME_ID: String = "mahjongcraft:riichi/debug/showcase_midgame"

        /** 和牌演出使用的情境。 */
        const val TSUMO_ID: String = "mahjongcraft:riichi/debug/showcase_tsumo"

        /** 一本場的和牌情境。 */
        const val REPEAT_TSUMO_ID: String = "mahjongcraft:riichi/debug/showcase_tsumo_repeat"

        /** 旁觀使用的情境。 */
        const val SPECTATE_ID: String = "mahjongcraft:riichi/debug/showcase_spectate"

        /** 四人日麻房間設定可選的赤寶牌張數。 */
        val RED_DORA_COUNTS: List<Int> = listOf(0, 3, 4)

        /** 二條，和牌情境剛摸到的牌。 */
        val TWO_BAMBOO: Tile = Tile.Numeric(Tile.Suit.Bamboo, 2)
    }
}
