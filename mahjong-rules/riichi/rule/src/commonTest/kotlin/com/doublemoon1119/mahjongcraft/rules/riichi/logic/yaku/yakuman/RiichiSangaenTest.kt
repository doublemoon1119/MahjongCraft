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
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertTrue

/**
 * 小三元與大三元役種檢測測試。
 *
 * 測試以下役種：
 * - 小三元 (Shousangen) - 2 番
 * - 大三元 (Daisangen) - 役滿
 *
 * @see calculateRiichiSangaen
 * @see RiichiHandValueCalculator
 */
class RiichiSangaenTest : RiichiHandValueCalculatorTestBase() {

    /**
     * 測試小三元 - 紅中作為雀頭。
     *
     * 手牌：發發發、白白白、123m、456p、中
     * 胡牌：中
     */
    @Test
    fun `test shousangen with red pair`() {
        val hand = FakeHandFactory.create(
            tiles = listOf(
                // 聽牌：中
                Tile.Honor.Red,
                // 發刻子
                Tile.Honor.Green,
                Tile.Honor.Green,
                Tile.Honor.Green,
                // 白刻子
                Tile.Honor.White,
                Tile.Honor.White,
                Tile.Honor.White,
                // 順子
                Tile.Numeric(Tile.Suit.Character, 1),
                Tile.Numeric(Tile.Suit.Character, 2),
                Tile.Numeric(Tile.Suit.Character, 3),
                // 順子
                Tile.Numeric(Tile.Suit.Dot, 4),
                Tile.Numeric(Tile.Suit.Dot, 5),
                Tile.Numeric(Tile.Suit.Dot, 6),
            ),
        )
        val winningTile = Tile.Honor.Red

        val context = FakeRiichiHandValueContextFactory.create(hand, winningTile, isTsumo = true)
        val result = calculator.calculate(context)

        assertFalse(result.isYakuman, "Should not be yakuman")
        assertTrue(
            actual = result.yakuResults.any { it.yaku == RiichiYakuType.Shousangen },
            message = "Should contain Shousangen",
        )
    }

    /**
     * 測試小三元 - 發財作為雀頭，且含副露。
     *
     * 手牌：白白白(副露)、中中中、123m、56p、發
     * 胡牌：發
     */
    @Test
    fun `test shousangen with green pair and fuuro`() {
        val hand = FakeHandFactory.create(
            tiles = listOf(
                // 聽牌：發
                Tile.Honor.Green,
                // 中刻子
                Tile.Honor.Red,
                Tile.Honor.Red,
                Tile.Honor.Red,
                // 順子
                Tile.Numeric(Tile.Suit.Character, 1),
                Tile.Numeric(Tile.Suit.Character, 2),
                Tile.Numeric(Tile.Suit.Character, 3),
                // 順子
                Tile.Numeric(Tile.Suit.Dot, 4),
                Tile.Numeric(Tile.Suit.Dot, 5),
                Tile.Numeric(Tile.Suit.Dot, 6),
            ),
            melds = listOf(
                // 副露：白刻子
                element = FakeMeldFactory.create(
                    type = MeldType.Pon,
                    tiles = listOf(
                        FakeIdentifiedTileFactory.create(Tile.Honor.White),
                        FakeIdentifiedTileFactory.create(Tile.Honor.White),
                        FakeIdentifiedTileFactory.create(Tile.Honor.White),
                    ),
                    sourceDirection = RelativeDirection.Across,
                ),
            ),
        )
        val winningTile = Tile.Honor.Green

        val context = FakeRiichiHandValueContextFactory.create(hand, winningTile, isTsumo = true)
        val result = calculator.calculate(context)

        assertFalse(result.isYakuman, "Should not be yakuman")
        assertTrue(
            actual = result.yakuResults.any { it.yaku == RiichiYakuType.Shousangen },
            message = "Should contain Shousangen",
        )
    }

