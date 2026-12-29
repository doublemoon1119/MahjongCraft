package com.doublemoon1119.mahjongcraft.platform.minecraft.mod.client.render.settlement

import com.doublemoon1119.mahjongcraft.platform.minecraft.mod.entity.settlement.WinSettlementRankingSnapshot
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertTrue

/** 驗證排名頁各列在名次變化途中的內容與位置。 */
class SettlementRankingRowTest {
    private val players = listOf(
        player(index = 2, previousScore = 20, currentScore = 20, previousRank = 3, currentRank = 3),
        player(index = 0, previousScore = 40, currentScore = 25, previousRank = 1, currentRank = 2),
        player(index = 1, previousScore = 30, currentScore = 45, previousRank = 2, currentRank = 1),
    )

    @Test
    fun `rows start in the previous order`() {
        val rows = SettlementRankingRow.of(players, progress = 0.0)
        assertEquals(listOf(1, 2, 3), rows.map { it.rank })
        assertEquals(listOf(40, 30, 20), rows.map { it.score })
        assertEquals(listOf(0L, 0L, 0L), rows.map { it.delta })
        assertEquals(listOf(0f, 1f, 2f), rows.map { it.offset })
    }

    @Test
    fun `rows end in the current order while keeping their reveal order`() {
        val rows = SettlementRankingRow.of(players, progress = 1.0)
        assertEquals(listOf(1, 2, 3), rows.map { it.player.previousRank })
        assertEquals(listOf(2, 1, 3), rows.map { it.rank })
        assertEquals(listOf(25, 45, 20), rows.map { it.score })
        assertEquals(listOf(-15L, 15L, 0L), rows.map { it.delta })
        assertEquals(listOf(1f, 0f, 2f), rows.map { it.offset })
    }

    @Test
    fun `rows that swap pass each other without moving the others`() {
        val (first, second, third) = SettlementRankingRow.of(players, progress = 0.1)
        assertEquals(0f, first.offset)
        assertTrue(second.offset > 0f && second.offset < 1f)
        assertEquals(2f, third.offset)

        val (passed, passing, last) = SettlementRankingRow.of(players, progress = 0.5)
        assertTrue(passed.offset > 0f && passed.offset < 1f)
        assertEquals(0f, passing.offset)
        assertEquals(2f, last.offset)
    }

    private fun player(index: Int, previousScore: Int, currentScore: Int, previousRank: Int, currentRank: Int): WinSettlementRankingSnapshot = WinSettlementRankingSnapshot(
        playerId = "00000000-0000-0000-0000-00000000000$index",
        seatIndex = index,
        isAi = false,
        previousScore = previousScore,
        currentScore = currentScore,
        previousRank = previousRank,
        currentRank = currentRank,
    )
}
