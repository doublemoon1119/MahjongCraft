package com.doublemoon1119.mahjongcraft.platform.minecraft.mod.server.runtime.entry

import com.doublemoon1119.mahjongcraft.platform.minecraft.mod.api.table.v0.MahjongTableStructureBlock
import com.doublemoon1119.mahjongcraft.platform.minecraft.mod.server.runtime.RecordingServerEvents
import com.doublemoon1119.mahjongcraft.platform.minecraft.mod.server.runtime.WorldEntryServices
import com.doublemoon1119.mahjongcraft.platform.minecraft.mod.server.runtime.WorldEventRouter
import com.doublemoon1119.mahjongcraft.platform.minecraft.mod.server.runtime.WorldFailures
import com.doublemoon1119.mahjongcraft.platform.minecraft.mod.server.runtime.WorldRuntime
import com.doublemoon1119.mahjongcraft.platform.minecraft.mod.server.runtime.WorldRuntimeHolder
import com.doublemoon1119.mahjongcraft.platform.minecraft.mod.server.runtime.WorldRuntimeResources
import com.doublemoon1119.mahjongcraft.platform.minecraft.mod.server.runtime.WorldRuntimeTestSupport
import com.doublemoon1119.mahjongcraft.platform.minecraft.mod.server.runtime.get
import net.minecraft.SharedConstants
import net.minecraft.core.BlockPos
import net.minecraft.server.Bootstrap
import net.minecraft.server.level.ServerPlayer
import net.minecraft.world.level.BlockGetter
import net.minecraft.world.level.block.Block
import net.minecraft.world.level.block.Blocks
import net.minecraft.world.level.block.state.BlockBehaviour
import net.minecraft.world.level.block.state.BlockState
import net.minecraft.world.level.block.state.StateHolder
import java.util.concurrent.ConcurrentLinkedQueue
import java.util.concurrent.atomic.AtomicInteger
import java.util.concurrent.locks.ReentrantLock
import kotlin.concurrent.withLock
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertNull
import kotlin.test.assertSame
import kotlin.test.assertTrue

/**
 * 驗證准入階段：各階段收到的入口種類、三種查找、生命週期推進階段的時機、逐監聽器的判斷與麻將桌的破壞否決。
 */
class WorldAdmissionTest {
    /** 發布槽。 */
    private val holder = WorldRuntimeHolder()

    /** 事件路由。 */
    private val router = WorldEventRouter(holder)

    /** 記錄向載入器登記的監聽器。 */
    private val loader = RecordingServerEvents().also(router::install)

    /** 早期只收集類、就緒全部、停止只清理類、已清理都不收。 */
    @Test
    fun `each admission admits its entry kinds`() {
        val expected = mapOf(
            WorldAdmission.EARLY to setOf(WorldEntryKind.COLLECT),
            WorldAdmission.READY to WorldEntryKind.entries.toSet(),
            WorldAdmission.STOPPING to setOf(WorldEntryKind.CLEANUP),
            WorldAdmission.CLEANED to emptySet(),
        )
        expected.forEach { (admission, kinds) ->
            assertEquals(kinds, WorldEntryKind.entries.filter(admission::admits).toSet(), "$admission")
        }
    }

    /** 一般查找依階段與伺服器實例；生命週期與開啟的查找不看階段；別的伺服器一律找不到。 */
    @Test
    fun `general lookups depend on the admission while lifecycle lookups do not`() {
        val runtime = WorldRuntimeTestSupport.runtime(admission = WorldAdmission.EARLY)
        val other = WorldRuntimeTestSupport.server()
        holder.publish(runtime)

        assertSame(runtime, holder.find(runtime.server, WorldEntryKind.COLLECT))
        assertNull(holder.find(runtime.server, WorldEntryKind.BUSINESS))
        runtime.advanceAdmission(WorldAdmission.STOPPING)
        assertNull(holder.find(runtime.server, WorldEntryKind.COLLECT))
        assertSame(runtime, holder.find(runtime.server, WorldEntryKind.CLEANUP))
        assertSame(runtime, holder.findOwnedBy(runtime.server))
        assertSame(runtime, holder.currentForOpening())
        assertNull(holder.find(other, WorldEntryKind.CLEANUP))
        assertNull(holder.findOwnedBy(other))
    }

