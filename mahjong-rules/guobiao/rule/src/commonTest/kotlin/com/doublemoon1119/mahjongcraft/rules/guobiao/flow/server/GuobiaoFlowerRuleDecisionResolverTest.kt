package com.doublemoon1119.mahjongcraft.rules.guobiao.flow.server

import com.doublemoon1119.mahjongcraft.flow.api.extension.v0.TableStepEvent
import com.doublemoon1119.mahjongcraft.flow.common.game.model.PendingRuleDecision
import com.doublemoon1119.mahjongcraft.flow.common.game.model.RuleDecisionInputSpec
import com.doublemoon1119.mahjongcraft.flow.common.game.model.RuleDecisionSubmission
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
import com.doublemoon1119.mahjongcraft.rules.guobiao.logic.action.GuobiaoGameAction
import com.doublemoon1119.mahjongcraft.rules.guobiao.logic.component.GuobiaoTableComponents
import com.doublemoon1119.mahjongcraft.rules.guobiao.logic.config.GuobiaoExhaustiveDrawReason
import com.doublemoon1119.mahjongcraft.rules.guobiao.logic.config.GuobiaoPlayerTileAreaIds
import com.doublemoon1119.mahjongcraft.rules.guobiao.logic.config.GuobiaoRuleConfig
import com.doublemoon1119.mahjongcraft.rules.guobiao.logic.config.GuobiaoRuleModuleIds
import com.doublemoon1119.mahjongcraft.rules.guobiao.logic.flower.GuobiaoFlowerDrawPolicy
import com.doublemoon1119.mahjongcraft.rules.guobiao.logic.flower.GuobiaoFlowerRuleDecisionIds
import com.doublemoon1119.mahjongcraft.rules.guobiao.logic.tile.GuobiaoTileTypes
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertNotNull
import kotlin.test.assertNull
import kotlin.test.assertTrue
import kotlin.uuid.Uuid

