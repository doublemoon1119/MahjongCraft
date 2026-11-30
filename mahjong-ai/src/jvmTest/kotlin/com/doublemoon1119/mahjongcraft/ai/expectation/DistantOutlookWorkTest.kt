package com.doublemoon1119.mahjongcraft.ai.expectation

import java.util.concurrent.Executors
import java.util.concurrent.TimeUnit
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.time.Duration.Companion.seconds

/** 驗證兩向聽以上的推算量受剩餘摸牌次數限制，不隨向聽數成長。 */
class DistantOutlookWorkTest {
    /**
     * 向聽數為整數上限時立即得到無法和牌。
     *
     * 推算量隨向聽數成長時會執行約 21 億步，因此在另一個執行緒計算，超過 [WORK_LIMIT] 就判定失敗，不讓測試卡住。
     */
    @Test
    fun `a huge shanten finishes without stepping through it`() {
        val outlook = DrawOutlook(ownDraws = 10, ronChancesPerCycle = 1.5, continuationRate = 0.9)
        val profile = TenpaiProfile.of(listOf(WaitValue(count = 4, tsumoValue = 1000.0, ronValue = 1000.0)), unseenTotal = 100)
        val executor = Executors.newSingleThreadExecutor { task -> Thread(task).apply { isDaemon = true } }
        try {
            val result = executor.submit<WinOutlook> {
                distantOutlook(shanten = Int.MAX_VALUE, firstAdvanceRate = 0.5, laterAdvanceRate = 0.5, tenpaiProfile = profile, outlook = outlook)
            }

            assertEquals(WinOutlook.NONE, result.get(WORK_LIMIT.inWholeMilliseconds, TimeUnit.MILLISECONDS))
        } finally {
            executor.shutdownNow()
        }
    }

    /** 測試常數。 */
    private companion object {
        /** 推算允許的最長時間。正常情況下立即完成，只用來避免退步時卡住。 */
        val WORK_LIMIT = 10.seconds
    }
}
