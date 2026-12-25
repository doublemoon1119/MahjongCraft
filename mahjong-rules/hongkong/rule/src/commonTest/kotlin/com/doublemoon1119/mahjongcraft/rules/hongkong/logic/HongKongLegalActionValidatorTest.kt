package com.doublemoon1119.mahjongcraft.rules.hongkong.logic

import com.doublemoon1119.mahjongcraft.logic.base.GameAction
import com.doublemoon1119.mahjongcraft.logic.base.Hand
import com.doublemoon1119.mahjongcraft.logic.base.IdentifiedTile
import com.doublemoon1119.mahjongcraft.logic.base.Wind
import com.doublemoon1119.mahjongcraft.logic.judgment.LegalActionContext
import com.doublemoon1119.mahjongcraft.logic.table.MahjongPlayer
import com.doublemoon1119.mahjongcraft.logic.table.TableState
import com.doublemoon1119.mahjongcraft.rules.hongkong.logic.HongKongTestTables.flower
import com.doublemoon1119.mahjongcraft.rules.hongkong.logic.HongKongTestTables.hand
import com.doublemoon1119.mahjongcraft.rules.hongkong.logic.HongKongTestTables.player
import com.doublemoon1119.mahjongcraft.rules.hongkong.logic.HongKongTestTables.table
import com.doublemoon1119.mahjongcraft.rules.hongkong.logic.HongKongTestTables.tile
import com.doublemoon1119.mahjongcraft.rules.hongkong.logic.HongKongTestTables.with
import com.doublemoon1119.mahjongcraft.rules.hongkong.logic.action.HONG_KONG_REVEAL_FLOWER_ACTION
import com.doublemoon1119.mahjongcraft.rules.hongkong.logic.component.HongKongPassedClaims
import com.doublemoon1119.mahjongcraft.rules.hongkong.logic.component.HongKongPassedWins
import com.doublemoon1119.mahjongcraft.rules.hongkong.logic.component.HongKongPlayerComponents
import com.doublemoon1119.mahjongcraft.rules.hongkong.logic.config.HongKongRuleConfig
import com.doublemoon1119.mahjongcraft.rules.hongkong.logic.tile.HongKongTileTypes
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertTrue

/** 香港麻將可以做的動作。受測玩家都坐南，上家是東家。 */
class HongKongLegalActionValidatorTest {
    /** 只能上上家打出的牌，三種上法都列出。碰與槓不限來源。 */
    @Test
    fun `chows come only from the previous player`() {
        val state = table(player(Wind.SOUTH, hand("3467p555s1289mEE")))

        assertEquals(3, onDiscard(state, Wind.EAST, tile("5p")).count { it is GameAction.Chi })
        assertTrue(onDiscard(state, Wind.WEST, tile("5p")).isEmpty())
        assertEquals(1, onDiscard(state, Wind.EAST, tile("3m")).count { it is GameAction.Chi })
        assertEquals(1, onDiscard(state, Wind.EAST, tile("7m")).count { it is GameAction.Chi })
        assertEquals(setOf(GameAction.KanType.OPEN_KAN), kongTypes(onDiscard(state, Wind.WEST, tile("5s"))))
        assertTrue(onDiscard(state, Wind.WEST, tile("5s")).any { it is GameAction.Pon })
    }

    /** 牌型完整但番數不足時不能食糊。調低起糊番數後可以。 */
    @Test
    fun `a hand below the minimum fan cannot win`() {
        fun canWin(minimumFan: Int): Boolean {
            val config = HongKongRuleConfig(minimumWinConstraint = minimumFan)
            return onDiscard(table(player(Wind.SOUTH, hand(TWO_FAN_WAIT)), config = config), Wind.WEST, tile("9p"), config).any { it is GameAction.Ron }
        }

        assertFalse(canWin(minimumFan = 3))
        assertTrue(canWin(minimumFan = 1))
    }

