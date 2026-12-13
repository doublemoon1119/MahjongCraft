package com.doublemoon1119.mahjongcraft.platform.minecraft.mod.client.debug.autotest.breaking

import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertNull
import kotlin.test.assertTrue

class AutotestBlockAcksTest {
    @Test
    fun `the watermark keeps the largest applied sequence per world`() {
        val level = Any()
        val other = Any()
        AutotestBlockAcks.onAcknowledged(level, 5)
        AutotestBlockAcks.onAcknowledged(level, 3)

        // 確認是累計的：較小的序號不會讓水位倒退；別的世界各自計。
        assertEquals(5, AutotestBlockAcks.applied(level))
        assertNull(AutotestBlockAcks.applied(other))
    }

    @Test
    fun `an acknowledgement applied before the wait starts covers earlier sequences`() {
        val level = Any()
        AutotestBlockAcks.onAcknowledged(level, 9)

        assertTrue(AutotestBlockAcks.covers(level, 7))
        assertTrue(AutotestBlockAcks.covers(level, 9))
        assertFalse(AutotestBlockAcks.covers(level, 10))
        assertFalse(AutotestBlockAcks.covers(Any(), 1))
    }
}
