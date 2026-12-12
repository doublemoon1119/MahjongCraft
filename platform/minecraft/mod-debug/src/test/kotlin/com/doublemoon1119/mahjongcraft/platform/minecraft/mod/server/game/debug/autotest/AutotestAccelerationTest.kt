package com.doublemoon1119.mahjongcraft.platform.minecraft.mod.server.game.debug.autotest

import com.doublemoon1119.mahjongcraft.platform.minecraft.mod.debug.autotest.AutotestWaitOutcome
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertIs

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
    )

    /** 沒有推進時提高刻速，有推進時改回每秒 20 刻；刻速相同時不重複設定；停止時改回原速並確認，第二次停止回傳同一個結果、不再設定。 */
    @Test
    fun `the tick rate follows whether a match is advancing`() {
        val acceleration = acceleration()

        assertEquals(AutotestAcceleration.StartResult.STARTED, acceleration.start())
        acceleration.onTick(advancing = false, outcome = PENDING)
        acceleration.onTick(advancing = false, outcome = PENDING)
        acceleration.onTick(advancing = true, outcome = PENDING)
        acceleration.onTick(advancing = false, outcome = PENDING)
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

    /** 加速中世界被凍結時改回每秒 20 刻，凍結期間不用掉上限；解除後再加速；凍結中有了結果照常記下並不再加速。 */
    @Test
    fun `a freeze during acceleration restores the normal rate without using the budget`() {
        val acceleration = acceleration(tickBudget = 3)

        assertEquals(AutotestAcceleration.StartResult.STARTED, acceleration.start())
        acceleration.onTick(advancing = false, outcome = PENDING)
        frozen = true
        repeat(5) { acceleration.onTick(advancing = false, outcome = PENDING) }
        assertEquals(20f, rate)
        frozen = false
        acceleration.onTick(advancing = false, outcome = PENDING)
        assertEquals(1_000f, rate)
        frozen = true
        acceleration.onTick(advancing = false, outcome = AutotestWaitOutcome.Ready(Unit))
        frozen = false
        acceleration.onTick(advancing = false, outcome = PENDING)

        assertEquals(listOf(1_000f, 20f, 1_000f, 20f), setRates)
        assertEquals(false, acceleration.endedEarly)
        assertEquals(AutotestWaitOutcome.Ready(Unit), acceleration.waitOutcome())
        val values = acceleration.timing().values
        assertEquals(2L, values["fastTicks"])
        assertEquals(6L, values["frozenTicks"])
        assertEquals(0L, values["tickBudgetExhaustedCount"])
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
        refused.onTick(advancing = false, outcome = PENDING)
        assertEquals(AutotestAcceleration.StopResult.NOT_RUNNING, refused.stop())

        assertEquals(emptyList(), setRates)
    }

    /** 刻數上限用完時改回原速並不再加速。 */
    @Test
    fun `budgets end the acceleration`() {
        val byTicks = acceleration(tickBudget = 2)
        byTicks.start()
        byTicks.onTick(advancing = false, outcome = PENDING)
        byTicks.onTick(advancing = false, outcome = PENDING)
        byTicks.onTick(advancing = false, outcome = PENDING)
        assertEquals(listOf(1_000f, 20f), setRates)
        assertEquals(1L, byTicks.timing().values["tickBudgetExhaustedCount"])
        assertEquals(true, byTicks.endedEarly)
    }

    /** 要等的事有結果的那一刻剛好用完刻數上限時，先算有結果：改回原速，不算提早結束；之後的刻不再改刻速。 */
    @Test
    fun `a result on the tick the budget runs out is not an early end`() {
        val acceleration = acceleration(tickBudget = 2)
        acceleration.start()
        acceleration.onTick(advancing = false, outcome = PENDING)
        acceleration.onTick(advancing = false, outcome = READY)
        acceleration.onTick(advancing = false, outcome = READY)
        assertEquals(listOf(1_000f, 20f), setRates)
        assertEquals(false, acceleration.endedEarly)
        assertEquals(1L, acceleration.timing().values["settledCount"])
        assertEquals(0L, acceleration.timing().values["tickBudgetExhaustedCount"])
    }

    /** 要等的事在刻結束時才算有結果：那一刻結束之前等待的一方還在等，結束之後讀到的是記下的結果，而且那一刻已算進快刻。 */
    @Test
    fun `the wait reads the result recorded at tick end`() {
        val acceleration = acceleration()
        acceleration.start()
        acceleration.onTick(advancing = false, outcome = PENDING)
        acceleration.onTick(advancing = false, outcome = PENDING)
        assertIs<AutotestWaitOutcome.Pending>(acceleration.waitOutcome())
        assertEquals(false, acceleration.ranFast)
        acceleration.onTick(advancing = false, outcome = READY)
        assertEquals(READY, acceleration.waitOutcome())
        assertEquals(true, acceleration.ranFast)
        acceleration.onTick(advancing = false, outcome = AutotestWaitOutcome.Failed("changed later"))
        assertEquals(READY, acceleration.waitOutcome())
        assertEquals(false, acceleration.endedEarly)
    }

    /** 有一桌不可能再回房時，記下的是那個失敗原因，不是之後用完上限。 */
    @Test
    fun `a terminal outcome keeps its reason`() {
        val acceleration = acceleration(tickBudget = 2)
        acceleration.start()
        acceleration.onTick(advancing = false, outcome = AutotestWaitOutcome.Failed("riichi: no room"))
        acceleration.onTick(advancing = false, outcome = PENDING)
        acceleration.onTick(advancing = false, outcome = PENDING)
        assertEquals(AutotestWaitOutcome.Failed("riichi: no room"), acceleration.waitOutcome())
        assertEquals(false, acceleration.endedEarly)
    }

    /** 沒有結果而用完上限時，等待的一方得到提早結束的失敗。 */
    @Test
    fun `an exhausted budget without a result fails the wait`() {
        val acceleration = acceleration(tickBudget = 1)
        acceleration.start()
        acceleration.onTick(advancing = false, outcome = PENDING)
        assertIs<AutotestWaitOutcome.Failed>(acceleration.waitOutcome())
    }

    /** 設定加速後在下一次刻結束前就停止時，沒有任何刻間隔以加速刻速排程，不算跑過快刻；連續兩次刻結束都在加速刻速下才算。 */
    @Test
    fun `an acceleration stopped right after it was set has not run fast`() {
        val stoppedEarly = acceleration()
        stoppedEarly.start()
        stoppedEarly.onTick(advancing = false, outcome = PENDING)
        stoppedEarly.stop()
        assertEquals(false, stoppedEarly.ranFast)

        val ran = acceleration()
        ran.start()
        ran.onTick(advancing = false, outcome = PENDING)
        ran.onTick(advancing = false, outcome = PENDING)
        assertEquals(false, ran.ranFast, "only one tick ended after the rate was set")
        ran.onTick(advancing = false, outcome = PENDING)
        assertEquals(true, ran.ranFast)

        val alternating = acceleration()
        alternating.start()
        listOf(false, true, false, true, false, true).forEach { alternating.onTick(advancing = it, outcome = PENDING) }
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
        val acceleration = AutotestAcceleration(stuck, fastTicksPerSecond = 1_000f, tickBudget = 1_000)
        acceleration.start()
        acceleration.onTick(advancing = false, outcome = PENDING)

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
        val acceleration = AutotestAcceleration(ignoring, fastTicksPerSecond = 1_000f, tickBudget = 1_000)
        acceleration.start()
        acceleration.onTick(advancing = false, outcome = PENDING)
        acceleration.onTick(advancing = false, outcome = PENDING)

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
        val acceleration = AutotestAcceleration(flaky, fastTicksPerSecond = 1_000f, tickBudget = 1_000)
        acceleration.start()
        acceleration.onTick(advancing = false, outcome = PENDING)
        assertEquals(AutotestAcceleration.StopResult.RESTORE_FAILED, acceleration.stop())

        ignoreRestore = false

        assertEquals(AutotestAcceleration.StopResult.RESTORED, acceleration.stop())
    }

    private companion object {
        /** 還沒有結果。 */
        val PENDING = AutotestWaitOutcome.Pending("not yet")

        /** 各桌都已回房。 */
        val READY = AutotestWaitOutcome.Ready(Unit)
    }
}
