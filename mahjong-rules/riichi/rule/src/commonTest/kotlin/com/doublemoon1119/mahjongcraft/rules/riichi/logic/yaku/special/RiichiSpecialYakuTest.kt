package com.doublemoon1119.mahjongcraft.rules.riichi.logic.yaku.special

import com.doublemoon1119.mahjongcraft.logic.base.MeldType
import com.doublemoon1119.mahjongcraft.logic.base.RelativeDirection
import com.doublemoon1119.mahjongcraft.logic.base.Tile
import com.doublemoon1119.mahjongcraft.rules.riichi.logic.scoring.RiichiHandValueCalculator
import com.doublemoon1119.mahjongcraft.rules.riichi.logic.yaku.RiichiHandValueCalculatorTestBase
import com.doublemoon1119.mahjongcraft.rules.riichi.logic.yaku.RiichiYakuType
import com.doublemoon1119.mahjongcraft.rules.riichi.testing.FakeRiichiHandValueContextFactory
import com.doublemoon1119.mahjongcraft.testing.logic.base.FakeHandFactory
import com.doublemoon1119.mahjongcraft.testing.logic.base.FakeIdentifiedTileFactory
import com.doublemoon1119.mahjongcraft.testing.logic.base.FakeMeldFactory
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNull

/**
 * 立直麻將手牌番數計算機之特殊役種測試。
 *
 * 測試內容涵蓋立直、一發、嶺上花、海底撈月、河底撈魚、槓槓、搶槓等役種。
 *
 * @see RiichiHandValueCalculator
 */
class RiichiSpecialYakuTest : RiichiHandValueCalculatorTestBase() {

    /** 建立用於一般特殊役種測試的基礎手牌。 */
    private fun createBasicHand(): List<Tile> = listOf(
        Tile.Numeric(Tile.Suit.Character, 1),
        Tile.Numeric(Tile.Suit.Character, 1),
        Tile.Numeric(Tile.Suit.Character, 2),
        Tile.Numeric(Tile.Suit.Character, 3),
        Tile.Numeric(Tile.Suit.Character, 4),
        Tile.Numeric(Tile.Suit.Character, 5),
        Tile.Numeric(Tile.Suit.Character, 6),
        Tile.Numeric(Tile.Suit.Character, 7),
        Tile.Numeric(Tile.Suit.Character, 8),
        Tile.Numeric(Tile.Suit.Character, 9),
        Tile.Numeric(Tile.Suit.Dot, 1),
        Tile.Numeric(Tile.Suit.Dot, 1),
        Tile.Numeric(Tile.Suit.Dot, 1),
    )

    /**
     * 測試立直役種。
     *
     * 宣告立直，應獲得 1 翻。
     */
    @Test
    fun `test riichi yaku`() {
        val hand = FakeHandFactory.create(createBasicHand())
        val winningTile = Tile.Numeric(Tile.Suit.Character, 1)

        val context = FakeRiichiHandValueContextFactory.create(hand, winningTile, isTsumo = true, isRiichi = true)
        val result = calculator.calculate(context)

        val riichiResult = result.yakuResults.find { it.yaku == RiichiYakuType.Riichi }
        assertEquals(1, riichiResult?.han, "Riichi should be 1 han")
    }

    /**
     * 測試雙立直役種。
     *
     * 宣告雙立直，應獲得 2 翻。
     */
    @Test
    fun `test double riichi yaku`() {
        val hand = FakeHandFactory.create(createBasicHand())
        val winningTile = Tile.Numeric(Tile.Suit.Character, 1)

        val context = FakeRiichiHandValueContextFactory.create(hand, winningTile, isTsumo = true, isRiichi = true, isDoubleRiichi = true)
        val result = calculator.calculate(context)

        val riichiResult = result.yakuResults.find { it.yaku == RiichiYakuType.Riichi }
        assertNull(riichiResult, "Should be double riichi, not riichi")

        val doubleRiichiResult = result.yakuResults.find { it.yaku == RiichiYakuType.DoubleRiichi }
        assertEquals(2, doubleRiichiResult?.han, "Double Riichi should be 2 han")
    }

    /**
     * 測試一發役種。
     *
     * 應用一發，應獲得 1 翻。
     */
    @Test
    fun `test ippatsu yaku`() {
        val hand = FakeHandFactory.create(createBasicHand())
        val winningTile = Tile.Numeric(Tile.Suit.Character, 1)

        val context = FakeRiichiHandValueContextFactory.create(hand, winningTile, isTsumo = true, isRiichi = true, isIppatsu = true)
        val result = calculator.calculate(context)

        val ippatsuResult = result.yakuResults.find { it.yaku == RiichiYakuType.Ippatsu }
        assertEquals(1, ippatsuResult?.han, "Ippatsu should be 1 han")
    }

    /**
     * 測試嶺上花役種。
     *
     * 嶺上花，應獲得 1 翻。
     */
    @Test
    fun `test rinshan kaihou yaku`() {
        val hand = FakeHandFactory.create(createBasicHand())
        val winningTile = Tile.Numeric(Tile.Suit.Character, 1)

        val context = FakeRiichiHandValueContextFactory.create(hand, winningTile, isTsumo = true, isRinshanKaihou = true)
        val result = calculator.calculate(context)

        val rinshanResult = result.yakuResults.find { it.yaku == RiichiYakuType.RinshanKaihou }
        assertEquals(1, rinshanResult?.han, "Rinshan Kaihou should be 1 han")
    }

