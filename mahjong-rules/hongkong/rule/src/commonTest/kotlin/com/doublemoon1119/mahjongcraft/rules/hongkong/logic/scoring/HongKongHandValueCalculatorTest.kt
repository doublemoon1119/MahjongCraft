package com.doublemoon1119.mahjongcraft.rules.hongkong.logic.scoring

import com.doublemoon1119.mahjongcraft.logic.base.MeldType
import com.doublemoon1119.mahjongcraft.logic.base.MeldTypeId
import com.doublemoon1119.mahjongcraft.logic.base.Tile
import com.doublemoon1119.mahjongcraft.logic.base.Wind
import com.doublemoon1119.mahjongcraft.rules.hongkong.logic.config.HongKongPointScale
import com.doublemoon1119.mahjongcraft.rules.hongkong.logic.shape.HongKongWinningShape
import kotlin.test.Test
import kotlin.test.assertContains
import kotlin.test.assertEquals
import kotlin.test.assertFailsWith
import kotlin.test.assertFalse
import kotlin.test.assertNull
import kotlin.test.assertTrue
import com.doublemoon1119.mahjongcraft.rules.hongkong.logic.fan.HongKongFanType as Fan

/** 起糊、上限、拆法選擇、花糊與不合理的輸入。 */
class HongKongHandValueCalculatorTest {
    private val calculator = HongKongHandValueCalculator()

    /** 花牌的番數計入起糊番數。 */
    @Test
    fun `flowers count towards the minimum`() {
        val withoutFlowers = calculator.calculate(handOf(standing = "123m 456p 789s 22p 34s", winning = "5s"))
        val withFlowers = calculator.calculate(handOf(standing = "123m 456p 789s 22p 34s", winning = "5s", flowers = listOf(2, 6)))

        assertEquals(1, withoutFlowers.totalFan)
        assertFalse(withoutFlowers.isWinningHand)
        assertEquals(3, withFlowers.totalFan)
        assertTrue(withFlowers.isWinningHand)
    }

    /** 調低起糊番數後，較低的番數也能食糊。 */
    @Test
    fun `a lower minimum accepts a cheaper hand`() {
        val context = handOf(standing = "123m 456p 789s 22p 34s", winning = "5s")

        assertTrue(HongKongHandValueCalculator(minimumFan = 1).calculate(context).isWinningHand)
        assertFalse(HongKongHandValueCalculator(minimumFan = 2).calculate(context).isWinningHand)
    }

    /** 沒有任何番種的牌不能食糊，但仍回報拆法。 */
    @Test
    fun `a complete hand without fans cannot win`() {
        val result = HongKongHandValueCalculator(minimumFan = 1).calculate(handOf(standing = "123m 456p 777s 22p 34s", winning = "5s"))

        assertEquals(emptyList(), result.fanResults)
        assertFalse(result.isWinningHand)
        assertTrue(result.shape is HongKongWinningShape.Grouped)
    }

    /** 番數總和超過上限時以 10 番計，番種仍全部列出。 */
    @Test
    fun `the total is capped while every fan stays listed`() {
        val result = calculator.calculate(handOf(standing = "BBB 23m 55m", winning = "4m", melds = listOf("pon CCC", "pon FFF"), flowers = listOf(2)))

        assertEquals(12, result.uncappedFan)
        assertEquals(10, result.totalFan)
    }

    /** 同一副牌可以拆成刻子或順子時，選番數較高的拆法。 */
    @Test
    fun `the reading with the most fans is chosen`() {
        val selfDrawn = calculator.calculate(handOf(standing = "222333444p 55m 66s", winning = "6s", isTsumo = true))
        val sequences = calculator.calculate(handOf(standing = "222333444p 56m 88s", winning = "7m"))

        assertContains(selfDrawn.fanTypes(), Fan.FourConcealedTriplets)
        assertEquals(listOf(Fan.AllSequences), sequences.fanTypes())
    }

    /** 食別人的牌時，那張牌可以算作眼就仍是坎坎糊。 */
    @Test
    fun `a claimed tile that completes the eyes keeps four concealed triplets`() {
        val eyes = calculator.calculate(handOf(standing = "222m 444p 666s 888s 5p", winning = "5p"))
        val robbed = calculator.calculate(
            context = handOf(standing = "222m 444p 666s 888s 5p", winning = "5p", situation = HongKongWinSituation(isRobbingKong = true)),
        )

        assertContains(eyes.fanTypes(), Fan.FourConcealedTriplets)
        assertNull(robbed.shape, "A robbed tile cannot be one the winner already holds")
    }

    /** 九子連環自摸時湊齊牌型就算，食別人的牌時必須原本就是九面聽。 */
    @Test
    fun `nine gates needs all nine waits only on a claimed tile`() {
        (1..9).forEach { value ->
            val claimed = calculator.calculate(handOf(standing = "1112345678999s", winning = "${value}s"))
            assertContains(claimed.fanTypes(), Fan.NineGates, "Claimed $value")
        }
        val drawn = calculator.calculate(handOf(standing = "1112345678899p", winning = "9p", isTsumo = true))

        assertContains(drawn.fanTypes(), Fan.NineGates)
    }

    /** 圈風與門風相同的刻子計兩番。 */
    @Test
    fun `a triplet of both winds scores twice`() {
        val result = calculator.calculate(
            context = handOf(standing = "123m 456p 34s 88p", winning = "5s", melds = listOf("pon EEE"), seatWind = Wind.EAST, flowers = listOf(2)),
        )

        assertEquals(listOf(Fan.PrevailingWind, Fan.SeatWind), result.fanTypes())
    }

