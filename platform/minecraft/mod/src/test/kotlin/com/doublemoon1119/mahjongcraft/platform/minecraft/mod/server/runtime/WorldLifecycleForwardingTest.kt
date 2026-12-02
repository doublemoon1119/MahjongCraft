@file:OptIn(MahjongCraftInternalApi::class)

package com.doublemoon1119.mahjongcraft.platform.minecraft.mod.server.runtime

import com.doublemoon1119.mahjongcraft.platform.minecraft.api.MahjongCraftInternalApi
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFailsWith
import kotlin.test.assertNull
import kotlin.test.assertSame
import kotlin.test.assertTrue

/**
 * 驗證生命週期事件的轉送表、失敗的收集方式與只執行一次的清理。
 *
 * 每個執行環境登記記錄用的監聽器與補償，以事件與清理的實際順序斷言。
 */
class WorldLifecycleForwardingTest {
    /** 事件路由與發布槽。 */
    private val holder = WorldRuntimeHolder()

    /** 記錄向載入器登記的監聽器。 */
    private val loader = RecordingServerEvents().also { WorldEventRouter(holder).install(it) }

    /** 依發生順序記錄的監聽器與清理。 */
    private val received = mutableListOf<String>()

    /**
     * 發布一個記錄每種生命週期事件與清理的執行環境。
     *
     * @return 已發布的執行環境。
     */
    private fun publishRecorded(): WorldRuntime {
        val runtime = WorldRuntimeTestSupport.runtime()
        runtime.events.onServerStarted { received += "started" }
        runtime.events.onServerStopping { received += "stopping" }
        runtime.events.onServerStopped { received += "stopped" }
        runtime.resources.registerCompensation("record") { received += "cleanup" }
        holder.publish(runtime)
        return runtime
    }

    /** 正常的 started、stopping、stopped 依序轉送，stopped 之後清理一次；重複的事件不再轉送。 */
    @Test
    fun `a normal start and stop forwards each event once and cleans up after stopped`() {
        val runtime = publishRecorded()

        loader.fire("started", runtime.server)
        loader.fire("started", runtime.server)
        loader.fire("stopping", runtime.server)
        assertSame(runtime, holder.findOwnedBy(runtime.server))
        loader.fire("stopping", runtime.server)
        loader.fire("stopped", runtime.server)
        loader.fire("stopped", runtime.server)

        assertEquals(listOf("started", "stopping", "stopped", "cleanup"), received)
        assertNull(holder.findOwnedBy(runtime.server))
        assertTrue(runtime.resources.isReleased)
    }

    /** 沒有收到 started 的 stopping 在轉送後就清理；之後到達的 stopped 找不到所有者。 */
    @Test
    fun `stopping without started cleans up right away`() {
        val runtime = publishRecorded()

        loader.fire("stopping", runtime.server)
        loader.fire("stopped", runtime.server)

        assertEquals(listOf("stopping", "cleanup"), received)
    }

    /** 收到 started 之後只有 stopping、沒有 stopped 時，轉送 stopping 但不清理，執行環境保留到 stopped 或下一次開啟。 */
    @Test
    fun `stopping after started keeps the runtime`() {
        val runtime = publishRecorded()

        loader.fire("started", runtime.server)
        loader.fire("stopping", runtime.server)

        assertEquals(listOf("started", "stopping"), received)
        assertSame(runtime, holder.findOwnedBy(runtime.server))
        assertTrue(!runtime.resources.isReleased)
    }

    /** 只有 stopped 時，不論有沒有收到 started，都先轉送 stopping 再轉送 stopped，然後清理。 */
    @Test
    fun `stopped alone forwards stopping first`() {
        val quiet = publishRecorded()
        loader.fire("stopped", quiet.server)
        assertEquals(listOf("stopping", "stopped", "cleanup"), received)

        received.clear()
        val started = publishRecorded()
        loader.fire("started", started.server)
        loader.fire("stopped", started.server)
        assertEquals(listOf("started", "stopping", "stopped", "cleanup"), received)
    }

    /** started 轉送途中收到 stopping 與 stopped：等 started 轉送完，再依序轉送 stopping 與 stopped，然後清理。 */
    @Test
    fun `stop events during started wait for it`() {
        val runtime = WorldRuntimeTestSupport.runtime()
        runtime.events.onServerStarted {
            received += "started"
            loader.fire("stopping", runtime.server)
            loader.fire("stopped", runtime.server)
            received += "started end"
        }
        runtime.events.onServerStopping { received += "stopping" }
        runtime.events.onServerStopped { received += "stopped" }
        runtime.resources.registerCompensation("record") { received += "cleanup" }
        holder.publish(runtime)

        loader.fire("started", runtime.server)

        assertEquals(listOf("started", "started end", "stopping", "stopped", "cleanup"), received)
    }

