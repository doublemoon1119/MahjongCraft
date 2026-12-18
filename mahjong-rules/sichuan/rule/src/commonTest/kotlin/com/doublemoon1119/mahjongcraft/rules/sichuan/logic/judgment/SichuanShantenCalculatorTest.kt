package com.doublemoon1119.mahjongcraft.rules.sichuan.logic.judgment

import com.doublemoon1119.mahjongcraft.logic.base.Hand
import com.doublemoon1119.mahjongcraft.logic.base.MeldType
import com.doublemoon1119.mahjongcraft.logic.base.Tile
import com.doublemoon1119.mahjongcraft.logic.judgment.ShantenResult
import com.doublemoon1119.mahjongcraft.testing.logic.base.FakeIdentifiedTileFactory
import com.doublemoon1119.mahjongcraft.testing.logic.base.FakeMeldFactory
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertIs

/** 驗證四川麻將的標準型、七對（含四張相同的牌）與聽牌列表。 */
class SichuanShantenCalculatorTest {
    private val withSevenPairs = SichuanShantenCalculator(sevenPairs = true)
    private val withoutSevenPairs = SichuanShantenCalculator(sevenPairs = false)

    /** 四組面子加一對將就是和牌。 */
    @Test
    fun `four sets and a pair complete the hand`() {
        val hand = hand("123m 456m 789m 234p 55p")

        assertEquals(ShantenResult.Complete, withoutSevenPairs.calculate(hand))
    }

    /** 副露的面子也算進四組面子。 */
    @Test
    fun `exposed melds count toward the four sets`() {
        val pon = FakeMeldFactory.create(MeldType.Pon, tiles("999s"))
        val hand = hand("123m 456m 789m 55p").copy(melds = listOf(pon))

        assertEquals(ShantenResult.Complete, withoutSevenPairs.calculate(hand))
    }

    /** 七對承認時，四張相同的牌算兩對。 */
    @Test
    fun `four identical tiles count as two pairs`() {
        val hand = hand("1111m 22m 33m 44p 55p 66s")

        assertEquals(ShantenResult.Complete, withSevenPairs.calculate(hand))
        assertIs<ShantenResult.NotTenpai>(withoutSevenPairs.calculate(hand))
    }

    /** 七對聽牌時可以聽自己手上已有三張的牌，湊成四張算兩對。 */
    @Test
    fun `seven pairs can wait on a third copy`() {
        val hand = hand("111m 22m 33m 44p 55p 66s")

        assertEquals(ShantenResult.Tenpai(listOf(Tile.Numeric(Tile.Suit.Character, 1))), withSevenPairs.calculate(hand))
    }

    /** 標準型的聽牌列出所有能和的牌。 */
    @Test
    fun `standard waits list every completing tile`() {
        val hand = hand("123m 456m 789m 23p 55s")

        assertEquals(
            expected = ShantenResult.Tenpai(listOf(Tile.Numeric(Tile.Suit.Dot, 1), Tile.Numeric(Tile.Suit.Dot, 4))),
            actual = withoutSevenPairs.calculate(hand),
        )
    }

    /** 有副露時不能做七對。 */
    @Test
    fun `seven pairs need a concealed hand`() {
        val pon = FakeMeldFactory.create(MeldType.Pon, tiles("999s"))
        val hand = hand("11m 22m 33p 44p 5p").copy(melds = listOf(pon))

        assertIs<ShantenResult.NotTenpai>(withSevenPairs.calculate(hand))
    }

    /** 打三張後手上 10 張，三組面子加一對將就是和牌。 */
    @Test
    fun `three sets and a pair complete a hand after discarding three`() {
        val calculator = SichuanShantenCalculator(sevenPairs = false, targetMelds = 3)

        assertEquals(ShantenResult.Complete, calculator.calculate(hand("123m 456m 789m 55p")))
        assertEquals(ShantenResult.Tenpai(listOf(Tile.Numeric(Tile.Suit.Dot, 5))), calculator.calculate(hand("123m 456m 789m 5p")))
    }

    /**
     * 依簡寫建立手牌，例如 `123m 55p`：數字後接 m（萬）、p（筒）或 s（條）。
     *
     * @param notation 牌的簡寫。
     * @return 立牌為這些牌的手牌。
     */
    private fun hand(notation: String): Hand = Hand(tiles = tiles(notation))

    /**
     * 依簡寫建立牌。
     *
     * @param notation 牌的簡寫。
     * @return 牌。
     */
    private fun tiles(notation: String) = notation.split(" ").flatMap { group ->
        val suit = when (group.last()) {
            'm' -> Tile.Suit.Character
            'p' -> Tile.Suit.Dot
            else -> Tile.Suit.Bamboo
        }
        group.dropLast(1).map { FakeIdentifiedTileFactory.create(Tile.Numeric(suit, it.digitToInt())) }
    }
}
