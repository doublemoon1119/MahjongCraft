package com.doublemoon1119.mahjongcraft.rules.riichi.logic.yaku.standard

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

/**
 * 一氣通貫 (Ittsuu) 役種測試。
 *
 * @see RiichiHandValueCalculator
 */
class RiichiIttsuuTest : RiichiHandValueCalculatorTestBase() {

    /**
     * 測試一氣通貫。
     *
     * 手牌包含萬子 123、456、789，門前清應獲得 2 翻。
     */
    @Test
    fun `test ittsuu menzen`() {
        val hand = FakeHandFactory.create(
            tiles = listOf(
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
                Tile.Numeric(Tile.Suit.Dot, 2),
            ),
        )
        val winningTile = Tile.Numeric(Tile.Suit.Dot, 2)

        val context = FakeRiichiHandValueContextFactory.create(hand, winningTile, isTsumo = true, isMenzen = true)
        val result = calculator.calculate(context)

        val ittsuuResult = result.yakuResults.find { it.yaku == RiichiYakuType.Ittsuu }
        assertEquals(2, ittsuuResult?.han, "Ittsuu should be 2 han for menzen")
    }

    /**
     * 測試一氣通貫 - 有副露。
     *
     * 有副露時應獲得 1 翻。
     */
    @Test
    fun `test ittsuu with fuuro`() {
        val hand = FakeHandFactory.create(
            tiles = listOf(
                Tile.Numeric(Tile.Suit.Character, 1),
                Tile.Numeric(Tile.Suit.Character, 2),
                Tile.Numeric(Tile.Suit.Character, 3),
                Tile.Numeric(Tile.Suit.Character, 4),
                Tile.Numeric(Tile.Suit.Character, 5),
                Tile.Numeric(Tile.Suit.Character, 6),
                Tile.Numeric(Tile.Suit.Character, 7),
                Tile.Numeric(Tile.Suit.Character, 8),
                Tile.Numeric(Tile.Suit.Character, 9),
                Tile.Numeric(Tile.Suit.Dot, 2),
            ),
            melds = listOf(
                element = FakeMeldFactory.create(
                    type = MeldType.Pon,
                    tiles = listOf(
                        FakeIdentifiedTileFactory.create(Tile.Numeric(Tile.Suit.Dot, 1)),
                        FakeIdentifiedTileFactory.create(Tile.Numeric(Tile.Suit.Dot, 1)),
                        FakeIdentifiedTileFactory.create(Tile.Numeric(Tile.Suit.Dot, 1)),
                    ),
                    sourceDirection = RelativeDirection.Across,
                ),
            ),
        )
        val winningTile = Tile.Numeric(Tile.Suit.Dot, 2)

        val context = FakeRiichiHandValueContextFactory.create(hand, winningTile, isTsumo = true, isMenzen = false)
        val result = calculator.calculate(context)

        val ittsuuResult = result.yakuResults.find { it.yaku == RiichiYakuType.Ittsuu }
        assertEquals(1, ittsuuResult?.han, "Ittsuu should be 1 han with fuuro")
    }
}
