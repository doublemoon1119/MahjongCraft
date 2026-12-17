package com.doublemoon1119.mahjongcraft.platform.minecraft.mod.client.debug.autotest.tickrate

import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertTrue

class AutotestClientFreezesTest {
    @Test
    fun `only an unfrozen to frozen change counts`() {
        val before = AutotestClientFreezes.count()

        AutotestClientFreezes.onTickingState(wasFrozen = false, frozen = false)
        AutotestClientFreezes.onTickingState(wasFrozen = true, frozen = true)
        AutotestClientFreezes.onTickingState(wasFrozen = true, frozen = false)
        assertEquals(before, AutotestClientFreezes.count())

        AutotestClientFreezes.onTickingState(wasFrozen = false, frozen = true)
        assertEquals(before + 1, AutotestClientFreezes.count())
    }

    @Test
    fun `a notice freezes only the connection it arrived on`() {
        val connection = Any()
        val other = Any()
        val before = AutotestClientFreezes.count()

        AutotestClientFreezes.onNotice(connection, frozen = true)
        assertEquals(before + 1, AutotestClientFreezes.count())
        assertTrue(AutotestClientFreezes.frozenOn(connection))
        assertFalse(AutotestClientFreezes.frozenOn(other))
        assertFalse(AutotestClientFreezes.frozenOn(null))

        AutotestClientFreezes.onNotice(connection, frozen = true)
        assertEquals(before + 1, AutotestClientFreezes.count(), "A repeated freeze is not a new hold")

        AutotestClientFreezes.onNotice(connection, frozen = false)
        assertFalse(AutotestClientFreezes.frozenOn(connection))

        AutotestClientFreezes.onNotice(other, frozen = true)
        assertEquals(before + 2, AutotestClientFreezes.count())
        assertFalse(AutotestClientFreezes.frozenOn(connection))
        AutotestClientFreezes.onNotice(other, frozen = false)
    }
}
