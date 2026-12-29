package com.doublemoon1119.mahjongcraft.rules.guobiao.ai

import com.doublemoon1119.mahjongcraft.ai.api.extension.v0.OpponentModel
import com.doublemoon1119.mahjongcraft.ai.api.extension.v0.ReadingDepth
import com.doublemoon1119.mahjongcraft.ai.expectation.OpponentModelRegistry
import com.doublemoon1119.mahjongcraft.logic.base.Wind
import com.doublemoon1119.mahjongcraft.logic.module.PositionView
import com.doublemoon1119.mahjongcraft.logic.table.TableState
import com.doublemoon1119.mahjongcraft.logic.table.toSnapshot
import com.doublemoon1119.mahjongcraft.rules.guobiao.extension.GuobiaoMahjongExtension
import com.doublemoon1119.mahjongcraft.rules.guobiao.logic.GuobiaoRuleModule
import com.doublemoon1119.mahjongcraft.rules.guobiao.logic.GuobiaoTestTables.flower
import com.doublemoon1119.mahjongcraft.rules.guobiao.logic.GuobiaoTestTables.hand
import com.doublemoon1119.mahjongcraft.rules.guobiao.logic.GuobiaoTestTables.player
import com.doublemoon1119.mahjongcraft.rules.guobiao.logic.GuobiaoTestTables.table
import com.doublemoon1119.mahjongcraft.rules.guobiao.logic.GuobiaoTestTables.tile
import com.doublemoon1119.mahjongcraft.rules.guobiao.logic.GuobiaoTestTables.tiles
import com.doublemoon1119.mahjongcraft.rules.guobiao.logic.config.GuobiaoRuleConfig
import com.doublemoon1119.mahjongcraft.rules.guobiao.logic.config.GuobiaoRuleModuleIds
import com.doublemoon1119.mahjongcraft.rules.guobiao.logic.tile.GuobiaoTileTypes
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertTrue

/** 國標麻將的對手估計。評估者坐東，被估計的對手坐南。 */
class GuobiaoOpponentModelTest {
    private val model = GuobiaoOpponentModel(GuobiaoRuleConfig(), ReadingDepth.BASIC)

    /** 沒有振聽，因此對手打過的牌仍有危險。 */
    @Test
    fun `an opponent's own discard is not safe`() {
        val state = table(player(Wind.SOUTH, discards = tiles("5p")))

        assertTrue(model.discardDanger(view(state), state.players[1].id, tile("5p").tile) > 0)
    }

    /** 副露看得出收集同一種花色時，其他花色較安全，打點較高。 */
    @Test
    fun `melds of one suit make the other suits safer`() {
        val quiet = table()
        val flush = table(player(Wind.SOUTH, hand("", listOf("chi 123m", "pon 777m"))))

        fun danger(state: TableState, text: String): Double = model.discardDanger(view(state), state.players[1].id, tile(text).tile)

        assertTrue(danger(flush, "5p") < danger(quiet, "5p"))
        assertTrue(danger(flush, "5m") > danger(flush, "5p"))
        assertTrue(value(flush) > value(quiet))
    }

    /** 進階深度的染手只算一次：捨牌還少時由規則自己的模型依副露判斷，滿五張後由共用的讀牌判斷。打點一律包含染手。 */
    @Test
    fun `the advanced model reads a flush once at every stage`() {
        val config = GuobiaoRuleConfig()
        val advanced = GuobiaoOpponentModel(config, ReadingDepth.ADVANCED)
        val registered = OpponentModelRegistry()
            .apply { GuobiaoMahjongExtension.registerOpponentModels(this) }
            .create(GuobiaoRuleModule(GuobiaoRuleModuleIds.GUOBIAO, config), ReadingDepth.ADVANCED)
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

    /** 箭刻與花牌提高打點。放槍給對手時，只計自己付的部分。 */
    @Test
    fun `dragons and flowers raise the expected value`() {
        val plain = table()
        val dragons = table(player(Wind.SOUTH, hand("", listOf("pon CCC"))))
        val flowers = table(player(Wind.SOUTH, flowers = listOf(flower(GuobiaoTileTypes.SPRING), flower(GuobiaoTileTypes.PLUM))))

        assertEquals(2, value(dragons) - value(plain))
        assertEquals(2, value(flowers) - value(plain))
        assertEquals(16, model.baselineWinValue(view(plain), plain.players[0].id) - value(plain))
    }

    /** 副露與捨牌越多，越可能聽牌。 */
    @Test
    fun `melds and discards raise the threat`() {
        val quiet = table()
        val open = table(player(Wind.SOUTH, hand("", listOf("chi 123m", "pon 777p", "pon 999s")), discards = tiles("123456789s")))

        assertTrue(ready(open) > ready(quiet))
    }

    /** 對手和牌時評估者的損失。 */
    private fun value(state: TableState): Int = model.baselineWinValue(view(state), state.players[1].id)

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
