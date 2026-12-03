package com.doublemoon1119.mahjongcraft.ai.expectation

import java.util.concurrent.Executors
import java.util.concurrent.TimeUnit
import kotlin.math.abs
import kotlin.math.pow
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertTrue
import kotlin.time.Duration.Companion.seconds

/** 驗證和牌前景的推算量不隨極端的向聽數或輪數成長。 */
class OutlookWorkTest {
    /** 十輪、每輪三張對手捨牌折半計算、每輪有 10% 機率因他家和牌而結束。 */
    private val outlook = DrawOutlook(ownDraws = 10, ronChancesPerCycle = 1.5, continuationRate = 0.9)

    /**
     * 向聽數為整數上限時立即得到無法和牌。
     *
     * 推算量隨向聽數成長時會執行約 21 億步，因此在另一個執行緒計算，超過 [WORK_LIMIT] 就判定失敗，不讓測試卡住。
     */
    @Test
    fun `a huge shanten finishes without stepping through it`() {
        val profile = TenpaiProfile.of(listOf(WaitValue(count = 4, tsumoValue = 1000.0, ronValue = 1000.0)), unseenTotal = 100)

        val result = withinWorkLimit {
            distantOutlook(shanten = Int.MAX_VALUE, firstAdvanceRate = 0.5, laterAdvanceRate = 0.5, tenpaiProfile = profile, outlook = outlook)
        }

        assertEquals(WinOutlook.NONE, result)
    }

    /**
     * 輪數接近整數上限時，預期進行的輪數立即得到等比級數的和。
     *
     * - 每輪延續機率為 0.5 時為 2。
     * - 每輪延續機率為 1 − 2⁻³⁰、輪數為整數上限時，各項到最後一輪仍未趨近 0，結果約為 928,426,670.126（以高精度計算）。
     *
     * 逐輪加總、或加到項值歸零才停止的寫法，每次都要執行約 21 億步。單次可能在數秒內完成，
     * 因此以略有不同的輪數重複計算 [REPEATS] 次，整體超過 [WORK_LIMIT] 就判定失敗。
     */
    @Test
    fun `a huge cycle count finishes without stepping through it`() {
        val nearlyOne = 1 - 2.0.pow(-30)

        /**
         * 每輪延續機率為 [carryOver] 時，以略有不同的接近整數上限輪數重複計算。逾時後每次計算前停止，不再繼續。
         *
         * @param carryOver 每輪延續到下一輪的機率。
         * @return 依輪數由小到大排列的結果，最後一個是輪數為整數上限時的結果。
         */
        fun repeated(carryOver: Double): List<Double> = withinWorkLimit {
            val draws = outlook.copy(continuationRate = carryOver)
            (REPEATS - 1 downTo 0).map { offset ->
                check(!Thread.currentThread().isInterrupted) { "Stopped after the work limit" }
                TenpaiProfile.NONE.expectedCyclesInPlay(Int.MAX_VALUE - offset, draws)
            }
        }

        val fast = repeated(0.5)
        val slow = repeated(nearlyOne)

        assertTrue(fast.all { abs(it - 2.0) <= 1e-12 }, "$fast")
        assertTrue(slow.zipWithNext().all { (shorter, longer) -> shorter < longer }, "longer play gives more expected cycles")
        assertEquals(928_426_670.125_962_9, slow.last(), 1e-3)
    }

    /**
     * 在另一個 daemon 執行緒執行 [block]，超過 [WORK_LIMIT] 時拋出例外讓測試失敗。
     *
     * @param block 要執行的計算。
     * @return 計算結果。
     */
    private fun <T> withinWorkLimit(block: () -> T): T {
        val executor = Executors.newSingleThreadExecutor { task -> Thread(task).apply { isDaemon = true } }
        try {
            return executor.submit<T> { block() }.get(WORK_LIMIT.inWholeMilliseconds, TimeUnit.MILLISECONDS)
        } finally {
            executor.shutdownNow()
        }
    }

    /** 測試常數。 */
    private companion object {
        /** 推算允許的最長時間。正常情況下立即完成，只用來避免退步時卡住。 */
        val WORK_LIMIT = 10.seconds

        /** 極大輪數的重複計算次數，使逐輪計算的寫法遠超過 [WORK_LIMIT]。 */
        const val REPEATS: Int = 1000
    }
}
