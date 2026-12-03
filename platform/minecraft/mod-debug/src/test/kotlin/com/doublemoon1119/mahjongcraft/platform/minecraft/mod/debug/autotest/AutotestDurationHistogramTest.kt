package com.doublemoon1119.mahjongcraft.platform.minecraft.mod.debug.autotest

import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.time.Duration.Companion.microseconds
import kotlin.time.Duration.Companion.milliseconds
import kotlin.time.Duration.Companion.seconds

/** 驗證耗時直方圖的分位數、上限與空資料。 */
class AutotestDurationHistogramTest {
    /** 沒有資料時只回報筆數 0，不回報分位數。 */
    @Test
    fun `an empty histogram reports only its count`() {
        assertEquals(mapOf("tickCount" to 0L), AutotestDurationHistogram().values("tick"))
    }

    /** 分位數取所在格（100 微秒）的上界，但不超過最大值；負值當作 0。 */
    @Test
    fun `quantiles round up to the bucket without exceeding the maximum`() {
        val histogram = AutotestDurationHistogram()
        repeat(97) { histogram.record(1.milliseconds) }
        repeat(2) { histogram.record(20.milliseconds) }
        histogram.record((-5).milliseconds)

        val values = histogram.values("tick")

        assertEquals(100L, values["tickCount"])
        assertEquals(0L, values["tickOverflowCount"])
        assertEquals(1_100L, values["tickP50Micros"])
        assertEquals(1_100L, values["tickP90Micros"])
        assertEquals(20_000L, values["tickP99Micros"])
        assertEquals(20_000L, values["tickMaxMicros"])
    }

    /** 單筆資料的分位數都是那一筆；2 秒（含）以上計入超出數，落在超出範圍的分位數不回報，最大值另列。 */
    @Test
    fun `quantiles beyond the limit are not reported`() {
        val single = AutotestDurationHistogram().apply { record(250.microseconds) }
        assertEquals(250L, single.values("x")["xP50Micros"])

        val histogram = AutotestDurationHistogram()
        repeat(8) { histogram.record(1.milliseconds) }
        histogram.record(2.seconds)
        histogram.record(5.seconds)

        val values = histogram.values("interval")

        assertEquals(2L, values["intervalOverflowCount"])
        assertEquals(1_100L, values["intervalP50Micros"])
        assertFalse("intervalP90Micros" in values, "the 90th percentile falls beyond the limit")
        assertFalse("intervalP99Micros" in values)
        assertEquals(5_000_000L, values["intervalMaxMicros"])
    }
}
