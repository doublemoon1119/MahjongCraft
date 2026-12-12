package com.doublemoon1119.mahjongcraft.platform.minecraft.mod.client.game

import com.doublemoon1119.mahjongcraft.flow.client.game.ClientDecisionTimerStateStore
import com.doublemoon1119.mahjongcraft.flow.common.game.model.PlayerDecisionPhase
import com.doublemoon1119.mahjongcraft.flow.common.time.MonotonicClock
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertNull
import kotlin.test.assertTrue
import kotlin.time.Duration
import kotlin.time.Duration.Companion.milliseconds
import kotlin.uuid.Uuid

/** [DecisionTimerDisplay] 的本地倒數與凍結測試。 */
class DecisionTimerDisplayTest {
    /** 驗證同步後依本地時間倒數，先扣基本時間再扣保留時間。 */
    @Test
    fun `test reading counts down from the last synchronization`() {
        val clock = MutableClock()
        val store = ClientDecisionTimerStateStore(clock)
        val display = DecisionTimerDisplay(store, clock)
        store.apply(Uuid.random(), PlayerDecisionPhase.OWN_TURN, 1_000.milliseconds, 5_000.milliseconds, pace = 1.0)
        clock.now = 1_200.milliseconds

        val reading = display.reading()!!

        assertEquals(0.milliseconds, reading.baseRemaining)
        assertEquals(4_800.milliseconds, reading.reserveRemaining)
        assertFalse(reading.isSynchronizationStale)
    }

    /** 驗證超過同步門檻後凍結顯示，不繼續在客戶端倒數到逾時。 */
    @Test
    fun `test stale synchronization freezes the countdown`() {
        val clock = MutableClock()
        val store = ClientDecisionTimerStateStore(clock)
        val display = DecisionTimerDisplay(store, clock)
        store.apply(Uuid.random(), PlayerDecisionPhase.DISCARD_REACTION, 1_000.milliseconds, 5_000.milliseconds, pace = 1.0)
        clock.now = 3_000.milliseconds

        val reading = display.reading()!!

        assertEquals(0.milliseconds, reading.baseRemaining)
        assertEquals(6_000.milliseconds - DecisionTimerDisplay.STALE_AFTER, reading.reserveRemaining)
        assertTrue(reading.isSynchronizationStale)
    }

    /** 速率為 0 時停在同步的剩餘時間，不論經過多久都不算同步過期。 */
    @Test
    fun `a held countdown stays at the synchronized time without going stale`() {
        val clock = MutableClock()
        val store = ClientDecisionTimerStateStore(clock)
        val display = DecisionTimerDisplay(store, clock)
        store.apply(Uuid.random(), PlayerDecisionPhase.OWN_TURN, 1_000.milliseconds, 5_000.milliseconds, pace = 0.0)
        clock.now = 60_000.milliseconds

        val reading = display.reading()!!

        assertEquals(1_000.milliseconds, reading.baseRemaining)
        assertEquals(5_000.milliseconds, reading.reserveRemaining)
        assertFalse(reading.isSynchronizationStale)
    }

    /** 刻速較慢時依速率倒數，同步過期也以倒數前進的時間計。 */
    @Test
    fun `a slower pace counts down slower and allows a longer gap`() {
        val clock = MutableClock()
        val store = ClientDecisionTimerStateStore(clock)
        val display = DecisionTimerDisplay(store, clock)
        store.apply(Uuid.random(), PlayerDecisionPhase.OWN_TURN, 1_000.milliseconds, 5_000.milliseconds, pace = 0.25)
        clock.now = 4_000.milliseconds

        val reading = display.reading()!!

        assertEquals(0.milliseconds, reading.baseRemaining)
        assertEquals(5_000.milliseconds, reading.reserveRemaining)
        assertFalse(reading.isSynchronizationStale)
        clock.now = 6_400.milliseconds
        assertTrue(display.reading()!!.isSynchronizationStale)
    }

    /** 驗證沒有有效計時時不顯示倒數。 */
    @Test
    fun `test no reading without a synchronized timer`() {
        val clock = MutableClock()
        assertNull(DecisionTimerDisplay(ClientDecisionTimerStateStore(clock), clock).reading())
    }

    /** 可控的單調時間。 */
    private class MutableClock : MonotonicClock {
        /** 目前測試時間。 */
        var now: Duration = Duration.ZERO

        /** 回傳可由測試直接控制的單調時間。 */
        override fun now(): Duration = now
    }
}
