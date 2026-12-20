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
import com.doublemoon1119.mahjongcraft.logic.table.MahjongPlayer
import com.doublemoon1119.mahjongcraft.logic.table.TableState
import com.doublemoon1119.mahjongcraft.rules.sichuan.logic.SichuanTestTables.characters
import com.doublemoon1119.mahjongcraft.rules.sichuan.logic.SichuanTestTables.player
import com.doublemoon1119.mahjongcraft.rules.sichuan.logic.SichuanTestTables.table
import com.doublemoon1119.mahjongcraft.rules.sichuan.logic.SichuanTestTables.tile
import com.doublemoon1119.mahjongcraft.rules.sichuan.logic.component.SichuanPlayerComponents
import com.doublemoon1119.mahjongcraft.rules.sichuan.logic.config.SichuanAfterWin
import com.doublemoon1119.mahjongcraft.rules.sichuan.logic.config.SichuanRuleConfig
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertNull
import kotlin.test.assertTrue
import kotlin.uuid.Uuid

/** 四川麻將的合法動作與捨牌限制。 */
class SichuanLegalActionValidatorTest {
    private val validator = SichuanLegalActionValidator(SichuanRuleConfig())

    /** 血流成河、和牌後只能摸什麼打什麼的設定。 */
    private val bloodFlow = SichuanRuleConfig(afterWin = SichuanAfterWin.BLOOD_FLOW)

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

