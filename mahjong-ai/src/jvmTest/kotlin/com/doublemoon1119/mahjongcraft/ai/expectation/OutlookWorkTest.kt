package com.doublemoon1119.mahjongcraft.ai.expectation

import kotlin.math.abs
import kotlin.math.pow
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertTrue

/**
 * 驗證和牌前景的推算量不隨極端的向聽數或輪數成長。
 *
 * 推算量隨向聽數或輪數成長的寫法要執行兆步以上，在 CI 上會超過驗證建置的停滯時限而被中止，並盡力留下執行緒傾印。
 */
class OutlookWorkTest {
    /** 十輪、每輪三張對手捨牌折半計算、每輪有 10% 機率因他家和牌而結束。 */
    private val outlook = DrawOutlook(ownDraws = 10, ronChancesPerCycle = 1.5, continuationRate = 0.9)

    /**
     * 向聽數接近整數上限時立即得到無法和牌。
     *
     * 推算量隨向聽數成長的寫法每次要執行約 21 億輪。以略有不同的向聽數重複計算 [REPEATS] 次，這種寫法整體要執行兩兆輪以上。
     */
    @Test
    fun `a huge shanten finishes without stepping through it`() {
        val profile = TenpaiProfile.of(listOf(WaitValue(count = 4, tsumoValue = 1000.0, ronValue = 1000.0)), unseenTotal = 100)

        val results = (REPEATS - 1 downTo 0).map { offset ->
            distantOutlook(
                shanten = Int.MAX_VALUE - offset,
                firstAdvanceRate = 0.5,
                laterAdvanceRate = 0.5,
                tenpaiProfile = profile,
                outlook = outlook,
            )
        }

        assertEquals(List(REPEATS) { WinOutlook.NONE }, results)
    }

    /**
     * 輪數接近整數上限時，預期進行的輪數立即得到等比級數的和。
     *
     * - 每輪延續機率為 0.5 時為 2。
     * - 每輪延續機率為 1 − 2⁻³⁰、輪數為整數上限時，各項到最後一輪仍未趨近 0，結果約為 928,426,670.126（以高精度計算）。
     *
     * 逐輪加總、或加到項值歸零才停止的寫法，每次都要執行約 21 億步。以略有不同的輪數重複計算 [REPEATS] 次，
     * 這種寫法整體要執行兩兆步以上。
     */
    @Test
    fun `a huge cycle count finishes without stepping through it`() {
        val nearlyOne = 1 - 2.0.pow(-30)

        /**
         * 每輪延續機率為 [carryOver] 時，以略有不同的接近整數上限輪數重複計算。
         *
         * @param carryOver 每輪延續到下一輪的機率。
         * @return 依輪數由小到大排列的結果，最後一個是輪數為整數上限時的結果。
         */
        fun repeated(carryOver: Double): List<Double> {
            val draws = outlook.copy(continuationRate = carryOver)
            return (REPEATS - 1 downTo 0).map { offset -> TenpaiProfile.NONE.expectedCyclesInPlay(Int.MAX_VALUE - offset, draws) }
        }

        val fast = repeated(0.5)
        val slow = repeated(nearlyOne)

        assertTrue(fast.all { abs(it - 2.0) <= 1e-12 }, "$fast")
        assertTrue(slow.zipWithNext().all { (shorter, longer) -> shorter < longer }, "longer play gives more expected cycles")
        assertEquals(928_426_670.125_962_9, slow.last(), 1e-3)
    }

    /** 測試常數。 */
    private companion object {
        /** 極大向聽數與輪數的重複計算次數，使逐步計算的寫法無法在建置時間內完成。 */
        const val REPEATS: Int = 1000
    }
}