    /** 放過的牌不能再食，其他聽的牌不受限制。 */
    @Test
    fun `only the passed tile is blocked`() {
        val passing = player(Wind.SOUTH, hand(FLUSH_WAIT)).with(HongKongPlayerComponents.PASSED_WINS, HongKongPassedWins(setOf(tile("9p").tile)))
        val state = table(passing)

        assertTrue(onDiscard(state, Wind.WEST, tile("9p")).none { it is GameAction.Ron })
        assertTrue(onDiscard(state, Wind.WEST, tile("6p")).any { it is GameAction.Ron })
    }

    /** 牌牆摸完後，打出的牌只能食糊。摸到最後一張牌時不能開槓。 */
    @Test
    fun `nothing but a win is possible after the wall is empty`() {
        val claims = table(player(Wind.SOUTH, hand("3467p555s1289mEE")), wall = emptyList())
        val kongs = table(player(Wind.SOUTH, hand("5555s123456m123p", drawn = tile("9p"))), wall = emptyList(), current = Wind.SOUTH)
        val win = table(player(Wind.SOUTH, hand(FLUSH_WAIT)), wall = emptyList())

        assertTrue(onDiscard(claims, Wind.EAST, tile("5s")).isEmpty())
        assertTrue(ownTurn(kongs).none { it is GameAction.Kan })
        assertEquals(1, onDiscard(win, Wind.EAST, tile("9p")).count { it is GameAction.Ron })
        assertTrue(onDiscard(win, Wind.EAST, tile("9p")).none { it is GameAction.Chi || it is GameAction.Pon })
    }

    /** 自己回合可以暗槓與加槓，不限剛摸到的牌。上或碰之後沒有摸牌，不能開槓。 */
    @Test
    fun `kongs need a drawn tile`() {
        val held = hand("5555s1234m1p", melds = listOf("pon 111p"))
        val drawn = table(player(Wind.SOUTH, held.copy(lastDrawn = tile("9p"))), current = Wind.SOUTH)
        val afterClaim = table(player(Wind.SOUTH, held), current = Wind.SOUTH)

        assertEquals(setOf(GameAction.KanType.CLOSED_KAN, GameAction.KanType.ADDED_KAN), kongTypes(ownTurn(drawn)))
        assertTrue(ownTurn(afterClaim).isEmpty())
    }

    /** 加槓可以搶。暗槓只有十三么可以搶。明槓與亮出的花牌不能搶。 */
    @Test
    fun `only thirteen orphans robs a concealed kong`() {
        assertTrue(canRob(hand(FLUSH_WAIT), "9p", GameAction.KanType.ADDED_KAN))
        assertFalse(canRob(hand(FLUSH_WAIT), "9p", GameAction.KanType.CLOSED_KAN))
        assertTrue(canRob(hand(ORPHANS_WAIT), "9p", GameAction.KanType.ADDED_KAN))
        assertTrue(canRob(hand(ORPHANS_WAIT), "9p", GameAction.KanType.CLOSED_KAN))
        assertFalse(canRob(hand(ORPHANS_WAIT), "9p", GameAction.KanType.OPEN_KAN))
        val state = table(player(Wind.SOUTH, hand(ORPHANS_WAIT)))
        assertTrue(onDeclaration(state, flower(HongKongTileTypes.SPRING), HONG_KONG_REVEAL_FLOWER_ACTION).isEmpty())
    }

    /** 搶槓的一番可以用來達到起糊番數。 */
    @Test
    fun `robbing a kong counts toward the minimum`() {
        assertTrue(canRob(hand(TWO_FAN_WAIT), "9p", GameAction.KanType.ADDED_KAN))
    }

    /** 自己摸牌後打過或放過的牌，不能為了讓別人包牌再碰。不採用包牌，或這次碰不會造成包牌時沒有限制。 */
    @Test
    fun `a tile the player let go cannot cause a liability`() {
        val caller = caller()

        assertFalse(canClaim(table(caller), "5m"))
        assertTrue(canClaim(table(caller, config = NO_LIABILITY), "5m", NO_LIABILITY))
        assertTrue(canClaim(table(caller.copy(hand = hand("55m123s9s1p", melds = CALLED_MELDS.take(2)))), "5m"))
        assertTrue(canClaim(table(caller(passed = "8s")), "5m"))
    }

