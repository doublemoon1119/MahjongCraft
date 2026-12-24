package com.doublemoon1119.mahjongcraft.rules.guobiao.logic.scoring

import com.doublemoon1119.mahjongcraft.logic.base.Tile
import com.doublemoon1119.mahjongcraft.logic.base.Wind
import com.doublemoon1119.mahjongcraft.rules.guobiao.logic.fan.GuobiaoFanType
import com.doublemoon1119.mahjongcraft.rules.guobiao.logic.tile.GuobiaoTileTypes
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertNotNull
import kotlin.test.assertNull
import kotlin.test.assertTrue

/** 番種之間的取捨、起和番數與輸入檢查。 */
class GuobiaoHandValueCalculatorTest {
    /** 以標準起和番數計番。 */
    private val calculator = GuobiaoHandValueCalculator()

    /** 規則允許的最高番數，八張花牌也計入。 */
    @Test
    fun `the highest possible hand scores 332 fan`() {
        val context = handOf(
            standing = "E",
            winning = "E",
            melds = listOf("ankan CCCC", "ankan FFFF", "ankan BBBB", "ankan NNNN"),
            isTsumo = true,
            flowers = GuobiaoTileTypes.ALL.map(Tile::Extension),
            situation = GuobiaoWinSituation(isLastWallTile = true, isReplacementWin = true),
        ).copy(roundWind = Wind.NORTH, seatWind = Wind.NORTH)
        assertEquals(332, calculator.calculate(context).totalFan)
    }

    /** 公開資料列出的牌例，番數與資料相同。 */
    @Test
    fun `published examples score the published totals`() {
        val exposedFlush = handOf("3s", "3s", listOf("kan 2222s", "kan 5555s", "pon 777s", "pon 999s"))
        assertEquals(41, calculator.calculate(exposedFlush).totalFan)
        val shiftedPungs = handOf("99mNN", "9m", listOf("pon 666m", "pon 777p", "pon 888s"))
        assertEquals(15, calculator.calculate(shiftedPungs).totalFan)
        val mixedStraight = handOf("23pCC", "1p", listOf("chi 123m", "chi 456p", "chi 789s"))
        assertEquals(9, calculator.calculate(mixedStraight).totalFan)
        assertEquals(30, calculator.calculate(handOf("22333444m234p99p", "2m")).totalFan)
    }

    /** 四副順子沒有大番種時，最多套算三次，而且無關的順子不能湊數。 */
    @Test
    fun `two chow fans link each chow once`() {
        val linked = calculator.calculate(handOf("23pNN", "1p", listOf("chi 123m", "chi 123m", "chi 123p")))
        assertEquals(3, countTwoChowFans(linked))
        val unrelated = calculator.calculate(handOf("67sNN", "5s", listOf("chi 123m", "chi 123m", "chi 123p")))
        assertEquals(2, countTwoChowFans(unrelated))
        val threeChows = calculator.calculate(handOf("23pNN", "1p", listOf("chi 123m", "chi 123m", "pon 888s")))
        assertEquals(2, countTwoChowFans(threeChows))
    }

    /** 三副順子的番種只能再加一次，四副順子的番種完全不加。 */
    @Test
    fun `larger chow fans limit two chow fans`() {
        val straight = calculator.calculate(handOf("23mNN", "1m", listOf("chi 123m", "chi 456m", "chi 789m")))
        assertTrue(GuobiaoFanType.PureStraight in straight.fanTypes())
        assertEquals(1, countTwoChowFans(straight))
        val shifted = calculator.calculate(handOf("78mNN", "9m", listOf("chi 123m", "chi 345m", "chi 567m")))
        assertTrue(GuobiaoFanType.FourPureShiftedChows in shifted.fanTypes())
        assertEquals(0, countTwoChowFans(shifted))
    }

