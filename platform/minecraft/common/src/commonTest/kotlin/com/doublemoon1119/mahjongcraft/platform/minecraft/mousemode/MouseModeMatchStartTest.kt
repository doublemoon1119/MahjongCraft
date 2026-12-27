package com.doublemoon1119.mahjongcraft.platform.minecraft.mousemode

import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNull
import kotlin.uuid.Uuid

/** 驗證只有在這次連線中開始的對局才算剛開始。 */
class MouseModeMatchStartTest {
    private val first = Uuid.parse("00000000-0000-0000-0000-000000000001")
    private val second = Uuid.parse("00000000-0000-0000-0000-000000000002")
    private val table = Uuid.parse("00000000-0000-0000-0000-000000000003")
    private val otherTable = Uuid.parse("00000000-0000-0000-0000-000000000004")
    private val start = MouseModeMatchStart()

    @Test
    fun `a match that starts from the waiting room is pending`() {
        start.update(tableId = table, waiting = true, matchId = null)
        assertNull(start.pending)

        start.update(tableId = table, waiting = false, matchId = first)

        assertEquals(first, start.pending)
    }

    @Test
    fun `a match that starts after a moment without any table is pending`() {
        start.update(tableId = table, waiting = true, matchId = null)
        start.update(tableId = null, waiting = false, matchId = null)
        start.update(tableId = table, waiting = false, matchId = first)

        assertEquals(first, start.pending)
    }

    @Test
    fun `a match that is already running after joining is not pending`() {
        start.update(tableId = null, waiting = false, matchId = null)
        start.update(tableId = table, waiting = false, matchId = first)

        assertNull(start.pending)
    }

    @Test
    fun `joining again during the match does not make it pending`() {
        start.update(tableId = table, waiting = true, matchId = null)
        start.update(tableId = table, waiting = false, matchId = first)
        start.reset()

        start.update(tableId = table, waiting = false, matchId = first)

        assertNull(start.pending)
    }

    @Test
    fun `a handled match does not become pending again`() {
        start.update(tableId = table, waiting = true, matchId = null)
        start.update(tableId = table, waiting = false, matchId = first)
        start.handled()

        start.update(tableId = null, waiting = false, matchId = null)
        start.update(tableId = table, waiting = false, matchId = first)

        assertNull(start.pending)
    }

    @Test
    fun `a match stays pending until it is handled`() {
        start.update(tableId = table, waiting = true, matchId = null)
        repeat(3) { start.update(tableId = table, waiting = false, matchId = first) }

        assertEquals(first, start.pending)
    }

    @Test
    fun `the next match is pending even after joining during the previous one`() {
        start.update(tableId = table, waiting = false, matchId = first)

        start.update(tableId = table, waiting = false, matchId = second)

        assertEquals(second, start.pending)
    }

    @Test
    fun `a match already running at another table is not pending`() {
        start.update(tableId = table, waiting = true, matchId = null)
        start.update(tableId = otherTable, waiting = false, matchId = first)
        assertNull(start.pending)

        start.update(tableId = table, waiting = false, matchId = second)
        assertNull(start.pending)
    }
}