    /** 階段只往後推進，不會倒退。 */
    @Test
    fun `admission never moves backwards`() {
        val runtime = WorldRuntimeTestSupport.runtime(admission = WorldAdmission.STOPPING)

        runtime.advanceAdmission(WorldAdmission.READY)

        assertEquals(WorldAdmission.STOPPING, runtime.admission)
    }

    /** started 的監聽器都成功時就緒；之後的停止通知立即推進到停止，清理後是已清理。 */
    @Test
    fun `a successful start becomes ready and a stop notice closes general entries at once`() {
        val runtime = WorldRuntimeTestSupport.runtime(admission = WorldAdmission.EARLY)
        val seenDuringStopping = mutableListOf<WorldAdmission>()
        runtime.events.onServerStopping { seenDuringStopping += runtime.admission }
        holder.publish(runtime)

        loader.fire("started", runtime.server)
        assertEquals(WorldAdmission.READY, runtime.admission)
        loader.fire("stopping", runtime.server)
        loader.fire("stopped", runtime.server)

        assertEquals(listOf(WorldAdmission.STOPPING), seenDuringStopping)
        assertEquals(WorldAdmission.CLEANED, runtime.admission)
    }

    /** started 的監聽器拋出例外時不就緒，例外照常往外傳。 */
    @Test
    fun `a failing started listener never becomes ready`() {
        val runtime = WorldRuntimeTestSupport.runtime(admission = WorldAdmission.EARLY)
        runtime.events.onServerStarted { error("started failed") }
        holder.publish(runtime)

        runCatching { loader.fire("started", runtime.server) }

        assertEquals(WorldAdmission.EARLY, runtime.admission)
        assertNull(holder.find(runtime.server, WorldEntryKind.BUSINESS))
    }

    /** started 轉送中收到 stopping、只收到 stopped（含監聽器內重入）時都直接停止，不經就緒。 */
    @Test
    fun `stop notices during or without started skip the ready admission`() {
        val reentrant = WorldRuntimeTestSupport.runtime(admission = WorldAdmission.EARLY)
        val seen = mutableListOf<WorldAdmission>()
        reentrant.events.onServerStarted { server ->
            loader.fire("stopping", server)
            seen += reentrant.admission
        }
        holder.publish(reentrant)
        loader.fire("started", reentrant.server)
        assertEquals(listOf(WorldAdmission.STOPPING), seen)
        assertFalse(reentrant.admits(WorldEntryKind.BUSINESS))
        reentrant.close(holder, WorldFailures())

        val stoppedOnly = WorldRuntimeTestSupport.runtime(admission = WorldAdmission.EARLY)
        val seenStopping = mutableListOf<WorldAdmission>()
        stoppedOnly.events.onServerStopping { seenStopping += stoppedOnly.admission }
        holder.publish(stoppedOnly)
        loader.fire("stopped", stoppedOnly.server)
        assertEquals(listOf(WorldAdmission.STOPPING), seenStopping)
        assertEquals(WorldAdmission.CLEANED, stoppedOnly.admission)
    }

