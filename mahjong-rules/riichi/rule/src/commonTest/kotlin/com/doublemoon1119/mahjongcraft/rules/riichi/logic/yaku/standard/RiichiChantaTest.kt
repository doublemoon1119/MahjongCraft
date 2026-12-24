package com.doublemoon1119.mahjongcraft.rules.riichi.logic.yaku.standard

import com.doublemoon1119.mahjongcraft.logic.base.Meld
import com.doublemoon1119.mahjongcraft.logic.base.MeldType
import com.doublemoon1119.mahjongcraft.logic.base.RelativeDirection
import com.doublemoon1119.mahjongcraft.logic.base.Tile
import com.doublemoon1119.mahjongcraft.rules.riichi.logic.yaku.RiichiHandValueCalculatorTestBase
import com.doublemoon1119.mahjongcraft.rules.riichi.logic.yaku.RiichiYakuType
import com.doublemoon1119.mahjongcraft.rules.riichi.testing.FakeRiichiHandValueContextFactory
import com.doublemoon1119.mahjongcraft.testing.logic.base.FakeHandFactory
import com.doublemoon1119.mahjongcraft.testing.logic.base.FakeIdentifiedTileFactory
import com.doublemoon1119.mahjongcraft.testing.logic.base.FakeMeldFactory
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNotNull
import kotlin.test.assertNull

/**
 * 混全帶么九 (Chanta) 測試。
 */
class RiichiChantaTest : RiichiHandValueCalculatorTestBase() {

    /**
     * 混全帶么九 (Chanta) 測試。
     */
    @Test
    fun `test chanta menzen`() {
        // 手牌：123m (順子), 789p (刻子), 111s (刻子), 111z (刻子), 6z (聽發)
        // 所有面子和雀頭都包含么九牌
        // 門前清：2 翻
        val hand = FakeHandFactory.create(
            tiles = listOf(
                Tile.Numeric(Tile.Suit.Character, 1),
                Tile.Numeric(Tile.Suit.Character, 2),
                Tile.Numeric(Tile.Suit.Character, 3),
                Tile.Numeric(Tile.Suit.Dot, 7),
                Tile.Numeric(Tile.Suit.Dot, 8),
                Tile.Numeric(Tile.Suit.Dot, 9),
                Tile.Numeric(Tile.Suit.Bamboo, 1),
                Tile.Numeric(Tile.Suit.Bamboo, 1),
                Tile.Numeric(Tile.Suit.Bamboo, 1),
                Tile.Honor.East,
                Tile.Honor.East,
                Tile.Honor.East,
                Tile.Honor.Green,
            ),
        )
        val winningTile = Tile.Honor.Green

        val context = FakeRiichiHandValueContextFactory.create(hand, winningTile, isTsumo = true, isMenzen = true)
        val result = calculator.calculate(context)

        val chantaResult = result.yakuResults.find { it.yaku == RiichiYakuType.Chanta }
        assertNotNull(chantaResult, "Should have Chanta")
        assertEquals(2, chantaResult.han, "Menzen Chanta should be 2 han")
    }

    @Test
    fun `test chanta with fuuro`() {
        // 手牌：123m (順子), 789p (刻子), 111s (刻子), 111z (刻子), 66z (雀頭)
        // 所有面子和雀頭都包含么九牌
        // 門前清：2 翻
        val hand = FakeHandFactory.create(
            tiles = listOf(
                Tile.Numeric(Tile.Suit.Character, 1),
                Tile.Numeric(Tile.Suit.Character, 2),
                Tile.Numeric(Tile.Suit.Character, 3),
                Tile.Numeric(Tile.Suit.Dot, 7),
                Tile.Numeric(Tile.Suit.Dot, 8),
                Tile.Numeric(Tile.Suit.Dot, 9),
                Tile.Numeric(Tile.Suit.Bamboo, 1),
                Tile.Numeric(Tile.Suit.Bamboo, 1),
                Tile.Numeric(Tile.Suit.Bamboo, 1),
                Tile.Honor.Green,
            ),
            melds = listOf(
                element = FakeMeldFactory.create(
                    type = MeldType.Pon,
                    tiles = listOf(
                        FakeIdentifiedTileFactory.create(Tile.Honor.East),
                        FakeIdentifiedTileFactory.create(Tile.Honor.East),
                        FakeIdentifiedTileFactory.create(Tile.Honor.East),
                    ),
                    sourceDirection = RelativeDirection.Left,
                ),
            ),
        )
        val winningTile = Tile.Honor.Green

        val context = FakeRiichiHandValueContextFactory.create(hand, winningTile, isTsumo = false, isMenzen = false)
        val result = calculator.calculate(context)

        val chantaResult = result.yakuResults.find { it.yaku == RiichiYakuType.Chanta }
        assertNotNull(chantaResult, "Should have Chanta")
        assertEquals(1, chantaResult.han, "Open Chanta should be 1 han")
    }

