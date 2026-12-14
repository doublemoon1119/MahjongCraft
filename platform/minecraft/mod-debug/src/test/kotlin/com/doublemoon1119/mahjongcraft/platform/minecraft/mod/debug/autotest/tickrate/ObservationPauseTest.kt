package com.doublemoon1119.mahjongcraft.platform.minecraft.mod.debug.autotest.tickrate

import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertSame
import kotlin.test.assertTrue

@OptIn(ExperimentalCoroutinesApi::class)
class ObservationPauseTest {
    /** 可控的世界凍結：記下每次改變，以及改變當下 [ObservationPause.changing] 的值。 */
    private class FakeWorld(var frozen: Boolean? = false) {
        lateinit var pause: ObservationPause
        val changes = mutableListOf<Boolean>()
        val changingDuringChange = mutableListOf<Boolean>()

        fun create(): ObservationPause = ObservationPause(frozen = { frozen }, setFrozen = { value ->
            changingDuringChange += pause.changing
            frozen = value
            changes += value
        }).also { pause = it }
    }

    @Test
    fun `hold freezes the world and release unfreezes it, both marked as own changes`() {
        val world = FakeWorld()
        val pause = world.create()

        assertTrue(pause.hold())
        assertTrue(pause.holding)
        assertTrue(pause.release())

        assertFalse(pause.holding)
        assertEquals(listOf(true, false), world.changes)
        assertEquals(listOf(true, true), world.changingDuringChange)
        assertFalse(pause.changing)
    }

    @Test
    fun `hold does not start without a freeze, on a frozen world or while holding`() {
        val unsupported = FakeWorld(frozen = null)
        assertFalse(unsupported.create().hold())

        val frozenByOthers = FakeWorld(frozen = true)
        assertFalse(frozenByOthers.create().hold())
        assertEquals(emptyList(), frozenByOthers.changes)

        val world = FakeWorld()
        val pause = world.create()
        assertTrue(pause.hold())
        assertFalse(pause.hold())
        assertEquals(listOf(true), world.changes)
    }

    @Test
    fun `release leaves a world that someone else already unfroze`() {
        val world = FakeWorld()
        val pause = world.create()
        pause.hold()
        world.frozen = false

        assertFalse(pause.release())
        assertFalse(pause.holding)
        assertEquals(listOf(true), world.changes)
        assertFalse(pause.release())
    }

    @Test
    fun `a registered condition holds at the first tick end where it is met`() {
        val world = FakeWorld()
        val pause = world.create()
        var met = false
        val reached = pause.holdWhen { met }

        pause.onTickEnd()
        assertFalse(reached.isCompleted)
        assertTrue(pause.pending)

        met = true
        pause.onTickEnd()
        assertTrue(reached.getCompleted())
        assertTrue(pause.holding)
        assertFalse(pause.pending)
    }

    @Test
    fun `a condition is not checked while holding and holds again after release`() {
        val world = FakeWorld()
        val pause = world.create()
        pause.hold()
        var checks = 0
        val reached = pause.holdWhen {
            checks++
            true
        }

        pause.onTickEnd()
        assertEquals(0, checks)
        assertFalse(reached.isCompleted)

        pause.release()
        pause.onTickEnd()
        assertEquals(1, checks)
        assertTrue(reached.getCompleted())
        assertEquals(listOf(true, false, true), world.changes)
    }

    @Test
    fun `a condition met on a world frozen by others completes as not started`() {
        val world = FakeWorld()
        val pause = world.create()
        val reached = pause.holdWhen { true }
        world.frozen = true

        pause.onTickEnd()

        assertFalse(reached.getCompleted())
        assertFalse(pause.holding)
        assertFalse(pause.pending)
    }

    @Test
    fun `a new condition replaces the old one and cancel completes it as not started`() {
        val pause = FakeWorld().create()
        val first = pause.holdWhen { false }
        val second = pause.holdWhen { false }

        assertFalse(first.getCompleted())
        assertFalse(second.isCompleted)

        pause.cancel()
        assertFalse(second.getCompleted())
        assertFalse(pause.pending)
    }

    @Test
    fun `a failing condition completes with its exception and is dropped`() {
        val pause = FakeWorld().create()
        val failure = IllegalStateException("condition")
        val reached = pause.holdWhen { throw failure }

        pause.onTickEnd()

        assertSame(failure, reached.getCompletionExceptionOrNull())
        assertFalse(pause.pending)
        assertFalse(pause.holding)
    }

    @Test
    fun `a failed freeze clears the own-change mark`() {
        val pause = ObservationPause(frozen = { false }, setFrozen = { throw IllegalStateException("freeze") })

        runCatching { pause.hold() }

        assertFalse(pause.changing)
        assertFalse(pause.holding)
    }
}
