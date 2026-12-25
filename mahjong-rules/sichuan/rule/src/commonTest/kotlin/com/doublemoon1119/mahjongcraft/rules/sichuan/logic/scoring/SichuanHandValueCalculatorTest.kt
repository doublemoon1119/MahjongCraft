package com.doublemoon1119.mahjongcraft.rules.sichuan.logic.scoring

import com.doublemoon1119.mahjongcraft.logic.base.Hand
import com.doublemoon1119.mahjongcraft.logic.base.IdentifiedTile
import com.doublemoon1119.mahjongcraft.logic.base.Meld
import com.doublemoon1119.mahjongcraft.logic.base.MeldType
import com.doublemoon1119.mahjongcraft.logic.base.Tile
import com.doublemoon1119.mahjongcraft.logic.base.TileValue
import com.doublemoon1119.mahjongcraft.logic.base.Wind
import com.doublemoon1119.mahjongcraft.rules.sichuan.logic.config.SichuanRuleConfig
import com.doublemoon1119.mahjongcraft.rules.sichuan.logic.config.SichuanScoreConfig
import com.doublemoon1119.mahjongcraft.rules.sichuan.logic.config.SichuanSelfDrawBonus
import com.doublemoon1119.mahjongcraft.testing.logic.base.FakeIdentifiedTileFactory
import com.doublemoon1119.mahjongcraft.testing.logic.base.FakeMeldFactory
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse

/** 驗證四川麻將的牌型、根、加番、封頂、缺門與最低番數。 */
class SichuanHandValueCalculatorTest {
    private val calculator = SichuanHandValueCalculator(SichuanRuleConfig())

    /** 沒有其他牌型的和牌為平胡 0 番。 */
    @Test
    fun `a hand with no pattern is a plain win`() {
        val result = calculator.calculate(context("123m 456m 789m 234p 5p", winning = "5p"))

        assertEquals(listOf(SichuanFanResult(SichuanFanType.PLAIN)), result.fans)
        assertEquals(0, result.totalFan)
    }

    /** 面子全是刻子為對對胡，副露的碰也算。 */
    @Test
    fun `all pungs count exposed pungs`() {
        val result = calculator.calculate(context("111m 999p 555s 7s", winning = "7s", melds = listOf(meld(MeldType.Pon, "333m"))))

        assertEquals(SichuanFanType.ALL_PUNGS, result.fans.first().type)
        assertEquals(1, result.totalFan)
    }

    /** 整手同一花色為清一色。 */
    @Test
    fun `one suit is a full flush`() {
        assertEquals(2, calculator.calculate(context("123m 345m 678m 789m 5m", winning = "5m")).totalFan)
    }

    /** 七對中四張相同的牌另加一根。 */
    @Test
    fun `seven pairs with four identical tiles add a root`() {
        val result = calculator.calculate(context("1111m 33m 55p 77p 99s 2s", winning = "2s"))

        assertEquals(listOf(SichuanFanResult(SichuanFanType.SEVEN_PAIRS), SichuanFanResult(SichuanFanType.ROOT)), result.fans)
        assertEquals(3, result.totalFan)
    }

    /** 清七對 4 番超過封頂 3 番時以 3 番計。 */
    @Test
    fun `fans above the cap count as the cap`() {
        val result = calculator.calculate(context("11m 22m 33m 44m 55m 66m 7m", winning = "7m"))

        assertEquals(SichuanFanType.FULL_FLUSH_SEVEN_PAIRS, result.fans.first().type)
        assertEquals(4, result.rawFan)
        assertEquals(3, result.totalFan)
    }

    /** 每張牌都是 2、5、8 的對對胡為將對。 */
    @Test
    fun `all pungs of two five and eight is the two-five-eight pattern`() {
        val result = calculator.calculate(context("222m 555p 888s 222s 5m", winning = "5m"))

        assertEquals(SichuanFanType.TWO_FIVE_EIGHT_ALL_PUNGS, result.fans.first().type)
    }

    /** 每組面子與將都有 1 或 9 為帶么九。 */
    @Test
    fun `every set with a one or nine is terminals in all sets`() {
        val result = calculator.calculate(context("123m 789m 123p 999s 1s", winning = "1s"))

        assertEquals(SichuanFanType.TERMINALS_IN_ALL_SETS, result.fans.first().type)
    }

    /** 手上有定缺花色的牌時不能和。 */
    @Test
    fun `a tile of the void suit blocks the win`() {
        assertFalse(calculator.calculate(context("123m 456m 789m 234p 5p", winning = "5p", voidSuit = Tile.Suit.Dot)).isWinningHand)
    }

    /** 暗槓算一根，槓後補摸自摸再加一番。 */
    @Test
    fun `a kan is a root and a win after it adds a fan`() {
        val result = calculator.calculate(
            context = context(
                standing = "123m 456m 789p 5s",
                winning = "5s",
                melds = listOf(meld(MeldType.ClosedKan, "2222p")),
                isTsumo = true,
                situation = SichuanWinSituation(isWinAfterKan = true),
            ),
        )

        assertEquals(
            expected = listOf(SichuanFanResult(SichuanFanType.PLAIN), SichuanFanResult(SichuanFanType.ROOT), SichuanFanResult(SichuanFanType.WIN_AFTER_KAN)),
            actual = result.fans,
        )
    }

