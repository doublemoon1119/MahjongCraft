package com.doublemoon1119.mahjongcraft.platform.minecraft.mod.server.time

import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.time.Duration
import kotlin.time.Duration.Companion.milliseconds

/** 驗證 [TickTaskQueue] 的延遲換算、順序與取消。 */
class TickTaskQueueTest {
    /** 零與負延遲在下一次前進時執行，不在排定當下執行。 */
    @Test
    fun `zero and negative delays run on the next advance`() {
        val queue = TickTaskQueue()
        val runs = mutableListOf<String>()
        queue.scheduleAfter(delay = Duration.ZERO) { runs += "zero" }
        queue.scheduleAfter(delay = (-5).milliseconds) { runs += "negative" }

        assertEquals(emptyList(), runs)
        queue.advance()

        assertEquals(listOf("zero", "negative"), runs)
    }

    /** 同一個 tick 到期的工作依排定順序執行，與延遲的寫法無關。 */
    @Test
    fun `work due on the same tick runs in scheduling order`() {
        val queue = TickTaskQueue()
        val runs = mutableListOf<String>()
        queue.scheduleAfter(delay = 100.milliseconds) { runs += "first" }
        queue.scheduleAfter(delay = 60.milliseconds) { runs += "second" }
        queue.scheduleAfter(delay = 100.milliseconds) { runs += "third" }

        queue.advance()
        queue.advance()

        assertEquals(listOf("first", "second", "third"), runs)
    }

    /** 延遲從排定當下的計數起算。 */
    @Test
    fun `a delay counts from the tick it was scheduled on`() {
        val queue = TickTaskQueue()
        repeat(3) { queue.advance() }
        val runs = mutableListOf<Long>()
        queue.scheduleAfter(delay = 50.milliseconds) { runs += queue.ticks }

        queue.advance()

        assertEquals(listOf(4L), runs)
    }

    /** 到期工作排定的新工作不在同一次前進中執行。 */
    @Test
    fun `work scheduled by due work waits for a later advance`() {
        val queue = TickTaskQueue()
        val runs = mutableListOf<Long>()
        queue.scheduleAfter(delay = Duration.ZERO) { queue.scheduleAfter(delay = Duration.ZERO) { runs += queue.ticks } }

        queue.advance()
        assertEquals(emptyList(), runs)
        queue.advance()

        assertEquals(listOf(2L), runs)
    }

    /** 無限延遲在計數前進之後也不會溢位而執行；超出有限範圍的毫秒數也是無限延遲。 */
    @Test
    fun `an infinite delay never runs`() {
        val queue = TickTaskQueue()
        repeat(10) { queue.advance() }
        var ran = false
        queue.scheduleAfter(delay = Duration.INFINITE) { ran = true }
        queue.scheduleAfter(delay = Long.MAX_VALUE.milliseconds) { ran = true }

        repeat(10) { queue.advance() }

        assertEquals(false, ran)
    }
}
