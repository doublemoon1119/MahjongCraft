package com.doublemoon1119.mahjongcraft.platform.minecraft.table.info

import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFailsWith

/** 驗證玩家資訊上短暫顯示的分數增減。 */
class MahjongPlayerScoreChangeTest {
    /** 只在顯示期間內顯示，結束時刻不含在內。 */
    @Test
    fun `a change is shown only during its window`() {
        val changes = listOf(MahjongPlayerScoreChange(seatIndex = 0, delta = 1000, startGameTime = 10L, endGameTime = 20L, reasonId = "a"))

        assertEquals(emptyList(), changes.shownChangesFor(0, 9L))
        assertEquals(listOf("a" to 1000), changes.shownChangesFor(0, 10L))
        assertEquals(listOf("a" to 1000), changes.shownChangesFor(0, 19L))
        assertEquals(emptyList(), changes.shownChangesFor(0, 20L))
        assertEquals(emptyList(), changes.shownChangesFor(1, 15L))
    }

    /** 同一原因同時顯示多筆時加總，加總為 0 時不列；不同原因依開始先後各列一項。 */
    @Test
    fun `overlapping changes are summed per reason`() {
        val changes = listOf(
            MahjongPlayerScoreChange(seatIndex = 0, delta = 500, startGameTime = 10L, endGameTime = 40L, reasonId = "b"),
            MahjongPlayerScoreChange(seatIndex = 0, delta = 1000, startGameTime = 0L, endGameTime = 30L, reasonId = "a"),
            MahjongPlayerScoreChange(seatIndex = 0, delta = 200, startGameTime = 5L, endGameTime = 30L, reasonId = "a"),
            MahjongPlayerScoreChange(seatIndex = 1, delta = 700, startGameTime = 0L, endGameTime = 30L, reasonId = "c"),
            MahjongPlayerScoreChange(seatIndex = 1, delta = -700, startGameTime = 0L, endGameTime = 30L, reasonId = "c"),
        )

        assertEquals(listOf("a" to 1200, "b" to 500), changes.shownChangesFor(0, 15L))
        assertEquals(listOf("b" to 500), changes.shownChangesFor(0, 35L))
        assertEquals(emptyList(), changes.shownChangesFor(1, 15L))
    }

    /** 增減為 0 或顯示期間不為正時拒絕建立。 */
    @Test
    fun `invalid changes are rejected`() {
        assertFailsWith<IllegalArgumentException> { MahjongPlayerScoreChange(0, 0, 0L, 10L, "a") }
        assertFailsWith<IllegalArgumentException> { MahjongPlayerScoreChange(0, 100, 10L, 10L, "a") }
    }
}
