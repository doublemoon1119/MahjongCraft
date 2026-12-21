package com.doublemoon1119.mahjongcraft.rules.riichi.logic.yaku.honor

import com.doublemoon1119.mahjongcraft.logic.base.Tile
import com.doublemoon1119.mahjongcraft.logic.base.Wind
import com.doublemoon1119.mahjongcraft.rules.riichi.logic.scoring.RiichiHandValueCalculator
import com.doublemoon1119.mahjongcraft.rules.riichi.logic.yaku.RiichiHandValueCalculatorTestBase
import com.doublemoon1119.mahjongcraft.rules.riichi.logic.yaku.RiichiYakuType
import com.doublemoon1119.mahjongcraft.rules.riichi.testing.FakeRiichiHandValueContextFactory
import com.doublemoon1119.mahjongcraft.testing.logic.base.FakeHandFactory
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNull

/**
 * 立直麻將手牌番數計算機之字牌役測試。
 *
 * 測試內容涵蓋場風、自風、役牌（三元牌）等役種。
 *
 * @see RiichiHandValueCalculator
 */
class RiichiHonorYakuTest : RiichiHandValueCalculatorTestBase() {

    /** 每種風的刻子都在同名的場風與自風成立，其他風不成立。 */
    @Test
    fun `every wind counts only as its own round and seat wind`() {
        val tiles = mapOf(
            Wind.EAST to Tile.Honor.East,
            Wind.SOUTH to Tile.Honor.South,
            Wind.WEST to Tile.Honor.West,
            Wind.NORTH to Tile.Honor.North,
        )
        Wind.entries.forEach { wind ->
            Wind.entries.forEach { roundWind ->
                Wind.entries.forEach { seatWind ->
                    val expected = listOfNotNull(
                        RiichiYakuType.RoundWind.takeIf { roundWind == wind },
                        RiichiYakuType.SeatWind.takeIf { seatWind == wind },
                    )

                    val tile = tiles.getValue(wind)
                    val results = calculateRiichiHonorYaku(listOf(tile, tile), winningTile = tile, fuuro = emptyList(), roundWind = roundWind, seatWind = seatWind)

                    assertEquals(expected, results.map { it.yaku }, "tile: $wind, round: $roundWind, seat: $seatWind")
                }
            }
        }
    }

    /**
     * 測試場風 - 東場。
     *
     * 手牌有東風刻子，應獲得 1 翻。
     */
    @Test
    fun `test round wind east`() {
        val hand = FakeHandFactory.create(
            tiles = listOf(
                Tile.Honor.East,
                Tile.Honor.East,
                Tile.Honor.East,
                Tile.Numeric(Tile.Suit.Character, 2),
                Tile.Numeric(Tile.Suit.Character, 3),
                Tile.Numeric(Tile.Suit.Character, 4),
                Tile.Numeric(Tile.Suit.Character, 5),
                Tile.Numeric(Tile.Suit.Character, 6),
                Tile.Numeric(Tile.Suit.Character, 7),
                Tile.Numeric(Tile.Suit.Dot, 2),
                Tile.Numeric(Tile.Suit.Dot, 3),
                Tile.Numeric(Tile.Suit.Dot, 4),
                Tile.Numeric(Tile.Suit.Dot, 5),
            ),
        )
        val winningTile = Tile.Numeric(Tile.Suit.Dot, 2)

        val context = FakeRiichiHandValueContextFactory.create(
            hand = hand,
            winningTile = winningTile,
            isTsumo = true,
            roundWind = Wind.EAST,
            seatWind = Wind.SOUTH,
        )
        val result = calculator.calculate(context)

        val roundWindResult = result.yakuResults.find { it.yaku == RiichiYakuType.RoundWind }
        assertEquals(1, roundWindResult?.han, "RoundWind should be 1 han")
    }

