package com.doublemoon1119.mahjongcraft.platform.minecraft.mod.server.game.debug.autotest

import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNotNull
import kotlin.test.assertNull
import kotlin.uuid.Uuid

/** [AutotestArrivalObservation] 與 [AutotestFastArrivals]：每場只記排程與抵達都是快間隔、且全程在觀察中的刻。 */
class AutotestArrivalObservationTest {
    private val first = Uuid.random()
    private val second = Uuid.random()

    /** 已回到房間的場次；觀察以它判斷要關閉哪些場次。 */
    private val returned = mutableSetOf<Uuid>()

    private val observation = AutotestArrivalObservation()

    private fun begin(vararg matchIds: Uuid) = observation.begin(matchIds.toList()) { matchId -> "Returned".takeIf { matchId in returned } }

    /** 主迴圈的一輪：開頭通知，再結束一刻。 */
    private fun loop(arrival: Long?, scheduled: Long, frozen: Boolean = false, duringTick: () -> Unit = {}) {
        observation.onLoopSample(arrival, scheduled, frozen)
        duringTick()
        observation.onTickEnd()
    }

    /** 排程與抵達都是快間隔才記一刻；第一輪抵達的間隔不知道，只排程不記。 */
    @Test
    fun `only a fast schedule followed by a fast arrival counts`() {
        val tracker = begin(first)
        loop(arrival = null, scheduled = FAST)
        assertEquals(0L, tracker.counts().getValue(first))
        loop(arrival = FAST, scheduled = FAST)
        loop(arrival = FAST, scheduled = FAST)
        assertEquals(2L, tracker.counts().getValue(first))
    }

    /** 快抵達、原速排程的一輪照記；原速抵達、快排程的一輪不記，要到下一輪抵達才記。 */
    @Test
    fun `the arriving and the scheduled intervals are judged separately`() {
        val tracker = begin(first)
        loop(arrival = NORMAL, scheduled = FAST)
        assertEquals(0L, tracker.counts().getValue(first))
        loop(arrival = FAST, scheduled = NORMAL)
        assertEquals(1L, tracker.counts().getValue(first))
        loop(arrival = NORMAL, scheduled = NORMAL)
        assertEquals(1L, tracker.counts().getValue(first))
    }

    /** 在快刻排程之後、抵達之前回到房間（刻結束之後、下一輪開頭之前）的場次，不算下一輪抵達的那一刻。 */
    @Test
    fun `a match that returns between the tick end and the next loop is not credited`() {
        val tracker = begin(first, second)
        loop(arrival = null, scheduled = FAST)
        // 刻結束之後，主執行緒處理排入的工作時這一場回到房間。
        returned += first
        loop(arrival = FAST, scheduled = FAST)
        assertEquals(0L, tracker.counts().getValue(first))
        assertEquals(1L, tracker.counts().getValue(second))
        assertEquals("Returned", tracker.closeReason(first))
    }

    /** 在得分的那一刻中回到房間的場次保留這一刻。 */
    @Test
    fun `a match that returns during a credited tick keeps it`() {
        val tracker = begin(first)
        loop(arrival = null, scheduled = FAST)
        loop(arrival = FAST, scheduled = FAST) { returned += first }
        assertEquals(1L, tracker.counts().getValue(first))
        loop(arrival = FAST, scheduled = FAST)
        assertEquals(1L, tracker.counts().getValue(first))
    }

    /** 凍結（包括單步）的一輪：抵達不記，排程也不留；解除凍結後，凍結時排的那一刻抵達也不記。 */
    @Test
    fun `frozen and stepped ticks never count`() {
        val tracker = begin(first)
        loop(arrival = null, scheduled = FAST)
        loop(arrival = FAST, scheduled = FAST, frozen = true)
        assertEquals(0L, tracker.counts().getValue(first))
        loop(arrival = FAST, scheduled = FAST)
        assertEquals(0L, tracker.counts().getValue(first), "The arriving tick was scheduled while frozen")
        loop(arrival = FAST, scheduled = FAST)
        assertEquals(1L, tracker.counts().getValue(first))
    }

    /** 不知道抵達間隔（例如中間有 sprint 的一刻）時不記。 */
    @Test
    fun `an unknown arrival interval counts nothing`() {
        val tracker = begin(first)
        loop(arrival = null, scheduled = FAST)
        loop(arrival = null, scheduled = FAST)
        assertEquals(0L, tracker.counts().getValue(first))
    }

