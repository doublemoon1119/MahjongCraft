package com.doublemoon1119.mahjongcraft.platform.minecraft.mod.server.time

import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.time.Duration.Companion.milliseconds

/** 驗證 [ServerLoopTickScheduler] 與遊戲時鐘各自計數。 */
class ServerLoopTickSchedulerTest {
    /** 伺服器 tick 前進時排定的工作到期執行，遊戲時鐘的工作不受影響。 */
    @Test
    fun `server loop work does not depend on the game clock`() {
        val scheduler = ServerLoopTickScheduler()
        val clock = TickMonotonicClock()
        val runs = mutableListOf<String>()
        scheduler.scheduleAfter(delay = 100.milliseconds) { runs += "server loop" }
        clock.scheduleAfter(delay = 100.milliseconds) { runs += "game" }

        repeat(2) { scheduler.advanceTick() }

        assertEquals(listOf("server loop"), runs)
        assertEquals(0.milliseconds, clock.now())
    }

    /** 取消的工作到期時不執行。 */
    @Test
    fun `cancelled work does not run`() {
        val scheduler = ServerLoopTickScheduler()
        var ran = false
        val handle = scheduler.scheduleAfter(delay = 50.milliseconds) { ran = true }

        handle.dispose()
        scheduler.advanceTick()

        assertEquals(false, ran)
    }
}
