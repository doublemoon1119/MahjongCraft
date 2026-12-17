package com.doublemoon1119.mahjongcraft.rules.riichi.logic.yaku.yakuman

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
import kotlin.test.assertFalse
import kotlin.test.assertTrue

/**
 * 小四喜與大四喜役種檢測測試。
 *
 * 測試以下役種：
 * - 小四喜 (Shousuushii) - 役滿
 * - 大四喜 (Daisuushii) - 雙倍役滿
 *
 * @see calculateRiichiSuushii
 * @see RiichiHandValueCalculator
 */
class RiichiSuushiiTest : RiichiHandValueCalculatorTestBase() {

    /**
     * 測試小四喜 - 南風作為雀頭。
     *
     * 手牌：南、東東東、西西西、北北北、123m（13 張）
     * 胡牌：南
     */
    @Test
    fun `test shousuushii with south pair`() {
        val hand = FakeHandFactory.create(
            tiles = listOf(
                // 聽牌：南
                Tile.Honor.South,
                // 東刻子
                Tile.Honor.East,
                Tile.Honor.East,
                Tile.Honor.East,
                // 西刻子
                Tile.Honor.West,
                Tile.Honor.West,
                Tile.Honor.West,
                // 北刻子
                Tile.Honor.North,
                Tile.Honor.North,
                Tile.Honor.North,
                // 順子
                Tile.Numeric(Tile.Suit.Character, 1),
                Tile.Numeric(Tile.Suit.Character, 2),
                Tile.Numeric(Tile.Suit.Character, 3),
            ),
        )
        val winningTile = Tile.Honor.South

        val context = FakeRiichiHandValueContextFactory.create(hand, winningTile, isTsumo = true)
        val result = calculator.calculate(context)

        assertTrue(result.isYakuman, "Should be yakuman")
        assertTrue(
            actual = result.yakuResults.any { it.yaku == RiichiYakuType.Shousuushii },
            message = "Should contain Shousuushii, got: ${result.yakuResults.map { it.yaku }}",
        )
    }

    /**
     * 測試小四喜 - 北風作為雀頭，且含副露。
     *
     * 手牌：北、東東東(副露)、西西西、南南南、123m（13 張）
     * 胡牌：北
     */
    @Test
    fun `test shousuushii with north pair and fuuro`() {
        val hand = FakeHandFactory.create(
            tiles = listOf(
                // 聽牌：北
                Tile.Honor.North,
                // 南刻子
                Tile.Honor.South,
                Tile.Honor.South,
                Tile.Honor.South,
                // 西刻子
                Tile.Honor.West,
                Tile.Honor.West,
                Tile.Honor.West,
                // 順子
                Tile.Numeric(Tile.Suit.Character, 1),
                Tile.Numeric(Tile.Suit.Character, 2),
                Tile.Numeric(Tile.Suit.Character, 3),
            ),
            melds = listOf(
                // 副露：東刻子
                element = FakeMeldFactory.create(
                    type = MeldType.Pon,
                    tiles = listOf(
                        FakeIdentifiedTileFactory.create(Tile.Honor.East),
                        FakeIdentifiedTileFactory.create(Tile.Honor.East),
                        FakeIdentifiedTileFactory.create(Tile.Honor.East),
                    ),
                    sourceDirection = RelativeDirection.Across,
                ),
            ),
        )
        val winningTile = Tile.Honor.North

        val context = FakeRiichiHandValueContextFactory.create(hand, winningTile, isTsumo = true)
        val result = calculator.calculate(context)

        assertTrue(result.isYakuman, "Should be yakuman")
        assertTrue(
            actual = result.yakuResults.any { it.yaku == RiichiYakuType.Shousuushii },
            message = "Should contain Shousuushii, got: ${result.yakuResults.map { it.yaku }}",
        )
    }

