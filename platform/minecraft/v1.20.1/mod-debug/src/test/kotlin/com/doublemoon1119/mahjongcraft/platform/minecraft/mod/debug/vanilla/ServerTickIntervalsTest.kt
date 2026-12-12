package com.doublemoon1119.mahjongcraft.platform.minecraft.mod.debug.vanilla

import kotlin.math.max
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNull
import kotlin.test.assertTrue

/** [ServerTickIntervals] 的刻速換算，以及以它取樣時主迴圈的排程：切換不補刻，同一輪的間隔一致。 */
class ServerTickIntervalsTest {
    /** 只接受能整除一秒的正整數刻速。 */
    @Test
    fun `only whole rates that divide a second are representable`() {
        assertEquals(50L, ServerTickIntervals.millisFor(20f))
        assertEquals(1L, ServerTickIntervals.millisFor(1_000f))
        assertEquals(1_000L, ServerTickIntervals.millisFor(1f))
        listOf(0f, -20f, Float.NaN, Float.POSITIVE_INFINITY, 20.5f, 30f, 2_000f).forEach { assertNull(ServerTickIntervals.millisFor(it), "$it") }
        assertEquals(20f, ServerTickIntervals.ticksPerSecond(50L))
    }

    /** 從原速切到快、再切回原速：新間隔在下一輪生效，切回後最多一刻落在快間隔排好的期限上。 */
    @Test
    fun `switching rates takes effect at the next loop without catching up`() {
        val loop = ServerLoop()
        repeat(3) { loop.iteration(tickCost = 0L) }
        assertEquals(listOf(0L, 50L, 100L), loop.tickStarts)

        loop.configured = 1L
        repeat(5) { loop.iteration(tickCost = 0L) }
        // 第一個快刻在原本以 50 毫秒排好的期限上開始，之後每 1 毫秒一刻。
        assertEquals(listOf(150L, 151L, 152L, 153L, 154L), loop.tickStarts.takeLast(5))

        loop.configured = 50L
        repeat(3) { loop.iteration(tickCost = 0L) }
        // 切回後的第一刻落在快間隔排好的期限上，之後回到每 50 毫秒一刻。
        assertEquals(listOf(155L, 205L, 255L), loop.tickStarts.takeLast(3))
    }

    /** 期限已經過了時切換間隔：排程拉到現在，不補跑之前累積的落後。 */
    @Test
    fun `an expired deadline is reset to now when the interval changes`() {
        val loop = ServerLoop()
        loop.iteration(tickCost = 0L)
        // 主執行緒被別的工作佔住 500 毫秒，期限早已過了。
        loop.now += 500L
        loop.configured = 1L
        repeat(3) { loop.iteration(tickCost = 0L) }
        assertEquals(listOf(550L, 551L, 552L), loop.tickStarts.takeLast(3))
    }

    /** 刻結束時改回原速：這一輪的延後工作期限仍用這一輪取樣的快間隔，下一輪才取樣到 50 毫秒。 */
    @Test
    fun `a rate change during the tick waits for the next loop`() {
        val loop = ServerLoop()
        loop.configured = 1L
        loop.iteration(tickCost = 3L) { loop.configured = 50L }
        assertEquals(4L, loop.delayedTasksMaxNextTickTime, "The tick ended at 3 ms and keeps the 1 ms interval")

        loop.iteration(tickCost = 0L)
        assertEquals(3L, loop.tickStarts.last())
        assertEquals(53L, loop.nextTickTime)
        assertEquals(53L, loop.delayedTasksMaxNextTickTime)
    }

    /**
     * 落後超過 2 秒且距上次警告 15 秒以上時，以這一輪的間隔跳過整數個逾期的排程，保留不滿一個間隔的餘數，只執行一刻；
     * 警告間隔還沒到時不跳過，落後的刻接連執行。
     */
    @Test
    fun `an overload skips whole fast intervals only when the warning gate is open`() {
        val loop = ServerLoop(start = 20_000L)
        loop.configured = 4L
        loop.iteration(tickCost = 0L)
        assertEquals(20_004L, loop.nextTickTime)

        loop.now += 2_003L
        loop.iteration(tickCost = 0L)
        // 落後 2003 毫秒：跳過 500 個 4 毫秒，餘 3 毫秒，再排下一刻。
        assertEquals(22_007L, loop.tickStarts.last())
        assertEquals(22_008L, loop.nextTickTime)
        assertEquals(2, loop.tickStarts.size)

        loop.now += 2_003L
        loop.iteration(tickCost = 0L)
        loop.iteration(tickCost = 0L)
        // 距上次警告不到 15 秒：不跳過，落後的刻不等待接連執行。
        assertEquals(listOf(24_011L, 24_011L), loop.tickStarts.takeLast(2))
        assertEquals(22_016L, loop.nextTickTime)
    }

    /** 每刻耗時超過快間隔時落後一直累積；切回原速後不補跑那些落後，下一刻在 50 毫秒後。 */
    @Test
    fun `switching back after an overload does not catch up`() {
        val loop = ServerLoop()
        loop.configured = 1L
        repeat(20) { loop.iteration(tickCost = 5L) }
        assertTrue(loop.now - loop.nextTickTime > 0L, "The fast loop fell behind")

        loop.configured = 50L
        repeat(3) { loop.iteration(tickCost = 5L) }
        val starts = loop.tickStarts.takeLast(3)
        assertEquals(listOf(50L, 50L), starts.zipWithNext { first, second -> second - first })
    }

    /**
     * 照 1.20.1 `MinecraftServer.runServer()` 的順序模擬主迴圈：讀「現在」後取樣間隔、落後超過 2 秒且距上次警告 15 秒以上時跳過
     * 逾期的排程、排下一刻、執行刻、算延後工作的期限，再等到下一刻。
     */
    private class ServerLoop(start: Long = 0L) {
        /** 可控的時鐘（毫秒）。 */
        var now = start

        /** 設定的間隔。 */
        var configured = ServerTickIntervals.NORMAL_MILLIS

        /** 排定的下一刻時間。 */
        var nextTickTime = start

        /** 延後工作的期限。 */
        var delayedTasksMaxNextTickTime = 0L

        /** 每一刻開始的時間。 */
        val tickStarts = mutableListOf<Long>()

        private var interval = ServerTickIntervals.NORMAL_MILLIS
        private var lastOverloadWarning = 0L

        /**
         * 主迴圈的一輪。
         *
         * @param tickCost 這一刻耗費的毫秒數。
         * @param onTickEnd 刻結束時執行，例如改變設定的間隔。
         */
        fun iteration(tickCost: Long, onTickEnd: () -> Unit = {}) {
            val current = now
            nextTickTime = ServerTickIntervals.nextTickTimeAfterSample(interval, configured, nextTickTime, current)
            interval = configured
            val behind = current - nextTickTime
            if (behind > OVERLOAD_MILLIS && nextTickTime - lastOverloadWarning >= WARNING_INTERVAL_MILLIS) {
                nextTickTime += behind / interval * interval
                lastOverloadWarning = nextTickTime
            }
            nextTickTime += interval
            tickStarts += now
            now += tickCost
            onTickEnd()
            delayedTasksMaxNextTickTime = max(now + interval, nextTickTime)
            now = max(now, nextTickTime)
        }

        private companion object {
            const val OVERLOAD_MILLIS = 2_000L
            const val WARNING_INTERVAL_MILLIS = 15_000L
        }
    }
}