    /**
     * 測試小三元 - 白板暗槓。
     *
     * 手牌：白白白白(副露)、中中中、123m、56p、發
     * 胡牌：發
     */
    @Test
    fun `test shousangen with ankan`() {
        val hand = FakeHandFactory.create(
            tiles = listOf(
                // 聽牌：發
                Tile.Honor.Green,
                // 中刻子
                Tile.Honor.Red,
                Tile.Honor.Red,
                Tile.Honor.Red,
                // 順子
                Tile.Numeric(Tile.Suit.Character, 1),
                Tile.Numeric(Tile.Suit.Character, 2),
                Tile.Numeric(Tile.Suit.Character, 3),
                // 順子
                Tile.Numeric(Tile.Suit.Dot, 4),
                Tile.Numeric(Tile.Suit.Dot, 5),
                Tile.Numeric(Tile.Suit.Dot, 6),
            ),
            melds = listOf(
                // 暗槓：白
                element = FakeMeldFactory.create(
                    type = MeldType.ClosedKan,
                    tiles = listOf(
                        FakeIdentifiedTileFactory.create(Tile.Honor.White),
                        FakeIdentifiedTileFactory.create(Tile.Honor.White),
                        FakeIdentifiedTileFactory.create(Tile.Honor.White),
                        FakeIdentifiedTileFactory.create(Tile.Honor.White),
                    ),
                ),
            ),
        )
        val winningTile = Tile.Honor.Green

        val context = FakeRiichiHandValueContextFactory.create(hand, winningTile, isTsumo = true)
        val result = calculator.calculate(context)

        assertFalse(result.isYakuman, "Should not be yakuman")
        assertTrue(
            actual = result.yakuResults.any { it.yaku == RiichiYakuType.Shousangen },
            message = "Should contain Shousangen",
        )
    }

    /**
     * 測試不是小三元 - 三個三元牌刻子但非三元牌雀頭。
     *
     * 手牌：中中中、發發、123m、白白白、11m
     * 胡牌：發
     *
     * 此手牌應為大三元而非小三元。
     */
    @Test
    fun `test not shousangen with three dragon kotsu and non-dragon pair`() {
        val hand = FakeHandFactory.create(
            tiles = listOf(
                // 聽牌：發
                Tile.Honor.Green,
                Tile.Honor.Green,
                // 中刻子
                Tile.Honor.Red,
                Tile.Honor.Red,
                Tile.Honor.Red,
                // 白刻子
                Tile.Honor.White,
                Tile.Honor.White,
                Tile.Honor.White,
                // 順子
                Tile.Numeric(Tile.Suit.Character, 1),
                Tile.Numeric(Tile.Suit.Character, 2),
                Tile.Numeric(Tile.Suit.Character, 3),
                // 雀頭（數牌）
                Tile.Numeric(Tile.Suit.Character, 1),
                Tile.Numeric(Tile.Suit.Character, 1),
            ),
        )
        val winningTile = Tile.Honor.Green

        val context = FakeRiichiHandValueContextFactory.create(hand, winningTile, isTsumo = true)
        val result = calculator.calculate(context)

        // 三個三元牌刻子應該是大三元
        assertTrue(result.isYakuman, "Should be yakuman")
        assertTrue(
            actual = result.yakuResults.any { it.yaku == RiichiYakuType.Daisangen },
            message = "Should contain Daisangen, got: ${result.yakuResults.map { it.yaku }}",
        )
        assertFalse(
            actual = result.yakuResults.any { it.yaku == RiichiYakuType.Shousangen },
            message = "Should not contain Shousangen",
        )
    }

    /**
     * 測試大三元。
     *
     * 手牌：中中、發發發、白白白、123m、55p
     * 胡牌：中
     */
    @Test
    fun `test daisangen`() {
        val hand = FakeHandFactory.create(
            tiles = listOf(
                // 聽牌：中
                Tile.Honor.Red,
                Tile.Honor.Red,
                // 發刻子
                Tile.Honor.Green,
                Tile.Honor.Green,
                Tile.Honor.Green,
                // 白刻子
                Tile.Honor.White,
                Tile.Honor.White,
                Tile.Honor.White,
                // 順子
                Tile.Numeric(Tile.Suit.Character, 1),
                Tile.Numeric(Tile.Suit.Character, 2),
                Tile.Numeric(Tile.Suit.Character, 3),
                // 雀頭
                Tile.Numeric(Tile.Suit.Dot, 5),
                Tile.Numeric(Tile.Suit.Dot, 5),
            ),
        )
        val winningTile = Tile.Honor.Red

        val context = FakeRiichiHandValueContextFactory.create(hand, winningTile, isTsumo = true)
        val result = calculator.calculate(context)

        assertTrue(result.isYakuman, "Should be yakuman")
        assertTrue(
            actual = result.yakuResults.any { it.yaku == RiichiYakuType.Daisangen },
            message = "Should contain Daisangen, got: ${result.yakuResults.map { it.yaku }}",
        )
    }

