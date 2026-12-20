package com.doublemoon1119.mahjongcraft.platform.minecraft.mod.client.time

import kotlin.test.Test
import kotlin.test.assertTrue
import kotlin.time.Duration.Companion.milliseconds
import kotlin.time.TimeSource

/** [RealTimeClientMonotonicClock] 不等客戶端 tick 就跟著真實時間前進的測試。 */
class RealTimeClientMonotonicClockTest {
    /** 兩次讀取之間經過的真實時間，時鐘全部算進去，不需要任何 tick。 */
    @Test
    @Suppress("DirectSystemTime")
    fun `advances with real time between reads without any tick`() {
        val clock = RealTimeClientMonotonicClock()
        val start = clock.now()
        val outside = TimeSource.Monotonic.markNow()
        while (outside.elapsedNow() < 5.milliseconds) {
            // 等真實時間經過一段可量測的長度。
        }
        val elapsedOutside = outside.elapsedNow()

        val advanced = clock.now() - start

        assertTrue(advanced >= elapsedOutside, "advanced $advanced, real time $elapsedOutside")
    }
}