    /**
     * 測試海底撈月役種。
     *
     * 自摸海底摸牌，應獲得 1 翻。
     */
    @Test
    fun `test haitei yaku`() {
        val hand = FakeHandFactory.create(createBasicHand())
        val winningTile = Tile.Numeric(Tile.Suit.Character, 1)

        val context = FakeRiichiHandValueContextFactory.create(hand, winningTile, isTsumo = true, isLastDraw = true)
        val result = calculator.calculate(context)

        val haiteiResult = result.yakuResults.find { it.yaku == RiichiYakuType.Haitei }
        assertEquals(1, haiteiResult?.han, "Haitei should be 1 han")
    }

    /**
     * 測試河底撈魚役種。
     *
     * 榮和海底牌，應獲得 1 翻。
     */
    @Test
    fun `test houtei yaku`() {
        val hand = FakeHandFactory.create(createBasicHand())
        val winningTile = Tile.Numeric(Tile.Suit.Character, 1)

        val context = FakeRiichiHandValueContextFactory.create(hand, winningTile, isTsumo = false, isLastDiscard = true)
        val result = calculator.calculate(context)

        val houteiResult = result.yakuResults.find { it.yaku == RiichiYakuType.Houtei }
        assertEquals(1, houteiResult?.han, "Houtei should be 1 han")
    }

    /**
     * 測試搶槓役種。
     *
     * 搶槓，應獲得 1 翻。
     */
    @Test
    fun `test robbing kan yaku`() {
        val hand = FakeHandFactory.create(createBasicHand())
        val winningTile = Tile.Numeric(Tile.Suit.Character, 1)

        val context = FakeRiichiHandValueContextFactory.create(hand, winningTile, isTsumo = false, isRobbingKan = true)
        val result = calculator.calculate(context)

        val chankanResult = result.yakuResults.find { it.yaku == RiichiYakuType.Chankan }
        assertEquals(1, chankanResult?.han, "Robbing Kan should give 1 han")
    }

    /**
     * 測試門前清自摸役種。
     *
     * 門前清自摸，應獲得 1 翻。
     */
    @Test
    fun `test menzen tsumo yaku`() {
        val hand = FakeHandFactory.create(createBasicHand())
        val winningTile = Tile.Numeric(Tile.Suit.Character, 1)

        val context = FakeRiichiHandValueContextFactory.create(hand, winningTile, isTsumo = true, isMenzen = true)
        val result = calculator.calculate(context)

        val menzenTsumoResult = result.yakuResults.find { it.yaku == RiichiYakuType.MenzenTsumo }
        assertEquals(1, menzenTsumoResult?.han, "MenzenTsumo should be 1 han")
    }

    /**
     * 測試門前清自摸役種 - 非自摸不成立。
     *
     * 榮和時不應獲得門前清自摸。
     */
    @Test
    fun `test menzen tsumo not valid for ron`() {
        val hand = FakeHandFactory.create(createBasicHand())
        val winningTile = Tile.Numeric(Tile.Suit.Character, 1)

        val context = FakeRiichiHandValueContextFactory.create(hand, winningTile, isTsumo = false, isMenzen = true)
        val result = calculator.calculate(context)

        val menzenTsumoResult = result.yakuResults.find { it.yaku == RiichiYakuType.MenzenTsumo }
        assertEquals(null, menzenTsumoResult, "MenzenTsumo should not be valid for Ron")
    }

    /**
     * 測試門前清自摸役種 - 副露不成立。
     *
     * 副露時不應獲得門前清自摸。
     */
    @Test
    fun `test menzen tsumo not valid with meld`() {
        val hand = FakeHandFactory.create(
            tiles = listOf(
                Tile.Numeric(Tile.Suit.Character, 2),
                Tile.Numeric(Tile.Suit.Character, 3),
                Tile.Numeric(Tile.Suit.Character, 4),
                Tile.Numeric(Tile.Suit.Character, 5),
                Tile.Numeric(Tile.Suit.Character, 6),
                Tile.Numeric(Tile.Suit.Character, 7),
                Tile.Numeric(Tile.Suit.Character, 8),
                Tile.Numeric(Tile.Suit.Character, 9),
                Tile.Numeric(Tile.Suit.Character, 5),
                Tile.Numeric(Tile.Suit.Character, 5),
            ),
            melds = listOf(
                element = FakeMeldFactory.create(
                    type = MeldType.Pon,
                    tiles = listOf(
                        FakeIdentifiedTileFactory.create(Tile.Numeric(Tile.Suit.Character, 1)),
                        FakeIdentifiedTileFactory.create(Tile.Numeric(Tile.Suit.Character, 1)),
                        FakeIdentifiedTileFactory.create(Tile.Numeric(Tile.Suit.Character, 1)),
                    ),
                    sourceDirection = RelativeDirection.Left,
                ),
            ),
        )
        val winningTile = Tile.Numeric(Tile.Suit.Character, 9)
        val context = FakeRiichiHandValueContextFactory.create(hand, winningTile, isTsumo = true, isMenzen = false)
        val result = calculator.calculate(context)

        val menzenTsumoResult = result.yakuResults.find { it.yaku == RiichiYakuType.MenzenTsumo }
        assertEquals(null, menzenTsumoResult, "MenzenTsumo should not be valid with meld")
    }
}
