package com.doublemoon1119.mahjongcraft.platform.minecraft.mod.client.debug.autotest.tickrate

import com.doublemoon1119.mahjongcraft.platform.minecraft.mod.debug.autotest.tickrate.AutotestTickRateOwner
import com.doublemoon1119.mahjongcraft.platform.minecraft.mod.debug.autotest.tickrate.TickLeaseOutcome
import com.doublemoon1119.mahjongcraft.platform.minecraft.mod.debug.autotest.tickrate.TickLeaseState
import java.util.concurrent.Executor
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertIs
import kotlin.test.assertNotNull
import kotlin.test.assertTrue

class AutotestClientTickLeaseTest {
    /** 寫入即提交的刻速。 */
    private class Control : AutotestTickRateOwner.Control {
        lateinit var owner: AutotestTickRateOwner

        override fun baselineIntervalNanos(): Long = BASELINE

        override fun write(intervalNanos: Long) {
            owner.onCommittedWrite()
        }

        override fun ineligibility(): String? = null
    }

    private val control = Control()
    private val owner = AutotestTickRateOwner(control).also { control.owner = it }
    private val timer = Any()
    private val level = Any()
    private var identityChange: String? = null
    private val generation = assertNotNull(owner.register().generation)
    private val lease = AutotestClientTickLease(
        owner = owner,
        generation = generation,
        server = Executor { it.run() },
        serverAlive = { true },
        liveTimer = timer,
        level = level,
    ) { identityChange }

    /** 取得並讓伺服器排第一刻（還沒有用戶端確認）。 */
    private fun acquire() {
        owner.runAcquire(generation, FAST)
        serverLoop(arrivalKnown = false)
    }

    /** 伺服器主迴圈的一輪與刻結束。 */
    private fun serverLoop(arrivalKnown: Boolean = true) {
        owner.onLoopSample(scheduledIntervalNanos = FAST, arrivalKnown = arrivalKnown, frozen = false)
        owner.onTickEnd(worldAdvanced = true)
    }

    /** 取得、用戶端確認、伺服器開窗。 */
    private fun openWindow() {
        acquire()
        frame(requested = 1)
        serverLoop()
        val sequence = assertIs<TickLeaseState.Owned>(owner.state()).sequence
        assertTrue(owner.windowOpen(generation, sequence))
    }

    /**
     * 用戶端的一幀：計時器推進、換算、回傳要求的刻數，再照原版的刻迴圈執行（上限每圈重算）。
     *
     * @param requested 要求的刻數。
     * @param reached 是否走到原版會套用刻速的分支。
     * @param beforeLoop 刻迴圈之前（用戶端工作執行的時機）。
     * @param afterTick 每一刻之後，參數是這一幀已執行的刻數。
     * @return 換算用的每刻毫秒。
     */
    private fun frame(requested: Int, reached: Boolean = true, beforeLoop: () -> Unit = {}, afterTick: (Int) -> Unit = {}): Float {
        lease.onAdvance(timer, gameRunning = true)
        val millis = lease.convert(timer, VANILLA_MILLIS, reached)
        lease.onRequested(timer, requested)
        beforeLoop()
        var executed = 0
        while (executed < lease.tickLoopBound(minOf(VANILLA_TICKS_PER_FRAME, requested))) {
            lease.beforeClientTick()
            lease.onLevelTick(level, advancesTime = true)
            lease.onWorldTimeAdvanced(level)
            executed++
            afterTick(executed)
        }
        return millis
    }

    @Test
    fun `the first conversion acknowledges and batches after the window opens are admitted`() {
        acquire()
        assertEquals(FAST_MILLIS, frame(requested = 3))
        serverLoop()
        assertEquals(FAST_MILLIS, frame(requested = 3))
        assertEquals(FAST_MILLIS, frame(requested = 14))

        val counts = lease.close()
        assertEquals(3L, counts.fastConversions)
        assertEquals(2L, counts.admittedBatches)
        assertEquals(17L, counts.requestedTicks)
        assertEquals(13L, counts.executedTicks)
        assertEquals(4L, counts.overCapTicks)
        assertEquals(13L, counts.completions)
        assertEquals(emptyMap(), counts.hookMismatches)
        assertIs<TickLeaseState.Closing>(owner.state())
    }

    @Test
    fun `a batch converted before the window opens is not admitted even if it runs after`() {
        acquire()
        frame(requested = 1)
        frame(requested = 2, beforeLoop = { serverLoop() })
        frame(requested = 2)

        val counts = lease.close()
        assertEquals(1L, counts.admittedBatches)
        assertEquals(2L, counts.executedTicks)
        assertEquals(2L, counts.completions)
    }

