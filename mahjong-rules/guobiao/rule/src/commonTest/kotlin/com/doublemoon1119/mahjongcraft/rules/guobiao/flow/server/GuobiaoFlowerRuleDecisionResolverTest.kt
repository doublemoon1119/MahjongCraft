package com.doublemoon1119.mahjongcraft.rules.guobiao.flow.server

import com.doublemoon1119.mahjongcraft.flow.api.extension.v0.TableStepEvent
import com.doublemoon1119.mahjongcraft.flow.common.game.model.PendingRuleDecision
import com.doublemoon1119.mahjongcraft.flow.common.game.model.RuleDecisionTiming
import com.doublemoon1119.mahjongcraft.flow.server.api.extension.v0.RuleDecisionResolution
import com.doublemoon1119.mahjongcraft.logic.base.GameAction
import com.doublemoon1119.mahjongcraft.logic.base.IdentifiedTile
import com.doublemoon1119.mahjongcraft.logic.base.Wind
import com.doublemoon1119.mahjongcraft.logic.table.DrawFollowUpContext
import com.doublemoon1119.mahjongcraft.logic.table.DrawFollowUpDecision
import com.doublemoon1119.mahjongcraft.logic.table.DrawSource
import com.doublemoon1119.mahjongcraft.logic.table.RoundConclusion
import com.doublemoon1119.mahjongcraft.logic.table.TableState
import com.doublemoon1119.mahjongcraft.logic.table.TurnPhase
import com.doublemoon1119.mahjongcraft.rules.guobiao.logic.GuobiaoRuleModule
import com.doublemoon1119.mahjongcraft.rules.guobiao.logic.GuobiaoTestTables.flower
import com.doublemoon1119.mahjongcraft.rules.guobiao.logic.GuobiaoTestTables.hand
import com.doublemoon1119.mahjongcraft.rules.guobiao.logic.GuobiaoTestTables.player
import com.doublemoon1119.mahjongcraft.rules.guobiao.logic.GuobiaoTestTables.table
import com.doublemoon1119.mahjongcraft.rules.guobiao.logic.GuobiaoTestTables.tile
import com.doublemoon1119.mahjongcraft.rules.guobiao.logic.GuobiaoTestTables.tiles
import com.doublemoon1119.mahjongcraft.rules.guobiao.logic.action.GUOBIAO_REVEAL_FLOWER_ACTION
import com.doublemoon1119.mahjongcraft.rules.guobiao.logic.component.GuobiaoTableComponents
import com.doublemoon1119.mahjongcraft.rules.guobiao.logic.config.GuobiaoExhaustiveDrawReason
import com.doublemoon1119.mahjongcraft.rules.guobiao.logic.config.GuobiaoPlayerTileAreaIds
import com.doublemoon1119.mahjongcraft.rules.guobiao.logic.config.GuobiaoRuleConfig
import com.doublemoon1119.mahjongcraft.rules.guobiao.logic.config.GuobiaoRuleModuleIds
import com.doublemoon1119.mahjongcraft.rules.guobiao.logic.flower.GuobiaoFlowerDrawPolicy
import com.doublemoon1119.mahjongcraft.rules.guobiao.logic.tile.GuobiaoTileTypes
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNotNull
import kotlin.test.assertNull
import kotlin.test.assertTrue
import kotlin.uuid.Uuid

/** 國標麻將開局與牌局中的自動補花。 */
class GuobiaoFlowerRuleDecisionResolverTest {
    private val module = GuobiaoRuleModule(GuobiaoRuleModuleIds.GUOBIAO, GuobiaoRuleConfig())

    /** 開局時莊家先補，補到的花等下一輪，補到的牌併入閒家的立牌。最後各家一起理牌。 */
    @Test
    fun `opening flowers are replaced in rounds from the dealer`() {
        val spring = flower(GuobiaoTileTypes.SPRING)
        val summer = flower(GuobiaoTileTypes.SUMMER)
        val plum = flower(GuobiaoTileTypes.PLUM)
        val east = player(Wind.EAST, hand("123456789m123p").let { it.copy(tiles = it.tiles + spring) })
        val south = player(Wind.SOUTH, hand("123456789s123p").let { it.copy(tiles = it.tiles + summer) })
        val opening = tile("9p")
        // 牌牆尾端依序補出：梅、五筒、四筒。
        val wall = listOf(opening) + tiles("C") + tiles("46p") + listOf(plum) + tiles("5p")

        val resolution = resolve(table(east, south, wall = wall), RuleDecisionTiming.ROUND_START)

        val (dealer, other) = resolution.tableState.players
        assertEquals(listOf(spring, plum), dealer.tileAreas[GuobiaoPlayerTileAreaIds.FLOWERS]?.tiles)
        assertEquals(listOf(summer), other.tileAreas[GuobiaoPlayerTileAreaIds.FLOWERS]?.tiles)
        assertEquals(tile("4p").tile, dealer.hand.lastDrawn?.tile)
        assertEquals(14, dealer.hand.standingTiles.size)
        assertNull(other.hand.lastDrawn)
        assertEquals(tile("5p").tile, other.hand.tiles.last().tile)
        assertEquals(listOf(listOf(dealer.id, other.id), listOf(dealer.id)), resolution.replacementRounds.map { round -> round.removals.map { it.playerId } })
        assertTrue(resolution.steps.last().events.single() is TableStepEvent.HandsSorted)
        assertEquals(resolution.tableState, resolution.steps.last().tableState)
    }

