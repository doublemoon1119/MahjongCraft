package com.doublemoon1119.mahjongcraft.platform.minecraft.mod.network

import kotlin.test.Test
import kotlin.test.assertEquals

/** [executeForConnection] 依執行時的目前連線決定是否執行排入的工作。 */
class ConnectionBoundWorkTest {
    /** 測試用連線。 */
    private class Connection

    /** 排入但尚未執行的工作，模擬主執行緒的工作佇列。 */
    private val queue = ArrayDeque<Runnable>()

    /** 執行時的目前連線。 */
    private var current: Connection? = null

    /** 執行過的工作。 */
    private val ran = mutableListOf<String>()

    /** 以 [connection] 的身分排入一件工作。 */
    private fun enqueue(connection: Connection, name: String) {
        executeForConnection(connection = connection, execute = queue::addLast, currentConnection = { current }, work = { ran += name })
    }

    /** 依序執行佇列中的工作。 */
    private fun drain() {
        while (queue.isNotEmpty()) queue.removeFirst().run()
    }

    @Test
    fun `work of the current connection runs`() {
        val connection = Connection().also { current = it }

        enqueue(connection, "current")
        drain()

        assertEquals(listOf("current"), ran)
    }

    @Test
    fun `work queued across a connection switch is dropped and the new connection's work runs`() {
        val old = Connection().also { current = it }
        enqueue(old, "old")
        val new = Connection().also { current = it }
        enqueue(new, "new")

        drain()

        assertEquals(listOf("new"), ran)
    }

    @Test
    fun `work queued before a disconnect is dropped`() {
        val connection = Connection().also { current = it }
        enqueue(connection, "old")
        current = null

        drain()

        assertEquals(emptyList(), ran)
    }

    @Test
    fun `the connection is checked when the work runs, not when it is queued`() {
        val old = Connection()
        val new = Connection().also { current = it }
        enqueue(old, "old")
        current = old

        drain()

        assertEquals(listOf("old"), ran)
    }
}