    /** 七個對子不能食糊，除非也能拆成四副牌加一對眼。 */
    @Test
    fun `seven pairs is not a winning shape`() {
        val sevenPairs = calculator.calculate(handOf(standing = "1133m 5577p 2299s E", winning = "E"))
        val twoRuns = calculator.calculate(handOf(standing = "112233m 445566p 7s", winning = "7s"))

        assertNull(sevenPairs.shape)
        assertEquals(listOf(Fan.AllSequences), twoRuns.fanTypes())
    }

    /** 小花糊與大花糊只能另加槓上自摸、槓上槓自摸與海底撈月。 */
    @Test
    fun `flower wins add only the fans of the draw`() {
        val sevenFlowers = flowersOf((1..7).toList())
        val small = calculator.calculateFlowerWin(sevenFlowers, HongKongWinSituation())
        val withDraw = calculator.calculateFlowerWin(sevenFlowers, HongKongWinSituation(isLastWallTile = true, consecutiveKongs = 1))
        val consecutive = calculator.calculateFlowerWin(sevenFlowers, HongKongWinSituation(consecutiveKongs = 2))
        val big = calculator.calculateFlowerWin(flowersOf((1..8).toList()), HongKongWinSituation())

        assertEquals(listOf(Fan.SmallFlowerWin), small.fanTypes())
        assertTrue(small.isWinningHand)
        assertEquals(listOf(Fan.SmallFlowerWin, Fan.KongReplacement, Fan.LastWallTile), withDraw.fanTypes())
        assertEquals(5, withDraw.totalFan)
        assertEquals(10, consecutive.totalFan)
        assertEquals(listOf(Fan.BigFlowerWin), big.fanTypes())
    }

    /** 花牌不足、重複或混入其他牌時不能以花牌食糊。 */
    @Test
    fun `invalid flower wins are rejected`() {
        listOf(
            flowersOf((1..6).toList()),
            flowersOf(listOf(1, 1, 2, 3, 4, 5, 6)),
            flowersOf((1..6).toList()) + Tile.Honor.East,
        ).forEach { flowers -> assertFalse(calculator.calculateFlowerWin(flowers, HongKongWinSituation()).isWinningHand) }
    }

    /** 起糊番數只接受房間設定允許的範圍，避免沒有分數的 0 番食糊。 */
    @Test
    fun `the minimum stays within the room settings`() {
        listOf(0, 4).forEach { minimum -> assertFailsWith<IllegalArgumentException> { HongKongHandValueCalculator(minimumFan = minimum) } }
    }

    /** 其他規則的副露種類即使牌面相同，也不當成碰。 */
    @Test
    fun `melds of other rules are rejected`() {
        val context = handOf(standing = "123m 456p 22p 34s", winning = "5s", melds = listOf("pon BBB"))
        val foreignMeld = context.hand.melds.single().copy(type = MeldType.Extension(MeldTypeId("other", "triplet")))

        assertTrue(Fan.DragonTriplet in calculator.calculate(context).fanTypes())
        assertNull(calculator.calculate(context.copy(hand = context.hand.copy(melds = listOf(foreignMeld)))).shape)
    }

    /** 牌型不完整或張數不對時沒有拆法。 */
    @Test
    fun `incomplete hands are not scored`() {
        listOf(
            handOf(standing = "123m 456p 789s 22p 34s", winning = "6s"),
            handOf(standing = "123m 456p 789s 22p", winning = "2p"),
            handOf(standing = "11111m 456p 789s 2p", winning = "2p"),
            handOf(standing = "19m 19p 19s ESWN CFB", winning = "5m"),
        ).forEach { assertNull(calculator.calculate(it).shape) }
    }

    /** 互相矛盾的食糊情境一律拒絕。 */
    @Test
    fun `contradicting situations are rejected`() {
        val standing = "123m 456p 789s 22p 34s"
        listOf(
            handOf(standing, "5s", situation = HongKongWinSituation(isLastWallTile = true)),
            handOf(standing, "5s", situation = HongKongWinSituation(consecutiveKongs = 1)),
            handOf(standing, "5s", isTsumo = true, situation = HongKongWinSituation(consecutiveKongs = 1)),
            handOf(standing, "5s", isTsumo = true, situation = HongKongWinSituation(isRobbingKong = true)),
            handOf(standing, "5s", isTsumo = true, situation = HongKongWinSituation(isOpeningWin = true)),
            handOf(standing, "5s", seatWind = Wind.EAST, situation = HongKongWinSituation(isOpeningWin = true)),
        ).forEach { assertNull(calculator.calculate(it).shape, "Accepted ${it.situation}") }
        assertNull(calculator.calculate(handOf(standing, "5s").copy(useFlowerTiles = false)).shape, "Accepted flowers in a game without them")
    }

    /** 分數表的每一番，自摸時每家付一半。 */
    @Test
    fun `points follow the published table`() {
        val points = HongKongPoints(HongKongPointScale.HalfSpicy)

        assertEquals(listOf(8, 16, 32, 64, 96, 128, 192, 256, 384, 512), (1..10).map(points::forDiscard))
        assertEquals(listOf(4, 8, 16, 32, 48, 64, 96, 128, 192, 256), (1..10).map(points::forSelfDraw))
    }

    /** 辣辣上從 1 番到 10 番每番加倍。 */
    @Test
    fun `the full spicy scale doubles with every fan`() {
        val points = HongKongPoints(HongKongPointScale.FullSpicy)

        assertEquals(listOf(8, 16, 32, 64, 128, 256, 512, 1024, 2048, 4096), (1..10).map(points::forDiscard))
    }
}
