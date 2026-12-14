package com.doublemoon1119.mahjongcraft.platform.minecraft.mod.client.debug.autotest.tickrate

import kotlin.test.Test
import kotlin.test.assertEquals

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
}