    /**
     * 停止柵欄在每一種進入停止的路徑都只執行一次，而且在新階段對外可見之前：
     *
     * - stopping 通知（含 started 轉送中重入）；
     * - 只收到 stopped；
     * - 沒有轉送任何生命週期事件就直接關閉，例如被取代或組裝失敗的執行環境。
     */
    @Test
    fun `stopping fences run once before the stop becomes visible on every path`() {
        fun fenced(runtime: WorldRuntime): MutableList<WorldAdmission> = mutableListOf<WorldAdmission>().also { seen ->
            runtime.registerStoppingFence("record") { seen += runtime.admission }
        }

        val notified = WorldRuntimeTestSupport.runtime(admission = WorldAdmission.EARLY)
        val notifiedSeen = fenced(notified)
        holder.publish(notified)
        loader.fire("started", notified.server)
        loader.fire("stopping", notified.server)
        loader.fire("stopped", notified.server)
        assertEquals(listOf(WorldAdmission.READY), notifiedSeen)

        val reentrant = WorldRuntimeTestSupport.runtime(admission = WorldAdmission.EARLY)
        val reentrantSeen = fenced(reentrant)
        val seenInStarted = mutableListOf<Int>()
        reentrant.events.onServerStarted { server ->
            loader.fire("stopping", server)
            seenInStarted += reentrantSeen.size
        }
        holder.publish(reentrant)
        loader.fire("started", reentrant.server)
        reentrant.close(holder, WorldFailures())
        assertEquals(listOf(1), seenInStarted, "the fence runs during the started delivery, before it returns")
        assertEquals(listOf(WorldAdmission.EARLY), reentrantSeen)

        val stoppedOnly = WorldRuntimeTestSupport.runtime(admission = WorldAdmission.EARLY)
        val stoppedOnlySeen = fenced(stoppedOnly)
        holder.publish(stoppedOnly)
        loader.fire("stopped", stoppedOnly.server)
        assertEquals(listOf(WorldAdmission.EARLY), stoppedOnlySeen)

        val closedDirectly = WorldRuntimeTestSupport.runtime(admission = WorldAdmission.EARLY)
        val closedSeen = fenced(closedDirectly)
        closedDirectly.close(holder, WorldFailures())
        closedDirectly.close(holder, WorldFailures())
        assertEquals(listOf(WorldAdmission.EARLY), closedSeen)
        assertEquals(WorldAdmission.CLEANED, closedDirectly.admission)
        assertFalse(closedDirectly.stoppingFenceFailed)
    }

    /**
     * 兩個執行緒同時關閉、柵欄暫停時，另一個關閉等到柵欄確立才繼續，停止也在那之前不可見；柵欄只執行一次。
     *
     * 一個關閉停在柵欄內等測試持有的鎖，另一個在准入鎖前排隊；兩者都由鎖的等待佇列確認後才檢查。
     */
    @Test
    fun `a concurrent close waits until the stopping fences are established`() {
        val runtime = WorldRuntimeTestSupport.runtime(admission = WorldAdmission.READY)
        val gate = ReentrantLock()
        val runs = AtomicInteger()
        runtime.registerStoppingFence("paused") {
            runs.incrementAndGet()
            gate.withLock { }
        }
        val failures = ConcurrentLinkedQueue<Throwable>()
        gate.lock()
        val closers = mutableListOf<Thread>()
        try {
            repeat(2) { index ->
                closers += Thread({
                    runCatching { runtime.close(holder, WorldFailures()) }.onFailure(failures::add)
                }, "fence-closer-$index").apply { start() }
            }
            awaitWaiting(closers) { gate.queueLength >= 1 && runtime.admissionLockWaiters >= 1 }
            assertEquals(WorldAdmission.READY, runtime.admission)
            assertTrue(runtime.admits(WorldEntryKind.BUSINESS))
        } finally {
            gate.unlock()
            closers.forEach(Thread::join)
        }
        assertEquals(emptyList(), failures.toList())
        assertEquals(1, runs.get())
        assertEquals(WorldAdmission.CLEANED, runtime.admission)
    }

