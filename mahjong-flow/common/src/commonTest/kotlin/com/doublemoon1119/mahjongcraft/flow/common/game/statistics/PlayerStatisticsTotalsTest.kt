package com.doublemoon1119.mahjongcraft.flow.common.game.statistics

import com.doublemoon1119.mahjongcraft.flow.common.game.statistics.platform.PlayerStatistics
import com.doublemoon1119.mahjongcraft.flow.common.game.statistics.platform.PlayerStatisticsItemCount
import com.doublemoon1119.mahjongcraft.flow.common.game.statistics.platform.toTotals
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.uuid.Uuid

/** 驗證提供給擴充的累計與玩家的對局數據一致。 */
class PlayerStatisticsTotalsTest {
    /** 各數字與項目照原樣提供，對局數為各名次的合計。 */
    @Test
    fun `totals carry every count`() {
        val playerId = Uuid.random()

        val totals = PlayerStatistics(
            playerCount = 4,
            roundCount = 40,
            wonRoundCount = 9,
            selfDrawnRoundCount = 4,
            dealtInRoundCount = 5,
            matchCountByRank = mapOf(1 to 2, 3 to 1),
            recentRanks = listOf(1, 3, 1),
            items = mapOf("test:points" to PlayerStatisticsItemCount(total = 9_000, base = 2)),
            patternCounts = mapOf("test:pattern" to 3),
        ).toTotals(playerId, "test:rule")

        assertEquals(playerId, totals.playerId)
        assertEquals("test:rule", totals.ruleModuleId)
        assertEquals(3, totals.matchCount)
        assertEquals(listOf(40, 9, 4, 5), listOf(totals.roundCount, totals.wonRoundCount, totals.selfDrawnRoundCount, totals.dealtInRoundCount))
        assertEquals(mapOf(1 to 2, 3 to 1), totals.matchCountByRank)
        assertEquals(mapOf("test:pattern" to 3), totals.patternCounts)
        assertEquals(mapOf("test:points" to (9_000L to 2L)), totals.items.mapValues { (_, item) -> item.total to item.base })
    }
}
