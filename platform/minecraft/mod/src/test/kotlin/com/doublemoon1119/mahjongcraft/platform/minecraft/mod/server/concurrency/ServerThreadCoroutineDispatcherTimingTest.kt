package com.doublemoon1119.mahjongcraft.platform.minecraft.mod.server.concurrency

import com.doublemoon1119.mahjongcraft.platform.minecraft.mod.server.ServerHolder
import com.doublemoon1119.mahjongcraft.platform.minecraft.mod.server.runtime.WorldRuntimeTestSupport
import com.doublemoon1119.mahjongcraft.platform.minecraft.mod.server.time.ServerLoopTickScheduler
import com.doublemoon1119.mahjongcraft.platform.minecraft.mod.server.time.TickMonotonicClock
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.CoroutineStart
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import java.util.concurrent.ConcurrentLinkedQueue
import kotlin.coroutines.EmptyCoroutineContext
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertTrue
import kotlin.time.Duration.Companion.milliseconds

/** 驗證主執行緒派送器的協程延遲與逾時依伺服器 tick 計算，不依遊戲時鐘。伺服器排入的工作由測試決定何時執行。 */
class ServerThreadCoroutineDispatcherTimingTest {
    /** 伺服器排入、尚未執行的工作。 */
    private val executed = ConcurrentLinkedQueue<Runnable>()

    /** 伺服器 tick 的延遲排程。 */
    private val loop = ServerLoopTickScheduler()

    /** 遊戲時間。 */
    private val clock = TickMonotonicClock()

    /** 受測的派送器，目前伺服器把工作排入 [executed]。 */
    private val dispatcher = ServerThreadCoroutineDispatcher(
        serverHolder = ServerHolder().apply { set(WorldRuntimeTestSupport.schedulingServer(executed)) },
        serverLoopTicks = loop,
    )

    /** 只推進遊戲時鐘不會讓延遲恢復；伺服器 tick 到期時才派送恢復。 */
    @Test
    fun `a delay resumes on server loop ticks only`() {
        // 不派送地開始，在這裡同步執行到 delay，回傳前已排定延遲。
        val job = CoroutineScope(dispatcher).launch(start = CoroutineStart.UNDISPATCHED) { delay(100.milliseconds) }

        repeat(5) { clock.advanceTick() }
        loop.advanceTick()
        assertTrue(executed.isEmpty())
        loop.advanceTick()
        assertEquals(1, executed.size)
        runExecuted()

        assertTrue(job.isCompleted)
    }

    /** 逾時依伺服器 tick 派送，只推進遊戲時鐘不派送；取消之後到期也不派送。 */
    @Test
    fun `a timeout fires on server loop ticks and not after disposal`() {
        var disposedRan = false
        var keptRan = false
        val disposed = dispatcher.invokeOnTimeout(timeMillis = 50, block = { disposedRan = true }, context = EmptyCoroutineContext)
        dispatcher.invokeOnTimeout(timeMillis = 50, block = { keptRan = true }, context = EmptyCoroutineContext)

        repeat(3) { clock.advanceTick() }
        assertTrue(executed.isEmpty())
        disposed.dispose()
        loop.advanceTick()
        runExecuted()

        assertFalse(disposedRan)
        assertTrue(keptRan)
    }

    /** 執行伺服器排入的工作。 */
    private fun runExecuted() {
        while (true) executed.poll()?.run() ?: return
    }
}
