package com.doublemoon1119.mahjongcraft.flow.common.game.statistics

import com.doublemoon1119.mahjongcraft.flow.common.game.statistics.platform.PlayerStatistics
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFailsWith
import kotlin.test.assertNull

/** 驗證由次數算出的比例。 */
class PlayerStatisticsTest {
    /** 平均名次、名次比例、和牌率與放銃率都由次數算出。 */
    @Test
    fun `rates are derived from counts`() {
        val statistics = PlayerStatistics(
            roundCount = 40,
            wonRoundCount = 10,
            selfDrawnRoundCount = 4,
            dealtInRoundCount = 6,
            playerCount = 4,
            matchCountByRank = mapOf(1 to 2, 2 to 1, 4 to 1),
            recentRanks = listOf(1, 4, 2, 1),
        )

        assertEquals(4, statistics.matchCount)
        assertEquals(2.0, statistics.averageRank)
        assertEquals(listOf(0.5, 0.25, 0.0, 0.25), (1..4).map(statistics::rankRate))
        assertEquals(0.25, statistics.winRate)
        assertEquals(0.15, statistics.dealInRate)
    }

    /** 沒有對局時沒有任何比例。 */
    @Test
    fun `no match has no rates`() {
        val statistics = PlayerStatistics.EMPTY

        assertEquals(0, statistics.matchCount)
        assertNull(statistics.averageRank)
        assertNull(statistics.rankRate(1))
        assertNull(statistics.winRate)
        assertNull(statistics.dealInRate)
    }

    /** 互相矛盾的次數不能建立。 */
    @Test
    fun `inconsistent counts are rejected`() {
        assertFailsWith<IllegalArgumentException> { PlayerStatistics.EMPTY.copy(wonRoundCount = 1) }
        assertFailsWith<IllegalArgumentException> { PlayerStatistics.EMPTY.copy(recentRanks = listOf(1)) }
    }
}
