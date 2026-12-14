package com.doublemoon1119.mahjongcraft.platform.minecraft.mod.client.debug.autotest.tickrate

import kotlin.test.Test
import kotlin.test.assertNotNull
import kotlin.test.assertNull

class TickEndProgressTest {
    @Test
    fun `receipts keeping up with server ticks never fail`() {
        val progress = TickEndProgress(limit = 3)
        assertNull(progress.observe(ticks = 100, tickEnds = 40L))
        assertNull(progress.observe(ticks = 110, tickEnds = 50L))
        assertNull(progress.observe(ticks = 112, tickEnds = 50L))
    }

    @Test
    fun `server ticks without tick end receipts fail once the gap reaches the limit`() {
        val progress = TickEndProgress(limit = 3)
        assertNull(progress.observe(ticks = 100, tickEnds = 40L))
        assertNull(progress.observe(ticks = 102, tickEnds = 40L))
        assertNotNull(progress.observe(ticks = 103, tickEnds = 40L))
    }

    @Test
    fun `the first observation is the starting point`() {
        val progress = TickEndProgress(limit = 3)
        // 起點之前的差距不算。
        assertNull(progress.observe(ticks = 500, tickEnds = 0L))
        assertNull(progress.observe(ticks = 501, tickEnds = 1L))
    }
}
