package com.doublemoon1119.mahjongcraft.ai.expectation

import kotlin.math.pow
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertTrue

/** 驗證和牌機率與期望打點的遞推計算。 */
class WinOutlookTest {
    /** 十輪、每輪三張對手捨牌折半計算、每輪有 10% 機率因他家和牌而結束。 */
    private val outlook = DrawOutlook(ownDraws = 10, ronChancesPerCycle = 1.5, continuationRate = 0.9)

    /** 四張聽牌、自摸與榮和皆為 1000 點。 */
    private val profile = TenpaiProfile.of(listOf(WaitValue(count = 4, tsumoValue = 1000.0, ronValue = 1000.0)), unseenTotal = 100)

    /** 聽牌張數越多，和牌機率越高。 */
    @Test
    fun `more waiting tiles give a higher win probability`() {
        val narrow = TenpaiProfile.of(listOf(WaitValue(count = 2, tsumoValue = 1000.0, ronValue = 1000.0)), unseenTotal = 100)
        val wide = TenpaiProfile.of(listOf(WaitValue(count = 8, tsumoValue = 1000.0, ronValue = 1000.0)), unseenTotal = 100)

        assertTrue(wide.outlook(10, outlook).winProbability > narrow.outlook(10, outlook).winProbability)
    }

    /** 剩餘輪數越多，和牌機率越高。沒有剩餘輪數時不可能和牌。 */
    @Test
    fun `more remaining cycles give a higher win probability`() {
        assertTrue(profile.outlook(10, outlook).winProbability > profile.outlook(3, outlook).winProbability)
        assertEquals(WinOutlook.NONE, profile.outlook(0, outlook))
    }

    /** 本局越容易因他家和牌而結束，和牌機率越低。 */
    @Test
    fun `a round that may end early lowers the win probability`() {
        val endless = outlook.copy(continuationRate = 1.0)

        assertTrue(profile.outlook(10, outlook).winProbability < profile.outlook(10, endless).winProbability)
    }

    /** 不能榮和的聽牌只剩自摸機會，機率較低。 */
    @Test
    fun `a wait that cannot win by ron only counts self draws`() {
        val tsumoOnly = TenpaiProfile.of(listOf(WaitValue(count = 4, tsumoValue = 1000.0, ronValue = null)), unseenTotal = 100)

        assertEquals(0.0, tsumoOnly.ronRate)
        assertTrue(tsumoOnly.outlook(10, outlook).winProbability < profile.outlook(10, outlook).winProbability)
    }

    /** 期望打點依兩種機會的比例在自摸與榮和點數之間。 */
    @Test
    fun `expected value per win lies between the tsumo and ron values`() {
        val mixed = TenpaiProfile.of(listOf(WaitValue(count = 4, tsumoValue = 2000.0, ronValue = 1000.0)), unseenTotal = 100)
        val result = mixed.outlook(10, outlook)
        val valuePerWin = result.expectedValue / result.winProbability

        assertTrue(valuePerWin > 1000.0 && valuePerWin < 2000.0, "value per win $valuePerWin")
    }

    /** 幾乎每張未見牌都能和、本局也不會提前結束時，浮點捨入不會讓和牌機率超過 1。 */
    @Test
    fun `a near certain win keeps the probability at most one`() {
        val wide = TenpaiProfile.of(listOf(WaitValue(count = 16, tsumoValue = 1000.0, ronValue = 1000.0)), unseenTotal = 17)
        val endless = DrawOutlook(ownDraws = 4, ronChancesPerCycle = 3.0, continuationRate = 1.0)

        val result = wide.outlook(4, endless)

        assertTrue(result.winProbability <= 1.0, "win probability ${result.winProbability}")
    }

    /** 一向聽的和牌機率低於同樣聽牌型直接聽牌，兩向聽再更低。 */
    @Test
    fun `each shanten step lowers the win probability`() {
        val tenpai = profile.outlook(outlook.ownDraws, outlook)
        val oneShanten = oneShantenOutlook(listOf(TenpaiBranch(drawProbability = 0.2, options = listOf(TenpaiOption(profile)))), outlook)
        val twoShanten = distantOutlook(
            shanten = 2,
            firstAdvanceRate = 0.2,
            laterAdvanceRate = 0.2,
            tenpaiProfile = profile,
            outlook = outlook,
        )

        assertTrue(oneShanten.winProbability < tenpai.winProbability)
        assertTrue(twoShanten.winProbability < oneShanten.winProbability)
        assertTrue(twoShanten.winProbability > 0.0)
    }