    /** 只有一個柵欄在柵欄內推進准入時，這個違反約定本身就記為柵欄失敗，停止照常在柵欄之後可見。 */
    @Test
    fun `a reentrant advance alone is recorded as a fence failure`() {
        val runtime = WorldRuntimeTestSupport.runtime(admission = WorldAdmission.READY)
        val refused = mutableListOf<Throwable>()
        runtime.registerStoppingFence("reentrant advance") {
            runCatching { runtime.advanceAdmission(WorldAdmission.CLEANED) }.exceptionOrNull()?.let(refused::add)
        }

        runtime.advanceAdmission(WorldAdmission.STOPPING)

        assertTrue(refused.single() is IllegalStateException)
        assertTrue(runtime.stoppingFenceFailed)
        assertEquals(WorldAdmission.STOPPING, runtime.admission)
    }

    /** 柵欄確立之後才登記、在登記端立即執行的柵欄，同樣不能關閉執行環境或登記柵欄：違反時記為失敗，執行環境沒有被撤除或釋放。 */
    @Test
    fun `a late fence cannot close the runtime or register fences`() {
        val resources = WorldRuntimeResources.unmanaged()
        val runtime = WorldRuntime(
            server = WorldRuntimeTestSupport.server(),
            services = WorldRuntimeTestSupport.allocate(WorldEntryServices::class.java),
            resources = resources,
        )
        holder.publish(runtime)
        runtime.advanceAdmission(WorldAdmission.STOPPING)
        val ran = mutableListOf<String>()

        runtime.registerStoppingFence("late") {
            ran += "late"
            runtime.registerStoppingFence("nested") { ran += "nested" }
        }
        runtime.registerStoppingFence("late close") { runtime.close(holder, WorldFailures()) }

        assertEquals(listOf("late"), ran)
        assertTrue(runtime.stoppingFenceFailed)
        assertEquals(WorldAdmission.STOPPING, runtime.admission)
        assertSame(runtime, holder.findOwnedBy(runtime.server))
        assertFalse(resources.isReleased)
    }

    /**
     * 柵欄違反約定或失敗時：
     *
     * - 在柵欄內推進准入或登記柵欄被拒絕，不提早讓停止可見；
     * - 失敗的柵欄不妨礙其餘柵欄，並記在 [WorldRuntime.stoppingFenceFailed]；
     * - 柵欄確立之後才登記的，在登記端立即執行一次。
     */
    @Test
    fun `fence violations and failures are recorded without stopping the other fences`() {
        val runtime = WorldRuntimeTestSupport.runtime(admission = WorldAdmission.READY)
        val ran = mutableListOf<String>()
        val seenInFence = mutableListOf<WorldAdmission>()
        runtime.registerStoppingFence("reentrant advance") {
            ran += "reentrant advance"
            runtime.advanceAdmission(WorldAdmission.CLEANED)
        }
        runtime.registerStoppingFence("nested registration") {
            ran += "nested registration"
            runtime.registerStoppingFence("never") { ran += "never" }
        }
        runtime.registerStoppingFence("failing") {
            ran += "failing"
            error("fence failed")
        }
        runtime.registerStoppingFence("last") {
            ran += "last"
            seenInFence += runtime.admission
        }

        runtime.advanceAdmission(WorldAdmission.STOPPING)
        runtime.registerStoppingFence("late") { ran += "late" }

        assertEquals(listOf("reentrant advance", "nested registration", "failing", "last", "late"), ran)
        assertEquals(listOf(WorldAdmission.READY), seenInFence)
        assertEquals(WorldAdmission.STOPPING, runtime.admission)
        assertTrue(runtime.stoppingFenceFailed)
    }

    /** 清理一律先封閉准入，即使發布槽已經換成別的執行環境。 */
    @Test
    fun `closing a replaced runtime still seals its admission`() {
        val old = WorldRuntimeTestSupport.runtime()
        holder.publish(WorldRuntimeTestSupport.runtime())

        old.close(holder, WorldFailures())

        assertEquals(WorldAdmission.CLEANED, old.admission)
    }