        assertEquals(setOf(bamboo.id), discardable(player(Wind.SOUTH, Hand(tiles = characters(1, 2) + bamboo), voidBamboo)))
        assertNull(discardable(player(Wind.SOUTH, Hand(tiles = characters(1, 2)), voidBamboo)))
        assertNull(discardable(player(Wind.SOUTH, Hand(tiles = characters(1, 2) + bamboo))))
    }

    /** 血流成河不能自由換牌時，和過牌的人只能打剛摸的牌，沒有剛摸的牌時不能打。可以自由換牌或血戰到底時不限制。 */
    @Test
    fun `a blood flow winner may only discard the drawn tile`() {
        val drawn = tile(Tile.Suit.Dot, 4)
        val winner = winner(Hand(tiles = characters(1, 2, 3), lastDrawn = drawn))

        assertEquals(setOf(drawn.id), discardable(winner, bloodFlow))
        assertEquals(emptySet(), discardable(winner(Hand(tiles = characters(1, 2, 3))), bloodFlow))
        assertNull(discardable(winner, bloodFlow.copy(freeDiscardAfterWin = true)))
        assertNull(discardable(winner, SichuanRuleConfig()))
        assertNull(discardable(player(Wind.SOUTH, Hand(tiles = characters(1, 2, 3), lastDrawn = drawn)), bloodFlow))
    }

    /** 和過牌的人照常可以和，但不能碰、明槓別人打的牌。 */
    @Test
    fun `a blood flow winner can win but not claim`() {
        val pair = characters(5, 5, 5)
        val state = table(winner(Hand(tiles = fullFlushWait.take(10) + pair)), config = bloodFlow)
        val ronState = table(winner(Hand(tiles = fullFlushWait)), config = bloodFlow)
        val lockedValidator = SichuanLegalActionValidator(bloodFlow)

        assertTrue(lockedValidator.getLegalActions(LegalActionContext.discardReaction(ronState, ronState.players[1].id, ronState.players[0].id, tile(Tile.Suit.Character, 9))).any { it is GameAction.Ron })
        val claims = lockedValidator.getLegalActions(LegalActionContext.discardReaction(state, state.players[1].id, state.players[0].id, tile(Tile.Suit.Character, 5)))
        assertFalse(claims.any { it is GameAction.Pon || it is GameAction.Kan })
    }

    /** 和過牌的人只能用剛摸的牌暗槓，而且槓前與槓後聽的牌要相同。 */
    @Test
    fun `a blood flow winner may only kan the drawn tile without changing the waits`() {
        val lockedValidator = SichuanLegalActionValidator(bloodFlow)

        fun kans(standing: List<IdentifiedTile>, drawn: IdentifiedTile): List<GameAction.Kan> {
            val state = table(winner(Hand(tiles = standing, lastDrawn = drawn)), config = bloodFlow)
            return lockedValidator.getLegalActions(LegalActionContext.ownTurn(state, state.players[1].id)).filterIsInstance<GameAction.Kan>()
        }

        // 555 索、123 456 789 萬、單吊 9 筒：摸到第四張 5 索槓了仍單吊 9 筒。
        val keeping = List(3) { tile(Tile.Suit.Bamboo, 5) } + characters(1, 2, 3, 4, 5, 6, 7, 8, 9) + tile(Tile.Suit.Dot, 9)
        assertEquals(1, kans(keeping, tile(Tile.Suit.Bamboo, 5)).size)
        // 555 67 索、123 456 萬、99 筒：聽 5、8 索與 9 筒，槓了 5 索只剩 5、8 索。
        val changing = List(3) { tile(Tile.Suit.Bamboo, 5) } + tile(Tile.Suit.Bamboo, 6) + tile(Tile.Suit.Bamboo, 7) +
            characters(1, 2, 3, 4, 5, 6) + tile(Tile.Suit.Dot, 9) + tile(Tile.Suit.Dot, 9)
        assertEquals(emptyList(), kans(changing, tile(Tile.Suit.Bamboo, 5)))
        // 手上早有四張 5 索，剛摸的牌不在槓裡。
        val held = List(4) { tile(Tile.Suit.Bamboo, 5) } + characters(1, 2, 3, 4, 5, 6, 7, 8, 9)
        assertEquals(emptyList(), kans(held, tile(Tile.Suit.Dot, 9)))
    }

    /** 和過牌的人加槓時也要聽的牌不變；用掉第四張而少聽一張時不能加槓。 */
    @Test
    fun `a blood flow winner may only add a kan that keeps the waits`() {
        val lockedValidator = SichuanLegalActionValidator(bloodFlow)

        fun addedKans(standing: List<IdentifiedTile>): List<GameAction.Kan> {
            val pung = List(3) { tile(Tile.Suit.Bamboo, 5) }
            val pon = Meld(
                type = MeldType.Pon,
                tiles = pung,
                sourceTile = pung.first(),
                sourceDirection = RelativeDirection.Left,
                publiclyRevealedTileIds = pung.mapTo(mutableSetOf()) { it.id },
                faceDownTileIds = emptySet(),
            )
            val state = table(winner(Hand(tiles = standing, melds = listOf(pon), lastDrawn = tile(Tile.Suit.Bamboo, 5))), config = bloodFlow)
            return lockedValidator.getLegalActions(LegalActionContext.ownTurn(state, state.players[1].id)).filterIsInstance<GameAction.Kan>()
        }

        // 123 456 789 萬、單吊 9 筒：加槓後仍單吊 9 筒。
        assertEquals(1, addedKans(characters(1, 2, 3, 4, 5, 6, 7, 8, 9) + tile(Tile.Suit.Dot, 9)).size)
        // 67 索、123 456 萬、99 萬：聽 5、8 索，加槓用掉第四張 5 索後只聽 8 索。
        assertEquals(emptyList(), addedKans(listOf(tile(Tile.Suit.Bamboo, 6), tile(Tile.Suit.Bamboo, 7)) + characters(1, 2, 3, 4, 5, 6, 9, 9)))
    }

    /**
     * 本局和過牌的玩家。
     *
     * @param hand 手牌。
     * @return 動作紀錄中有榮和的玩家。
     */
    private fun winner(hand: Hand): MahjongPlayer = player(Wind.SOUTH, hand).copy(actionHistory = listOf(GameAction.Ron(Uuid.random())))

    /**
     * 受測玩家可以打的牌。
     *
     * @param subject 受測玩家，坐在桌況的第二位。
     * @param config 規則設定。
     * @return 可以打的牌。不限制時為 null。
     */
    private fun discardable(subject: MahjongPlayer, config: SichuanRuleConfig = SichuanRuleConfig()): Set<Uuid>? {
        val state = table(subject, config = config)
        return SichuanDiscardRestriction.discardableTileIds(config, state, state.players[1])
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