    /** 每一場只在觀察中時累計主迴圈通知數；回到房間之後不再增加，窗口的總數照算到最後一場關閉。 */
    @Test
    fun `each match counts loop samples only while it is observed`() {
        val tracker = begin(first, second)
        loop(arrival = null, scheduled = NORMAL)
        returned += first
        loop(arrival = NORMAL, scheduled = NORMAL)
        loop(arrival = NORMAL, scheduled = NORMAL)
        returned += second
        loop(arrival = NORMAL, scheduled = NORMAL)

        assertEquals(mapOf(first to 1L, second to 3L), tracker.samples())
        assertEquals(3L, tracker.samplesWhileOpen)
    }

    /** 新一段觀察不繼承上一段的排程；同一桌的新場次是另一個識別碼，從 0 開始。 */
    @Test
    fun `a new window starts without a prior schedule`() {
        begin(first)
        loop(arrival = null, scheduled = FAST)
        observation.interrupt("The wait ended")
        val next = begin(second)
        loop(arrival = FAST, scheduled = FAST)
        assertEquals(0L, next.counts().getValue(second))
    }

    /** 加速時：在快刻抵達之前就結束的短場次檢查失敗；原速時每場都要是 0；沒有任何主迴圈通知時一律失敗。 */
    @Test
    fun `the verification matches the mode and requires samples`() {
        returned += first
        val short = begin(first, second)
        loop(arrival = null, scheduled = FAST)
        loop(arrival = FAST, scheduled = FAST)
        assertEquals(mapOf(first to 0L, second to 1L), short.counts())
        assertNotNull(short.mismatch(accelerated = true))
        assertNotNull(short.mismatch(accelerated = false))
        observation.interrupt("The wait ended")

        returned.clear()
        val normal = begin(first)
        loop(arrival = null, scheduled = NORMAL)
        loop(arrival = NORMAL, scheduled = NORMAL)
        assertNull(normal.mismatch(accelerated = false))
        observation.interrupt("The wait ended")

        val unobserved = begin(second)
        assertNotNull(unobserved.mismatch(accelerated = false), "No loop sample arrived")
    }

    /** 關服時拿走觀察中的等待：保留已得分的計數，其餘場次以關服原因關閉；之後等待的一方結束時不再由它記錄。 */
    @Test
    fun `a stop takes over an open window once`() {
        val tracker = begin(first, second)
        loop(arrival = null, scheduled = FAST)
        loop(arrival = FAST, scheduled = FAST)
        val taken = observation.interrupt("The server is stopping")
        assertEquals(tracker, taken)
        assertEquals(mapOf(first to 1L, second to 1L), taken?.counts())
        assertEquals("The server is stopping", taken?.closeReason(first))
        assertEquals(false, observation.finish(tracker, "The wait ended"))
        assertNull(observation.interrupt("The server is stopping"))

        val next = begin(second)
        assertEquals(true, observation.finish(next, "The wait ended"))
        assertEquals("The wait ended", next.closeReason(second))
    }

    /** 回到原速的確認：第一個以原速排程的一輪；之前還是快間隔的輪不算。關服前都沒有時沒有確認。兩次加速各自記錄所屬的窗口。 */
    @Test
    fun `restores are confirmed by the first loop scheduled at the normal rate`() {
        val firstWindow = Uuid.random()
        val firstRestore = observation.awaitRestore("first", firstWindow)
        observation.onLoopSample(FAST, FAST, frozen = false)
        observation.onLoopSample(FAST, NORMAL, frozen = false)
        assertEquals(2L, firstRestore.confirmedAtSample)

        val secondRestore = observation.awaitRestore("second", Uuid.random())
        assertNull(secondRestore.confirmedAtSample, "The server stopped before another loop")
        observation.onLoopSample(NORMAL, NORMAL, frozen = false)
        assertEquals(1L, secondRestore.confirmedAtSample)
        assertEquals(2L, firstRestore.confirmedAtSample)
        assertEquals(listOf("first", "second"), observation.restoreRecords().map { it.label })
        assertEquals(firstWindow, observation.restoreRecords().first().windowId)
    }

    private companion object {
        /** 每秒 1000 刻。 */
        const val FAST = 1_000_000L

        /** 每秒 20 刻。 */
        const val NORMAL = 50_000_000L
    }
}
