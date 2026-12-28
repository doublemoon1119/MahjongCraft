package com.doublemoon1119.mahjongcraft.rules.hongkong.ai

import com.doublemoon1119.mahjongcraft.ai.api.extension.v0.OpponentModel
import com.doublemoon1119.mahjongcraft.ai.api.extension.v0.ReadingDepth
import com.doublemoon1119.mahjongcraft.ai.api.extension.v0.RuleDecisionAiContext
import com.doublemoon1119.mahjongcraft.ai.expectation.OpponentModelRegistry
import com.doublemoon1119.mahjongcraft.flow.common.game.event.PublicGameActionIds
import com.doublemoon1119.mahjongcraft.flow.common.game.model.RuleDecisionInputSpec
import com.doublemoon1119.mahjongcraft.flow.common.game.model.RuleDecisionSubmission
import com.doublemoon1119.mahjongcraft.flow.common.game.model.RuleDecisionTiming
import com.doublemoon1119.mahjongcraft.logic.base.IdentifiedTile
import com.doublemoon1119.mahjongcraft.logic.base.Wind
import com.doublemoon1119.mahjongcraft.logic.module.PositionView
import com.doublemoon1119.mahjongcraft.logic.table.TableState
import com.doublemoon1119.mahjongcraft.logic.table.toSnapshot
import com.doublemoon1119.mahjongcraft.rules.hongkong.extension.HongKongMahjongExtension
import com.doublemoon1119.mahjongcraft.rules.hongkong.logic.HongKongRuleModule
import com.doublemoon1119.mahjongcraft.rules.hongkong.logic.HongKongTestTables.flower
import com.doublemoon1119.mahjongcraft.rules.hongkong.logic.HongKongTestTables.hand
import com.doublemoon1119.mahjongcraft.rules.hongkong.logic.HongKongTestTables.player
import com.doublemoon1119.mahjongcraft.rules.hongkong.logic.HongKongTestTables.table
import com.doublemoon1119.mahjongcraft.rules.hongkong.logic.HongKongTestTables.tile
import com.doublemoon1119.mahjongcraft.rules.hongkong.logic.HongKongTestTables.tiles
import com.doublemoon1119.mahjongcraft.rules.hongkong.logic.config.HongKongDiscardPayment
import com.doublemoon1119.mahjongcraft.rules.hongkong.logic.config.HongKongPointScale
import com.doublemoon1119.mahjongcraft.rules.hongkong.logic.config.HongKongRuleConfig
import com.doublemoon1119.mahjongcraft.rules.hongkong.logic.config.HongKongRuleModuleIds
import com.doublemoon1119.mahjongcraft.rules.hongkong.logic.config.HongKongScoreConfig
import com.doublemoon1119.mahjongcraft.rules.hongkong.logic.flower.HongKongFlowerRuleDecisionIds
import com.doublemoon1119.mahjongcraft.rules.hongkong.logic.scoring.HongKongPoints
import com.doublemoon1119.mahjongcraft.rules.hongkong.logic.tile.HongKongTileTypes
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNull
import kotlin.test.assertTrue

/** 香港麻將的對手估計。評估者坐東，被估計的對手坐南。 */
class HongKongOpponentModelTest {
    private val model = HongKongOpponentModel(HongKongRuleConfig(), ReadingDepth.BASIC)

    /** 對手打過的牌仍有危險。 */
    @Test
    fun `an opponent's own discard is not safe`() {
        assertTrue(danger(table(player(Wind.SOUTH, discards = tiles("5p"))), "5p") > 0)
    }

    /** 副露看得出收集同一種花色時，其他花色較安全，打點較高。 */
    @Test
    fun `melds of one suit make the other suits safer`() {
        val quiet = table()
        val flush = table(player(Wind.SOUTH, hand("", listOf("chi 123m", "pon 777m"))))

        assertTrue(danger(flush, "5p") < danger(quiet, "5p"))
        assertTrue(danger(flush, "5m") > danger(flush, "5p"))
        assertTrue(value(flush) > value(quiet))
    }