    /** 必然門清的牌型自摸只計自摸，其他門清的牌自摸計不求人。 */
    @Test
    fun `necessarily concealed hands score self drawn instead of fully concealed`() {
        val hands = listOf(
            handOf("1112345678999m", "5m", isTsumo = true),
            handOf("2233445566778m", "8m", isTsumo = true),
            handOf("19m19p19sESWNCFB", "1m", isTsumo = true),
            handOf("222555m888p3377s", "3s", isTsumo = true),
            handOf("1133m2244p5577sN", "N", isTsumo = true),
            handOf("147m25p3sESWNCFB", "6s", isTsumo = true),
            handOf("147m258p36sESWNC", "F", isTsumo = true),
        )
        hands.forEach { hand ->
            val fans = calculator.calculate(hand).fanTypes()
            assertTrue(GuobiaoFanType.SelfDrawn in fans, "$fans")
            assertFalse(GuobiaoFanType.FullyConcealedHand in fans, "$fans")
        }
        val knitted = calculator.calculate(handOf("147m25811p36sNNN", "9s", isTsumo = true)).fanTypes()
        assertTrue(GuobiaoFanType.FullyConcealedHand in knitted)
        assertFalse(GuobiaoFanType.SelfDrawn in knitted)
    }

    /** 九蓮寶燈只有和二、五、八時多一副么九刻。 */
    @Test
    fun `nine gates scores a terminal pung only when won on two five or eight`() {
        (1..9).forEach { value ->
            val fans = calculator.calculate(handOf("1112345678999m", "${value}m")).fanTypes()
            assertTrue(GuobiaoFanType.NineGates in fans, "Won on $value")
            assertEquals(value in listOf(2, 5, 8), GuobiaoFanType.PungOfTerminalsOrHonors in fans, "Won on $value")
        }
    }

    /** 七對可以加計只看牌面的番種。四張相同的牌算兩對並計四歸一。 */
    @Test
    fun `seven pairs combine with tile set fans`() {
        assertScores(
            context = handOf("EESSWWNNCCFFB", "B"),
            GuobiaoFanType.AllHonors,
            GuobiaoFanType.SevenPairs,
        )
        assertScores(
            context = handOf("1111m9999m11p99s9s", "9s"),
            GuobiaoFanType.AllTerminals,
            GuobiaoFanType.SevenPairs,
            GuobiaoFanType.TileHog,
            GuobiaoFanType.TileHog,
            GuobiaoFanType.TileHog,
        )
        assertScores(
            context = handOf("2222446688sFF3s", "3s"),
            GuobiaoFanType.AllGreen,
            GuobiaoFanType.SevenPairs,
            GuobiaoFanType.TileHog,
        )
    }

    /** 清么九不計雙同刻，但可以計三同刻。 */
    @Test
    fun `all terminals keeps triple pung`() {
        assertScores(
            context = handOf("99m99p", "9m", listOf("pon 111m", "pon 111p", "pon 111s")),
            GuobiaoFanType.AllTerminals,
            GuobiaoFanType.TriplePung,
        )
    }

    /** 綠一色沒有發時可以加計清一色。 */
    @Test
    fun `all green without the green dragon also scores full flush`() {
        assertScores(
            context = handOf("88s33s", "8s", listOf("chi 234s", "pon 666s", "pon 444s")),
            GuobiaoFanType.AllGreen,
            GuobiaoFanType.FullFlush,
            GuobiaoFanType.TileHog,
            GuobiaoFanType.AllSimples,
        )
    }

    /** 槓類與暗刻類各取一個。雙暗槓不計雙暗刻，但再多一副暗刻時仍計三暗刻。 */
    @Test
    fun `kong and concealed pung fans are limited separately`() {
        val kongs = listOf("ankan 2222m", "ankan 7777p")
        assertScores(
            context = handOf("55545sNN", "3s", kongs),
            GuobiaoFanType.ThreeConcealedPungs,
            GuobiaoFanType.TwoConcealedKongs,
            GuobiaoFanType.TileHog,
            GuobiaoFanType.ConcealedHand,
        )
        assertScores(
            context = handOf("N", "N", listOf("ankan 2222m", "ankan 7777p", "ankan 5555s", "chi 345m")),
            GuobiaoFanType.ThreeKongs,
            GuobiaoFanType.ThreeConcealedPungs,
            GuobiaoFanType.SingleWait,
        )
    }

