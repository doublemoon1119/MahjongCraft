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
import kotlin.test.assertNull
import kotlin.test.assertTrue

/**
 * 四杠子役種檢測測試。
 *
 * 測試以下役種：
 * - 四杠子 (Suukantsu) - 役滿
 *
 * 四杠子的手牌結構必須是「4 面子 + 1 雀頭」，且這 4 個面子全部都是槓子。
 *
 * @see calculateRiichiSuukantsu
 * @see RiichiHandValueCalculator
 */
class RiichiSuukantsuTest : RiichiHandValueCalculatorTestBase() {

    /**
     * 測試四杠子 - 3 個暗槓 + 1 個明槓。
     *
     * 手牌結構：
     * - 3 個暗槓
     * - 1 個明槓
     * - 1 個雀頭
     * - 總共 14 張
     */
    @Test
    fun `test suukantsu with three ankan and one minkan`() {
        val hand = FakeHandFactory.create(
            tiles = listOf(
                // 單騎：東
                element = Tile.Honor.East,
            ),
            melds = listOf(
                // 暗槓 1：1m 1m 1m 1m
                FakeMeldFactory.create(
                    type = MeldType.ClosedKan,
                    tiles = listOf(
                        FakeIdentifiedTileFactory.create(Tile.Numeric(Tile.Suit.Character, 1)),
                        FakeIdentifiedTileFactory.create(Tile.Numeric(Tile.Suit.Character, 1)),
                        FakeIdentifiedTileFactory.create(Tile.Numeric(Tile.Suit.Character, 1)),
                        FakeIdentifiedTileFactory.create(Tile.Numeric(Tile.Suit.Character, 1)),
                    ),
                ),
                // 暗槓 2：9m 9m 9m 9m
                FakeMeldFactory.create(
                    type = MeldType.ClosedKan,
                    tiles = listOf(
                        FakeIdentifiedTileFactory.create(Tile.Numeric(Tile.Suit.Character, 9)),
                        FakeIdentifiedTileFactory.create(Tile.Numeric(Tile.Suit.Character, 9)),
                        FakeIdentifiedTileFactory.create(Tile.Numeric(Tile.Suit.Character, 9)),
                        FakeIdentifiedTileFactory.create(Tile.Numeric(Tile.Suit.Character, 9)),
                    ),
                ),
                // 暗槓 3：5s 5s 5s 5s
                FakeMeldFactory.create(
                    type = MeldType.ClosedKan,
                    tiles = listOf(
                        FakeIdentifiedTileFactory.create(Tile.Numeric(Tile.Suit.Bamboo, 5)),
                        FakeIdentifiedTileFactory.create(Tile.Numeric(Tile.Suit.Bamboo, 5)),
                        FakeIdentifiedTileFactory.create(Tile.Numeric(Tile.Suit.Bamboo, 5)),
                        FakeIdentifiedTileFactory.create(Tile.Numeric(Tile.Suit.Bamboo, 5)),
                    ),
                ),
                // 明槓 4：發 發 發 發
                FakeMeldFactory.create(
                    type = MeldType.OpenKan,
                    tiles = listOf(
                        FakeIdentifiedTileFactory.create(Tile.Honor.Green),
                        FakeIdentifiedTileFactory.create(Tile.Honor.Green),
                        FakeIdentifiedTileFactory.create(Tile.Honor.Green),
                        FakeIdentifiedTileFactory.create(Tile.Honor.Green),
                    ),
                    sourceDirection = RelativeDirection.Across,
                ),
            ),
        )
        val winningTile = Tile.Honor.East

        val context = FakeRiichiHandValueContextFactory.create(hand, winningTile, isTsumo = false, isMenzen = false)
        val result = calculator.calculate(context)

        assertTrue(result.isYakuman, "Should be yakuman")
        assertEquals(-1, result.totalHan, "Total han should be -1 (yakuman)")
        assertTrue(result.yakuResults.any { it.yaku == RiichiYakuType.Suukantsu }, "Should have Suukantsu")
    }

