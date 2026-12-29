package com.doublemoon1119.mahjongcraft.platform.minecraft.mod.loader

import org.slf4j.helpers.NOPLogger
import kotlin.coroutines.cancellation.CancellationException
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFailsWith
import kotlin.test.assertFalse
import kotlin.test.assertTrue

/** 選用模組不相容或出錯時只停用整合。 */
class OptionalModCallsTest {
    private val calls = OptionalModCalls("example", NOPLogger.NOP_LOGGER) { "1.0" }

    @Test
    fun `the result of the other mod is returned`() {
        assertEquals(1, calls.call(fallback = 0) { 1 })
    }

    @Test
    fun `a missing method disables the integration for good`() {
        assertEquals(0, calls.call(fallback = 0) { throw NoSuchMethodError("gone") })
        assertEquals(0, calls.call(fallback = 0) { error("the other mod was called again") })
    }

    @Test
    fun `an exception disables the integration for good`() {
        assertFalse(calls.isDisabled)
        assertEquals(0, calls.call(fallback = 0) { error("the other mod failed") })
        assertTrue(calls.isDisabled)
        assertEquals(0, calls.call(fallback = 0) { 1 })
        assertTrue("example" in OptionalModCalls.disabledIntegrations())
    }

    @Test
    fun `clean up runs after the integration was disabled and its failure is contained`() {
        calls.call(Unit) { error("the other mod failed") }
        var runs = 0
        calls.cleanUp { runs++ }
        calls.cleanUp { error("clean up failed") }
        calls.cleanUp { throw NoSuchMethodError("gone") }
        assertEquals(1, runs)
    }

    @Test
    fun `an unknown version does not hide the failure`() {
        val unknown = OptionalModCalls("unknown version", NOPLogger.NOP_LOGGER) { error("no version") }
        assertEquals(0, unknown.call(fallback = 0) { error("the other mod failed") })
        assertTrue(unknown.isDisabled)
    }

    @Test
    fun `a cancellation thrown by the other mod disables the integration`() {
        assertEquals(0, calls.call(fallback = 0) { throw CancellationException("cancelled") })
        assertTrue(calls.isDisabled)
    }

    @Test
    fun `fatal errors are not hidden`() {
        assertFailsWith<OutOfMemoryError> { calls.call(fallback = 0) { throw OutOfMemoryError("fatal") } }
        assertEquals(1, calls.call(fallback = 0) { 1 })
    }
}