    /** 四組都已經碰或槓出（暗槓也算）、只剩一張單吊時加金鉤釣，不必是海底；海底和牌時兩項都加。 */
    @Test
    fun `four melds and a single wait add the golden single wait`() {
        val melds = listOf(meld(MeldType.Pon, "111m"), meld(MeldType.Pon, "333p"), meld(MeldType.Pon, "777p"), meld(MeldType.ClosedKan, "4444s"))
        val expected = listOf(SichuanFanResult(SichuanFanType.ALL_PUNGS), SichuanFanResult(SichuanFanType.ROOT))
        val golden = SichuanFanResult(SichuanFanType.GOLDEN_SINGLE_WAIT)

        val ordinary = calculator.calculate(context("5p", winning = "5p", melds = melds))
        val last = calculator.calculate(context("5p", winning = "5p", melds = melds, situation = SichuanWinSituation(isLastTile = true)))

        assertEquals(expected + golden, ordinary.fans)
        assertEquals(expected + SichuanFanResult(SichuanFanType.LAST_TILE) + golden, last.fans)
    }

    /** 還有一組沒有碰或槓出時，單吊海底的牌也只加海底。 */
    @Test
    fun `a single wait with a concealed set adds only the last tile fan`() {
        val melds = listOf(meld(MeldType.Pon, "111m"), meld(MeldType.Pon, "333p"), meld(MeldType.Pon, "777p"))
        val result = calculator.calculate(context("234s 5p", winning = "5p", melds = melds, situation = SichuanWinSituation(isLastTile = true)))

        assertEquals(listOf(SichuanFanResult(SichuanFanType.PLAIN), SichuanFanResult(SichuanFanType.LAST_TILE)), result.fans)
    }

    /** 海底的牌可以完成面子時，只算海底。 */
    @Test
    fun `a last tile that completes a set adds only the last tile fan`() {
        val result = calculator.calculate(context("123m 456m 789m 23p 55p", winning = "4p", situation = SichuanWinSituation(isLastTile = true)))

        assertEquals(listOf(SichuanFanResult(SichuanFanType.PLAIN), SichuanFanResult(SichuanFanType.LAST_TILE)), result.fans)
    }

    /** 天胡在設定開啟時以封頂計，關閉時不算。 */
    @Test
    fun `a heavenly win counts as the cap only when enabled`() {
        val hand = context("123m 456m 789m 234p 5p", winning = "5p", isTsumo = true, situation = SichuanWinSituation(openingWin = SichuanFanType.HEAVENLY_WIN))

        assertEquals(3, SichuanHandValueCalculator(SichuanRuleConfig(heavenlyAndEarthlyWins = true)).calculate(hand).totalFan)
        assertEquals(0, calculator.calculate(hand).totalFan)
    }

    /** 自摸設定為加番時多一番。 */
    @Test
    fun `self draw adds a fan when set to add a fan`() {
        val config = SichuanRuleConfig(scoreConfig = SichuanScoreConfig(selfDrawBonus = SichuanSelfDrawBonus.ADD_FAN))
        val result = SichuanHandValueCalculator(config).calculate(context("123m 456m 789m 234p 5p", winning = "5p", isTsumo = true))

        assertEquals(1, result.totalFan)
    }

    /** 未達最低番數時不成和。 */
    @Test
    fun `a hand below the minimum fan does not win`() {
        val config = SichuanRuleConfig(minimumWinConstraint = 1)

        assertFalse(SichuanHandValueCalculator(config).calculate(context("123m 456m 789m 234p 5p", winning = "5p")).isWinningHand)
    }

    /**
     * 建立計番情境。
     *
     * @param standing 不含和牌張的立牌簡寫。
     * @param winning 和牌張簡寫。
     * @param melds 副露。
     * @param isTsumo 是否自摸。
     * @param voidSuit 定缺的花色。
     * @param situation 和牌情境。
     * @return 計番情境。
     */
    private fun context(
        standing: String,
        winning: String,
        melds: List<Meld> = emptyList(),
        isTsumo: Boolean = false,
        voidSuit: Tile.Suit? = null,
        situation: SichuanWinSituation = SichuanWinSituation(),
    ) = SichuanHandValueContext(
        hand = Hand(tiles = tiles(standing), melds = melds),
        winningTileValue = TileValue(tiles(winning).single().tile),
        isTsumo = isTsumo,
        roundWind = Wind.EAST,
        seatWind = Wind.EAST,
        voidSuit = voidSuit,
        situation = situation,
    )

    /**
     * 建立副露。
     *
     * @param type 副露種類。
     * @param notation 牌的簡寫。
     * @return 副露。
     */
    private fun meld(type: MeldType, notation: String): Meld = FakeMeldFactory.create(type, tiles(notation))

    /**
     * 依簡寫建立牌，例如 `123m 55p`：數字後接 m（萬）、p（筒）或 s（條）。
     *
     * @param notation 牌的簡寫。
     * @return 牌。
     */
    private fun tiles(notation: String): List<IdentifiedTile> = notation.split(" ").flatMap { group ->
        val suit = when (group.last()) {
            'm' -> Tile.Suit.Character
            'p' -> Tile.Suit.Dot
            else -> Tile.Suit.Bamboo
        }
        group.dropLast(1).map { FakeIdentifiedTileFactory.create(Tile.Numeric(suit, it.digitToInt())) }
    }
}
