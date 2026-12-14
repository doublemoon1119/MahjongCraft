package com.doublemoon1119.mahjongcraft.platform.minecraft.mod.debug.autotest.breaking

import net.minecraft.core.BlockPos
import java.util.UUID
import kotlin.test.BeforeTest
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertNull
import kotlin.test.assertTrue

class BreakRequestTrackerTest {
    private val tracker = BreakRequestTracker()
    private val mailbox = BreakRequestMailbox()
    private val listener = Any()
    private val player = UUID.randomUUID()
    private val pos = BlockPos(1, 2, 3)

    @BeforeTest
    fun setUp() {
        tracker.sink = mailbox
    }

    /** 呼叫端開啟範圍、執行處理、正常回傳時交出結果，最後關掉範圍。 */
    private fun handle(sequence: Int, at: BlockPos = pos, decide: () -> Unit = {}) {
        assertTrue(tracker.open(listener, sequence, player, at))
        try {
            decide()
            tracker.close("minecraft:air")
        } finally {
            tracker.clear()
        }
    }

    @Test
    fun `a decision inside the scope is part of the result`() {
        handle(sequence = 7) { tracker.decide(player, pos, allowed = true) }

        val result = mailbox.results(listener, 7, pos).single()
        assertEquals(true, result.decision)
        assertEquals(1, result.decisions)
        assertEquals("minecraft:air", result.blockId)
    }

    @Test
    fun `a handled request without a decision completes with no decision`() {
        handle(sequence = 7)

        val result = mailbox.results(listener, 7, pos).single()
        assertNull(result.decision)
        assertEquals(0, result.decisions)
    }

    @Test
    fun `decisions outside the scope or for another player or position do not count`() {
        tracker.decide(player, pos, allowed = false)
        handle(sequence = 7) {
            tracker.decide(UUID.randomUUID(), pos, allowed = false)
            tracker.decide(player, BlockPos(9, 9, 9), allowed = false)
        }
        tracker.decide(player, pos, allowed = false)

        assertNull(mailbox.results(listener, 7, pos).single().decision)
    }

    @Test
    fun `two requests at the same position are told apart by sequence`() {
        handle(sequence = 7) { tracker.decide(player, pos, allowed = false) }
        handle(sequence = 8) { tracker.decide(player, pos, allowed = true) }

        assertEquals(false, mailbox.results(listener, 7, pos).single().decision)
        assertEquals(true, mailbox.results(listener, 8, pos).single().decision)
        assertTrue(mailbox.results(Any(), 8, pos).isEmpty())
    }

    @Test
    fun `a request that throws publishes nothing and closes the scope`() {
        assertTrue(tracker.open(listener, 7, player, pos))
        tracker.clear()
        tracker.decide(player, pos, allowed = true)
        tracker.close("minecraft:stone")

        assertTrue(mailbox.results(listener, 7, pos).isEmpty())
    }

    @Test
    fun `nothing is tracked without a sink`() {
        tracker.sink = null
        assertFalse(tracker.open(listener, 7, player, pos))
    }

    @Test
    fun `the one-shot cancel matches only its connection, position and start action once`() {
        tracker.cancelNext(listener, pos)

        assertFalse(tracker.shouldCancel(Any(), pos, start = true))
        assertFalse(tracker.shouldCancel(listener, BlockPos(0, 0, 0), start = true))
        assertFalse(tracker.shouldCancel(listener, pos, start = false))
        assertTrue(tracker.shouldCancel(listener, BlockPos(1, 2, 3), start = true))
        assertFalse(tracker.shouldCancel(listener, pos, start = true))
    }

    @Test
    fun `an unused cancel is cleared`() {
        tracker.cancelNext(listener, pos)
        tracker.clearCancel()

        assertFalse(tracker.shouldCancel(listener, pos, start = true))
    }

    @Test
    fun `every publication for a request is visible`() {
        handle(sequence = 7)
        handle(sequence = 7)

        assertEquals(2, mailbox.results(listener, 7, pos).size)
    }

    @Test
    fun `a result published before the wait starts is kept`() {
        handle(sequence = 7) { tracker.decide(player, pos, allowed = true) }
        tracker.sink = null

        mailbox.results(listener, 7, pos).single()
    }
}
