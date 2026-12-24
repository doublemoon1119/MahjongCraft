package com.doublemoon1119.mahjongcraft.rules.guobiao.logic

import com.doublemoon1119.mahjongcraft.logic.base.GameAction
import com.doublemoon1119.mahjongcraft.logic.base.Hand
import com.doublemoon1119.mahjongcraft.logic.base.IdentifiedTile
import com.doublemoon1119.mahjongcraft.logic.base.Tile
import com.doublemoon1119.mahjongcraft.logic.base.Wind
import com.doublemoon1119.mahjongcraft.logic.judgment.LegalActionContext
import com.doublemoon1119.mahjongcraft.logic.table.TableState
import com.doublemoon1119.mahjongcraft.rules.guobiao.logic.GuobiaoTestTables.flower
import com.doublemoon1119.mahjongcraft.rules.guobiao.logic.GuobiaoTestTables.hand
import com.doublemoon1119.mahjongcraft.rules.guobiao.logic.GuobiaoTestTables.player
import com.doublemoon1119.mahjongcraft.rules.guobiao.logic.GuobiaoTestTables.table
import com.doublemoon1119.mahjongcraft.rules.guobiao.logic.GuobiaoTestTables.tile
import com.doublemoon1119.mahjongcraft.rules.guobiao.logic.GuobiaoTestTables.tiles
import com.doublemoon1119.mahjongcraft.rules.guobiao.logic.action.GUOBIAO_REVEAL_FLOWER_ACTION
import com.doublemoon1119.mahjongcraft.rules.guobiao.logic.component.GuobiaoOpeningFlowerProgress
import com.doublemoon1119.mahjongcraft.rules.guobiao.logic.component.GuobiaoTableComponents
import com.doublemoon1119.mahjongcraft.rules.guobiao.logic.config.GuobiaoRuleConfig
import com.doublemoon1119.mahjongcraft.rules.guobiao.logic.tile.GuobiaoTileTypes
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertTrue

/** 國標麻將可以做的動作。受測玩家都坐南。 */
class GuobiaoLegalActionValidatorTest {
    /** 只能吃上家打出的牌，三種吃法都列出。碰與槓不限來源。 */
    @Test
    fun `chows come only from the previous player`() {
        val state = table(player(Wind.SOUTH, hand("3467p555s1289mEE")))

        assertEquals(listOf(listOf("3p", "4p"), listOf("4p", "6p"), listOf("6p", "7p")), chows(state, onDiscard(state, Wind.EAST, tile("5p"))))
        assertTrue(onDiscard(state, Wind.WEST, tile("5p")).isEmpty())
        assertTrue(onDiscard(state, Wind.EAST, tile("E")).none { it is GameAction.Chi })
        assertEquals(setOf(GameAction.KanType.OPEN_KAN), kongTypes(onDiscard(state, Wind.EAST, tile("5s"))))
        assertTrue(onDiscard(state, Wind.WEST, tile("5s")).any { it is GameAction.Pon })
    }

    /** 牌型完整但番數不足時不能和。調低起和番數後可以。 */
    @Test
    fun `a hand below the minimum fan cannot win`() {
        val weak = hand("123m567p345s99m78p")

        fun canWin(minimumFan: Int): Boolean {
            val config = GuobiaoRuleConfig(minimumWinConstraint = minimumFan)
            return onDiscard(table(player(Wind.SOUTH, weak), config = config), Wind.WEST, tile("9p"), config).any { it is GameAction.Ron }
        }

        assertFalse(canWin(minimumFan = 8))
        assertTrue(canWin(minimumFan = 1))
    }

    /** 沒有振聽：自己打過的牌也能和。 */
    @Test
    fun `a player may win on a tile they discarded before`() {
        val state = table(player(Wind.SOUTH, hand(QUALIFYING_WAIT), discards = tiles("9p")))

        assertTrue(onDiscard(state, Wind.WEST, tile("9p")).any { it is GameAction.Ron })
    }