    /** 向聽數不少於剩餘摸牌次數時無法和牌。 */
    @Test
    fun `a hand too far from ready for the remaining draws cannot win`() {
        listOf(outlook.ownDraws, outlook.ownDraws + 1).forEach { shanten ->
            val result = distantOutlook(shanten = shanten, firstAdvanceRate = 0.5, laterAdvanceRate = 0.5, tenpaiProfile = profile, outlook = outlook)

            assertEquals(WinOutlook.NONE, result, "shanten $shanten")
        }
        assertTrue(
            actual = distantOutlook(shanten = outlook.ownDraws - 1, firstAdvanceRate = 0.5, laterAdvanceRate = 0.5, tenpaiProfile = profile, outlook = outlook)
                .winProbability > 0.0,
        )
    }

    /**
     * 預期進行的輪數：沒有輪數時為 0，每輪必定結束時為 1，每輪必定延續時等於輪數，其他情況為 1 + q + … + q^(輪數 − 1)。
     *
     * 沒有聽牌時每輪都摸不到和牌，延續到下一輪的機率 q 就是本局的延續率。
     */
    @Test
    fun `expected cycles in play follow the geometric series`() {
        /**
         * 每輪延續機率為 [carryOver] 時，[cycles] 輪內預期進行的輪數。
         *
         * @param cycles 可進行的輪數。
         * @param carryOver 每輪延續到下一輪的機率。
         * @return 預期進行的輪數。
         */
        fun expected(cycles: Int, carryOver: Double): Double = TenpaiProfile.NONE.expectedCyclesInPlay(cycles, outlook.copy(continuationRate = carryOver))

        val nearlyOne = 1 - 2.0.pow(-28)
        assertEquals(0.0, expected(0, 0.5))
        assertEquals(0.0, expected(-3, 0.5))
        assertEquals(1.0, expected(5, 0.0), TOLERANCE)
        assertEquals(1.75, expected(3, 0.5), TOLERANCE)
        assertEquals(7.0, expected(7, 1.0))
        assertEquals(1 + nearlyOne, expected(2, nearlyOne), TOLERANCE)
    }

    /** 第一步之後的有效牌較少時，兩向聽的和牌機率較低。 */
    @Test
    fun `fewer tiles after the first step lower the win probability`() {
        val steady = distantOutlook(shanten = 2, firstAdvanceRate = 0.3, laterAdvanceRate = 0.3, tenpaiProfile = profile, outlook = outlook)
        val narrowing = distantOutlook(shanten = 2, firstAdvanceRate = 0.3, laterAdvanceRate = 0.1, tenpaiProfile = profile, outlook = outlook)

        assertTrue(narrowing.winProbability < steady.winProbability)
    }

    /** 一向聽的逐輪加總與以相同機率遞推一步的結果一致。 */
    @Test
    fun `one shanten enumeration agrees with a single recurrence step`() {
        val enumerated = oneShantenOutlook(listOf(TenpaiBranch(drawProbability = 0.2, options = listOf(TenpaiOption(profile)))), outlook)
        val recurred = distantOutlook(shanten = 1, firstAdvanceRate = 0.2, laterAdvanceRate = 0.2, tenpaiProfile = profile, outlook = outlook)

        assertEquals(recurred.winProbability, enumerated.winProbability, absoluteTolerance = 1e-9)
        assertEquals(recurred.expectedValue, enumerated.expectedValue, absoluteTolerance = 1e-6)
    }

    /** 聽牌路線依剩餘輪數選擇期望值較高的打法：輪數多時值得付出宣告成本，輪數少時默聽。 */
    @Test
    fun `a branch picks the better option for the remaining cycles`() {
        val dama = TenpaiOption(profile)
        val declared = TenpaiOption(
            profile = TenpaiProfile.of(listOf(WaitValue(count = 4, tsumoValue = 8000.0, ronValue = 8000.0)), unseenTotal = 100),
            cost = 1000.0,
        )
        val branch = TenpaiBranch(drawProbability = 0.2, options = listOf(dama, declared))

        assertEquals(declared.outlook(10, outlook), branch.outlook(10, outlook))
        assertEquals(dama.outlook(1, outlook), branch.outlook(1, outlook))
    }

    /** 宣告後不能換牌的手牌預期進行的輪數，會因聽牌寬而變少。 */
    @Test
    fun `a wider wait ends the hand sooner`() {
        val narrow = TenpaiProfile.of(listOf(WaitValue(count = 1, tsumoValue = 1000.0, ronValue = 1000.0)), unseenTotal = 100)
        val wide = TenpaiProfile.of(listOf(WaitValue(count = 8, tsumoValue = 1000.0, ronValue = 1000.0)), unseenTotal = 100)

        assertTrue(wide.expectedCyclesInPlay(10, outlook) < narrow.expectedCyclesInPlay(10, outlook))
        assertTrue(narrow.expectedCyclesInPlay(10, outlook) <= 10.0)
    }

    /** 測試常數。 */
    private companion object {
        /** 浮點計算允許的誤差。小於延續機率接近 1 時直接相減造成的誤差。 */
        const val TOLERANCE: Double = 1e-12
    }
}