    /**
     * 柵欄在撤除發布槽之前依登記的相反順序執行：
     *
     * - 每一次關閉都執行全部柵欄，包括資源已釋放之後的關閉；
     * - 一個柵欄失敗不阻止其他柵欄與撤除，失敗記在呼叫端的收集裡。
     */
    @Test
    fun `fences run before every removal from the holder`() {
        val resources = WorldRuntimeResources.unmanaged()
        val runtime = WorldRuntime(
            server = WorldRuntimeTestSupport.server(),
            services = WorldRuntimeTestSupport.allocate(WorldEntryServices::class.java),
            resources = resources,
        )
        val observed = mutableListOf<String>()
        val injected = IllegalStateException("Injected fence failure")
        resources.registerFence("first") { observed += "first published ${holder.findOwnedBy(runtime.server) != null}" }
        resources.registerFence("second") {
            observed += "second admission ${runtime.admission}"
            throw injected
        }
        holder.publish(runtime)

        val firstFailures = WorldFailures()
        runtime.close(holder, firstFailures)
        holder.publish(runtime)
        runtime.close(holder, WorldFailures())

        assertEquals(
            expected = List(2) { listOf("second admission ${WorldAdmission.CLEANED}", "first published true") }.flatten(),
            actual = observed,
        )
        assertSame(injected, firstFailures.all.single())
        assertNull(holder.findOwnedBy(runtime.server))
        assertTrue(resources.isReleased)
    }

    /**
     * 兩個執行緒同時關閉、柵欄暫停時：
     *
     * - 柵欄完成之前，兩個關閉都不撤除發布槽、不執行補償、不釋放資源；
     * - 柵欄完成之後撤除發布槽，補償與釋放各只發生一次。
     *
     * 兩個關閉都停在柵欄內等測試持有的鎖，由鎖的等待佇列確認後才檢查。
     */
    @Test
    fun `concurrent closes wait for a paused fence before removal`() {
        val resources = WorldRuntimeResources.unmanaged()
        val runtime = WorldRuntime(
            server = WorldRuntimeTestSupport.server(),
            services = WorldRuntimeTestSupport.allocate(WorldEntryServices::class.java),
            resources = resources,
        )
        val gate = ReentrantLock()
        val compensations = AtomicInteger()
        resources.registerFence("paused") { gate.withLock { } }
        resources.registerCompensation("count") { compensations.incrementAndGet() }
        holder.publish(runtime)
        val failures = ConcurrentLinkedQueue<Throwable>()
        gate.lock()
        val closers = mutableListOf<Thread>()
        try {
            repeat(2) { index ->
                closers += Thread({
                    runCatching { runtime.close(holder, WorldFailures()) }.onFailure(failures::add)
                }, "closer-$index").apply { start() }
            }
            awaitWaiting(closers) { gate.queueLength >= 2 }
            assertSame(runtime, holder.findOwnedBy(runtime.server))
            assertEquals(0, compensations.get())
            assertFalse(resources.isReleased)
        } finally {
            gate.unlock()
            closers.forEach(Thread::join)
        }
        assertEquals(emptyList(), failures.toList())
        assertNull(holder.findOwnedBy(runtime.server))
        assertEquals(1, compensations.get())
        assertTrue(resources.isReleased)
    }

    /** 同一批監聽器中途觸發停止時，之後的業務監聽器不執行，清理監聽器照常。 */
    @Test
    fun `listeners after a synchronous stop follow the new admission`() {
        val runtime = WorldRuntimeTestSupport.runtime()
        val received = mutableListOf<String>()
        runtime.events.onServerTickEnd { server ->
            received += "first"
            loader.fire("stopping", server)
        }
        runtime.events.onServerTickEnd { received += "business" }
        runtime.events.withEntryKind(WorldEntryKind.CLEANUP).onServerTickEnd { received += "cleanup" }
        holder.publish(runtime)
        loader.fire("started", runtime.server)

        loader.fire("tickEnd", runtime.server)

        assertEquals(listOf("first", "cleanup"), received)
    }

