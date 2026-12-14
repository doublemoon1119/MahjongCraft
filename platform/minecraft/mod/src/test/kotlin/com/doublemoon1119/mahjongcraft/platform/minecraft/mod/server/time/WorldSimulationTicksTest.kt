package com.doublemoon1119.mahjongcraft.platform.minecraft.mod.server.time

import com.doublemoon1119.mahjongcraft.platform.minecraft.mod.server.runtime.QueuedDispatcher
import com.doublemoon1119.mahjongcraft.platform.minecraft.mod.server.runtime.RecordingServerEvents
import com.doublemoon1119.mahjongcraft.platform.minecraft.mod.server.runtime.WorldRuntimeTestSupport
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.CoroutineStart
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertTrue
import kotlin.time.Duration
import kotlin.time.Duration.Companion.milliseconds

/** 驗證 [WorldSimulationTicks] 依登記的伺服器 tick 事件推進遊戲時間，並以 tick 開始到下一個 tick 開始為准許遊戲推進的期間。 */
class WorldSimulationTicksTest {
    /** 伺服器 tick 事件。 */
    private val events = RecordingServerEvents()

    /** 觸發事件的伺服器。 */
    private val server = WorldRuntimeTestSupport.server()

    /** 世界目前是否要求模擬，例如沒有凍結或還有單步的步數。tick 開始時讀取。 */
    private var running = true

    /** 這一個伺服器 tick 開始時的決定，tick 結束時讀取，與原版相同。 */
    private var decided = true

    /** 世界照常模擬時的遊戲時間速率，例如原版刻速換算。 */
    private var rate = 1.0

    /** 世界是否凍結，不論是否正在單步。 */
    private var frozen = false

    /** 伺服器是否正在衝刺。 */
    private var sprinting = false

    /** 開始與結束時判斷的次數。 */
    private var samples = 0

    /** 受測的世界模擬 tick。 */
    private val ticks = WorldSimulationTicks(
        simulatesThisTick = { sampled ->
            check(sampled === server)
            decided = running
            decided
        },
        ranThisTick = { sampled ->
            check(sampled === server)
            samples++
            decided
        },
        timePace = { sampled ->
            check(sampled === server)
            rate
        },
        frozen = { sampled ->
            check(sampled === server)
            frozen
        },
        sprinting = { sampled ->
            check(sampled === server)
            sprinting
        },
    )

    /** 遊戲時間。 */
    private val clock = TickMonotonicClock()

    /** 伺服器 tick 的延遲排程。 */
    private val loop = ServerLoopTickScheduler()

    init {
        // 與世界執行環境相同的登記順序。
        ticks.registerEvents(events)
        clock.registerEvents(ticks)
        loop.registerEvents(events)
    }

    /** 每個伺服器 tick 結束判斷一次；凍結期間遊戲時間不動也不補算，單步每一步推進一個 tick。 */
    @Test
    fun `game time advances only on simulated ticks without catching up`() {
        tick()
        assertEquals(50.milliseconds, clock.now())

        running = false
        repeat(3) { tick() }
        assertEquals(50.milliseconds, clock.now())

        running = true
        tick()
        assertEquals(100.milliseconds, clock.now())
        running = false
        tick()
        assertEquals(100.milliseconds, clock.now())

        running = true
        tick()
        assertEquals(150.milliseconds, clock.now())
        assertEquals(7, samples)
    }

    /** 准許期間從會模擬的 tick 開始，經過 tick 結束與之後的空檔，到下一個 tick 開始；tick 內改變要求到下一個 tick 開始才生效。 */
    @Test
    fun `admission spans from a simulated tick start to the next tick start`() {
        tickStart()
        assertTrue(ticks.isOpen())
        running = false
        tickEnd()
        assertTrue(ticks.isOpen(), "A freeze requested during the tick takes effect at the next start")

        tickStart()
        assertFalse(ticks.isOpen())
        running = true
        tickEnd()
        assertFalse(ticks.isOpen(), "A step requested during a frozen tick takes effect at the next start")

        tickStart()
        assertTrue(ticks.isOpen())
        running = false
        tickEnd()
        assertTrue(ticks.isOpen(), "The gap after the final step is still part of that step")
        tickStart()
        assertFalse(ticks.isOpen())
    }

    /** 等待准許的協程在准許期間的 tick 結束時恢復，不在 tick 開始時；恢復之前取消的不恢復。 */
    @Test
    fun `waiters resume at the end of an admitted tick`() {
        running = false
        tick()
        val resumed = mutableListOf<String>()
        val waiting = CoroutineScope(Dispatchers.Unconfined).launch(start = CoroutineStart.UNDISPATCHED) {
            ticks.awaitOpen()
            resumed += "waiting"
        }
        val cancelled = CoroutineScope(Dispatchers.Unconfined).launch(start = CoroutineStart.UNDISPATCHED) {
            ticks.awaitOpen()
            resumed += "cancelled"
        }
        tick()
        assertEquals(emptyList(), resumed)
        cancelled.cancel()

        running = true
        tickStart()
        assertEquals(emptyList(), resumed, "Waiters do not run in the tick start event")
        tickEnd()

        assertEquals(listOf("waiting"), resumed)
        assertTrue(waiting.isCompleted)
    }