    @Test
    fun `losing ownership during a batch truncates the rest of the frame`() {
        openWindow()
        frame(requested = 5, afterTick = { executed -> if (executed == 2) owner.poison("External") })
        assertEquals(VANILLA_MILLIS, frame(requested = 1))

        val counts = lease.close()
        assertEquals(2L, counts.executedTicks)
        assertEquals(3L, counts.truncatedTicks)
        assertEquals(2L, counts.completions)
        assertEquals(emptyMap(), counts.hookMismatches)
    }

    @Test
    fun `closing during a frame truncates its remaining accelerated ticks`() {
        openWindow()
        var counts: AutotestClientTickCounts? = null
        frame(requested = 4, beforeLoop = { counts = lease.close() })

        assertEquals(0L, assertNotNull(counts).executedTicks)
        assertEquals(4L, assertNotNull(counts).inFlightAdmittedTicks)
        assertEquals(VANILLA_MILLIS, frame(requested = 2))
        assertEquals(1L, lease.conversionsAfterClose)
    }

    @Test
    fun `vanilla batches are never truncated`() {
        // 還沒取得：狀態是取得中，換算一律走原版，刻迴圈照原版的上限執行。
        var executed = 0
        frame(requested = 3, afterTick = { executed = it })
        assertEquals(3, executed)

        lease.close()
        executed = 0
        assertEquals(VANILLA_MILLIS, frame(requested = 3, afterTick = { executed = it }))
        assertEquals(3, executed)
    }

    @Test
    fun `the barrier keeps the vanilla interval and never acknowledges`() {
        lease.barrier = true
        acquire()
        assertEquals(VANILLA_MILLIS, frame(requested = 1))
        serverLoop()
        serverLoop()
        val sequence = assertIs<TickLeaseState.Owned>(owner.state()).sequence
        assertFalse(owner.windowOpen(generation, sequence))

        val counts = lease.close()
        assertEquals(0L, counts.fastConversions)
        assertEquals(1L, counts.blockedConversions)
    }

    @Test
    fun `a conversion outside the vanilla tick rate branch keeps the vanilla interval`() {
        acquire()
        assertEquals(VANILLA_MILLIS, frame(requested = 1, reached = false))
        serverLoop()
        val sequence = assertIs<TickLeaseState.Owned>(owner.state()).sequence
        assertFalse(owner.windowOpen(generation, sequence))
    }

    @Test
    fun `an identity change poisons the lease`() {
        acquire()
        identityChange = "The client level changed"
        assertEquals(VANILLA_MILLIS, frame(requested = 1))
        assertEquals("The client level changed", assertIs<TickLeaseState.Closing>(owner.state()).interference)
    }

    @Test
    fun `an identity change during a batch truncates it and poisons the lease`() {
        openWindow()
        frame(requested = 4, afterTick = { executed -> if (executed == 1) identityChange = "The connection changed" })

        assertEquals("The connection changed", assertIs<TickLeaseState.Closing>(owner.state()).interference)
        val counts = lease.close()
        assertEquals(1L, counts.executedTicks)
        assertEquals(3L, counts.truncatedTicks)
    }

    @Test
    fun `an identity change between conversion and a vanilla batch poisons the lease at the loop`() {
        lease.barrier = true
        acquire()
        var executed = 0
        frame(requested = 2, beforeLoop = { identityChange = "The connection changed" }, afterTick = { executed = it })

        // 原版間隔的批次照原版執行，身分改變在刻迴圈的上限判斷時記下。
        assertEquals(2, executed)
        assertEquals("The connection changed", assertIs<TickLeaseState.Closing>(owner.state()).interference)
    }

    @Test
    fun `an identity change between the loop bound and admission of a vanilla batch poisons the lease`() {
        lease.barrier = true
        acquire()
        lease.onAdvance(timer, gameRunning = true)
        lease.convert(timer, VANILLA_MILLIS, reachedBranch = true)
        lease.onRequested(timer, 2)
        assertEquals(2, lease.tickLoopBound(2))
        identityChange = "The client level changed"
        lease.beforeClientTick()

        assertEquals("The client level changed", assertIs<TickLeaseState.Closing>(owner.state()).interference)
    }