    /**
     * 測試自風 - 南家。
     *
     * 手牌有南風刻子，應獲得 1 翻。
     */
    @Test
    fun `test seat wind south`() {
        val hand = FakeHandFactory.create(
            tiles = listOf(
                Tile.Honor.South,
                Tile.Honor.South,
                Tile.Honor.South,
                Tile.Numeric(Tile.Suit.Character, 2),
                Tile.Numeric(Tile.Suit.Character, 3),
                Tile.Numeric(Tile.Suit.Character, 4),
                Tile.Numeric(Tile.Suit.Character, 5),
                Tile.Numeric(Tile.Suit.Character, 6),
                Tile.Numeric(Tile.Suit.Character, 7),
                Tile.Numeric(Tile.Suit.Dot, 2),
                Tile.Numeric(Tile.Suit.Dot, 3),
                Tile.Numeric(Tile.Suit.Dot, 4),
                Tile.Numeric(Tile.Suit.Dot, 5),
            ),
        )
        val winningTile = Tile.Numeric(Tile.Suit.Dot, 2)

        val context = FakeRiichiHandValueContextFactory.create(
            hand = hand,
            winningTile = winningTile,
            isTsumo = true,
            roundWind = Wind.EAST,
            seatWind = Wind.SOUTH,
        )
        val result = calculator.calculate(context)

        val seatWindResult = result.yakuResults.find { it.yaku == RiichiYakuType.SeatWind }
        assertEquals(1, seatWindResult?.han, "SeatWind should be 1 han")
    }

    /**
     * 測試役牌 - 中與發。
     *
     * 手牌有中發刻子，中與發各自成立對應的役牌，合計 2 翻。
     */
    @Test
    fun `test dragon yakuhai`() {
        val hand = FakeHandFactory.create(
            tiles = listOf(
                Tile.Honor.Red,
                Tile.Honor.Red,
                Tile.Honor.Red,
                Tile.Honor.Green,
                Tile.Honor.Green,
                Tile.Honor.Green,
                Tile.Numeric(Tile.Suit.Character, 2),
                Tile.Numeric(Tile.Suit.Character, 3),
                Tile.Numeric(Tile.Suit.Character, 4),
                Tile.Numeric(Tile.Suit.Dot, 2),
                Tile.Numeric(Tile.Suit.Dot, 3),
                Tile.Numeric(Tile.Suit.Dot, 4),
                Tile.Numeric(Tile.Suit.Dot, 5),
            ),
        )
        val winningTile = Tile.Numeric(Tile.Suit.Dot, 2)

        val context = FakeRiichiHandValueContextFactory.create(
            hand = hand,
            winningTile = winningTile,
            isTsumo = true,
            roundWind = Wind.EAST,
            seatWind = Wind.SOUTH,
        )
        val result = calculator.calculate(context)

        val dragonResults = result.yakuResults.filter { it.yaku in DRAGON_YAKU }
        assertEquals(setOf(RiichiYakuType.RedDragon, RiichiYakuType.GreenDragon), dragonResults.map { it.yaku }.toSet())
        assertEquals(2, dragonResults.sumOf { it.han }, "Dragon yakuhai should be 2 han total")
    }

    /** 白的刻子只成立白的役牌，不會記成其他三元牌。 */
    @Test
    fun `test white dragon triplet scores the white dragon yakuhai`() {
        val hand = FakeHandFactory.create(
            tiles = listOf(
                Tile.Honor.White,
                Tile.Honor.White,
                Tile.Honor.White,
                Tile.Numeric(Tile.Suit.Character, 2),
                Tile.Numeric(Tile.Suit.Character, 3),
                Tile.Numeric(Tile.Suit.Character, 4),
                Tile.Numeric(Tile.Suit.Dot, 2),
                Tile.Numeric(Tile.Suit.Dot, 3),
                Tile.Numeric(Tile.Suit.Dot, 4),
                Tile.Numeric(Tile.Suit.Bamboo, 6),
                Tile.Numeric(Tile.Suit.Bamboo, 7),
                Tile.Numeric(Tile.Suit.Bamboo, 8),
                Tile.Numeric(Tile.Suit.Dot, 5),
            ),
        )
        val context = FakeRiichiHandValueContextFactory.create(
            hand = hand,
            winningTile = Tile.Numeric(Tile.Suit.Dot, 5),
            isTsumo = true,
            roundWind = Wind.EAST,
            seatWind = Wind.SOUTH,
        )

        val result = calculator.calculate(context)

        assertEquals(listOf(RiichiYakuType.WhiteDragon), result.yakuResults.filter { it.yaku in DRAGON_YAKU }.map { it.yaku })
    }

