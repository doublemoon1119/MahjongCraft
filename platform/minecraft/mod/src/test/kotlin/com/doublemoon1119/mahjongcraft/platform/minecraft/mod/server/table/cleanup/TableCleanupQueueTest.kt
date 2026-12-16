package com.doublemoon1119.mahjongcraft.platform.minecraft.mod.server.table.cleanup

import com.doublemoon1119.mahjongcraft.testing.flow.common.concurrency.TestCoroutineDispatchers
import com.doublemoon1119.mahjongcraft.testing.flow.common.concurrency.createTestAppCoroutineScope
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.test.TestScope
import kotlinx.coroutines.test.UnconfinedTestDispatcher
import kotlinx.coroutines.test.runTest
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.uuid.Uuid

/** [TableCleanupQueue] 的每桌提交順序、桌子之間互不等待與失敗隔離測試。 */
@OptIn(ExperimentalCoroutinesApi::class)
class TableCleanupQueueTest {
    /** 同一張桌子的清理工作在這些測試中使用的桌子。 */
    private val table = Uuid.random()

    /** 提交後立即返回。同一張桌子的後一項工作等前一項完成才開始。 */
    @Test
    fun `tasks run one at a time in submission order`() = runTest {
        val queue = queue()
        val log = mutableListOf<String>()
        val releaseFirst = CompletableDeferred<Unit>()

        queue.submit(tableId = table, description = "first") {
            log += "first started"
            releaseFirst.await()
            log += "first finished"
        }
        queue.submit(tableId = table, description = "second") { log += "second" }

        assertEquals(listOf("first started"), log)

        releaseFirst.complete(Unit)
        testScheduler.advanceUntilIdle()

        assertEquals(listOf("first started", "first finished", "second"), log)
    }

    /** 單一工作失敗只記錄錯誤，後續工作照常執行。 */
    @Test
    fun `a failed task does not stop later tasks`() = runTest {
        val queue = queue()
        val log = mutableListOf<String>()

        queue.submit(tableId = table, description = "failing") { error("cleanup failure") }
        queue.submit(tableId = table, description = "following") { log += "following" }
        testScheduler.advanceUntilIdle()

        assertEquals(listOf("following"), log)
    }

    /** 一張桌子的清理卡住時，另一張桌子的清理照常完成；全部結束後帳務不留下工作。 */
    @Test
    fun `a stuck table does not delay another table`() = runTest {
        val queue = queue()
        val log = mutableListOf<String>()
        val releaseStuck = CompletableDeferred<Unit>()
        val other = Uuid.random()

        queue.submit(tableId = table, description = "stuck") { releaseStuck.await() }
        queue.submit(tableId = table, description = "after stuck") { log += "after stuck" }
        queue.submit(tableId = other, description = "other") { log += "other" }
        testScheduler.advanceUntilIdle()

        assertEquals(listOf("other"), log)
        assertEquals(1, queue.pendingTableCount)

        releaseStuck.complete(Unit)
        testScheduler.advanceUntilIdle()

        assertEquals(listOf("other", "after stuck"), log)
        assertEquals(0, queue.pendingTableCount)
    }

    /** 前一項結束時不移除已排在它後面的工作：之後提交的工作仍等那一項完成。 */
    @Test
    fun `a finished task keeps the later task as the table's last`() = runTest {
        val queue = queue()
        val log = mutableListOf<String>()
        val releaseFirst = CompletableDeferred<Unit>()
        val releaseSecond = CompletableDeferred<Unit>()

        queue.submit(tableId = table, description = "first") { releaseFirst.await() }
        queue.submit(tableId = table, description = "second") {
            releaseSecond.await()
            log += "second"
        }
        releaseFirst.complete(Unit)
        testScheduler.advanceUntilIdle()
        queue.submit(tableId = table, description = "third") { log += "third" }
        testScheduler.advanceUntilIdle()

        assertEquals(emptyList(), log)

        releaseSecond.complete(Unit)
        testScheduler.advanceUntilIdle()

        assertEquals(listOf("second", "third"), log)
    }

    /** 等待前一項時被取消的工作仍保留順序：後面的工作等最前面那一項結束才開始。 */
    @Test
    fun `a cancelled waiting task keeps the table order`() = runTest {
        val queue = queue()
        val log = mutableListOf<String>()
        val releaseFirst = CompletableDeferred<Unit>()

        queue.submit(tableId = table, description = "first") {
            releaseFirst.await()
            log += "first"
        }
        queue.submit(tableId = table, description = "cancelled") { log += "cancelled" }.cancel()
        queue.submit(tableId = table, description = "third") { log += "third" }
        testScheduler.advanceUntilIdle()

        assertEquals(emptyList(), log)

        releaseFirst.complete(Unit)
        testScheduler.advanceUntilIdle()

        assertEquals(listOf("first", "third"), log)
        assertEquals(0, queue.pendingTableCount)
    }

    /**
     * 建立使用測試排程器的清理佇列。
     *
     * @return 工作在測試排程器上執行的佇列。
     */
    private fun TestScope.queue(): TableCleanupQueue {
        val dispatcher = UnconfinedTestDispatcher(testScheduler)
        val dispatchers = TestCoroutineDispatchers(
            default = dispatcher,
            io = dispatcher,
            main = dispatcher,
            aiDecision = dispatcher,
        )
        return TableCleanupQueue(scope = createTestAppCoroutineScope(dispatchers), dispatchers = dispatchers)
    }
}