    /**
     * 測試大三元 - 含副露。
     *
     * 手牌：發發、白白白(副露)、中中中、123m、55p
     * 胡牌：發
     */
    @Test
    fun `test daisangen with fuuro`() {
        val hand = FakeHandFactory.create(
            tiles = listOf(
                // 聽牌：發
                Tile.Honor.Green,
                Tile.Honor.Green,
                // 中刻子
                Tile.Honor.Red,
                Tile.Honor.Red,
                Tile.Honor.Red,
                // 順子
                Tile.Numeric(Tile.Suit.Character, 1),
                Tile.Numeric(Tile.Suit.Character, 2),
                Tile.Numeric(Tile.Suit.Character, 3),
                // 雀頭
                Tile.Numeric(Tile.Suit.Dot, 5),
                Tile.Numeric(Tile.Suit.Dot, 5),
            ),
            melds = listOf(
                // 副露：白刻子
                element = FakeMeldFactory.create(
                    type = MeldType.Pon,
                    tiles = listOf(
                        FakeIdentifiedTileFactory.create(Tile.Honor.White),
                        FakeIdentifiedTileFactory.create(Tile.Honor.White),
                        FakeIdentifiedTileFactory.create(Tile.Honor.White),
                    ),
                    sourceDirection = RelativeDirection.Across,
                ),
            ),
        )
        val winningTile = Tile.Honor.Green

        val context = FakeRiichiHandValueContextFactory.create(hand, winningTile, isTsumo = true)
        val result = calculator.calculate(context)

        assertTrue(result.isYakuman, "Should be yakuman")
        assertTrue(
            actual = result.yakuResults.any { it.yaku == RiichiYakuType.Daisangen },
            message = "Should contain Daisangen, got: ${result.yakuResults.map { it.yaku }}",
        )
    }

    /**
     * 測試大三元 - 含大明槓。
     *
     * 手牌：發發、白白白(大明槓)、中中中、123m、55p
     * 胡牌：發
     */
    @Test
    fun `test daisangen with minkan`() {
        val hand = FakeHandFactory.create(
            tiles = listOf(
                // 聽牌：發
                Tile.Honor.Green,
                Tile.Honor.Green,
                // 中刻子
                Tile.Honor.Red,
                Tile.Honor.Red,
                Tile.Honor.Red,
                // 順子
                Tile.Numeric(Tile.Suit.Character, 1),
                Tile.Numeric(Tile.Suit.Character, 2),
                Tile.Numeric(Tile.Suit.Character, 3),
                // 雀頭
                Tile.Numeric(Tile.Suit.Dot, 5),
                Tile.Numeric(Tile.Suit.Dot, 5),
            ),
            melds = listOf(
                // 大明槓：白
                element = FakeMeldFactory.create(
                    type = MeldType.OpenKan,
                    tiles = listOf(
                        FakeIdentifiedTileFactory.create(Tile.Honor.White),
                        FakeIdentifiedTileFactory.create(Tile.Honor.White),
                        FakeIdentifiedTileFactory.create(Tile.Honor.White),
                        FakeIdentifiedTileFactory.create(Tile.Honor.White),
                    ),
                    sourceDirection = RelativeDirection.Across,
                ),
            ),
        )
        val winningTile = Tile.Honor.Green

        val context = FakeRiichiHandValueContextFactory.create(hand, winningTile, isTsumo = true)
        val result = calculator.calculate(context)

        assertTrue(result.isYakuman, "Should be yakuman")
        assertTrue(
            actual = result.yakuResults.any { it.yaku == RiichiYakuType.Daisangen },
            message = "Should contain Daisangen, got: ${result.yakuResults.map { it.yaku }}",
        )
    }

