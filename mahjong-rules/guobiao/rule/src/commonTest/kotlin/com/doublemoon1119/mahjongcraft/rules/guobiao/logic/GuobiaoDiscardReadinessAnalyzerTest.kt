package com.doublemoon1119.mahjongcraft.rules.guobiao.logic

import com.doublemoon1119.mahjongcraft.logic.base.Wind
import com.doublemoon1119.mahjongcraft.logic.judgment.WaitingTileAvailabilityIds
import com.doublemoon1119.mahjongcraft.rules.guobiao.logic.GuobiaoTestTables.hand
import com.doublemoon1119.mahjongcraft.rules.guobiao.logic.GuobiaoTestTables.player
import com.doublemoon1119.mahjongcraft.rules.guobiao.logic.GuobiaoTestTables.table
import com.doublemoon1119.mahjongcraft.rules.guobiao.logic.GuobiaoTestTables.tile
import com.doublemoon1119.mahjongcraft.rules.guobiao.logic.GuobiaoTestTables.tiles
import com.doublemoon1119.mahjongcraft.rules.guobiao.logic.config.GuobiaoRuleConfig
import com.doublemoon1119.mahjongcraft.rules.guobiao.logic.scoring.tilesOf
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNotNull
import kotlin.test.assertNull

/** 國標麻將的聽牌提示。受測玩家坐南。 */
class GuobiaoDiscardReadinessAnalyzerTest {
    /** 列出打哪一張會聽牌、聽哪些牌，以及看得到的牌之外還剩幾張。 */
    @Test
    fun `discards that reach a wait are listed with the remaining tiles`() {
        val drawn = tile("C")
        val state = table(player(Wind.SOUTH, hand("123456789m11p78p", drawn = drawn)), current = Wind.SOUTH)
        val player = state.players[Wind.SOUTH.ordinal]

        val analysis = GuobiaoDiscardReadinessAnalyzer(GuobiaoRuleConfig()).analyze(state, player, player.hand.standingTiles + tiles("99p")).single { it.discardTileId == drawn.id }

        assertEquals(tilesOf("69p"), analysis.waitingTiles.map { it.tile })
        assertEquals(listOf(4, 2), analysis.waitingTiles.map { it.remainingCount })
        assertEquals(setOf(WaitingTileAvailabilityIds.WIN_AVAILABLE), analysis.waitingTiles.map { it.winAvailability }.toSet())
    }

    /** 番數不足的聽牌會標示。只有自摸才夠番時另外標示。沒有聽牌時沒有提示。 */
    @Test
    fun `waits below the minimum fan are marked`() {
        assertEquals(setOf(GuobiaoDiscardReadinessAnalyzer.StatusIds.WIN_BELOW_MINIMUM), availability(minimumFan = 8))
        assertEquals(setOf(GuobiaoDiscardReadinessAnalyzer.StatusIds.WIN_TSUMO_ONLY), availability(minimumFan = 6))
        assertEquals(setOf(WaitingTileAvailabilityIds.WIN_AVAILABLE), availability(minimumFan = 1))
        val distant = table(player(Wind.SOUTH, hand("1379m1379p1379s1m")))
        assertNull(GuobiaoDiscardReadinessAnalyzer(GuobiaoRuleConfig()).analyzeCurrentHand(distant, distant.players[Wind.SOUTH.ordinal], emptyList()))
    }

    /** 已亮出三張、手上還有一張時仍可以分析，不會誤認為和絕張。 */
    @Test
    fun `a wait on a tile whose copies are all known is analyzed`() {
        val state = table(player(Wind.SOUTH, hand("123456789m1p789s")), player(Wind.EAST, discards = tiles("111p")))
        val player = state.players[Wind.SOUTH.ordinal]

        val analysis = assertNotNull(GuobiaoDiscardReadinessAnalyzer(GuobiaoRuleConfig()).analyzeCurrentHand(state, player, player.hand.standingTiles + state.players[0].discardPile.entries.map { it.tile }))

        assertEquals(listOf(0), analysis.waitingTiles.map { it.remainingCount })
    }

    /** 取得小番聽牌在指定起和番數下的和牌資格。 */
    private fun availability(minimumFan: Int): Set<String> {
        val config = GuobiaoRuleConfig(minimumWinConstraint = minimumFan)
        val state = table(player(Wind.SOUTH, hand("123m567p345s99m78p")), config = config)
        val player = state.players[Wind.SOUTH.ordinal]
        return assertNotNull(GuobiaoDiscardReadinessAnalyzer(config).analyzeCurrentHand(state, player, player.hand.standingTiles)).waitingTiles.map { it.winAvailability }.toSet()
    }
}