    @Test
    fun `in flight ticks at close exclude ticks already truncated`() {
        openWindow()
        lease.onAdvance(timer, gameRunning = true)
        lease.convert(timer, VANILLA_MILLIS, reachedBranch = true)
        lease.onRequested(timer, 5)
        repeat(2) {
            lease.tickLoopBound(5)
            lease.beforeClientTick()
            lease.onLevelTick(level, advancesTime = true)
            lease.onWorldTimeAdvanced(level)
        }
        owner.poison("External")
        assertEquals(2, lease.tickLoopBound(5))
        // 在被截掉的同一幀要求結束：截掉的三刻不能再算成准入未執行。
        val counts = lease.close()

        assertEquals(3L, counts.truncatedTicks)
        assertEquals(0L, counts.inFlightAdmittedTicks)
    }

    @Test
    fun `a missing world time receipt is settled at the next client tick`() {
        openWindow()
        lease.onAdvance(timer, gameRunning = true)
        lease.convert(timer, VANILLA_MILLIS, reachedBranch = true)
        lease.onRequested(timer, 2)
        lease.tickLoopBound(2)
        lease.beforeClientTick()
        lease.onLevelTick(level, advancesTime = true)
        lease.tickLoopBound(2)
        lease.beforeClientTick()

        assertEquals(mapOf("world-time" to 1L), lease.close().hookMismatches)
    }

    @Test
    fun `an identity change before the lease is owned prevents the write`() {
        identityChange = "The client level changed"
        lease.onAdvance(timer, gameRunning = false)
        owner.runAcquire(generation, FAST)

        val result = assertIs<TickLeaseState.Ended>(owner.state()).result
        assertEquals(TickLeaseOutcome.NOT_WRITTEN, result.outcome)
        assertEquals("The client level changed", result.interference)
    }

    @Test
    fun `an identity change seen by an old lease does not poison a newer generation`() {
        acquire()
        lease.close()
        owner.runRelease(generation)
        val newer = assertNotNull(owner.register().generation)
        identityChange = "The client level changed"
        lease.onAdvance(timer, gameRunning = false)

        assertEquals(TickLeaseState.Acquiring(newer), owner.state())
    }

    @Test
    fun `other timers and levels are ignored`() {
        openWindow()
        val other = Any()
        assertEquals(VANILLA_MILLIS, lease.convert(other, VANILLA_MILLIS, reachedBranch = true))
        lease.onRequested(other, 5)
        lease.onWorldTimeAdvanced(other)

        val counts = lease.close()
        assertEquals(1L, counts.fastConversions)
        assertEquals(0L, counts.completions)
        assertEquals(emptyMap(), counts.hookMismatches)
    }

    @Test
    fun `missing hooks are reported against their independent observations`() {
        acquire()
        // 換算之後沒有回傳要求的刻數。
        lease.onAdvance(timer, gameRunning = true)
        lease.convert(timer, VANILLA_MILLIS, reachedBranch = true)
        // 刻迴圈少執行一刻。
        lease.onAdvance(timer, gameRunning = true)
        lease.convert(timer, VANILLA_MILLIS, reachedBranch = true)
        lease.onRequested(timer, 2)
        lease.tickLoopBound(2)
        lease.beforeClientTick()
        // 遊戲進行中的一幀沒有換算（下一幀開始時結算）。
        lease.onAdvance(timer, gameRunning = true)
        lease.onAdvance(timer, gameRunning = false)

        assertNotNull(lease.liveHookFailure())
        val mismatches = lease.close().hookMismatches
        assertEquals(mapOf("client-tick" to 1L, "denominator" to 1L, "requested" to 1L), mismatches)
    }

    @Test
    fun `each world tick that advances time needs exactly one time receipt`() {
        openWindow()
        // 推進時間的一刻沒有回執，下一刻開始時記下；沒有推進時間的一刻收到回執也記下。
        lease.onLevelTick(level, advancesTime = true)
        lease.onLevelTick(level, advancesTime = false)
        lease.onWorldTimeAdvanced(level)

        assertEquals(mapOf("world-time" to 2L), lease.close().hookMismatches)
    }

    @Test
    fun `frames without a conversion while the game is not running are not mismatches`() {
        acquire()
        lease.onAdvance(timer, gameRunning = false)
        lease.onAdvance(timer, gameRunning = false)
        frame(requested = 1)

        assertEquals(null, lease.liveHookFailure())
    }

    private companion object {
        const val BASELINE = 50_000_000L
        const val FAST = 5_000_000L
        const val FAST_MILLIS = 5f
        const val VANILLA_MILLIS = 50f
        const val VANILLA_TICKS_PER_FRAME = 10
    }
}
