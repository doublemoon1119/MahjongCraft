package com.doublemoon1119.mahjongcraft.rules.sichuan.logic

import com.doublemoon1119.mahjongcraft.logic.base.Hand
import com.doublemoon1119.mahjongcraft.logic.base.IdentifiedTile
import com.doublemoon1119.mahjongcraft.logic.base.Tile
import com.doublemoon1119.mahjongcraft.logic.base.Wind
import com.doublemoon1119.mahjongcraft.logic.component.ComponentSet
import com.doublemoon1119.mahjongcraft.logic.judgment.WaitingTileAvailabilityIds
import com.doublemoon1119.mahjongcraft.rules.sichuan.logic.SichuanTestTables.characters
import com.doublemoon1119.mahjongcraft.rules.sichuan.logic.SichuanTestTables.player
import com.doublemoon1119.mahjongcraft.rules.sichuan.logic.SichuanTestTables.table
import com.doublemoon1119.mahjongcraft.rules.sichuan.logic.SichuanTestTables.tile
import com.doublemoon1119.mahjongcraft.rules.sichuan.logic.component.SichuanPlayerComponents
import com.doublemoon1119.mahjongcraft.rules.sichuan.logic.config.SichuanRuleConfig
import com.doublemoon1119.mahjongcraft.rules.sichuan.logic.config.SichuanRuleModuleIds
import com.doublemoon1119.mahjongcraft.rules.sichuan.logic.config.SichuanScoreConfig
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNotNull
import kotlin.test.assertNull
import kotlin.test.assertTrue

/** 驗證四川麻將聽牌提示的等待牌、剩餘張數、定缺與放過和牌。 */
class SichuanDiscardReadinessAnalyzerTest {
    private val nineCharacters: Tile = Tile.Numeric(Tile.Suit.Character, 9)

    /** 清一色單吊九萬：123、456、789、234 萬加一張九萬。 */
    private val fullFlushWait: List<IdentifiedTile> = characters(1, 2, 3, 4, 5, 6, 7, 8, 9, 2, 3, 4, 9)

    /** 定缺條子。 */
    private val voidBamboo: ComponentSet = ComponentSet.EMPTY.with(SichuanPlayerComponents.VOID_SUIT, Tile.Suit.Bamboo)

    /** 聽九萬，剩餘張數扣掉看得到的九萬，而且可以和。 */
    @Test
    fun `current hand lists the waits with the remaining count`() {
        val subject = player(Wind.SOUTH, Hand(tiles = fullFlushWait), voidBamboo)
        val visibleNine = tile(Tile.Suit.Character, 9)

        val analysis = assertNotNull(analyzer().analyzeCurrentHand(table(subject), subject, subject.hand.allTiles + visibleNine))

        val nine = analysis.waitingTiles.single { it.tile == nineCharacters }
        assertEquals(1, nine.remainingCount)
        assertEquals(WaitingTileAvailabilityIds.WIN_AVAILABLE, nine.winAvailability)
        assertNull(analysis.statusIndicatorId)
    }

    /** 手上還有定缺花色的牌時不算聽牌；打掉這張才聽，而且只能先打這張。 */
    @Test
    fun `a hand holding void suit tiles is not ready until they are discarded`() {
        val bamboo = tile(Tile.Suit.Bamboo, 1)
        val waiting = player(Wind.SOUTH, Hand(tiles = fullFlushWait.drop(1) + bamboo), voidBamboo)
        val drawn = player(Wind.SOUTH, Hand(tiles = fullFlushWait + bamboo), voidBamboo)

        assertNull(analyzer().analyzeCurrentHand(table(waiting), waiting, waiting.hand.allTiles))
        val analyses = analyzer().analyze(table(drawn), drawn, drawn.hand.allTiles)
        assertEquals(listOf(bamboo.id), analyses.map { it.discardTileId })
        assertTrue(analyses.single().waitingTiles.any { it.tile == nineCharacters })
    }

    /** 放過 2 番以上的和牌後，到下次摸牌前這手只能自摸，並標示放過和牌。 */
    @Test
    fun `a passed win leaves only tsumo for waits that are not worth more`() {
        val passed = voidBamboo.with(SichuanPlayerComponents.PASSED_WIN_FAN, PASSED_FAN)
        val subject = player(Wind.SOUTH, Hand(tiles = fullFlushWait), passed)

        val analysis = assertNotNull(analyzer().analyzeCurrentHand(table(subject), subject, subject.hand.allTiles))

        assertEquals(SichuanDiscardReadinessAnalyzer.StatusIds.PASSED_WIN, analysis.statusIndicatorId)
        assertEquals(SichuanDiscardReadinessAnalyzer.StatusIds.WIN_TSUMO_ONLY, analysis.waitingTiles.single { it.tile == nineCharacters }.winAvailability)
    }

    /** 牌型成立但番數不夠時標示未達最低番數。 */
    @Test
    fun `a wait below the minimum fan is marked as such`() {
        val config = SichuanRuleConfig(minimumWinConstraint = UNREACHABLE_FAN, scoreConfig = SichuanScoreConfig(fanCap = UNREACHABLE_FAN))
        val subject = player(Wind.SOUTH, Hand(tiles = fullFlushWait), voidBamboo)

        val analysis = assertNotNull(analyzer(config).analyzeCurrentHand(table(subject, config), subject, subject.hand.allTiles))

        assertEquals(
            expected = setOf(SichuanDiscardReadinessAnalyzer.StatusIds.WIN_BELOW_MINIMUM),
            actual = analysis.waitingTiles.mapTo(linkedSetOf()) { it.winAvailability },
        )
    }

    /**
     * 建立指定設定的分析器。
     *
     * @param config 規則設定。
     * @return 分析器。
     */
    private fun analyzer(config: SichuanRuleConfig = SichuanRuleConfig()): SichuanDiscardReadinessAnalyzer = SichuanRuleModule(SichuanRuleModuleIds.SICHUAN, config).createDiscardReadinessAnalyzer()

    private companion object {
        /** 放過那一次和牌的番數，不低於清一色單吊的番數。 */
        const val PASSED_FAN: Int = 10

        /** 任何手牌都達不到的最低番數，封頂也設成這個番數。 */
        const val UNREACHABLE_FAN: Int = 99
    }
}