    /** 進階深度的染手只算一次：捨牌還少時由規則自己的模型依副露判斷，滿五張後由共用的讀牌判斷。打點一律包含染手。 */
    @Test
    fun `the advanced model reads a flush once at every stage`() {
        val config = HongKongRuleConfig()
        val advanced = HongKongOpponentModel(config, ReadingDepth.ADVANCED)
        val registered = OpponentModelRegistry()
            .apply { HongKongMahjongExtension.registerOpponentModels(this) }
            .create(HongKongRuleModule(HongKongRuleModuleIds.HONG_KONG, config), ReadingDepth.ADVANCED)
        val melds = hand("", listOf("chi 123m", "pon 777m"))
        val early = table(player(Wind.SOUTH, melds, discards = tiles("ESWN")))
        val late = table(player(Wind.SOUTH, melds, discards = tiles("ESWNE")))

        fun danger(model: OpponentModel, state: TableState, face: String): Double = model.discardDanger(view(state), state.players[1].id, tile(face).tile)

        listOf("5m", "5p").forEach { face -> assertEquals(danger(model, early, face), danger(registered, early, face), TOLERANCE) }
        assertEquals(danger(advanced, late, "5m") * SHARED_FLUSH_SUIT_FACTOR, danger(registered, late, "5m"), TOLERANCE)
        assertEquals(danger(advanced, late, "5p") * SHARED_OFF_SUIT_FACTOR, danger(registered, late, "5p"), TOLERANCE)
        assertTrue(danger(advanced, late, "5m") < danger(model, late, "5m"))
        assertEquals(value(late), advanced.baselineWinValue(view(late), late.players[1].id))
    }

    /** 對手已有三副副露，或已有兩副三元牌時，會讓自己包牌的牌較危險。不採用包牌時沒有差別。 */
    @Test
    fun `tiles that cause a liability are more dangerous`() {
        val withoutLiability = HongKongOpponentModel(HongKongRuleConfig(liability = false), ReadingDepth.BASIC)
        val threeMelds = table(player(Wind.SOUTH, hand("", listOf("chi 123m", "pon 777p", "ankan 9999s"))))
        val twoDragons = table(player(Wind.SOUTH, hand("", listOf("pon CCC", "pon FFF"))))

        assertTrue(danger(threeMelds, "5s") > danger(threeMelds, "5s", withoutLiability))
        assertTrue(danger(twoDragons, "B") > danger(twoDragons, "B", withoutLiability))
        assertEquals(danger(twoDragons, "E", withoutLiability), danger(twoDragons, "E"))
    }

    /** 對手已經不可能碰或上的牌不會造成包牌，不提高危險度。 */
    @Test
    fun `tiles the opponent cannot claim cause no liability`() {
        val withoutLiability = HongKongOpponentModel(HongKongRuleConfig(liability = false), ReadingDepth.BASIC)
        val melds = hand("", listOf("chi 123m", "pon 777p", "ankan 9999s"))
        val twoSeen = table(player(Wind.SOUTH, melds, discards = tiles("EE")))
        val threeSeen = table(player(Wind.SOUTH, melds, discards = tiles("EEE")))
        val sequenceOnly = table(player(Wind.SOUTH, melds, discards = tiles("555s")))
        val acrossTheTable = table(player(Wind.WEST, melds, discards = tiles("555s")))

        val fourMelds = table(player(Wind.SOUTH, hand("", listOf("pon CCC", "pon FFF", "pon EEE", "pon SSS"))))

        assertTrue(danger(twoSeen, "E") > danger(twoSeen, "E", withoutLiability))
        assertEquals(danger(fourMelds, "B", withoutLiability), danger(fourMelds, "B"))
        assertEquals(danger(threeSeen, "E", withoutLiability), danger(threeSeen, "E"))
        assertTrue(danger(sequenceOnly, "5s") > danger(sequenceOnly, "5s", withoutLiability))
        assertEquals(danger(acrossTheTable, "5s", withoutLiability, seat = 2), danger(acrossTheTable, "5s", seat = 2))
    }

    /** 番子、對對糊與花牌提高打點，至少是起糊番數。 */
    @Test
    fun `visible fans raise the expected value`() {
        val oneFan = HongKongOpponentModel(HongKongRuleConfig(minimumWinConstraint = 1), ReadingDepth.BASIC)
        val pointTable = HongKongPoints(HongKongPointScale.HalfSpicy)
        val otherFlower = listOf(flower(HongKongTileTypes.SPRING))
        fun points(melds: List<String> = emptyList(), flowers: List<IdentifiedTile> = otherFlower) = value(table(player(Wind.SOUTH, hand("", melds), flowers = flowers)), oneFan)

        assertEquals(pointTable.forDiscard(1), points())
        assertEquals(pointTable.forDiscard(2), points(flowers = emptyList()))
        assertEquals(pointTable.forDiscard(2), points(flowers = otherFlower + flower(HongKongTileTypes.SUMMER)))
        assertEquals(pointTable.forDiscard(3), points(flowers = HongKongTileTypes.SEASONS.map(::flower)))
        assertEquals(pointTable.forDiscard(2), points(listOf("pon CCC")))
        assertEquals(pointTable.forDiscard(4), points(listOf("pon 222m", "pon 777p")))
        assertEquals(pointTable.forDiscard(3), value(table(player(Wind.SOUTH, flowers = otherFlower))))
    }