    /**
     * 測試四杠子 - 4 個暗槓。
     *
     * 手牌結構：
     * - 4 個暗槓
     * - 1 個雀頭
     * - 總共 18 張
     */
    @Test
    fun `test suukantsu with four ankan`() {
        val hand = FakeHandFactory.create(
            tiles = listOf(
                // 單騎：東
                element = Tile.Honor.East,
            ),
            melds = listOf(
                // 暗槓 1：1m 1m 1m 1m
                FakeMeldFactory.create(
                    type = MeldType.ClosedKan,
                    tiles = listOf(
                        FakeIdentifiedTileFactory.create(Tile.Numeric(Tile.Suit.Character, 1)),
                        FakeIdentifiedTileFactory.create(Tile.Numeric(Tile.Suit.Character, 1)),
                        FakeIdentifiedTileFactory.create(Tile.Numeric(Tile.Suit.Character, 1)),
                        FakeIdentifiedTileFactory.create(Tile.Numeric(Tile.Suit.Character, 1)),
                    ),
                ),
                // 暗槓 2：9m 9m 9m 9m
                FakeMeldFactory.create(
                    type = MeldType.ClosedKan,
                    tiles = listOf(
                        FakeIdentifiedTileFactory.create(Tile.Numeric(Tile.Suit.Character, 9)),
                        FakeIdentifiedTileFactory.create(Tile.Numeric(Tile.Suit.Character, 9)),
                        FakeIdentifiedTileFactory.create(Tile.Numeric(Tile.Suit.Character, 9)),
                        FakeIdentifiedTileFactory.create(Tile.Numeric(Tile.Suit.Character, 9)),
                    ),
                ),
                // 暗槓 3：5s 5s 5s 5s
                FakeMeldFactory.create(
                    type = MeldType.ClosedKan,
                    tiles = listOf(
                        FakeIdentifiedTileFactory.create(Tile.Numeric(Tile.Suit.Bamboo, 5)),
                        FakeIdentifiedTileFactory.create(Tile.Numeric(Tile.Suit.Bamboo, 5)),
                        FakeIdentifiedTileFactory.create(Tile.Numeric(Tile.Suit.Bamboo, 5)),
                        FakeIdentifiedTileFactory.create(Tile.Numeric(Tile.Suit.Bamboo, 5)),
                    ),
                ),
                // 暗槓 4：發 發 發 發
                FakeMeldFactory.create(
                    type = MeldType.ClosedKan,
                    tiles = listOf(
                        FakeIdentifiedTileFactory.create(Tile.Honor.Green),
                        FakeIdentifiedTileFactory.create(Tile.Honor.Green),
                        FakeIdentifiedTileFactory.create(Tile.Honor.Green),
                        FakeIdentifiedTileFactory.create(Tile.Honor.Green),
                    ),
                ),
            ),
        )
        val winningTile = Tile.Honor.East

        val context = FakeRiichiHandValueContextFactory.create(hand, winningTile, isTsumo = true, isMenzen = true)
        val result = calculator.calculate(context)

        assertTrue(result.isYakuman, "Should be yakuman")
        assertTrue(result.yakuResults.any { it.yaku == RiichiYakuType.Suukantsu }, "Should have Suukantsu")
    }

