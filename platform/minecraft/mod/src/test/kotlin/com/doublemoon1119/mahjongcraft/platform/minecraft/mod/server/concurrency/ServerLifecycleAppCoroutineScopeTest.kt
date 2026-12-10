package com.doublemoon1119.mahjongcraft.platform.minecraft.mod.server.concurrency

import com.doublemoon1119.mahjongcraft.flow.common.concurrency.CoroutineDispatchers
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.CoroutineDispatcher
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.NonCancellable
import kotlinx.coroutines.awaitCancellation
import kotlinx.coroutines.launch
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.withContext
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNotSame
import kotlin.test.assertTrue
import kotlin.time.Duration.Companion.milliseconds

/** [ServerLifecycleAppCoroutineScope] 對應 integrated/dedicated server session 的生命週期測試。 */
class ServerLifecycleAppCoroutineScopeTest {
    /** 新 server session 必須取消舊 Job 並換成可用的新 Job，停止時再取消目前 Job。 */
    @Test
    fun `test starting a new server session replaces the cancelled job`() {
        val scope = ServerLifecycleAppCoroutineScope(UnconfinedCoroutineDispatchers)
        val initialJob = requireNotNull(scope.coroutineContext[Job])

        scope.startSession()

        val nextJob = requireNotNull(scope.coroutineContext[Job])
        assertNotSame(initialJob, nextJob)
        assertTrue(initialJob.isCancelled)
        assertTrue(nextJob.isActive)

        scope.cancel()
        assertTrue(nextJob.isCancelled)
    }

    /**
     * 停止回報工作是否都已結束：
     *
     * - 時限內完成的工作回報已結束。
     * - 配合取消的工作在寬限內結束，也回報已結束。
     * - 不配合取消的工作在寬限後仍在執行，回報未結束。
     */
    @Test
    fun `shutdown reports whether the session work has finished`(): Unit = runBlocking {
        val release = CompletableDeferred<Unit>()
        val cases = listOf<Pair<suspend () -> Unit, Boolean>>(
            suspend {} to true,
            suspend { awaitCancellation() } to true,
            suspend { withContext(NonCancellable) { release.await() } } to false,
        )
        cases.forEachIndexed { index, (work, quiescent) ->
            val scope = ServerLifecycleAppCoroutineScope(UnconfinedCoroutineDispatchers)
            scope.launch { work() }

            assertEquals(quiescent, scope.shutdown(timeout = 50.milliseconds, cancellationGrace = 50.milliseconds), "case $index")
        }
        release.complete(Unit)
    }

    /** 不需要 Minecraft 執行緒即可驗證 Job 替換語意的測試 dispatcher。 */
    private object UnconfinedCoroutineDispatchers : CoroutineDispatchers {
        /** CPU 工作使用不分派的測試 dispatcher。 */
        override val default: CoroutineDispatcher = Dispatchers.Unconfined

        /** I/O 工作使用不分派的測試 dispatcher。 */
        override val io: CoroutineDispatcher = Dispatchers.Unconfined

        /** 主執行緒工作使用不分派的測試 dispatcher。 */
        override val main: CoroutineDispatcher = Dispatchers.Unconfined

        /** AI 決策工作使用不分派的測試 dispatcher。 */
        override val aiDecision: CoroutineDispatcher = Dispatchers.Unconfined

        /** 測試允許的 AI 決策平行工作數。 */
        override val aiDecisionParallelism = 1
    }
}