    /** 半銃時出銃者只付一半，因此對手的打點也減半。辣辣上提高 5 番以上的打點。 */
    @Test
    fun `the score settings change the expected value`() {
        fun model(scoreConfig: HongKongScoreConfig) = HongKongOpponentModel(HongKongRuleConfig(scoreConfig = scoreConfig), ReadingDepth.BASIC)
        val large = table(player(Wind.SOUTH, hand("", listOf("pon 222m", "pon 777m"))))

        assertEquals(value(table()) / 2, value(table(), model(HongKongScoreConfig(discardPayment = HongKongDiscardPayment.Shared))))
        assertTrue(value(large, model(HongKongScoreConfig(pointScale = HongKongPointScale.FullSpicy))) > value(large))
    }

    /** 自己的手牌離起糊番數越近，估計的分數越高。對手的手牌不影響估計。 */
    @Test
    fun `own hands closer to the minimum are worth more`() {
        val flowers = listOf(flower(HongKongTileTypes.PLUM))
        fun own(standing: String, melds: List<String> = emptyList()) = table(player(Wind.SOUTH, hand(standing, melds), flowers = flowers)).let { state ->
            val self = state.players[1].id
            model.baselineWinValue(PositionView(state.toSnapshot(setOf(self)), self), self)
        }
        val scattered = own("1479m2358p1369sN")

        assertTrue(own("12456789m1358pN") > scattered)
        assertTrue(own("111m333p55588s2mN") > scattered)
        assertTrue(own("1479m235pCCCFFF") > scattered)
        assertTrue(own("12456789mEESSN") > own("12456789m1358pN"))
        assertTrue(own("1245667889m", listOf("chi 123m")) > own("124566788mN", listOf("chi 123m")))
        assertEquals(value(table()), value(table(player(Wind.SOUTH, hand("123456789mEEEN")))))
    }

    /** 副露與捨牌越多，越可能聽牌。 */
    @Test
    fun `melds and discards raise the threat`() {
        val open = table(player(Wind.SOUTH, hand("", listOf("chi 123m", "pon 777p", "pon 999s")), discards = tiles("123456789s")))

        assertTrue(ready(open) > ready(table()))
    }

    /** 電腦玩家可以花糊時一律食糊。其他選擇交給預設提交。 */
    @Test
    fun `computer players always take a flower win`() {
        val table = table()
        val selfId = table.dealerPlayerId
        fun decide(vararg options: String) = HongKongRuleDecisionAi.decide(
            context = RuleDecisionAiContext(
                snapshot = table.toSnapshot(setOf(selfId)),
                selfId = selfId,
                timing = RuleDecisionTiming.DRAW_FOLLOW_UP,
                stepId = HongKongFlowerRuleDecisionIds.FLOWER_WIN,
                inputSpec = RuleDecisionInputSpec.SingleChoice(options.toList()),
            ),
            module = HongKongRuleModule(HongKongRuleModuleIds.HONG_KONG, HongKongRuleConfig()),
        )

        assertEquals(RuleDecisionSubmission.Choice(PublicGameActionIds.TSUMO), decide(HongKongFlowerRuleDecisionIds.PASS_FLOWER_WIN, PublicGameActionIds.TSUMO))
        assertNull(decide(HongKongFlowerRuleDecisionIds.PASS_FLOWER_WIN))
    }

    /** 東家打出一張牌時，座位 [seat] 的對手的危險度。 */
    private fun danger(state: TableState, face: String, model: HongKongOpponentModel = this.model, seat: Int = 1): Double = model.discardDanger(view(state), state.players[seat].id, tile(face).tile)

    /** 對手食糊時評估者的損失。 */
    private fun value(state: TableState, model: HongKongOpponentModel = this.model): Int = model.baselineWinValue(view(state), state.players[1].id)

    /** 對手的聽牌可能性。 */
    private fun ready(state: TableState): Double = model.threat(view(state), state.players[1].id).readyProbability

    /** 東家看得到的局面。 */
    private fun view(state: TableState): PositionView = state.players[0].id.let { PositionView(state.toSnapshot(setOf(it)), it) }

    private companion object {
        /** 共用的讀牌對手在收的花色的倍率。 */
        const val SHARED_FLUSH_SUIT_FACTOR = 1.5

        /** 共用的讀牌對手不收的花色的倍率。 */
        const val SHARED_OFF_SUIT_FACTOR = 0.3

        /** 浮點數比較的容許誤差。 */
        const val TOLERANCE = 1e-9
    }
}