    /**
     * 測試雙碰聽牌下的三元判定。
     *
     * 手牌：中中中、發發發、111p、白白、11m
     * 1. 胡「白」：應判定為【大三元】（3龍刻 + 非龍雀頭）
     * 2. 胡「1m」：應判定為【小三元】（2龍刻 + 1龍雀頭）
     */
    @Test
    fun `test sangaen with different winning tiles in shapon wait`() {
        val baseTiles = listOf(
            // 兩組三元牌刻子
            Tile.Honor.Red, Tile.Honor.Red, Tile.Honor.Red,
            Tile.Honor.Green, Tile.Honor.Green, Tile.Honor.Green,
            // 一組任意面子
            Tile.Numeric(Tile.Suit.Dot, 1),
            Tile.Numeric(Tile.Suit.Dot, 1),
            Tile.Numeric(Tile.Suit.Dot, 1),
            // 剩下的對子（雙碰聽牌對象）
            Tile.Honor.White, Tile.Honor.White,
            Tile.Numeric(Tile.Suit.Character, 1), Tile.Numeric(Tile.Suit.Character, 1),
        )

        // 情境 1：胡「白」 -> 變成 白刻子 + 1m雀頭 => 大三元
        val winningWhite = Tile.Honor.White
        val handWhite = FakeHandFactory.create(baseTiles)
        val contextWhite = FakeRiichiHandValueContextFactory.create(handWhite, winningWhite, isTsumo = false)
        val resultWhite = calculator.calculate(contextWhite)

        assertTrue(
            actual = resultWhite.yakuResults.any { it.yaku == RiichiYakuType.Daisangen },
            message = "Winning White should be Daisangen, but got: ${resultWhite.yakuResults.map { it.yaku }}",
        )

        // 情境 2：胡「1m」 -> 變成 1m刻子 + 白雀頭 => 小三元
        val winning1m = Tile.Numeric(Tile.Suit.Character, 1)
        val hand1m = FakeHandFactory.create(baseTiles)
        val context1m = FakeRiichiHandValueContextFactory.create(hand1m, winning1m, isTsumo = false)
        val result1m = calculator.calculate(context1m)

        assertTrue(
            actual = result1m.yakuResults.any { it.yaku == RiichiYakuType.Shousangen },
            message = "Winning 1m should be Shousangen, but got: ${result1m.yakuResults.map { it.yaku }}",
        )
    }

    /**
     * 測試不符合三元 - 只有兩個三元牌刻子。
     *
     * 手牌：中中中、123m、456p、789s、55p（13 張）
     * 胡牌：中
     *
     * 此手牌應為對對胡而非三元系列。
     */
    @Test
    fun `test not sangaen with only one dragon kotsu`() {
        val hand = FakeHandFactory.create(
            tiles = listOf(
                // 聽牌：中
                Tile.Honor.Red,
                Tile.Honor.Red,
                // 刻子
                Tile.Honor.Green,
                Tile.Honor.Green,
                Tile.Honor.Green,
                // 刻子
                Tile.Numeric(Tile.Suit.Bamboo, 4),
                Tile.Numeric(Tile.Suit.Bamboo, 4),
                Tile.Numeric(Tile.Suit.Bamboo, 4),
                // 刻子
                Tile.Numeric(Tile.Suit.Bamboo, 7),
                Tile.Numeric(Tile.Suit.Bamboo, 7),
                Tile.Numeric(Tile.Suit.Bamboo, 7),
                // 雀頭
                Tile.Numeric(Tile.Suit.Dot, 5),
                Tile.Numeric(Tile.Suit.Dot, 5),
            ),
        )
        val winningTile = Tile.Honor.Red

        val context = FakeRiichiHandValueContextFactory.create(hand, winningTile, isTsumo = true)
        val result = calculator.calculate(context)

        assertFalse(
            actual = result.yakuResults.any { it.yaku == RiichiYakuType.Daisangen },
            message = "Should not contain Daisangen",
        )
        assertFalse(
            actual = result.yakuResults.any { it.yaku == RiichiYakuType.Shousangen },
            message = "Should not contain Shousangen",
        )
    }

    /** 小三元同時是字一色時只列出役滿，不列出小三元。 */
    @Test
    fun `shousangen is not listed beside a yakuman`() {
        val hand = FakeHandFactory.create(
            tiles = List(3) { Tile.Honor.Red } + List(3) { Tile.Honor.Green } + List(3) { Tile.Honor.East } + Tile.Honor.White,
            melds = listOf(
                element = FakeMeldFactory.create(
                    type = MeldType.Pon,
                    tiles = List(3) { FakeIdentifiedTileFactory.create(Tile.Honor.South) },
                    sourceDirection = RelativeDirection.Across,
                ),
            ),
        )
        val context = FakeRiichiHandValueContextFactory.create(hand, Tile.Honor.White, isTsumo = false, isMenzen = false)

        val result = calculator.calculate(context)

        assertTrue(result.isYakuman)
        assertEquals(listOf(RiichiYakuType.Tsuuiisou), result.yakuResults.map { it.yaku })
    }
}