    /**
     * 測試場風與自風相同時可以共存。
     *
     * 東場東家，手牌有東風刻子，應獲得 2 翻（場風 + 自風）。
     */
    @Test
    fun `test round wind equals seat wind`() {
        val hand = FakeHandFactory.create(
            tiles = listOf(
                Tile.Honor.East,
                Tile.Honor.East,
                Tile.Honor.East,
                Tile.Numeric(Tile.Suit.Character, 2),
                Tile.Numeric(Tile.Suit.Character, 3),
                Tile.Numeric(Tile.Suit.Character, 4),
                Tile.Numeric(Tile.Suit.Character, 5),
                Tile.Numeric(Tile.Suit.Character, 6),
                Tile.Numeric(Tile.Suit.Character, 7),
                Tile.Numeric(Tile.Suit.Dot, 2),
                Tile.Numeric(Tile.Suit.Dot, 3),
                Tile.Numeric(Tile.Suit.Dot, 4),
                Tile.Numeric(Tile.Suit.Dot, 5),
            ),
        )
        val winningTile = Tile.Numeric(Tile.Suit.Dot, 2)

        val context = FakeRiichiHandValueContextFactory.create(
            hand = hand,
            winningTile = winningTile,
            isTsumo = true,
            roundWind = Wind.EAST,
            seatWind = Wind.EAST,
        )
        val result = calculator.calculate(context)

        val roundWindResult = result.yakuResults.find { it.yaku == RiichiYakuType.RoundWind }
        val seatWindResult = result.yakuResults.find { it.yaku == RiichiYakuType.SeatWind }

        assertEquals(1, roundWindResult?.han, "RoundWind should be 1 han")
        assertEquals(1, seatWindResult?.han, "SeatWind should be 1 han")
    }

    /**
     * 測試字牌不足 3 張時不成立。
     *
     * 手牌只有 2 張東風，應不成立場風。
     */
    @Test
    fun `test honor not enough returns null`() {
        val hand = FakeHandFactory.create(
            tiles = listOf(
                Tile.Honor.East,
                Tile.Honor.East,
                Tile.Numeric(Tile.Suit.Character, 2),
                Tile.Numeric(Tile.Suit.Character, 3),
                Tile.Numeric(Tile.Suit.Character, 4),
                Tile.Numeric(Tile.Suit.Character, 5),
                Tile.Numeric(Tile.Suit.Character, 6),
                Tile.Numeric(Tile.Suit.Character, 7),
                Tile.Numeric(Tile.Suit.Dot, 2),
                Tile.Numeric(Tile.Suit.Dot, 3),
                Tile.Numeric(Tile.Suit.Dot, 4),
                Tile.Numeric(Tile.Suit.Dot, 5),
                Tile.Numeric(Tile.Suit.Dot, 6),
            ),
        )
        val winningTile = Tile.Numeric(Tile.Suit.Character, 2)

        val context = FakeRiichiHandValueContextFactory.create(
            hand = hand,
            winningTile = winningTile,
            isTsumo = true,
            roundWind = Wind.EAST,
            seatWind = Wind.SOUTH,
        )
        val result = calculator.calculate(context)

        val roundWindResult = result.yakuResults.find { it.yaku == RiichiYakuType.RoundWind }
        assertNull(roundWindResult, "Should not have RoundWind with only 2 honors")
    }

    /**
     * 測試和牌張補成三元牌刻子。
     *
     * 手上兩張中、第三張由榮和補齊，役牌同樣成立。
     */
    @Test
    fun `test dragon yakuhai completed by the winning tile on ron`() {
        val context = FakeRiichiHandValueContextFactory.create(
            hand = FakeHandFactory.create(shanponOnRedDragon()),
            winningTile = Tile.Honor.Red,
            isTsumo = false,
            roundWind = Wind.EAST,
            seatWind = Wind.SOUTH,
        )

        val result = calculator.calculate(context)

        assertEquals(1, result.yakuResults.filter { it.yaku == RiichiYakuType.RedDragon }.sumOf { it.han })
    }

