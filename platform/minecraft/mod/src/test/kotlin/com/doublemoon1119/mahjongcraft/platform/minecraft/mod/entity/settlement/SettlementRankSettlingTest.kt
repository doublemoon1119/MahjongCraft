package com.doublemoon1119.mahjongcraft.platform.minecraft.mod.entity.settlement

import kotlin.test.Test
import kotlin.test.assertEquals

/** 驗證排行榜哪些列播名次落定效果。 */
class SettlementRankSettlingTest {
    /** 名次數字改變的列會落定。 */
    @Test
    fun `test a changed rank settles`() {
        val rows = listOf(row("a", 30, 20, 1, 2), row("b", 20, 30, 2, 1), row("c", 10, 10, 3, 3))
        assertEquals(setOf("a", "b"), settled(rows))
    }

    /** 本局開始時大家同分，分數拉開後即使名次照座位順序沒變也會落定。 */
    @Test
    fun `test players leaving a tie settle even when their rank stays`() {
        val rows = listOf(row("east", 25, 33, 1, 1), row("south", 25, 25, 2, 2), row("west", 25, 25, 3, 3), row("north", 25, 17, 4, 4))
        assertEquals(setOf("east", "north"), settled(rows))
    }

    /** 本局結束後仍跟人同分、或本來就沒有同分且名次沒變的列不落定。 */
    @Test
    fun `test unchanged rows without a broken tie do not settle`() {
        val rows = listOf(row("a", 40, 45, 1, 1), row("b", 30, 30, 2, 2), row("c", 20, 20, 3, 3), row("d", 20, 15, 4, 4))
        assertEquals(setOf("c", "d"), settled(rows))
    }

    private fun settled(rows: List<WinSettlementRankingSnapshot>): Set<String> = SettlementRankSettling.settledRows(rows).mapTo(mutableSetOf()) { it.playerId }

    private fun row(id: String, previousScore: Int, currentScore: Int, previousRank: Int, currentRank: Int): WinSettlementRankingSnapshot = WinSettlementRankingSnapshot(
        playerId = id,
        seatIndex = previousRank - 1,
        isAi = false,
        previousScore = previousScore,
        currentScore = currentScore,
        previousRank = previousRank,
        currentRank = currentRank,
    )
}