    /**
     * 測試小四喜 - 南風作為雀頭。
     *
     * 手牌：東東東 南南 西西西 11m(雀頭) 234s -> 不是小四喜
     * 胡牌：南
     */
    @Test
    fun `test not shousuushii with three wind kotsu but non-wind pair`() {
        val hand = FakeHandFactory.create(
            tiles = listOf(
                // 聽牌：南
                Tile.Honor.South,
                Tile.Honor.South,
                // 東刻子
                Tile.Honor.East,
                Tile.Honor.East,
                Tile.Honor.East,
                // 西刻子
                Tile.Honor.West,
                Tile.Honor.West,
                Tile.Honor.West,
                // 順子
                Tile.Numeric(Tile.Suit.Bamboo, 2),
                Tile.Numeric(Tile.Suit.Bamboo, 3),
                Tile.Numeric(Tile.Suit.Bamboo, 4),
                // 雀頭
                Tile.Numeric(Tile.Suit.Character, 1),
                Tile.Numeric(Tile.Suit.Character, 1),
            ),
        )
        val winningTile = Tile.Honor.South

        val context = FakeRiichiHandValueContextFactory.create(hand, winningTile, isTsumo = true)
        val result = calculator.calculate(context)

        assertFalse(result.isYakuman, "Should not be yakuman")
        assertFalse(
            actual = result.yakuResults.any { it.yaku == RiichiYakuType.Shousuushii },
            message = "Should not contain Shousuushii, got: ${result.yakuResults.map { it.yaku }}",
        )
    }

    /**
     * 測試大四喜。
     *
     * 手牌：南南、東東東、西西西、北北北、11m（13 張）
     * 胡牌：南
     */
    @Test
    fun `test daisuushi`() {
        val hand = FakeHandFactory.create(
            tiles = listOf(
                // 聽牌：南
                Tile.Honor.South,
                Tile.Honor.South,
                // 東刻子
                Tile.Honor.East,
                Tile.Honor.East,
                Tile.Honor.East,
                // 西刻子
                Tile.Honor.West,
                Tile.Honor.West,
                Tile.Honor.West,
                // 北刻子
                Tile.Honor.North,
                Tile.Honor.North,
                Tile.Honor.North,
                // 雀頭
                Tile.Numeric(Tile.Suit.Character, 1),
                Tile.Numeric(Tile.Suit.Character, 1),
            ),
        )
        val winningTile = Tile.Honor.South

        val context = FakeRiichiHandValueContextFactory.create(hand, winningTile, isTsumo = false)
        val result = calculator.calculate(context)

        assertTrue(result.isYakuman, "Should be yakuman")
        assertTrue(
            actual = result.yakuResults.any { it.yaku == RiichiYakuType.Daisuushii },
            message = "Should contain Daisuushii, got: ${result.yakuResults.map { it.yaku }}",
        )
    }

    /**
     * 測試大四喜 - 含副露。
     *
     * 手牌：北北、東東東(副露)、西西西、南南南、11m（13 張）
     * 胡牌：北
     */
    @Test
    fun `test daisuushi with fuuro`() {
        val hand = FakeHandFactory.create(
            tiles = listOf(
                // 聽牌：北
                Tile.Honor.North,
                Tile.Honor.North,
                // 南刻子
                Tile.Honor.South,
                Tile.Honor.South,
                Tile.Honor.South,
                // 西刻子
                Tile.Honor.West,
                Tile.Honor.West,
                Tile.Honor.West,
                // 雀頭
                Tile.Numeric(Tile.Suit.Character, 1),
                Tile.Numeric(Tile.Suit.Character, 1),
            ),
            melds = listOf(
                // 副露：東刻子
                element = FakeMeldFactory.create(
                    type = MeldType.Pon,
                    tiles = listOf(
                        FakeIdentifiedTileFactory.create(Tile.Honor.East),
                        FakeIdentifiedTileFactory.create(Tile.Honor.East),
                        FakeIdentifiedTileFactory.create(Tile.Honor.East),
                    ),
                    sourceDirection = RelativeDirection.Across,
                ),
            ),
        )
        val winningTile = Tile.Honor.North

        val context = FakeRiichiHandValueContextFactory.create(hand, winningTile, isTsumo = true)
        val result = calculator.calculate(context)

        assertTrue(result.isYakuman, "Should be double yakuman")
        assertTrue(
            actual = result.yakuResults.any { it.yaku == RiichiYakuType.Daisuushii },
            message = "Should contain Daisuushii, got: ${result.yakuResults.map { it.yaku }}",
        )
    }