    /** 牌牆摸完後，打出的牌只能和，不能吃碰槓。摸到最後一張牌時不能開槓。 */
    @Test
    fun `nothing but a win is possible after the wall is empty`() {
        val claims = table(player(Wind.SOUTH, hand("3467p555s1289mEE")), wall = emptyList())
        val kongs = table(player(Wind.SOUTH, hand("5555s123456m123p", drawn = tile("9p"))), wall = emptyList(), current = Wind.SOUTH)
        val win = table(player(Wind.SOUTH, hand(QUALIFYING_WAIT)), wall = emptyList())

        assertTrue(onDiscard(claims, Wind.EAST, tile("5s")).isEmpty())
        assertTrue(ownTurn(kongs).none { it is GameAction.Kan })
        assertTrue(onDiscard(win, Wind.WEST, tile("9p")).any { it is GameAction.Ron })
    }

    /** 自己回合可以暗槓與加槓，不限剛摸到的牌。吃碰之後沒有摸牌，不能開槓。 */
    @Test
    fun `kongs need a drawn tile`() {
        val held = hand("5555s1234m1p", melds = listOf("pon 111p"))
        val drawn = table(player(Wind.SOUTH, held.copy(lastDrawn = tile("9p"))), current = Wind.SOUTH)
        val afterClaim = table(player(Wind.SOUTH, held), current = Wind.SOUTH)

        assertEquals(setOf(GameAction.KanType.CLOSED_KAN, GameAction.KanType.ADDED_KAN), kongTypes(ownTurn(drawn)))
        assertTrue(ownTurn(afterClaim).isEmpty())
    }

    /** 可以搶加槓，不能搶暗槓，也不能和補花亮出的牌。 */
    @Test
    fun `only an added kong can be robbed`() {
        val state = table(player(Wind.SOUTH, hand(QUALIFYING_WAIT)))
        val winning = tile("9p")

        fun reaction(action: GameAction): List<GameAction> = GuobiaoLegalActionValidator(GuobiaoRuleConfig()).getLegalActions(
            context = LegalActionContext.declarationReaction(
                tableState = state,
                playerId = state.players[Wind.SOUTH.ordinal].id,
                declarerId = state.players[Wind.WEST.ordinal].id,
                declaredAction = action,
                declaredTile = winning,
            ),
        )

        assertEquals(listOf(GameAction.Ron(winning.id), GameAction.Pass), reaction(GameAction.Kan(GameAction.KanType.ADDED_KAN, winning.id, emptyList())))
        assertTrue(reaction(GameAction.Kan(GameAction.KanType.CLOSED_KAN, winning.id, emptyList())).isEmpty())
        assertTrue(reaction(GUOBIAO_REVEAL_FLOWER_ACTION).isEmpty())
    }

    /** 可以不補花時，摸牌後手上有花而且牌牆還有牌才能補花，不限剛摸到的花。花牌一律自動補時不列出。 */
    @Test
    fun `a held flower can be replaced only after drawing`() {
        val flower = flower(GuobiaoTileTypes.SPRING)
        val held = hand("123456789m123p").let { it.copy(tiles = it.tiles + flower) }

        fun canReplace(hand: Hand, wall: List<IdentifiedTile> = tiles("99s"), config: GuobiaoRuleConfig = OPTIONAL_FLOWERS): Boolean = GUOBIAO_REVEAL_FLOWER_ACTION in ownTurn(table(player(Wind.SOUTH, hand), config = config, wall = wall, current = Wind.SOUTH), config)

        assertTrue(canReplace(hand("123456789m1234p", drawn = flower)))
        assertTrue(canReplace(held.copy(lastDrawn = tile("9p"))))
        assertFalse(canReplace(held))
        assertFalse(canReplace(hand("123456789m1234p", drawn = flower), wall = emptyList()))
        assertFalse(canReplace(hand("123456789m1234p", drawn = tile("9p"))))
        assertFalse(canReplace(hand("123456789m1234p", drawn = flower), config = GuobiaoRuleConfig()))
        assertFalse(canReplace(hand("123456789m1234p", drawn = flower), config = OPTIONAL_FLOWERS.copy(useFlowerTiles = false)))
    }