    /** 番種本身用到的風刻不另計么九刻，其餘的么九刻仍計。 */
    @Test
    fun `only pungs outside a wind fan score as terminal pungs`() {
        assertScores(
            context = handOf("99pNN", "9p", listOf("pon EEE", "pon SSS", "pon WWW")),
            GuobiaoFanType.LittleFourWinds,
            GuobiaoFanType.AllTerminalsAndHonors,
            GuobiaoFanType.HalfFlush,
            GuobiaoFanType.PrevalentWind,
            GuobiaoFanType.SeatWind,
        )
        assertScores(
            context = handOf("99p55m", "9p", listOf("pon EEE", "pon SSS", "pon WWW")),
            GuobiaoFanType.BigThreeWinds,
            GuobiaoFanType.AllPungs,
            GuobiaoFanType.PrevalentWind,
            GuobiaoFanType.SeatWind,
            GuobiaoFanType.PungOfTerminalsOrHonors,
            GuobiaoFanType.OneVoidedSuit,
        )
    }

    /** 自己用完四張的牌仍算聽一種，因此不計單釣將。 */
    @Test
    fun `a wait on an exhausted tile still counts as another wait`() {
        assertScores(
            context = handOf("3333456s", "6s", listOf("chi 234m", "pon NNN")),
            GuobiaoFanType.TileHog,
            GuobiaoFanType.PungOfTerminalsOrHonors,
            GuobiaoFanType.OneVoidedSuit,
        )
    }

    /** 組合龍的和牌張同時可以完成坎張時計坎張，只能完成組合龍時不計。 */
    @Test
    fun `knitted straight scores a wait only when the winning tile can complete one`() {
        assertScores(
            context = handOf("147m25846p369sNN", "5p"),
            GuobiaoFanType.KnittedStraight,
            GuobiaoFanType.ConcealedHand,
            GuobiaoFanType.ClosedWait,
        )
        assertScores(
            context = handOf("147m258p36s55m", "9s", listOf("chi 456p")),
            GuobiaoFanType.KnittedStraight,
            GuobiaoFanType.AllChows,
        )
    }

    /** 組合龍以外的牌也計字牌番種，三種花色、風牌與箭牌齊全時計五門齊。 */
    @Test
    fun `knitted straight combines with fans of the remaining tiles`() {
        assertScores(
            context = handOf("147m258p369sNNCC", "C"),
            GuobiaoFanType.KnittedStraight,
            GuobiaoFanType.AllTypes,
            GuobiaoFanType.DragonPung,
            GuobiaoFanType.ConcealedHand,
        )
    }

    /** 全不靠的九張數牌正好是組合龍時兩種都計。 */
    @Test
    fun `lesser honors and knitted tiles can contain a knitted straight`() {
        assertScores(
            context = handOf("147m258p369sESWN", "C"),
            GuobiaoFanType.LesserHonorsAndKnittedTiles,
            GuobiaoFanType.KnittedStraight,
        )
    }

    /** 同一副牌有多種牌型時取番數較高的牌型。 */
    @Test
    fun `the highest scoring shape is selected`() {
        val result = calculator.calculate(handOf("1122335778899m", "5m"))
        assertTrue(GuobiaoFanType.PureTerminalChows in result.fanTypes())
        assertFalse(GuobiaoFanType.SevenPairs in result.fanTypes())
    }

    /** 妙手回春與槓上開花可以同時計，並取代自摸。搶槓和不計和絕張。 */
    @Test
    fun `situation fans replace the fans they imply`() {
        val melds = listOf("chi 234m", "chi 678p", "ankan 8888s")
        assertScores(
            context = handOf("45sNN", "3s", melds, isTsumo = true, situation = GuobiaoWinSituation(isLastWallTile = true, isReplacementWin = true)),
            GuobiaoFanType.LastTileDraw,
            GuobiaoFanType.OutWithReplacementTile,
            GuobiaoFanType.ConcealedKong,
        )
        assertScores(
            context = handOf("45sNN", "3s", melds, situation = GuobiaoWinSituation(isRobbingKong = true, isLastOfItsKind = true)),
            GuobiaoFanType.RobbingTheKong,
            GuobiaoFanType.ConcealedKong,
        )
    }

    /** 番數不足時仍回報牌型與番種，花牌計入總番數但不計入起和番數。 */
    @Test
    fun `flowers add fan without helping to reach the minimum`() {
        val flowers = listOf(GuobiaoTileTypes.SPRING, GuobiaoTileTypes.PLUM).map(Tile::Extension)
        val context = handOf("77mNN", "7m", listOf("pon 222m", "pon 555p", "pon 888s"), flowers = flowers)
        val result = calculator.calculate(context)
        assertNotNull(result.shape)
        assertEquals(6, result.qualifyingFan)
        assertEquals(8, result.totalFan)
        assertFalse(result.isWinningHand)
        assertTrue(GuobiaoHandValueCalculator(minimumFan = 6).calculate(context).isWinningHand)
        assertFalse(GuobiaoHandValueCalculator(minimumFan = 7).calculate(context).isWinningHand)
    }