    /**
     * 測試大四喜 - 含暗槓。
     *
     * 手牌：北北、東東東東(副露、暗槓)、西西西、南南南、11m（14 張）
     * 胡牌：北
     */
    @Test
    fun `test daisuushi with ankan`() {
        val hand = FakeHandFactory.create(
            tiles = listOf(
                // 聽牌：北
                Tile.Honor.North,
                Tile.Honor.North,
                // 南刻子
                Tile.Honor.South,
                Tile.Honor.South,
                Tile.Honor.South,
                // 西刻子
                Tile.Honor.West,
                Tile.Honor.West,
                Tile.Honor.West,
                // 雀頭
                Tile.Numeric(Tile.Suit.Character, 1),
                Tile.Numeric(Tile.Suit.Character, 1),
            ),
            melds = listOf(
                // 副露：東暗槓
                element = FakeMeldFactory.create(
                    type = MeldType.ClosedKan,
                    tiles = listOf(
                        FakeIdentifiedTileFactory.create(Tile.Honor.East),
                        FakeIdentifiedTileFactory.create(Tile.Honor.East),
                        FakeIdentifiedTileFactory.create(Tile.Honor.East),
                        FakeIdentifiedTileFactory.create(Tile.Honor.East),
                    ),
                ),
            ),
        )
        val winningTile = Tile.Honor.North

        val context = FakeRiichiHandValueContextFactory.create(hand, winningTile, isTsumo = true)
        val result = calculator.calculate(context)

        assertTrue(result.isYakuman, "Should be double yakuman")
        assertTrue(
            actual = result.yakuResults.any { it.yaku == RiichiYakuType.Daisuushii },
            message = "Should contain Daisuushii, got: ${result.yakuResults.map { it.yaku }}",
        )
    }

    /**
     * 測試雙碰聽牌下的四喜判定。
     *
     * 手牌：東東東、南南南、西西西、北北、11m
     * 1. 胡「北」：應判定為【大四喜】（4風刻 + 1非風雀頭）
     * 2. 胡「1m」：應判定為【小四喜】（3風刻 + 1風雀頭）
     */
    @Test
    fun `test suushii with different winning tiles in shapon wait`() {
        val baseTiles = listOf(
            // 三組風牌刻子
            Tile.Honor.East, Tile.Honor.East, Tile.Honor.East,
            Tile.Honor.South, Tile.Honor.South, Tile.Honor.South,
            Tile.Honor.West, Tile.Honor.West, Tile.Honor.West,
            // 剩下的對子（雙碰聽牌對象）
            Tile.Honor.North, Tile.Honor.North,
            Tile.Numeric(Tile.Suit.Character, 1), Tile.Numeric(Tile.Suit.Character, 1),
        )

        // 情境 1：胡「北」 -> 變成 北刻子 + 1m雀頭 => 大四喜
        val winningNorth = Tile.Honor.North
        val handNorth = FakeHandFactory.create(baseTiles)
        val contextNorth = FakeRiichiHandValueContextFactory.create(handNorth, winningNorth, isTsumo = false)
        val resultNorth = calculator.calculate(contextNorth)

        assertTrue(
            actual = resultNorth.yakuResults.any { it.yaku == RiichiYakuType.Daisuushii },
            message = "Winning North should be Daisuushii, but got: ${resultNorth.yakuResults.map { it.yaku }}",
        )

        // 情境 2：胡「1m」 -> 變成 1m刻子 + 北雀頭 => 小四喜
        val winning1m = Tile.Numeric(Tile.Suit.Character, 1)
        val hand1m = FakeHandFactory.create(baseTiles)
        val context1m = FakeRiichiHandValueContextFactory.create(hand1m, winning1m, isTsumo = false)
        val result1m = calculator.calculate(context1m)

        assertTrue(
            actual = result1m.yakuResults.any { it.yaku == RiichiYakuType.Shousuushii },
            message = "Winning 1m should be Shousuushii, but got: ${result1m.yakuResults.map { it.yaku }}",
        )
    }
}
