package com.doublemoon1119.mahjongcraft.platform.minecraft.mod.entity.settlement

import kotlin.test.Test
import kotlin.test.assertEquals

/** 驗證排行榜哪些列播名次落定效果。 */
class SettlementRankSettlingTest {
    /** 名次數字改變的列會落定。 */
    @Test
    fun `test a changed rank settles`() {
        val rows = listOf(Row("a", 30, 20, 1, 2), Row("b", 20, 30, 2, 1), Row("c", 10, 10, 3, 3))
        assertEquals(setOf("a", "b"), settled(rows))
    }

    /** 本局開始時大家同分，分數拉開後即使名次照座位順序沒變也會落定。 */
    @Test
    fun `test players leaving a tie settle even when their rank stays`() {
        val rows = listOf(Row("east", 25, 33, 1, 1), Row("south", 25, 25, 2, 2), Row("west", 25, 25, 3, 3), Row("north", 25, 17, 4, 4))
        assertEquals(setOf("east", "north"), settled(rows))
    }

    /** 本局結束後仍跟人同分、或本來就沒有同分且名次沒變的列不落定。 */
    @Test
    fun `test unchanged rows without a broken tie do not settle`() {
        val rows = listOf(Row("a", 40, 45, 1, 1), Row("b", 30, 30, 2, 2), Row("c", 20, 20, 3, 3), Row("d", 20, 15, 4, 4))
        assertEquals(setOf("c", "d"), settled(rows))
    }

    private fun settled(rows: List<Row>): Set<String> = SettlementRankSettling.settledRows(
        rows = rows,
        previousScore = Row::previousScore,
        currentScore = Row::currentScore,
        previousRank = Row::previousRank,
        currentRank = Row::currentRank,
    ).mapTo(mutableSetOf(), Row::id)

    /**
     * 測試用的排行列。
     *
     * @property id 列的名稱。
     * @property previousScore 本局開始時的分數。
     * @property currentScore 本局結束後的分數。
     * @property previousRank 本局開始時的名次。
     * @property currentRank 本局結束後的名次。
     */
    private data class Row(val id: String, val previousScore: Int, val currentScore: Int, val previousRank: Int, val currentRank: Int)
}
