package com.doublemoon1119.mahjongcraft.rules.riichi.logic.yaku.standard

import com.doublemoon1119.mahjongcraft.logic.base.MeldType
import com.doublemoon1119.mahjongcraft.logic.base.RelativeDirection
import com.doublemoon1119.mahjongcraft.logic.base.Tile
import com.doublemoon1119.mahjongcraft.logic.base.Wind
import com.doublemoon1119.mahjongcraft.rules.riichi.logic.scoring.RiichiHandValueCalculator
import com.doublemoon1119.mahjongcraft.rules.riichi.logic.structure.RiichiCompletionType
import com.doublemoon1119.mahjongcraft.rules.riichi.logic.structure.RiichiFuuro
import com.doublemoon1119.mahjongcraft.rules.riichi.logic.structure.RiichiHandStructure
import com.doublemoon1119.mahjongcraft.rules.riichi.logic.structure.RiichiJanto
import com.doublemoon1119.mahjongcraft.rules.riichi.logic.structure.RiichiMentsu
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
 * 平和役種測試。
 *
 * 測試平和的成立條件，包括門前清兩面聽、有副露等情況。
 *
 * @see RiichiHandValueCalculator
 */
class RiichiPinfuTest : RiichiHandValueCalculatorTestBase() {

    /**
     * 測試平和 - 門前清兩面聽。
     *
     * 手牌為標準平和型，應獲得 1 翻。
     */
    @Test
    fun `test pinfu menzen ryanmen`() {
        // 手牌：123m, 456m, 789m, 23m, 55m（兩面聽牌：1m, 4m）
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
                Tile.Numeric(Tile.Suit.Character, 2),
                Tile.Numeric(Tile.Suit.Character, 3),
                Tile.Numeric(Tile.Suit.Character, 5),
                Tile.Numeric(Tile.Suit.Character, 5),
            ),
        )
        // 自摸 4m，形成 234m 順子
        val winningTile = Tile.Numeric(Tile.Suit.Character, 4)

        val context = FakeRiichiHandValueContextFactory.create(hand, winningTile, isTsumo = true, isMenzen = true)
        val result = calculator.calculate(context)

        val pinfuResult = result.yakuResults.find { it.yaku == RiichiYakuType.Pinfu }
        assertEquals(1, pinfuResult?.han, "Pinfu should be 1 han")
    }

    /**
     * 測試平和 - 有副露。
     *
     * 有副露時應無法獲得平和。
     */
    @Test
    fun `test pinfu with fuuro returns null`() {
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
                        FakeIdentifiedTileFactory.create(Tile.Numeric(Tile.Suit.Bamboo, 1)),
                        FakeIdentifiedTileFactory.create(Tile.Numeric(Tile.Suit.Bamboo, 1)),
                        FakeIdentifiedTileFactory.create(Tile.Numeric(Tile.Suit.Bamboo, 1)),
                    ),
                    sourceDirection = RelativeDirection.Left,
                ),
            ),
        )
        val winningTile = Tile.Numeric(Tile.Suit.Character, 1)

        val context = FakeRiichiHandValueContextFactory.create(hand, winningTile, isTsumo = true, isMenzen = false)
        val result = calculator.calculate(context)

        val pinfuResult = result.yakuResults.find { it.yaku == RiichiYakuType.Pinfu }
        assertNull(pinfuResult, "Pinfu should not be present when there is fuuro")
    }

    /**
     * 建立待檢查平和形的標準手牌結構。
     *
     * @param fuuro 副露面子。
     * @return 使用固定順子、雀頭與兩面完成型的手牌結構。
     */
    private fun standardStructure(fuuro: List<RiichiFuuro>): RiichiHandStructure.Standard = RiichiHandStructure.Standard(
        mentsus = listOf(
            RiichiMentsu.Shuntsu(Tile.Numeric(Tile.Suit.Character, 1)),
            RiichiMentsu.Shuntsu(Tile.Numeric(Tile.Suit.Character, 4)),
            RiichiMentsu.Shuntsu(Tile.Numeric(Tile.Suit.Character, 7)),
        ),
        pair = RiichiJanto(Tile.Numeric(Tile.Suit.Dot, 5)),
        fuuro = fuuro,
        completionType = RiichiCompletionType.Ryanmen,
    )

    /** 雀頭是場風或自風時不成立平和，是其他風牌時成立。 */
    @Test
    fun `a pair of the round or seat wind is not pinfu`() {
        val tiles = mapOf(
            Wind.EAST to Tile.Honor.East,
            Wind.SOUTH to Tile.Honor.South,
            Wind.WEST to Tile.Honor.West,
            Wind.NORTH to Tile.Honor.North,
        )
        Wind.entries.forEach { pair ->
            val structure = standardStructure(fuuro = emptyList()).copy(pair = RiichiJanto(tiles.getValue(pair)))
            Wind.entries.forEach { roundWind ->
                Wind.entries.forEach { seatWind ->
                    val result = calculateRiichiPinfu(structure, isMenzen = true, roundWind = roundWind, seatWind = seatWind)

                    assertEquals(pair != roundWind && pair != seatWind, result != null, "pair: $pair, round: $roundWind, seat: $seatWind")
                }
            }
        }
    }

    /**
     * 即使呼叫端把 `isMenzen` 蓋成 `true`（`RiichiFuCalculator.isFuuroPinfuRon` 借用
     * [calculateRiichiPinfu] 檢查「若門前清是否為平和形」時就是這樣做），只要副露（`fuuro`）裡混有
     * 非順子的面子（例如碰），依然不應該判定為平和——除了 `mentsus` 也必須檢查 `fuuro`。
     */
    @Test
    fun `test pinfu returns null when fuuro contains a non-shuntsu meld even with isMenzen forced true`() {
        val structure = standardStructure(
            fuuro = listOf(RiichiFuuro(RiichiMentsu.Kotsu(Tile.Numeric(Tile.Suit.Bamboo, 1)), from = RelativeDirection.Left)),
        )

        val result = calculateRiichiPinfu(structure, isMenzen = true, roundWind = Wind.EAST, seatWind = Wind.EAST)

        assertNull(result, "A meld sitting in fuuro that isn't a Shuntsu must disqualify Pinfu, even with isMenzen forced true.")
    }

    /**
     * 暗槓（[RiichiMentsu.Ankan]）不會破壞門前清狀態（`isMenzen` 為 `true`），但平和要求
     * 完全零副露（連暗槓都不行），放在 `fuuro` 裡的暗槓也要算進去。
     */
    @Test
    fun `test pinfu returns null when fuuro contains a closed kan even though isMenzen is true`() {
        val structure = standardStructure(
            fuuro = listOf(RiichiFuuro(RiichiMentsu.Ankan(Tile.Numeric(Tile.Suit.Bamboo, 1)), from = RelativeDirection.Self)),
        )

        val result = calculateRiichiPinfu(structure, isMenzen = true, roundWind = Wind.EAST, seatWind = Wind.EAST)

        assertNull(result, "A closed kan disqualifies Pinfu even though it doesn't break isMenzen.")
    }
}
