package com.doublemoon1119.mahjongcraft.flow.common.concurrency

import com.doublemoon1119.mahjongcraft.testing.flow.common.concurrency.TestCoroutineDispatchers
import com.doublemoon1119.mahjongcraft.testing.flow.common.concurrency.createTestAppCoroutineScope
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.CoroutineExceptionHandler
import kotlinx.coroutines.NonCancellable
import kotlinx.coroutines.awaitCancellation
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch
import kotlinx.coroutines.test.runTest
import kotlinx.coroutines.withContext
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertTrue
import kotlin.time.Duration.Companion.milliseconds

/**
 * 驗證 [AppCoroutineScope] 的生命週期與異常處理行為。
 */
class AppCoroutineScopeTest {

    /**
     * 測試當子協程發生異常時，透過注入的 [CoroutineExceptionHandler] 捕獲異常，並驗證作用域是否依然保持活躍。
     */
    @Test
    fun `test scope remains active when child fails`() = runTest {
        var exceptionCaught = false
        val handler = CoroutineExceptionHandler { _, _ -> exceptionCaught = true }

        // 使用工廠方法注入自定義 handler
        val scope = createTestAppCoroutineScope(exceptionHandler = handler)

        // 啟動一個會崩潰的協程，並加上 handler
        scope.launch(handler) {
            error("Simulated failure")
        }

        // 啟動另一個正常的協程驗證作用域狀態
        var wasSecondTaskExecuted = false
        scope.launch {
            wasSecondTaskExecuted = true
        }

        // 驗證第一個崩潰後，作用域本身依然是活躍的
        assertTrue(exceptionCaught)
        assertTrue(scope.isActive)
        assertTrue(wasSecondTaskExecuted)

        scope.cancel()
    }

    /**
     * 測試呼叫取消方法後，作用域是否正確關閉。
     */
    @Test
    fun `test scope cancellation`() = runTest {
        val dispatchers = TestCoroutineDispatchers()
        val scope = AppCoroutineScopeImpl(dispatchers)

        scope.cancel()

        assertFalse(scope.isActive)
    }

    /**
     * 關閉回報工作是否都已結束：時限內完成或在寬限內配合取消的工作回報已結束，不配合取消的工作回報未結束。
     */
    @Test
    fun `shutdown reports whether the work has finished`() = runTest {
        val release = CompletableDeferred<Unit>()
        val cases = listOf<Pair<suspend () -> Unit, Boolean>>(
            suspend {} to true,
            suspend { awaitCancellation() } to true,
            suspend { withContext(NonCancellable) { release.await() } } to false,
        )
        cases.forEachIndexed { index, (work, quiescent) ->
            val scope = AppCoroutineScopeImpl(TestCoroutineDispatchers())
            scope.launch { work() }

            assertEquals(quiescent, scope.shutdown(timeout = 50.milliseconds, cancellationGrace = 50.milliseconds), "case $index")
        }
        release.complete(Unit)
    }
}
