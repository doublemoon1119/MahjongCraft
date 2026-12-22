package com.doublemoon1119.mahjongcraft.platform.minecraft.mod.loader

import org.slf4j.helpers.NOPLogger
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFailsWith

/** 選用模組不相容時只停用整合。 */
class OptionalModCallsTest {
    private val calls = OptionalModCalls("example", NOPLogger.NOP_LOGGER)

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
    fun `other failures are not hidden`() {
        assertFailsWith<IllegalStateException> { calls.call(fallback = 0) { error("a real bug") } }
        assertEquals(1, calls.call(fallback = 0) { 1 })
    }
}