    /** 上牌後只剩食換的牌可打時，不能這樣上。還有其他牌可打時可以。 */
    @Test
    fun `a chow that leaves only swap tiles is not offered`() {
        fun chows(standing: String) = onDiscard(table(player(Wind.SOUTH, hand(standing, melds = CALLED_MELDS))), Wind.EAST, tile("1m")).filterIsInstance<GameAction.Chi>()

        assertTrue(chows("2344m").isEmpty())
        assertEquals(1, chows("2349m").size)
    }

    /** 建立已有三副副露、手上有一對五萬，並且放過指定牌的南家。 */
    private fun caller(passed: String = "5m"): MahjongPlayer = player(Wind.SOUTH, hand("55m9s1p", melds = CALLED_MELDS)).with(HongKongPlayerComponents.PASSED_CLAIMS, HongKongPassedClaims(setOf(tile(passed).tile)))

    /** 判斷北家打出指定的牌時，南家能不能碰。 */
    private fun canClaim(state: TableState, face: String, config: HongKongRuleConfig = HongKongRuleConfig()): Boolean = onDiscard(state, Wind.NORTH, tile(face), config).any { it is GameAction.Pon }

    /** 判斷南家能不能搶西家開的槓。 */
    private fun canRob(hand: Hand, face: String, type: GameAction.KanType): Boolean {
        val kongTile = tile(face)
        return onDeclaration(table(player(Wind.SOUTH, hand)), kongTile, GameAction.Kan(type, kongTile.id, emptyList())).any { it is GameAction.Ron }
    }

    /** 列出對西家宣告的動作可以做的動作。 */
    private fun onDeclaration(state: TableState, declared: IdentifiedTile, action: GameAction): List<GameAction> = HongKongLegalActionValidator(HongKongRuleConfig()).getLegalActions(
        context = LegalActionContext.declarationReaction(
            tableState = state,
            playerId = state.players[Wind.SOUTH.ordinal].id,
            declarerId = state.players[Wind.WEST.ordinal].id,
            declaredAction = action,
            declaredTile = declared,
        ),
    )

    /** 列出對別人打出的牌可以做的動作。 */
    private fun onDiscard(
        state: TableState,
        from: Wind,
        discard: IdentifiedTile,
        config: HongKongRuleConfig = HongKongRuleConfig(),
    ): List<GameAction> = HongKongLegalActionValidator(config).getLegalActions(
        context = LegalActionContext.discardReaction(
            tableState = state,
            playerId = state.players[Wind.SOUTH.ordinal].id,
            discarderId = state.players[from.ordinal].id,
            discardedTile = discard,
        ),
    )

    /** 列出自己回合可以做的動作。 */
    private fun ownTurn(state: TableState): List<GameAction> = HongKongLegalActionValidator(HongKongRuleConfig()).getLegalActions(LegalActionContext.ownTurn(state, state.players[Wind.SOUTH.ordinal].id))

    /** 取得列出的槓的種類。 */
    private fun kongTypes(actions: List<GameAction>): Set<GameAction.KanType> = actions.filterIsInstance<GameAction.Kan>().map { it.type }.toSet()

    private companion object {
        /** 不採用包牌的設定。 */
        val NO_LIABILITY = HongKongRuleConfig(liability = false)

        /** 上、碰得到的三副副露。 */
        val CALLED_MELDS = listOf("chi 123m", "chi 456p", "pon EEE")

        /** 平糊加無花，食別人打出的牌只有兩番。 */
        const val TWO_FAN_WAIT = "123456789m11p78p"

        /** 清一色聽六九筒。 */
        const val FLUSH_WAIT = "123345567p1178p"

        /** 十三么，只差九筒。 */
        const val ORPHANS_WAIT = "119m1p19sESWNCFB"
    }
}