    /** 自摸補成三元牌刻子時同樣成立，與榮和走同一條統計路徑。 */
    @Test
    fun `test dragon yakuhai completed by the winning tile on tsumo`() {
        val context = FakeRiichiHandValueContextFactory.create(
            hand = FakeHandFactory.create(shanponOnRedDragon()),
            winningTile = Tile.Honor.Red,
            isTsumo = true,
            roundWind = Wind.EAST,
            seatWind = Wind.SOUTH,
        )

        val result = calculator.calculate(context)

        assertEquals(1, result.yakuResults.filter { it.yaku == RiichiYakuType.RedDragon }.sumOf { it.han })
    }

    /** 自風也適用：手上兩張南、第三張由和牌張補齊。 */
    @Test
    fun `test seat wind completed by the winning tile`() {
        val context = FakeRiichiHandValueContextFactory.create(
            hand = FakeHandFactory.create(shanponOnWind(Tile.Honor.South)),
            winningTile = Tile.Honor.South,
            isTsumo = false,
            roundWind = Wind.EAST,
            seatWind = Wind.SOUTH,
        )

        val result = calculator.calculate(context)

        assertEquals(1, result.yakuResults.find { it.yaku == RiichiYakuType.SeatWind }?.han)
    }

    /** 場風也適用：手上兩張東、第三張由和牌張補齊。 */
    @Test
    fun `test round wind completed by the winning tile`() {
        val context = FakeRiichiHandValueContextFactory.create(
            hand = FakeHandFactory.create(shanponOnWind(Tile.Honor.East)),
            winningTile = Tile.Honor.East,
            isTsumo = false,
            roundWind = Wind.EAST,
            seatWind = Wind.SOUTH,
        )

        val result = calculator.calculate(context)

        assertEquals(1, result.yakuResults.find { it.yaku == RiichiYakuType.RoundWind }?.han)
    }

    /** 和牌張是別的牌時，手上那兩張三元牌仍然只是雀頭，不成立役牌。 */
    @Test
    fun `test dragon pair without the third tile stays a pair`() {
        val context = FakeRiichiHandValueContextFactory.create(
            hand = FakeHandFactory.create(shanponOnRedDragon()),
            winningTile = Tile.Numeric(Tile.Suit.Bamboo, 2),
            isTsumo = false,
            roundWind = Wind.EAST,
            seatWind = Wind.SOUTH,
        )

        val result = calculator.calculate(context)

        assertNull(result.yakuResults.find { it.yaku == RiichiYakuType.RedDragon })
    }

    /**
     * 四五六筒、七八九筒、二三四條、中中、二二條：雙碰聽中與二條。
     *
     * @return 雙碰聽中與二條的手牌牌面。
     */
    private fun shanponOnRedDragon(): List<Tile> = listOf(
        Tile.Numeric(Tile.Suit.Dot, 4),
        Tile.Numeric(Tile.Suit.Dot, 5),
        Tile.Numeric(Tile.Suit.Dot, 6),
        Tile.Numeric(Tile.Suit.Dot, 7),
        Tile.Numeric(Tile.Suit.Dot, 8),
        Tile.Numeric(Tile.Suit.Dot, 9),
        Tile.Numeric(Tile.Suit.Bamboo, 2),
        Tile.Numeric(Tile.Suit.Bamboo, 3),
        Tile.Numeric(Tile.Suit.Bamboo, 4),
        Tile.Honor.Red,
        Tile.Honor.Red,
        Tile.Numeric(Tile.Suit.Bamboo, 2),
        Tile.Numeric(Tile.Suit.Bamboo, 2),
    )

    /**
     * 以 [wind] 取代三元牌的同型雙碰手牌。
     *
     * @param wind 用來替換紅中的風牌。
     * @return 雙碰聽指定風牌與二條的手牌牌面。
     */
    private fun shanponOnWind(wind: Tile.Honor): List<Tile> = shanponOnRedDragon().map { tile ->
        if (tile == Tile.Honor.Red) wind else tile
    }

    /** 存放此測試類別共用的役種常數。 */
    private companion object {
        /** 三種三元牌的役牌。 */
        val DRAGON_YAKU: Set<RiichiYakuType> = setOf(RiichiYakuType.WhiteDragon, RiichiYakuType.GreenDragon, RiichiYakuType.RedDragon)
    }
}
