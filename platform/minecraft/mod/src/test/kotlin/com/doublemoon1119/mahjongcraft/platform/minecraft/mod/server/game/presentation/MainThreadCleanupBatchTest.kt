package com.doublemoon1119.mahjongcraft.platform.minecraft.mod.server.game.presentation

import com.doublemoon1119.mahjongcraft.flow.server.game.cleanup.CleanupSteps
import com.doublemoon1119.mahjongcraft.platform.minecraft.mod.server.runtime.QueuedDispatcher
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.launch
import kotlinx.coroutines.test.runCurrent
import kotlinx.coroutines.test.runTest
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertTrue
import kotlin.uuid.Uuid

/** 驗證中止收尾的主執行緒批次在呼叫端取消時的派送行為。 */
@OptIn(ExperimentalCoroutinesApi::class)
class MainThreadCleanupBatchTest {
    /** 批次排進主執行緒後、開始執行前呼叫端被取消，批次仍在主執行緒執行一次。 */
    @Test
    fun `a queued batch still runs once when the caller is cancelled before the main thread runs it`() = runTest {
        val main = QueuedDispatcher()
        val steps = RecordingSteps()
        var runs = 0

        val caller = launch { steps.runOnMainThread("batch", main) { runs++ } }
        runCurrent()
        assertEquals(1, main.tasks.size)
        caller.cancel()
        main.drain()
        caller.join()

        assertEquals(1, runs)
        assertTrue(caller.isCancelled)
    }

    /** 批次在主執行緒做完後、返回呼叫端前呼叫端被取消，批次不重做，取消交給收尾步驟。 */
    @Test
    fun `a batch finished before the caller is cancelled is not repeated`() = runTest {
        val main = QueuedDispatcher()
        val steps = RecordingSteps()
        var runs = 0

        val caller = launch { steps.runOnMainThread("batch", main) { runs++ } }
        runCurrent()
        main.drain()
        caller.cancel()
        runCurrent()
        caller.join()

        assertEquals(1, runs)
        assertEquals(listOf("batch"), steps.names)
    }

    /**
     * 直接執行步驟並記下名稱的收尾步驟。步驟丟出的失敗與取消照原樣往外傳，讓測試觀察派送本身的行為。
     */
    private class RecordingSteps : CleanupSteps {
        /** 依序記下的步驟名稱。 */
        val names = mutableListOf<String>()

        override suspend fun step(name: String, recipientId: Uuid?, block: suspend () -> Unit): Boolean {
            names += name
            block()
            return true
        }

        override fun runSynchronously(name: String, recipientId: Uuid?, block: () -> Unit): Boolean {
            names += name
            block()
            return true
        }
    }
}