    /** 無番和的八番可以起和。 */
    @Test
    fun `a chicken hand reaches the standard minimum`() {
        assertTrue(calculator.calculate(handOf("45sNN", "3s", listOf("chi 234m", "chi 678p", "pon 888s"))).isWinningHand)
    }

    /** 缺一張、花色錯位或張數錯誤的牌都不是完整牌型。 */
    @Test
    fun `incomplete hands have no shape`() {
        val hands = listOf(
            handOf("19m19p19sESWNCFB", "2m"),
            handOf("147m258p36sESWNC", "7s"),
            handOf("147m258p36s11pNNN", "8s"),
            handOf("1133m2244p5577sN", "E"),
            handOf("45sN", "3s", listOf("chi 234m", "chi 678p", "pon 888s")),
            handOf("234m678p88845sNN", "7s"),
            handOf("147m258p36s", "9s"),
            handOf("147m258p36s", "9s", listOf("chi 234m")),
            handOf("147m258p36sNN", "9s"),
        )
        hands.forEach { hand ->
            val result = calculator.calculate(hand)
            assertNull(result.shape, "$hand")
            assertFalse(result.isWinningHand)
            assertEquals(0, result.totalFan)
        }
    }

    /** 同一種牌超過四張、花牌重複與互相矛盾的情境都視為無效輸入。 */
    @Test
    fun `impossible tiles and situations are rejected`() {
        val melds = listOf("chi 234m", "chi 678p", "pon 888s")
        val plum = Tile.Extension(GuobiaoTileTypes.PLUM)
        val contexts = listOf(
            handOf("888m99s", "9s", listOf("kan 8888m", "chi 234m")),
            handOf("45sNN", "3s", melds, flowers = listOf(plum, plum)),
            handOf("45sNN", "3s", melds, flowers = listOf(Tile.Honor.East)),
            handOf("45sNN", "3s", melds, situation = GuobiaoWinSituation(isReplacementWin = true)),
            handOf("45sNN", "3s", melds, isTsumo = true, situation = GuobiaoWinSituation(isReplacementWin = true)),
            handOf("45sNN", "3s", melds, isTsumo = true, situation = GuobiaoWinSituation(isRobbingKong = true)),
            handOf("345sN", "N", melds, situation = GuobiaoWinSituation(isRobbingKong = true)),
            handOf("45sNN", "3s", melds, situation = GuobiaoWinSituation(isRobbingKong = true, isLastWallTile = true)),
            handOf("345sN", "N", melds, situation = GuobiaoWinSituation(isLastOfItsKind = true)),
            handOf("45sNN", "3s", listOf("chi 235m", "chi 678p", "pon 888s")),
            handOf("45sNN", "3s", listOf("chi 234m", "chi 678p", "pon 889s")),
        )
        contexts.forEach { assertNull(calculator.calculate(it).shape, "$it") }
    }

    /**
     * 檢查一副牌成立的全部番種。
     *
     * @param context 計番輸入。
     * @param expected 應成立的番種，重複成立時重複列出。
     */
    private fun assertScores(context: GuobiaoHandValueContext, vararg expected: GuobiaoFanType) {
        assertEquals(expected.sorted(), calculator.calculate(context).fanTypes())
    }

    /**
     * 計算一般高、喜相逢、連六與老少副合計成立幾次。
     *
     * @param result 計番結果。
     * @return 合計次數。
     */
    private fun countTwoChowFans(result: GuobiaoHandValueResult): Int = result.fanTypes().count { it in TWO_CHOW_FANS }

    /** 測試使用的番種分類。 */
    private companion object {
        /** 兩副順子組成的番種。 */
        val TWO_CHOW_FANS: Set<GuobiaoFanType> = setOf(
            GuobiaoFanType.PureDoubleChow,
            GuobiaoFanType.MixedDoubleChow,
            GuobiaoFanType.ShortStraight,
            GuobiaoFanType.TwoTerminalChows,
        )
    }
}
