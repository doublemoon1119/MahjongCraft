package com.doublemoon1119.mahjongcraft.platform.minecraft.mod.client.debug.autotest.tickrate

import kotlin.test.Test
import kotlin.test.assertEquals

class WorldTimeProgressTest {
    @Test
    fun `many ticks caught up in one frame count once`() {
        val progress = WorldTimeProgress()
        assertEquals(0, progress.observe(100L), "The first observation is the starting point")
        assertEquals(1, progress.observe(110L), "Ten ticks at once are one advance")
        assertEquals(1, progress.observe(110L), "An unchanged time is no advance")
        assertEquals(2, progress.observe(111L), "The next change is another advance")
    }

    @Test
    fun `a missing world or a time moving back is no advance`() {
        val progress = WorldTimeProgress()
        assertEquals(0, progress.observe(null), "No world is no starting point")
        assertEquals(0, progress.observe(100L), "The first known time is the starting point")
        assertEquals(0, progress.observe(90L), "A time moving back is no advance")
        assertEquals(1, progress.observe(91L), "Time advances again from the new value")
    }
}