    /** 舊伺服器晚到的一般事件不送進目前的執行環境。 */
    @Test
    fun `late events of an old server never reach the current runtime`() {
        val current = WorldRuntimeTestSupport.runtime()
        val received = mutableListOf<String>()
        current.events.onServerTickEnd { received += "tick" }
        current.events.withEntryKind(WorldEntryKind.CLEANUP).onServerTickEnd { received += "cleanup" }
        holder.publish(current)

        loader.fire("tickEnd", WorldRuntimeTestSupport.server())

        assertTrue(received.isEmpty())
    }

    /** 不在就緒時，玩家破壞麻將桌的任何部位一律拒絕，不詢問監聽器；其他方塊照監聽器的結果。 */
    @Test
    fun `breaking a table is refused outside ready while other blocks keep their result`() {
        bootstrap()
        val runtime = WorldRuntimeTestSupport.runtime(admission = WorldAdmission.EARLY)
        val asked = mutableListOf<String>()
        runtime.events.onBeforePlayerBreakBlock { _, _, _, _ ->
            asked += "business"
            true
        }
        holder.publish(runtime)
        val level = WorldRuntimeTestSupport.level(runtime.server)
        val player = WorldRuntimeTestSupport.allocate(ServerPlayer::class.java)

        assertFalse(router.beforePlayerBreakBlock(level, player, BlockPos.ZERO, tablePart()))
        assertTrue(router.beforePlayerBreakBlock(level, player, BlockPos.ZERO, Blocks.STONE.defaultBlockState()))
        assertTrue(asked.isEmpty())

        runtime.advanceAdmission(WorldAdmission.READY)
        assertTrue(router.beforePlayerBreakBlock(level, player, BlockPos.ZERO, tablePart()))
        assertEquals(listOf("business"), asked)
    }

    /** 就緒時監聽器全部允許，但途中觸發了停止：回傳允許前再確認，麻將桌仍被拒絕。 */
    @Test
    fun `a stop triggered while asking listeners still refuses a table`() {
        bootstrap()
        val runtime = WorldRuntimeTestSupport.runtime()
        runtime.events.onBeforePlayerBreakBlock { level, _, _, _ ->
            loader.fire("stopping", level.server)
            true
        }
        holder.publish(runtime)
        val level = WorldRuntimeTestSupport.level(runtime.server)
        val player = WorldRuntimeTestSupport.allocate(ServerPlayer::class.java)

        assertFalse(router.beforePlayerBreakBlock(level, player, BlockPos.ZERO, tablePart()))
    }

    /**
     * 等到 [waiting] 成立。期間任一執行緒結束就失敗：它沒有停在預期的鎖前。
     *
     * @param threads 應該停住的執行緒。
     * @param waiting 由鎖的等待佇列判斷它們都已停住。
     */
    private fun awaitWaiting(threads: List<Thread>, waiting: () -> Boolean) {
        while (!waiting()) {
            check(threads.all(Thread::isAlive)) { "A thread finished instead of waiting" }
            Thread.onSpinWait()
        }
    }

    /** 原版方塊註冊需要先初始化。 */
    private fun bootstrap() {
        SharedConstants.tryDetectVersion()
        Bootstrap.bootStrap()
    }

    /**
     * 建立一個屬於麻將桌結構的方塊狀態。方塊與狀態都略過建構子配置（註冊表已凍結，不能建立新方塊），只用來辨認型別。
     *
     * @return 方塊狀態。
     */
    private fun tablePart(): BlockState {
        val state = WorldRuntimeTestSupport.allocate(BlockState::class.java)
        WorldRuntimeTestSupport.put(state, StateHolder::class.java, "owner", WorldRuntimeTestSupport.allocate(TablePart::class.java))
        return state
    }

    /** 只用來辨認型別的麻將桌結構方塊。 */
    private class TablePart(properties: BlockBehaviour.Properties) :
        Block(properties),
        MahjongTableStructureBlock {
        override fun mahjongTableControllerPos(world: BlockGetter, pos: BlockPos, state: BlockState): BlockPos? = null
    }
}
