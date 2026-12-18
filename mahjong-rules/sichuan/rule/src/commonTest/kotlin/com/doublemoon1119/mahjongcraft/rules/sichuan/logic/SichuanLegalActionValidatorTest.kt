package com.doublemoon1119.mahjongcraft.rules.sichuan.logic

import com.doublemoon1119.mahjongcraft.logic.base.GameAction
import com.doublemoon1119.mahjongcraft.logic.base.Hand
import com.doublemoon1119.mahjongcraft.logic.base.IdentifiedTile
import com.doublemoon1119.mahjongcraft.logic.base.Meld
import com.doublemoon1119.mahjongcraft.logic.base.MeldType
import com.doublemoon1119.mahjongcraft.logic.base.RelativeDirection
import com.doublemoon1119.mahjongcraft.logic.base.Tile
import com.doublemoon1119.mahjongcraft.logic.base.Wind
import com.doublemoon1119.mahjongcraft.logic.component.ComponentSet
import com.doublemoon1119.mahjongcraft.logic.judgment.LegalActionContext
import com.doublemoon1119.mahjongcraft.logic.table.TableState
import com.doublemoon1119.mahjongcraft.rules.sichuan.logic.SichuanTestTables.characters
import com.doublemoon1119.mahjongcraft.rules.sichuan.logic.SichuanTestTables.player
import com.doublemoon1119.mahjongcraft.rules.sichuan.logic.SichuanTestTables.table
import com.doublemoon1119.mahjongcraft.rules.sichuan.logic.SichuanTestTables.tile
import com.doublemoon1119.mahjongcraft.rules.sichuan.logic.component.SichuanPlayerComponents
import com.doublemoon1119.mahjongcraft.rules.sichuan.logic.config.SichuanRuleConfig
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertNull
import kotlin.test.assertTrue

/** 四川麻將的合法動作與捨牌限制。 */
class SichuanLegalActionValidatorTest {
    private val validator = SichuanLegalActionValidator(SichuanRuleConfig())

    /** 清一色單吊九萬：123、456、789、234 萬加一張九萬。 */
    private val fullFlushWait: List<IdentifiedTile> = characters(1, 2, 3, 4, 5, 6, 7, 8, 9, 2, 3, 4, 9)

    /** 上家打出的牌也不能吃。 */
    @Test
    fun `no chi is offered`() {
        val state = table(player(Wind.SOUTH, Hand(tiles = characters(2, 3) + fullFlushWait.drop(2).take(11))))

        assertFalse(actionsOnDiscard(state, tile(Tile.Suit.Character, 1)).any { it is GameAction.Chi })
    }

    /** 定缺花色的牌不能碰。其他花色可以。 */
    @Test
    fun `void suit tiles cannot be claimed`() {
        val pairs = listOf(tile(Tile.Suit.Bamboo, 5), tile(Tile.Suit.Bamboo, 5), tile(Tile.Suit.Dot, 5), tile(Tile.Suit.Dot, 5))
        val voidBamboo = ComponentSet.EMPTY.with(SichuanPlayerComponents.VOID_SUIT, Tile.Suit.Bamboo)
        val state = table(player(Wind.SOUTH, Hand(tiles = pairs + characters(1, 2, 3, 4, 5, 6, 7, 8, 9)), voidBamboo))

        assertFalse(actionsOnDiscard(state, tile(Tile.Suit.Bamboo, 5)).any { it is GameAction.Pon })
        assertTrue(actionsOnDiscard(state, tile(Tile.Suit.Dot, 5)).any { it is GameAction.Pon })
    }

    /** 和牌張是定缺花色時不能和。沒有定缺時可以。 */
    @Test
    fun `a hand with void suit tiles cannot win`() {
        val tiles = characters(1, 2, 3, 4, 5, 6, 7, 8, 9, 2, 3, 4) + tile(Tile.Suit.Bamboo, 1)
        val winning = tile(Tile.Suit.Bamboo, 1)
        val voidBamboo = ComponentSet.EMPTY.with(SichuanPlayerComponents.VOID_SUIT, Tile.Suit.Bamboo)

        assertTrue(actionsOnDiscard(table(player(Wind.SOUTH, Hand(tiles = tiles))), winning).any { it is GameAction.Ron })
        assertFalse(actionsOnDiscard(table(player(Wind.SOUTH, Hand(tiles = tiles), voidBamboo)), winning).any { it is GameAction.Ron })
    }

    /** 放過 2 番的和牌後，2 番以下不能和；放過的番數較低時可以和。 */
    @Test
    fun `passed win blocks wins of equal or lower fan`() {
        val winning = tile(Tile.Suit.Character, 9)

        fun canRon(passedFan: Int?): Boolean {
            val components = passedFan?.let { ComponentSet.EMPTY.with(SichuanPlayerComponents.PASSED_WIN_FAN, it) } ?: ComponentSet.EMPTY
            return actionsOnDiscard(table(player(Wind.SOUTH, Hand(tiles = fullFlushWait), components)), winning).any { it is GameAction.Ron }
        }

        assertTrue(canRon(passedFan = null))
        assertTrue(canRon(passedFan = 1))
        assertFalse(canRon(passedFan = 2))
    }

    /** 加槓可以用剛摸到的牌，也可以用早就在手上的牌。 */
    @Test
    fun `added kan works with a drawn or a held tile`() {
        val pung = characters(5, 5, 5)
        val pon = Meld(
            type = MeldType.Pon,
            tiles = pung,
            sourceTile = pung.first(),
            sourceDirection = RelativeDirection.Left,
            publiclyRevealedTileIds = pung.mapTo(mutableSetOf()) { it.id },
            faceDownTileIds = emptySet(),
        )
        val held = tile(Tile.Suit.Character, 5)
        val drawn = tile(Tile.Suit.Dot, 8)
        val state = table(player(Wind.SOUTH, Hand(tiles = characters(1, 2, 3, 7, 8, 9) + held + characters(1, 1, 9), melds = listOf(pon), lastDrawn = drawn)))

        val kans = validator.getLegalActions(LegalActionContext.ownTurn(state, state.players[1].id)).filterIsInstance<GameAction.Kan>()

        assertEquals(listOf(GameAction.Kan(GameAction.KanType.ADDED_KAN, held.id, emptyList())), kans)
    }

    /** 手上還有定缺花色的牌時只能打這些牌。打完後不限制。 */
    @Test
    fun `void suit tiles must be discarded first`() {
        val bamboo = tile(Tile.Suit.Bamboo, 3)
        val voidBamboo = ComponentSet.EMPTY.with(SichuanPlayerComponents.VOID_SUIT, Tile.Suit.Bamboo)

        assertEquals(setOf(bamboo.id), SichuanDiscardRestriction.discardableTileIds(player(Wind.SOUTH, Hand(tiles = characters(1, 2) + bamboo), voidBamboo)))
        assertNull(SichuanDiscardRestriction.discardableTileIds(player(Wind.SOUTH, Hand(tiles = characters(1, 2)), voidBamboo)))
        assertNull(SichuanDiscardRestriction.discardableTileIds(player(Wind.SOUTH, Hand(tiles = characters(1, 2) + bamboo))))
    }

    /**
     * 取得受測玩家對別家打出的牌可以做的動作。
     *
     * @param state 桌況。
     * @param discarded 打出的牌。
     * @return 合法動作。
     */
    private fun actionsOnDiscard(state: TableState, discarded: IdentifiedTile): List<GameAction> = validator.getLegalActions(
        context = LegalActionContext.discardReaction(state, state.players[1].id, state.players[0].id, discarded),
    )
}