    /**
     * 測試非四杠子 - 只有三個槓。
     *
     * 只有 3 個槓，應為三杠子而非四杠子。
     */
    @Test
    fun `test non-suukantsu with only three kans returns null`() {
        val hand = FakeHandFactory.create(
            tiles = listOf(
                // 面子：2p 3p 4p
                Tile.Numeric(Tile.Suit.Dot, 2),
                Tile.Numeric(Tile.Suit.Dot, 3),
                Tile.Numeric(Tile.Suit.Dot, 4),
                // 單騎：東
                Tile.Honor.East,
            ),
            melds = listOf(
                // 暗槓 1：1m 1m 1m 1m
                FakeMeldFactory.create(
                    type = MeldType.ClosedKan,
                    tiles = listOf(
                        FakeIdentifiedTileFactory.create(Tile.Numeric(Tile.Suit.Character, 1)),
                        FakeIdentifiedTileFactory.create(Tile.Numeric(Tile.Suit.Character, 1)),
                        FakeIdentifiedTileFactory.create(Tile.Numeric(Tile.Suit.Character, 1)),
                        FakeIdentifiedTileFactory.create(Tile.Numeric(Tile.Suit.Character, 1)),
                    ),
                ),
                // 暗槓 2：9m 9m 9m 9m
                FakeMeldFactory.create(
                    type = MeldType.ClosedKan,
                    tiles = listOf(
                        FakeIdentifiedTileFactory.create(Tile.Numeric(Tile.Suit.Character, 9)),
                        FakeIdentifiedTileFactory.create(Tile.Numeric(Tile.Suit.Character, 9)),
                        FakeIdentifiedTileFactory.create(Tile.Numeric(Tile.Suit.Character, 9)),
                        FakeIdentifiedTileFactory.create(Tile.Numeric(Tile.Suit.Character, 9)),
                    ),
                ),
                // 暗槓 3：5s 5s 5s 5s
                FakeMeldFactory.create(
                    type = MeldType.ClosedKan,
                    tiles = listOf(
                        FakeIdentifiedTileFactory.create(Tile.Numeric(Tile.Suit.Bamboo, 5)),
                        FakeIdentifiedTileFactory.create(Tile.Numeric(Tile.Suit.Bamboo, 5)),
                        FakeIdentifiedTileFactory.create(Tile.Numeric(Tile.Suit.Bamboo, 5)),
                        FakeIdentifiedTileFactory.create(Tile.Numeric(Tile.Suit.Bamboo, 5)),
                    ),
                ),
            ),
        )
        val winningTile = Tile.Honor.East

        val context = FakeRiichiHandValueContextFactory.create(hand, winningTile, isTsumo = true, isMenzen = false)
        val result = calculator.calculate(context)

        assertNull(
            actual = result.yakuResults.find { it.yaku == RiichiYakuType.Suukantsu },
            message = "Should not have Suukantsu with only 3 kans",
        )
        assertTrue(result.yakuResults.any { it.yaku == RiichiYakuType.Sankantsu }, "Should have Sankantsu with 3 kans")
    }

    /**
     * 測試非四杠子 - 4 個面子但其中有非槓。
     *
     * 有 4 個面子，但其中有順子，不是全部都是槓子。
     */
    @Test
    fun `test non-suukantsu with non-kan mentsu returns null`() {
        val hand = FakeHandFactory.create(
            tiles = listOf(
                // 面子：2p 3p 4p
                Tile.Numeric(Tile.Suit.Dot, 2),
                Tile.Numeric(Tile.Suit.Dot, 3),
                Tile.Numeric(Tile.Suit.Dot, 4),
                // 單騎：東
                Tile.Honor.East,
            ),
            melds = listOf(
                // 暗槓 1：1m 1m 1m 1m
                FakeMeldFactory.create(
                    type = MeldType.ClosedKan,
                    tiles = listOf(
                        FakeIdentifiedTileFactory.create(Tile.Numeric(Tile.Suit.Character, 1)),
                        FakeIdentifiedTileFactory.create(Tile.Numeric(Tile.Suit.Character, 1)),
                        FakeIdentifiedTileFactory.create(Tile.Numeric(Tile.Suit.Character, 1)),
                        FakeIdentifiedTileFactory.create(Tile.Numeric(Tile.Suit.Character, 1)),
                    ),
                ),
                // 暗槓 2：9m 9m 9m 9m
                FakeMeldFactory.create(
                    type = MeldType.ClosedKan,
                    tiles = listOf(
                        FakeIdentifiedTileFactory.create(Tile.Numeric(Tile.Suit.Character, 9)),
                        FakeIdentifiedTileFactory.create(Tile.Numeric(Tile.Suit.Character, 9)),
                        FakeIdentifiedTileFactory.create(Tile.Numeric(Tile.Suit.Character, 9)),
                        FakeIdentifiedTileFactory.create(Tile.Numeric(Tile.Suit.Character, 9)),
                    ),
                ),
                // 明槓 3：發 發 發 發
                FakeMeldFactory.create(
                    type = MeldType.OpenKan,
                    tiles = listOf(
                        FakeIdentifiedTileFactory.create(Tile.Honor.Green),
                        FakeIdentifiedTileFactory.create(Tile.Honor.Green),
                        FakeIdentifiedTileFactory.create(Tile.Honor.Green),
                        FakeIdentifiedTileFactory.create(Tile.Honor.Green),
                    ),
                    sourceDirection = RelativeDirection.Across,
                ),
            ),
        )
        val winningTile = Tile.Honor.East

        val context = FakeRiichiHandValueContextFactory.create(hand, winningTile, isTsumo = false, isMenzen = false)
        val result = calculator.calculate(context)

        assertNull(
            actual = result.yakuResults.find { it.yaku == RiichiYakuType.Suukantsu },
            message = "Should not have Suukantsu with non-kan mentsu",
        )
    }
}
