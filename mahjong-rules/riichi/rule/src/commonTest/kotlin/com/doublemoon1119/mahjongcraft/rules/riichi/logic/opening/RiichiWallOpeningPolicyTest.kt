package com.doublemoon1119.mahjongcraft.rules.riichi.logic.opening

import com.doublemoon1119.mahjongcraft.logic.base.DiceRollResult
import com.doublemoon1119.mahjongcraft.logic.table.layout.WallOpening
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFailsWith

/** 驗證四人日本麻將的雙骰牌牆開門公式。 */
class RiichiWallOpeningPolicyTest {
    /** 驗證雙骰全部可能總和都從莊家逆時針數。面序號是順時針編號，下家面前是 3、上家面前是 1。 */
    @Test
    fun `dice totals count the players counter clockwise from the dealer`() {
        val expectedSideOffsets = mapOf(
            2 to 3,
            3 to 2,
            4 to 1,
            5 to 0,
            6 to 3,
            7 to 2,
            8 to 1,
            9 to 0,
            10 to 3,
            11 to 2,
            12 to 1,
        )

        expectedSideOffsets.forEach { (total, expectedSideOffset) ->
            val opening = RiichiWallOpeningPolicy.resolve(diceRollWithTotal(total))

            assertEquals(expectedSideOffset, opening.wallSideOffsetFromDealer, "Unexpected wall side for total $total")
            assertEquals(total, opening.stacksFromRight, "Unexpected stack count for total $total")
        }
    }

    /** 驗證規則範例中的八點會落在上家面前的牌牆，並從右側數八墩。 */
    @Test
    fun `dice total eight resolves the documented opening`() {
        assertEquals(
            expected = WallOpening(wallSideOffsetFromDealer = 1, stacksFromRight = 8),
            actual = RiichiWallOpeningPolicy.resolve(DiceRollResult.of(listOf(3, 5))),
        )
    }

    /** 驗證四人日本麻將不接受非雙骰結果。 */
    @Test
    fun `riichi opening rejects a non double dice result`() {
        assertFailsWith<IllegalArgumentException> {
            RiichiWallOpeningPolicy.resolve(DiceRollResult.of(listOf(6)))
        }
        assertFailsWith<IllegalArgumentException> {
            RiichiWallOpeningPolicy.resolve(DiceRollResult.of(listOf(1, 2, 3)))
        }
    }

    /**
     * 建立具有指定總和的合法雙骰結果。
     *
     * @param total 兩顆六面骰的總點數，範圍為 2..12。
     * @return 個別點數總和等於 [total] 的雙骰結果。
     */
    private fun diceRollWithTotal(total: Int): DiceRollResult {
        val first = (total - 6).coerceAtLeast(1)
        return DiceRollResult.of(listOf(first, total - first))
    }
}