/** 國標麻將開局與牌局中的補花，包含自動補花與由玩家決定。 */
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

    /** 可以不補花時逐一詢問：選擇補花的人一次補完，補到的花下一輪再問。選擇留著的人不再問。最後各家一起理牌。 */
    @Test
    fun `optional opening flowers are asked one player at a time`() {
        val plum = flower(GuobiaoTileTypes.PLUM)
        val east = player(Wind.EAST, hand("123456789m123p").let { it.copy(tiles = it.tiles + flower(GuobiaoTileTypes.SPRING)) })
        val south = player(Wind.SOUTH, hand("123456789s12p").let { it.copy(tiles = it.tiles + flower(GuobiaoTileTypes.SUMMER) + flower(GuobiaoTileTypes.AUTUMN)) })
        // 牌牆尾端依序補出：梅、五筒、四筒。
        val replacement = tile("5p")
        val nextRoundReplacement = tile("4p")
        val wall = tiles("9p") + tiles("C") + nextRoundReplacement + tiles("6p") + plum + replacement

        val dealerAsked = begin(table(east, south, config = OPTIONAL, wall = wall))
        assertEquals(listOf(east.id), dealerAsked.askedIds())
        assertEquals(GuobiaoFlowerRuleDecisionIds.KEEP_FLOWERS, dealerAsked.askedChoice().passOptionId, "Keeping is shown as the usual skip.")
        val southAsked = answer(dealerAsked, GuobiaoFlowerRuleDecisionIds.KEEP_FLOWERS)
        assertEquals(listOf(south.id), southAsked.askedIds())
        val southAskedAgain = answer(southAsked, GuobiaoFlowerRuleDecisionIds.REPLACE_ALL_FLOWERS)
        assertEquals(listOf(south.id), southAskedAgain.askedIds())
        assertEquals(2, southAskedAgain.tableState.components[GuobiaoTableComponents.OPENING_FLOWER_PROGRESS]?.round)
        val finished = answer(southAskedAgain, REPLACE)

        val (dealer, other) = finished.tableState.players
        assertNull(finished.nextStep)
        assertEquals(13, dealer.hand.tiles.size)
        assertEquals(tile("9p").tile, dealer.hand.lastDrawn?.tile)
        assertNull(dealer.tileAreas[GuobiaoPlayerTileAreaIds.FLOWERS])
        assertEquals(3, other.tileAreas[GuobiaoPlayerTileAreaIds.FLOWERS]?.tiles?.size)
        assertEquals(13, other.hand.tiles.size)
        assertNull(other.hand.lastDrawn)
        assertEquals(listOf(replacement, nextRoundReplacement), other.hand.tiles.takeLast(2))
        assertNull(finished.tableState.components[GuobiaoTableComponents.OPENING_FLOWER_PROGRESS])
        assertTrue(finished.steps.last().events.single() is TableStepEvent.HandsSorted)
        assertEquals(finished.tableState, finished.steps.last().tableState)
    }

    /** 有兩張以上的花時可以只補一張，補完接著問剩下的花。這一輪補到的花要等下一輪再問。同一輪分兩次補時，牌譜各記一筆，只含那次補的花。 */
    @Test
    fun `an opening player may replace only some flowers`() {
        val (spring, summer, plum) = listOf(GuobiaoTileTypes.SPRING, GuobiaoTileTypes.SUMMER, GuobiaoTileTypes.PLUM).map(::flower)
        val south = player(Wind.SOUTH, hand("123456789s12p").let { it.copy(tiles = it.tiles + spring + summer) })
        // 牌牆尾端依序補出：梅、五筒、四筒。
        val state = table(south, config = OPTIONAL, wall = tiles("9p") + tiles("C") + tile("4p") + tiles("6p") + plum + tile("5p"))
        val (all, one, keep) = listOf(GuobiaoFlowerRuleDecisionIds.REPLACE_ALL_FLOWERS, GuobiaoFlowerRuleDecisionIds.REPLACE_ONE_FLOWER, GuobiaoFlowerRuleDecisionIds.KEEP_FLOWERS)

        val both = begin(state)
        assertEquals(listOf(one, all, keep), both.askedChoice().optionIds)
        assertEquals(mapOf(all to listOf(spring.id, summer.id), one to listOf(spring.id)), both.askedChoice().previewTileIdsByOptionId)
        val remaining = answer(both, one)
        assertEquals(listOf(south.id), remaining.askedIds())
        assertEquals(mapOf(REPLACE to listOf(summer.id)), remaining.askedChoice().previewTileIdsByOptionId)
        val nextRound = answer(remaining, REPLACE)
        assertEquals(
            expected = listOf(listOf(spring.id), listOf(summer.id)),
            actual = listOf(remaining, nextRound).map { step -> step.replacementRounds.single().removals.flatMap { removal -> removal.tileIds } },
        )
        assertEquals(mapOf(REPLACE to listOf(plum.id)), nextRound.askedChoice().previewTileIdsByOptionId)
        assertEquals(2, nextRound.tableState.components[GuobiaoTableComponents.OPENING_FLOWER_PROGRESS]?.round)

        val stopped = answer(remaining, keep)
        assertNull(stopped.nextStep)
        val kept = stopped.tableState.players[Wind.SOUTH.ordinal]
        assertEquals(listOf(spring), kept.tileAreas[GuobiaoPlayerTileAreaIds.FLOWERS]?.tiles)
        assertTrue(kept.hand.tiles.containsAll(listOf(summer, plum)))
        assertEquals(13, kept.hand.tiles.size)
    }

    /** 只有莊家的第一張牌是花時，可以不補花的開局也詢問莊家。自動補花時留給一般的摸牌處理。 */
    @Test
    fun `the first tile of the dealer belongs to the optional opening`() {
        val spring = flower(GuobiaoTileTypes.SPRING)
        val state = table(player(Wind.EAST, hand("123456789m1234p")), config = OPTIONAL, wall = listOf(spring) + tiles("5p"))

        val asked = begin(state)
        assertEquals(listOf(state.dealerPlayerId), asked.askedIds())
        val dealer = answer(asked, REPLACE).tableState.players.first()
        assertEquals(listOf(spring), dealer.tileAreas[GuobiaoPlayerTileAreaIds.FLOWERS]?.tiles)
        assertEquals(tile("5p").tile, dealer.hand.lastDrawn?.tile)
        assertNull(GuobiaoFlowerRuleDecisionResolver.begin(RuleDecisionTiming.ROUND_START, state.copy(config = GuobiaoRuleConfig()), module))
        assertNull(GuobiaoFlowerRuleDecisionResolver.begin(RuleDecisionTiming.ROUND_START, state.copy(tileWall = table(wall = tiles("9p5p")).tileWall), OPTIONAL_MODULE))
    }

    /** 選擇補花時牌牆已經沒有牌可以補，本局荒莊，詢問的進度一併清除。 */
    @Test
    fun `an optional opening without replacements ends the round`() {
        val east = player(Wind.EAST, hand("123456789m123p").let { it.copy(tiles = it.tiles + flower(GuobiaoTileTypes.SPRING)) })

        val final = answer(begin(table(east, config = OPTIONAL, wall = tiles("9p"))), REPLACE)

        assertNull(final.nextStep)
        assertEquals(TurnPhase.RoundOver(RoundConclusion.AbortiveDraw(GuobiaoExhaustiveDrawReason.NoReplacementTile)), final.tableState.turnPhase)
        assertNull(final.tableState.components[GuobiaoTableComponents.OPENING_FLOWER_PROGRESS])
    }

    /** 逾時當成跳過，花牌留在手上。只接受被詢問的玩家送出的兩種選項。 */
    @Test
    fun `an unanswered opening question keeps the flowers`() {
        val east = player(Wind.EAST, hand("123456789m123p").let { it.copy(tiles = it.tiles + flower(GuobiaoTileTypes.SPRING)) })
        val asked = begin(table(east, config = OPTIONAL))
        val decision = PendingRuleDecision(id = Uuid.random(), timing = RuleDecisionTiming.ROUND_START, step = assertNotNull(asked.nextStep))

        fun accepts(playerId: Uuid, option: String) = GuobiaoFlowerRuleDecisionResolver.accepts(asked.tableState, decision, playerId, RuleDecisionSubmission.Choice(option), OPTIONAL_MODULE)

        assertEquals(RuleDecisionSubmission.Choice(GuobiaoFlowerRuleDecisionIds.KEEP_FLOWERS), GuobiaoFlowerRuleDecisionResolver.fallbackSubmission(asked.tableState, decision, east.id, OPTIONAL_MODULE))
        assertTrue(accepts(east.id, REPLACE))
        assertTrue(accepts(east.id, GuobiaoFlowerRuleDecisionIds.KEEP_FLOWERS))
        assertFalse(accepts(east.id, "mahjongcraft:guobiao/unknown"))
        assertFalse(accepts(asked.tableState.players[Wind.SOUTH.ordinal].id, REPLACE))
    }

    /** 可以不補花時，摸到花由玩家決定。補留在手上的花時，剛摸到的牌併入立牌，也不留下待補的進度。 */
    @Test
    fun `optional flowers wait for the player`() {
        val spring = flower(GuobiaoTileTypes.SPRING)
        val drawn = tile("9p")
        val held = hand("123456789m123p", drawn = drawn).let { it.copy(tiles = it.tiles + spring) }
        val state = table(player(Wind.SOUTH, held), config = OPTIONAL, current = Wind.SOUTH)

        assertEquals(DrawFollowUpDecision.None, followUp(state, spring))
        val revealed = assertNotNull(OPTIONAL_MODULE.applyTileSetAsideAction(state, state.currentPlayer.id, GUOBIAO_REVEAL_FLOWER_ACTION))
        assertNull(revealed.currentPlayer.hand.lastDrawn)
        assertEquals(drawn, revealed.currentPlayer.hand.tiles.last())
        assertEquals(13, revealed.currentPlayer.hand.tiles.size)
        assertEquals(listOf(spring), revealed.currentPlayer.tileAreas[GuobiaoPlayerTileAreaIds.FLOWERS]?.tiles)
        assertNull(revealed.components[GuobiaoTableComponents.PENDING_FLOWER_REPLACEMENT])
    }

    /** 開始可以不補花的開局。 */
    private fun begin(state: TableState): RuleDecisionResolution {
        val step = assertNotNull(GuobiaoFlowerRuleDecisionResolver.begin(RuleDecisionTiming.ROUND_START, state, OPTIONAL_MODULE))
        return GuobiaoFlowerRuleDecisionResolver.resolve(
            tableState = state,
            decision = PendingRuleDecision(id = Uuid.random(), timing = RuleDecisionTiming.ROUND_START, step = step),
            ruleModule = OPTIONAL_MODULE,
        )
    }

    /** 被詢問的玩家送出一個選項。 */
    private fun answer(asked: RuleDecisionResolution, option: String): RuleDecisionResolution = GuobiaoFlowerRuleDecisionResolver.resolve(
        tableState = asked.tableState,
        decision = PendingRuleDecision(
            id = Uuid.random(),
            timing = RuleDecisionTiming.ROUND_START,
            step = assertNotNull(asked.nextStep),
            submissionsByPlayerId = asked.askedIds().associateWith { RuleDecisionSubmission.Choice(option) },
        ),
        ruleModule = OPTIONAL_MODULE,
    )

    /** 下一個步驟給唯一被詢問的玩家的選項。 */
    private fun RuleDecisionResolution.askedChoice(): RuleDecisionInputSpec.SingleChoice = assertNotNull(nextStep).inputSpecsByPlayerId.values.single() as RuleDecisionInputSpec.SingleChoice

    /** 下一個步驟詢問的玩家。 */
    private fun RuleDecisionResolution.askedIds(): List<Uuid> = nextStep?.inputSpecsByPlayerId?.keys.orEmpty().toList()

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

    private companion object {
        /** 玩家可以不補花的設定。 */
        val OPTIONAL = GuobiaoRuleConfig(optionalFlowerReplacement = true)

        /** 使用 [OPTIONAL] 的規則模組。 */
        val OPTIONAL_MODULE = GuobiaoRuleModule(GuobiaoRuleModuleIds.GUOBIAO, OPTIONAL)

        /** 補花的選項。 */
        val REPLACE: String = GuobiaoGameAction.RevealFlower.id
    }
}
