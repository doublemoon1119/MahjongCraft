package com.doublemoon1119.mahjongcraft.platform.minecraft.mod.server.game.debug.autotest

import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.time.Duration.Companion.minutes
import kotlin.time.Duration.Companion.seconds
import kotlin.time.TestTimeSource

/** 驗證刻加速依是否有牌局推進切換刻速、遵守安全上限並在停止時改回原速。 */
class AutotestAccelerationTest {
    /** 模擬的原版刻速；null 表示這個版本不能調整刻速。 */
    private var rate: Float? = 20f

    /** 模擬的 sprint 狀態。 */
    private var sprinting = false

    /** 模擬的凍結狀態。 */
    private var frozen = false

    /** 依序設定過的刻速。 */
    private val setRates = mutableListOf<Float>()

    /** 測試用的實際時間。 */
    private val clock = TestTimeSource()

    /** 模擬的原版刻速狀態。 */
    private val vanilla = object : AutotestAcceleration.VanillaTickRate {
        override fun tickRate(): Float? = rate

        override fun setTickRate(ticksPerSecond: Float): Boolean {
            if (rate == null) return false
            rate = ticksPerSecond
            setRates += ticksPerSecond
            return true
        }

        override fun sprinting(): Boolean = sprinting

        override fun frozen(): Boolean = frozen
    }

    /**
     * 建立刻加速。
     *
     * @param tickBudget 刻數上限。
     * @return 刻加速。
     */
    private fun acceleration(tickBudget: Long = 1_000) = AutotestAcceleration(
        vanilla = vanilla,
        fastTicksPerSecond = 1_000f,
        tickBudget = tickBudget,
        timeBudget = 1.minutes,
        timeSource = clock,
    )

    /** 沒有推進時提高刻速，有推進時改回每秒 20 刻；刻速相同時不重複設定；停止時改回原速並確認，第二次停止回傳同一個結果、不再設定。 */
    @Test
    fun `the tick rate follows whether a match is advancing`() {
        val acceleration = acceleration()

        assertEquals(AutotestAcceleration.StartResult.STARTED, acceleration.start())
        acceleration.onTick(advancing = false)
        acceleration.onTick(advancing = false)
        acceleration.onTick(advancing = true)
        acceleration.onTick(advancing = false)
        assertEquals(AutotestAcceleration.StopResult.RESTORED, acceleration.stop())
        assertEquals(AutotestAcceleration.StopResult.RESTORED, acceleration.stop())

        assertEquals(listOf(1_000f, 20f, 1_000f, 20f), setRates)
        assertEquals(true, acceleration.ranFast)
        assertEquals(false, acceleration.endedEarly)
        val values = acceleration.timing().values
        assertEquals(3L, values["fastTicks"])
        assertEquals(1L, values["gatedTicks"])
        assertEquals(3L, values["rateChangesCount"])
        assertEquals(1L, values["stop:restoredCount"])
    }

    /** 不能調整刻速的版本、刻速不是原速、正在 sprint 或凍結時不開始，也不改刻速。 */
    @Test
    fun `it does not start over another tick state`() {
        rate = null
        assertEquals(AutotestAcceleration.StartResult.UNSUPPORTED, acceleration().start())

        rate = 40f
        assertEquals(AutotestAcceleration.StartResult.BUSY, acceleration().start())

        rate = 20f
        sprinting = true
        assertEquals(AutotestAcceleration.StartResult.BUSY, acceleration().start())

        sprinting = false
        frozen = true
        val refused = acceleration()
        assertEquals(AutotestAcceleration.StartResult.BUSY, refused.start())
        refused.onTick(advancing = false)
        assertEquals(AutotestAcceleration.StopResult.NOT_RUNNING, refused.stop())

        assertEquals(emptyList(), setRates)
    }

    /** 刻數上限用完時改回原速並不再加速；實際時間上限用完時也一樣。 */
    @Test
    fun `budgets end the acceleration`() {
        val byTicks = acceleration(tickBudget = 2)
        byTicks.start()
        byTicks.onTick(advancing = false)
        byTicks.onTick(advancing = false)
        byTicks.onTick(advancing = false)
        assertEquals(listOf(1_000f, 20f), setRates)
        assertEquals(1L, byTicks.timing().values["tickBudgetExhaustedCount"])
        assertEquals(true, byTicks.endedEarly)

        setRates.clear()
        val byTime = acceleration()
        byTime.start()
        byTime.onTick(advancing = false)
        clock += 61.seconds
        byTime.onTick(advancing = false)
        byTime.onTick(advancing = false)
        assertEquals(listOf(1_000f, 20f), setRates)
        assertEquals(1L, byTime.timing().values["timeBudgetExhaustedCount"])
        assertEquals(0L, byTime.timing().values["tickBudgetExhaustedCount"])
    }