    /** 恢復的協程到下一個凍結的 tick 開始之後才執行時，重新等待，到之後准許的 tick 結束才繼續。 */
    @Test
    fun `a waiter that runs after the next frozen start waits again`() {
        running = false
        tick()
        val dispatcher = QueuedDispatcher()
        var resumed = false
        val waiting = CoroutineScope(dispatcher).launch(start = CoroutineStart.UNDISPATCHED) {
            ticks.awaitOpen()
            resumed = true
        }

        running = true
        tick()
        running = false
        tickStart()
        dispatcher.drain()
        assertFalse(resumed, "The waiter checks admission again when it runs")
        tickEnd()

        running = true
        tick()
        dispatcher.drain()
        assertTrue(resumed)
        assertTrue(waiting.isCompleted)
    }

    /** 倒數速率在 tick 開始時跟著准許更新：模擬時是刻速換算的速率，暫停時為 0；只有改變時才通知。 */
    @Test
    fun `the countdown pace follows admission and tick rate and notifies changes`() {
        val changes = mutableListOf<Double>()
        ticks.onCountdownChanged { changes += ticks.countdownPace() }

        tick()
        assertEquals(1.0, ticks.countdownPace())
        running = false
        tickStart()
        assertEquals(0.0, ticks.countdownPace())
        tickEnd()
        tick()
        running = true
        rate = 0.25
        tick()
        assertEquals(0.25, ticks.countdownPace())

        assertEquals(listOf(0.0, 0.25), changes)
    }

    /**
     * 凍結中單步時准許推進但倒數速率為 0；每一步在遊戲時間前進之後通知倒數改變，連續的單步每一步都通知。開始或結束衝刺也通知。
     */
    @Test
    fun `each frozen step holds the countdown and notifies after the game time advances`() {
        val notified = mutableListOf<Pair<Double, Duration>>()
        ticks.onCountdownChanged { notified += ticks.countdownPace() to clock.now() }
        tick()
        frozen = true
        running = false
        tick()
        assertEquals(listOf(0.0 to clock.now()), notified)
        notified.clear()
        val before = clock.now()

        running = true
        tickStart()
        assertTrue(ticks.isOpen())
        assertEquals(0.0, ticks.countdownPace())
        tickEnd()
        tick()
        running = false
        tick()

        val step = TickTaskQueue.TICK_DURATION
        assertEquals(listOf(0.0 to before + step, 0.0 to before + step * 2), notified)
        notified.clear()
        sprinting = true
        tick()
        frozen = false
        running = true
        tick()
        sprinting = false
        tick()
        assertEquals(listOf(0.0, 1.0, 1.0), notified.map { it.first })
    }

    /** 准許期間呼叫等待時立即返回。 */
    @Test
    fun `waiting while admitted returns at once`() {
        tick()
        val waiting = CoroutineScope(Dispatchers.Unconfined).launch(start = CoroutineStart.UNDISPATCHED) { ticks.awaitOpen() }

        assertTrue(waiting.isCompleted)
    }

    /** 凍結期間伺服器 tick 的延遲照樣到期，遊戲時間的延遲等到恢復。 */
    @Test
    fun `server loop delays keep running while the world is frozen`() {
        val runs = mutableListOf<String>()
        clock.scheduleAfter(delay = 50.milliseconds) { runs += "game" }
        loop.scheduleAfter(delay = 50.milliseconds) { runs += "loop" }
        running = false

        tick()
        assertEquals(listOf("loop"), runs)

        running = true
        tick()
        assertEquals(listOf("loop", "game"), runs)
    }

    /**
     * 同一個伺服器 tick 內遊戲時間的工作先執行：它排定不超過一個 tick 的伺服器 tick 延遲，同一刻就執行；
     * 它取消的伺服器 tick 工作即使這一刻到期也不執行。
     */
    @Test
    fun `game time work runs first and reaches server loop work due on the same tick`() {
        val runs = mutableListOf<String>()
        val cancelled = loop.scheduleAfter(delay = 50.milliseconds) { runs += "cancelled" }
        clock.scheduleAfter(delay = 50.milliseconds) {
            runs += "game"
            cancelled.dispose()
            loop.scheduleAfter(delay = 50.milliseconds) { runs += "loop" }
        }

        tick()

        assertEquals(listOf("game", "loop"), runs)
    }

    /** 每個有模擬世界的伺服器 tick 依登記順序通知每個工作一次。 */
    @Test
    fun `each simulated tick notifies every listener once in order`() {
        val calls = mutableListOf<String>()
        ticks.onSimulationTick { calls += "first" }
        ticks.onSimulationTick { calls += "second" }

        tick()
        running = false
        tick()

        assertEquals(listOf("first", "second"), calls)
    }

    /** 觸發一個完整的伺服器 tick。 */
    private fun tick() {
        tickStart()
        tickEnd()
    }

    /** 觸發伺服器 tick 開始。 */
    private fun tickStart() = events.fire("tickStart", server)

    /** 觸發伺服器 tick 結束。 */
    private fun tickEnd() = events.fire("tickEnd", server)
}