    /** stopping 轉送途中收到 stopped：等 stopping 轉送完再轉送 stopped，然後清理。 */
    @Test
    fun `stopped during stopping waits for it`() {
        val runtime = WorldRuntimeTestSupport.runtime()
        runtime.events.onServerStopping {
            received += "stopping"
            loader.fire("stopped", runtime.server)
            received += "stopping end"
        }
        runtime.events.onServerStopped { received += "stopped" }
        runtime.resources.registerCompensation("record") { received += "cleanup" }
        holder.publish(runtime)

        loader.fire("started", runtime.server)
        loader.fire("stopping", runtime.server)

        assertEquals(listOf("stopping", "stopping end", "stopped", "cleanup"), received)
    }

    /** 舊伺服器晚到的生命週期事件找不到所有者，不影響之後發布的執行環境。 */
    @Test
    fun `late events of an old server do not touch the new world`() {
        val old = publishRecorded()
        loader.fire("stopping", old.server)
        val current = publishRecorded()
        received.clear()

        loader.fire("stopped", old.server)
        loader.fire("stopping", old.server)

        assertEquals(emptyList(), received)
        assertSame(current, holder.findOwnedBy(current.server))
    }

    /**
     * 監聽器與清理的失敗全部收集：同一種事件的其他監聽器照常執行，清理照常完成，最後拋出第一個失敗，其餘依發生順序平鋪為
     * suppressed，同一個例外實例只收一次。
     */
    @Test
    fun `failures are collected and thrown after every step`() {
        val shared = IllegalStateException("shared")
        val runtime = WorldRuntimeTestSupport.runtime()
        runtime.events.onServerStopping { throw IllegalStateException("stopping 1") }
        runtime.events.onServerStopping { received += "stopping 2" }
        runtime.events.onServerStopped { throw shared }
        runtime.events.onServerStopped { throw shared }
        runtime.resources.registerCompensation("failing") { throw IllegalArgumentException("compensation") }
        runtime.resources.onReleased { report -> received += "released ${report.failures.size}/${report.lifecycleFailures.size}" }
        holder.publish(runtime)

        val failure = assertFailsWith<IllegalStateException> { loader.fire("stopped", runtime.server) }

        assertEquals("stopping 1", failure.message)
        assertEquals(listOf("shared", "compensation"), failure.suppressed.map { it.message })
        assertEquals(listOf("stopping 2", "released 1/2"), received)
        assertNull(holder.findOwnedBy(runtime.server))
    }

    /** 清理依登記的相反順序執行補償，只執行一次；清理後才登記的補償立即執行。 */
    @Test
    fun `cleanup runs compensations in reverse once`() {
        val runtime = WorldRuntimeTestSupport.runtime()
        runtime.resources.registerCompensation("first") { received += "first" }
        runtime.resources.registerCompensation("second") { received += "second" }
        val reports = mutableListOf<WorldRuntimeCleanupReport>()
        runtime.resources.onReleased { reports += it }
        holder.publish(runtime)

        runtime.close(holder, WorldFailures())
        runtime.close(holder, WorldFailures())
        runtime.resources.registerCompensation("late") { received += "late" }

        assertEquals(listOf("second", "first", "late"), received)
        assertEquals(listOf(WorldRuntimeCleanupReport(scopeId = null, removedFromHolder = true, scopeRetained = false, failures = emptyList(), lifecycleFailures = emptyList())), reports)
    }

    /** 已清理的執行環境又被放回發布槽時，再次清理會把它撤除，資源不再釋放第二次。 */
    @Test
    fun `closing a cleaned runtime published again removes it`() {
        val runtime = WorldRuntimeTestSupport.runtime()
        val reports = mutableListOf<WorldRuntimeCleanupReport>()
        runtime.resources.onReleased { reports += it }
        holder.publish(runtime)
        runtime.close(holder, WorldFailures())
        holder.publish(runtime)

        runtime.close(holder, WorldFailures())

        assertNull(holder.findOwnedBy(runtime.server))
        assertEquals(1, reports.size)
    }

    /** 已被取代的執行環境清理時不撤除新的，回報沒有由它撤除。 */
    @Test
    fun `cleaning up a replaced runtime keeps the new one`() {
        val old = WorldRuntimeTestSupport.runtime()
        val reports = mutableListOf<WorldRuntimeCleanupReport>()
        old.resources.onReleased { reports += it }
        val current = WorldRuntimeTestSupport.runtime()
        holder.publish(current)

        old.close(holder, WorldFailures())

        assertSame(current, holder.findOwnedBy(current.server))
        assertEquals(false, reports.single().removedFromHolder)
    }

    /** 失敗的收集只拋出第一個，其餘平鋪為它的 suppressed，不加到自己，也不重複。 */
    @Test
    fun `world failures flatten suppressed failures`() {
        val failures = WorldFailures()
        val first = IllegalStateException("first")
        val second = IllegalArgumentException("second")

        failures.attempt { throw first }
        failures.attempt { throw second }
        failures.attempt { throw first }
        failures.attempt { received += "ran" }

        val thrown = assertFailsWith<IllegalStateException> { failures.throwIfAny() }
        assertSame(first, thrown)
        assertEquals(listOf<Throwable>(second), thrown.suppressed.toList())
        assertEquals(listOf("ran"), received)
    }
}