    /** 設定加速後在下一次刻結束前就停止時，沒有任何刻間隔以加速刻速排程，不算跑過快刻；連續兩次刻結束都在加速刻速下才算。 */
    @Test
    fun `an acceleration stopped right after it was set has not run fast`() {
        val stoppedEarly = acceleration()
        stoppedEarly.start()
        stoppedEarly.onTick(advancing = false)
        stoppedEarly.stop()
        assertEquals(false, stoppedEarly.ranFast)

        val ran = acceleration()
        ran.start()
        ran.onTick(advancing = false)
        ran.onTick(advancing = false)
        assertEquals(false, ran.ranFast, "only one tick ended after the rate was set")
        ran.onTick(advancing = false)
        assertEquals(true, ran.ranFast)

        val alternating = acceleration()
        alternating.start()
        listOf(false, true, false, true, false, true).forEach { alternating.onTick(advancing = it) }
        assertEquals(false, alternating.ranFast, "separate short accelerations were added together")
    }

    /** 停止後刻速仍不是原速時記為改回失敗。 */
    @Test
    fun `a rate that stays changed counts as a failed restore`() {
        var stuckRate = 20f
        val stuck = object : AutotestAcceleration.VanillaTickRate {
            override fun tickRate(): Float = stuckRate

            override fun setTickRate(ticksPerSecond: Float): Boolean {
                // 只接受提高刻速，改回原速沒有效果。
                if (ticksPerSecond != AutotestAcceleration.NORMAL_TICKS_PER_SECOND) stuckRate = ticksPerSecond
                return true
            }

            override fun sprinting(): Boolean = false

            override fun frozen(): Boolean = false
        }
        val acceleration = AutotestAcceleration(stuck, fastTicksPerSecond = 1_000f, tickBudget = 1_000, timeBudget = 1.minutes, timeSource = clock)
        acceleration.start()
        acceleration.onTick(advancing = false)

        assertEquals(AutotestAcceleration.StopResult.RESTORE_FAILED, acceleration.stop())
        assertEquals(1L, acceleration.timing().values["stop:restore_failedCount"])
    }

    /** 提高的刻速沒有生效時改回原速、不再加速，記為設定失敗。 */
    @Test
    fun `a rate that does not take effect ends the acceleration`() {
        var appliedRate = 20f
        val ignoring = object : AutotestAcceleration.VanillaTickRate {
            override fun tickRate(): Float = appliedRate

            override fun setTickRate(ticksPerSecond: Float): Boolean {
                // 只接受改回原速，提高的刻速沒有效果。
                if (ticksPerSecond == AutotestAcceleration.NORMAL_TICKS_PER_SECOND) appliedRate = ticksPerSecond
                return true
            }

            override fun sprinting(): Boolean = false

            override fun frozen(): Boolean = false
        }
        val acceleration = AutotestAcceleration(ignoring, fastTicksPerSecond = 1_000f, tickBudget = 1_000, timeBudget = 1.minutes, timeSource = clock)
        acceleration.start()
        acceleration.onTick(advancing = false)
        acceleration.onTick(advancing = false)

        assertEquals(true, acceleration.endedEarly)
        assertEquals(1L, acceleration.timing().values["applyFailedCount"])
        assertEquals(1L, acceleration.timing().values["rateChangesCount"])
        assertEquals(AutotestAcceleration.StopResult.RESTORED, acceleration.stop())
    }

    /** 改回失敗後再停止一次會重試，成功時記為已改回。 */
    @Test
    fun `a failed restore is retried`() {
        var ignoreRestore = true
        var appliedRate = 20f
        val flaky = object : AutotestAcceleration.VanillaTickRate {
            override fun tickRate(): Float = appliedRate

            override fun setTickRate(ticksPerSecond: Float): Boolean {
                if (ticksPerSecond != AutotestAcceleration.NORMAL_TICKS_PER_SECOND || !ignoreRestore) appliedRate = ticksPerSecond
                return true
            }

            override fun sprinting(): Boolean = false

            override fun frozen(): Boolean = false
        }
        val acceleration = AutotestAcceleration(flaky, fastTicksPerSecond = 1_000f, tickBudget = 1_000, timeBudget = 1.minutes, timeSource = clock)
        acceleration.start()
        acceleration.onTick(advancing = false)
        assertEquals(AutotestAcceleration.StopResult.RESTORE_FAILED, acceleration.stop())

        ignoreRestore = false

        assertEquals(AutotestAcceleration.StopResult.RESTORED, acceleration.stop())
    }
}