    @Test
    fun `test chanta with non-terminal mentsu returns null`() {
        // 手牌：123m, 789p, 111z, 456s, 77z (雀頭)
        // 456s 不包含么九牌，不構成混全帶么九
        val hand = FakeHandFactory.create(
            tiles = listOf(
                Tile.Numeric(Tile.Suit.Character, 1),
                Tile.Numeric(Tile.Suit.Character, 2),
                Tile.Numeric(Tile.Suit.Character, 3),
                Tile.Numeric(Tile.Suit.Dot, 7),
                Tile.Numeric(Tile.Suit.Dot, 8),
                Tile.Numeric(Tile.Suit.Dot, 9),
                Tile.Honor.East,
                Tile.Honor.East,
                Tile.Honor.East,
                Tile.Numeric(Tile.Suit.Bamboo, 4),
                Tile.Numeric(Tile.Suit.Bamboo, 5),
                Tile.Numeric(Tile.Suit.Bamboo, 6),
                Tile.Honor.Red,
            ),
        )
        val winningTile = Tile.Honor.Red

        val context = FakeRiichiHandValueContextFactory.create(hand, winningTile, isTsumo = true, isMenzen = true)
        val result = calculator.calculate(context)

        val chantaResult = result.yakuResults.find { it.yaku == RiichiYakuType.Chanta }
        assertNull(chantaResult, "Should not have Chanta with non-terminal mentsu")
    }

    /** 只有雀頭是字牌時成立混全帶么九，不是純全帶么九。 */
    @Test
    fun `an honor only in the pair makes chanta`() {
        val hand = FakeHandFactory.create(
            tiles = numbers(Tile.Suit.Character, 1, 2, 3, 7, 8, 9) +
                numbers(Tile.Suit.Dot, 1, 2, 3) +
                numbers(Tile.Suit.Bamboo, 7, 8, 9) +
                Tile.Honor.East,
        )

        val result = calculator.calculate(FakeRiichiHandValueContextFactory.create(hand, Tile.Honor.East, isTsumo = false))

        assertEquals(2, result.yakuResults.find { it.yaku == RiichiYakuType.Chanta }?.han)
        assertNull(result.yakuResults.find { it.yaku == RiichiYakuType.Junchan })
    }

    /** 沒有順子時是混老頭，不另外計混全帶么九。 */
    @Test
    fun `a hand without sequences is honroutou and not chanta`() {
        val hand = FakeHandFactory.create(
            tiles = numbers(Tile.Suit.Character, 1, 1, 1) + numbers(Tile.Suit.Dot, 9, 9, 9) + numbers(Tile.Suit.Bamboo, 1, 1, 1, 9),
            melds = listOf(pon(Tile.Honor.East)),
        )
        val context = FakeRiichiHandValueContextFactory.create(hand, Tile.Numeric(Tile.Suit.Bamboo, 9), isTsumo = false, isMenzen = false)

        val result = calculator.calculate(context)

        assertNotNull(result.yakuResults.find { it.yaku == RiichiYakuType.Honroutou })
        assertNull(result.yakuResults.find { it.yaku == RiichiYakuType.Chanta })
    }

    /**
     * 建立碰別人的牌而成的副露。
     *
     * @param tile 碰的牌。
     * @return 副露。
     */
    private fun pon(tile: Tile): Meld = FakeMeldFactory.create(
        type = MeldType.Pon,
        tiles = List(3) { FakeIdentifiedTileFactory.create(tile) },
        sourceDirection = RelativeDirection.Across,
    )

    /**
     * 建立同一花色的數牌。
     *
     * @param suit 花色。
     * @param values 各張牌的數字。
     * @return 依序建立的牌。
     */
    private fun numbers(suit: Tile.Suit, vararg values: Int): List<Tile> = values.map { Tile.Numeric(suit, it) }
}