    /** 沒有人拿到花時，開局不需要這個步驟。 */
    @Test
    fun `no step is opened without flowers`() {
        assertNull(GuobiaoFlowerRuleDecisionResolver.begin(RuleDecisionTiming.ROUND_START, table(player(Wind.EAST, hand("123m"))), module))
        assertNull(GuobiaoFlowerRuleDecisionResolver.begin(RuleDecisionTiming.DRAW_FOLLOW_UP, table(), module))
    }

    /** 牌局中摸到花時連續補到不是花為止，並清除待補的進度。 */
    @Test
    fun `a drawn flower is replaced until an ordinary tile appears`() {
        val spring = flower(GuobiaoTileTypes.SPRING)
        val plum = flower(GuobiaoTileTypes.PLUM)
        val replacement = tile("7s")
        val state = drawn(spring, wall = tiles("1m2m") + plum + replacement)

        val resolution = resolve(state, RuleDecisionTiming.DRAW_FOLLOW_UP)

        val player = resolution.tableState.players[Wind.SOUTH.ordinal]
        assertEquals(listOf(spring, plum), player.tileAreas[GuobiaoPlayerTileAreaIds.FLOWERS]?.tiles)
        assertEquals(replacement, player.hand.lastDrawn)
        assertEquals(listOf(GUOBIAO_REVEAL_FLOWER_ACTION, GameAction.Draw, GUOBIAO_REVEAL_FLOWER_ACTION, GameAction.Draw), player.actionHistory)
        assertNull(resolution.tableState.components[GuobiaoTableComponents.PENDING_FLOWER_REPLACEMENT])
        assertEquals(2, resolution.tableState.tileWall.remainingCount)
    }

    /** 摸到或補到的最後一張仍是花時，花都已亮出，沒有牌可以再補，本局荒莊。 */
    @Test
    fun `running out of replacements ends the round`() {
        listOf(emptyList(), listOf(flower(GuobiaoTileTypes.PLUM))).forEach { wall ->
            val final = resolve(drawn(flower(GuobiaoTileTypes.SPRING), wall), RuleDecisionTiming.DRAW_FOLLOW_UP).tableState

            assertEquals(TurnPhase.RoundOver(RoundConclusion.AbortiveDraw(GuobiaoExhaustiveDrawReason.NoReplacementTile)), final.turnPhase)
            assertEquals(GameAction.ExhaustiveDraw(GuobiaoExhaustiveDrawReason.NoReplacementTile), final.players[0].actionHistory.last())
            assertEquals(wall.size + 1, final.players[Wind.SOUTH.ordinal].tileAreas[GuobiaoPlayerTileAreaIds.FLOWERS]?.tiles?.size)
            assertNull(final.players[Wind.SOUTH.ordinal].hand.lastDrawn)
        }
    }

    /** 摸到一般牌不處理。摸到花時一律亮出，牌牆已空時也一樣。 */
    @Test
    fun `only a flower is revealed`() {
        val spring = flower(GuobiaoTileTypes.SPRING)

        assertEquals(DrawFollowUpDecision.None, followUp(table(), tile("E")))
        assertEquals(DrawFollowUpDecision.SetAsideThenDecide(GUOBIAO_REVEAL_FLOWER_ACTION), followUp(table(), spring))
        assertEquals(DrawFollowUpDecision.SetAsideThenDecide(GUOBIAO_REVEAL_FLOWER_ACTION), followUp(table(wall = emptyList()), spring))
    }

    /** 詢問從牌牆摸到指定的牌之後怎麼處理。 */
    private fun followUp(state: TableState, drawn: IdentifiedTile): DrawFollowUpDecision = GuobiaoFlowerDrawPolicy.resolve(
        context = DrawFollowUpContext(
            tableState = state,
            playerId = state.currentPlayer.id,
            drawnTile = drawn,
            source = DrawSource.LiveWall,
            completedStepCount = 0,
        ),
    )

    /** 南家摸到花並亮出後的桌況。 */
    private fun drawn(flower: IdentifiedTile, wall: List<IdentifiedTile>): TableState {
        val state = table(player(Wind.SOUTH, hand("123456789m1234p", drawn = flower)), wall = wall, current = Wind.SOUTH)
        return assertNotNull(module.applyTileSetAsideAction(state, state.players[Wind.SOUTH.ordinal].id, GUOBIAO_REVEAL_FLOWER_ACTION))
    }

    /** 開始並完成一個自動步驟。 */
    private fun resolve(state: TableState, timing: RuleDecisionTiming): RuleDecisionResolution {
        val step = assertNotNull(GuobiaoFlowerRuleDecisionResolver.begin(timing, state, module))
        return GuobiaoFlowerRuleDecisionResolver.resolve(state, PendingRuleDecision(id = Uuid.random(), timing = timing, step = step), module)
    }
}