    /** 開局逐家詢問是否補花時，即使已經摸牌，也不能補花、開槓或和牌。 */
    @Test
    fun `nothing is legal while the opening flowers are being asked`() {
        val state = table(player(Wind.SOUTH, hand("1111m234567p999s", drawn = flower(GuobiaoTileTypes.SPRING))), config = OPTIONAL_FLOWERS, current = Wind.SOUTH)
        val progress = GuobiaoOpeningFlowerProgress(round = 1, keptPlayerIds = emptySet(), deferredFlowerIds = emptySet())
        val asking = state.copy(components = state.components.with(GuobiaoTableComponents.OPENING_FLOWER_PROGRESS, progress))

        assertTrue(ownTurn(state, OPTIONAL_FLOWERS).isNotEmpty())
        assertTrue(ownTurn(asking, OPTIONAL_FLOWERS).isEmpty())
    }

    /** 手上有花時不能和牌，打出的花牌也不能吃碰槓或和。 */
    @Test
    fun `flowers never take part in a claim or a win`() {
        val flower = flower(GuobiaoTileTypes.SPRING)
        val waiting = hand(QUALIFYING_WAIT)
        val holding = waiting.copy(tiles = waiting.tiles.drop(1) + flower)

        listOf(waiting, holding).forEach { hand ->
            val state = table(player(Wind.SOUTH, hand), config = OPTIONAL_FLOWERS)
            assertTrue(onDiscard(state, Wind.EAST, flower(GuobiaoTileTypes.PLUM), OPTIONAL_FLOWERS).isEmpty())
        }
        val claims = onDiscard(table(player(Wind.SOUTH, holding), config = OPTIONAL_FLOWERS), Wind.WEST, tile("9p"), OPTIONAL_FLOWERS)
        assertTrue(claims.none { it is GameAction.Ron })
        val turn = table(player(Wind.SOUTH, waiting.copy(lastDrawn = flower)), config = OPTIONAL_FLOWERS, current = Wind.SOUTH)
        assertEquals(listOf(GUOBIAO_REVEAL_FLOWER_ACTION, GameAction.Pass), ownTurn(turn, OPTIONAL_FLOWERS))
    }

    /** 列出對別人打出的牌可以做的動作。 */
    private fun onDiscard(
        state: TableState,
        from: Wind,
        discard: IdentifiedTile,
        config: GuobiaoRuleConfig = GuobiaoRuleConfig(),
    ): List<GameAction> = GuobiaoLegalActionValidator(config).getLegalActions(
        context = LegalActionContext.discardReaction(
            tableState = state,
            playerId = state.players[Wind.SOUTH.ordinal].id,
            discarderId = state.players[from.ordinal].id,
            discardedTile = discard,
        ),
    )

    /** 列出自己回合可以做的動作。 */
    private fun ownTurn(state: TableState, config: GuobiaoRuleConfig = GuobiaoRuleConfig()): List<GameAction> = GuobiaoLegalActionValidator(config)
        .getLegalActions(LegalActionContext.ownTurn(state, state.players[Wind.SOUTH.ordinal].id))

    /** 列出每種吃法用到的手牌。 */
    private fun chows(state: TableState, actions: List<GameAction>): List<List<String>> {
        val names = tiles("3467p").associate { it.tile to "${(it.tile as Tile.Numeric).value}p" }
        val held = state.players[Wind.SOUTH.ordinal].hand.standingTiles.associateBy { it.id }
        return actions.filterIsInstance<GameAction.Chi>().map { chow -> chow.withTiles.map { names.getValue(held.getValue(it).tile) } }
    }

    /** 取得列出的槓的種類。 */
    private fun kongTypes(actions: List<GameAction>): Set<GameAction.KanType> = actions.filterIsInstance<GameAction.Kan>().map { it.type }.toSet()

    private companion object {
        /** 玩家可以不補花的設定。 */
        val OPTIONAL_FLOWERS = GuobiaoRuleConfig(optionalFlowerReplacement = true)

        /** 清龍聽六九筒，和九筒時超過起和番數。 */
        const val QUALIFYING_WAIT = "123456789m11p78p"
    }
}
