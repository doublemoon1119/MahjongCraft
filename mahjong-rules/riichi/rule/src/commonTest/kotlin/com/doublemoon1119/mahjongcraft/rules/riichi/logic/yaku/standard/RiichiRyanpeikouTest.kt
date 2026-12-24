package com.doublemoon1119.mahjongcraft.rules.riichi.logic.yaku.standard

import com.doublemoon1119.mahjongcraft.logic.base.Tile
import com.doublemoon1119.mahjongcraft.rules.riichi.logic.scoring.RiichiHandValueResult
import com.doublemoon1119.mahjongcraft.rules.riichi.logic.yaku.RiichiHandValueCalculatorTestBase
import com.doublemoon1119.mahjongcraft.rules.riichi.logic.yaku.RiichiYakuType
import com.doublemoon1119.mahjongcraft.rules.riichi.testing.FakeRiichiHandValueContextFactory
import com.doublemoon1119.mahjongcraft.testing.logic.base.FakeHandFactory
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNull

/** 兩杯口的成立條件。 */
class RiichiRyanpeikouTest : RiichiHandValueCalculatorTestBase() {
    /** 兩組不同的相同順子成立兩杯口，不另外計一杯口。 */
    @Test
    fun `two different pairs of identical sequences are ryanpeikou`() {
        assertRyanpeikou(calculate(listOf(2, 2, 3, 3, 4, 4, 6, 6, 7, 7, 8, 8)))
    }

    /** 四個順子全部相同時也成立兩杯口。 */
    @Test
    fun `four identical sequences are ryanpeikou`() {
        assertRyanpeikou(calculate(listOf(2, 2, 2, 2, 3, 3, 3, 3, 4, 4, 4, 4)))
    }

    /** 只有一組相同順子時是一杯口。 */
    @Test
    fun `one pair of identical sequences is only iipeikou`() {
        val result = calculate(listOf(2, 2, 3, 3, 4, 4, 5, 6, 7, 6, 7, 8))

        assertEquals(1, result.yakuResults.find { it.yaku == RiichiYakuType.Iipeikou }?.han)
        assertNull(result.yakuResults.find { it.yaku == RiichiYakuType.Ryanpeikou })
    }

    /**
     * 確認計入兩杯口 3 翻而沒有一杯口。
     *
     * @param result 計算結果。
     */
    private fun assertRyanpeikou(result: RiichiHandValueResult) {
        assertEquals(3, result.yakuResults.find { it.yaku == RiichiYakuType.Ryanpeikou }?.han)
        assertNull(result.yakuResults.find { it.yaku == RiichiYakuType.Iipeikou })
    }

    /**
     * 計算十二張萬子加單騎五筒，榮和五筒的結果。
     *
     * @param characters 萬子的數字。
     * @return 計算結果。
     */
    private fun calculate(characters: List<Int>): RiichiHandValueResult {
        val pair = Tile.Numeric(Tile.Suit.Dot, 5)
        val hand = FakeHandFactory.create(tiles = characters.map { Tile.Numeric(Tile.Suit.Character, it) } + pair)
        return calculator.calculate(FakeRiichiHandValueContextFactory.create(hand, pair, isTsumo = false))
    }
}
