package com.doublemoon1119.mahjongcraft.flow.server.state

import com.doublemoon1119.mahjongcraft.flow.common.game.history.HistoryEventDraft
import com.doublemoon1119.mahjongcraft.flow.common.game.history.HistoryFact
import com.doublemoon1119.mahjongcraft.flow.common.game.history.platform.CommittedGameFacts
import com.doublemoon1119.mahjongcraft.flow.server.state.result.CommittedFactsListener
import com.doublemoon1119.mahjongcraft.rules.testing.bundledCoreExtensionRegistries
import com.doublemoon1119.mahjongcraft.testing.flow.common.game.repository.componentValidatedGameRepository
import com.doublemoon1119.mahjongcraft.testing.logic.table.FakeTableStateFactory
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.awaitCancellation
import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.launch
import kotlinx.coroutines.test.runTest
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFailsWith
import kotlin.test.assertSame
import kotlin.test.assertTrue

/** 驗證提交後錯誤的延後與丟出順序：記下的嚴重錯誤永遠在最外層，其餘錯誤依序附在 suppressed。 */
class CommitFailureDeferralTest {
    /** 記下嚴重錯誤後收尾又丟出一般錯誤時，最外層仍是嚴重錯誤，一般錯誤附在 suppressed。 */
    @Test
    fun `a recorded fatal failure stays outermost over an ordinary cleanup failure`() = runTest {
        val fatal = TestFatalError("fatal")
        val cleanup = IllegalStateException("cleanup")

        val thrown = assertFailsWith<TestFatalError> { deferring(recorded = listOf(fatal), primary = cleanup) }

        assertSame(fatal, thrown)
        assertSuppressed(thrown, cleanup)
    }

    /** 收尾本身也丟出嚴重錯誤時，最外層仍是第一個記下的錯誤。 */
    @Test
    fun `the first recorded failure stays outermost over a fatal cleanup failure`() = runTest {
        val recorded = TestFatalError("recorded")
        val cleanup = TestFatalError("cleanup")

        val thrown = assertFailsWith<TestFatalError> { deferring(recorded = listOf(recorded), primary = cleanup) }

        assertSame(recorded, thrown)
        assertSuppressed(thrown, cleanup)
    }

    /** 多個記下的錯誤依發生順序附在第一個之後，最後才是收尾的錯誤。 */
    @Test
    fun `later recorded failures and the cleanup failure follow in order`() = runTest {
        val first = TestFatalError("first")
        val second = TestFatalError("second")
        val cleanup = IllegalStateException("cleanup")

        val thrown = assertFailsWith<TestFatalError> { deferring(recorded = listOf(first, second), primary = cleanup) }

        assertSame(first, thrown)
        assertSuppressed(thrown, second, cleanup)
    }

    /** 收尾重新丟出第一個或第二個記下的同一個錯誤時，不附加自己也不重複附加。 */
    @Test
    fun `the same failure instance is attached at most once`() = runTest {
        val first = TestFatalError("first")
        val second = TestFatalError("second")

        val rethrowingFirst = assertFailsWith<TestFatalError> { deferring(recorded = listOf(first), primary = first) }
        assertSame(first, rethrowingFirst)
        assertSuppressed(rethrowingFirst)

        val rethrowingSecond = assertFailsWith<TestFatalError> { deferring(recorded = listOf(first, second), primary = second) }
        assertSame(first, rethrowingSecond)
        assertSuppressed(rethrowingSecond, second)
    }

    /** 同一組錯誤實例被重複使用時，最外層已附加過的錯誤不會再附加一次。 */
    @Test
    fun `reused failure instances are not attached again`() = runTest {
        val first = TestFatalError("first")
        val second = TestFatalError("second")

        assertFailsWith<TestFatalError> { deferring(recorded = listOf(first, second), primary = null) }
        val again = assertFailsWith<TestFatalError> { deferring(recorded = listOf(first, second), primary = second) }

        assertSame(first, again)
        assertSuppressed(again, second)
    }

    /** 訊息相同但不是同一個實例的錯誤都保留。 */
    @Test
    fun `failures with the same message but different instances are all kept`() = runTest {
        val first = TestFatalError("same")
        val second = TestFatalError("same")

        val thrown = assertFailsWith<TestFatalError> { deferring(recorded = listOf(first, second), primary = null) }

        assertSame(first, thrown)
        assertSuppressed(thrown, second)
    }

    /** 沒有記下的錯誤時，丟出收尾本身的錯誤。 */
    @Test
    fun `without recorded failures the cleanup failure is thrown`() = runTest {
        val cleanup = IllegalStateException("cleanup")

        val thrown = assertFailsWith<IllegalStateException> { deferring(recorded = emptyList(), primary = cleanup) }

        assertSameFailure(cleanup, thrown)
        assertSuppressed(thrown)
    }

    /** 收尾中真正的協程取消照常往外傳，先前記下的錯誤附在取消的 suppressed 中。 */
    @Test
    fun `a real cancellation propagates and keeps recorded failures`() = runTest {
        val recorded = TestFatalError("recorded")
        val waiting = CompletableDeferred<Unit>()
        var cancellation: CancellationException? = null
        val job = launch {
            try {
                deferringCommitFailures {
                    checkNotNull(currentCoroutineContext()[CommitFailureDeferral]).record(recorded)
                    waiting.complete(Unit)
                    awaitCancellation()
                }
            } catch (cancelled: CancellationException) {
                cancellation = cancelled
                throw cancelled
            }
        }
        waiting.await()

        job.cancel()
        job.join()

        assertTrue(job.isCancelled)
        assertTrue(checkNotNull(cancellation).suppressedExceptions.any { it === recorded })
    }

    /** 提交通知與解鎖通知各記下一個錯誤，收尾正常結束時，最外層是提交通知的錯誤，解鎖通知的錯誤附在其後。 */
    @Test
    fun `failures from commit and release notifications keep their order`() = runTest {
        val committedFailure = TestFatalError("committed")
        val releasedFailure = TestFatalError("released")
        val store = AuthoritativeStateStore()
        val repository = componentValidatedGameRepository(store, bundledCoreExtensionRegistries().componentRegistry)
        val tableState = FakeTableStateFactory.create()
        repository.setTableState(tableState)
        store.setCommittedFactsListener(
            listener = object : CommittedFactsListener {
                override fun onCommitted(sequence: Long, facts: CommittedGameFacts) = throw committedFailure

                override fun onReleased(sequence: Long) = throw releasedFailure
            },
        )

        val thrown = assertFailsWith<TestFatalError> {
            deferringCommitFailures {
                repository.updateGame(
                    gameId = tableState.id,
                    history = { _, _, _ -> listOf(HistoryEventDraft(null, HistoryFact.ReturnedToRoom)) },
                ) { current -> current!!.copy(isMatchOver = true) to Unit }
            }
        }

        assertSame(committedFailure, thrown)
        assertSuppressed(thrown, releasedFailure)
        assertTrue(store.getGame(tableState.id)!!.isMatchOver)
    }

    /** 同步接收者自己丟出的取消不是交易被取消：交易與之後的收尾都完成，也沒有錯誤往外丟。 */
    @Test
    fun `a cancellation thrown by a synchronous listener does not stop the cleanup`() = runTest {
        val store = AuthoritativeStateStore()
        val repository = componentValidatedGameRepository(store, bundledCoreExtensionRegistries().componentRegistry)
        val tableState = FakeTableStateFactory.create()
        repository.setTableState(tableState)
        var listenerCalled = false
        store.setCommittedFactsListener(
            listener = object : CommittedFactsListener {
                override fun onCommitted(sequence: Long, facts: CommittedGameFacts) {
                    listenerCalled = true
                    throw CancellationException("listener cancelled")
                }

                override fun onReleased(sequence: Long) = Unit
            },
        )
        var finishedAfterCommit = false

        deferringCommitFailures {
            repository.updateGame(
                gameId = tableState.id,
                history = { _, _, _ -> listOf(HistoryEventDraft(null, HistoryFact.ReturnedToRoom)) },
            ) { current -> current!!.copy(isMatchOver = true) to Unit }
            finishedAfterCommit = true
        }

        assertTrue(listenerCalled)
        assertTrue(finishedAfterCommit)
        assertTrue(store.getGame(tableState.id)!!.isMatchOver)
    }

    /**
     * 在延後情境中依序記下 [recorded]，然後丟出 [primary]（沒有時正常結束）。
     *
     * @param recorded 依序記下的錯誤。
     * @param primary 收尾本身丟出的錯誤。沒有時為 null。
     */
    private suspend fun deferring(recorded: List<Throwable>, primary: Throwable?) {
        deferringCommitFailures {
            val deferral = checkNotNull(currentCoroutineContext()[CommitFailureDeferral])
            recorded.forEach(deferral::record)
            if (primary != null) throw primary
        }
    }

    /**
     * 確認 [thrown] 的 suppressed 依序剛好是 [expected]，以 [assertSameFailure] 比較。
     *
     * @param thrown 丟出的錯誤。
     * @param expected 預期的 suppressed。
     */
    private fun assertSuppressed(thrown: Throwable, vararg expected: Throwable) {
        val actual = thrown.suppressedExceptions
        assertEquals(expected.size, actual.size, "Suppressed failures: $actual")
        expected.zip(actual).forEach { (want, got) -> assertSameFailure(want, got) }
    }

    /**
     * 確認 [actual] 是 [expected] 本身，或是協程還原堆疊追蹤時以 [expected] 為 cause 複製出的例外。
     *
     * 協程在除錯模式下把例外跨過掛起點往外丟時，可能改丟一份補上呼叫堆疊的副本。
     *
     * @param expected 原本丟出的錯誤。
     * @param actual 實際收到的錯誤。
     */
    private fun assertSameFailure(expected: Throwable, actual: Throwable) {
        assertTrue(actual === expected || actual.cause === expected, "Expected $expected but was $actual")
    }

    /**
     * 記下的錯誤附到取消上時，略過取消本身、重複記下的同一個實例與取消原本就已附加的實例，訊息相同但不是同一個實例的錯誤照樣附加。
     */
    @Test
    fun `attaching to a cancellation skips itself repeats and already attached failures`() {
        val cancelled = CancellationException("cancelled")
        val alreadyAttached = TestFatalError("same")
        val sameMessage = TestFatalError("same")
        cancelled.addSuppressed(alreadyAttached)
        val deferral = CommitFailureDeferral()
        listOf(alreadyAttached, cancelled, sameMessage, sameMessage).forEach(deferral::record)

        assertSame(cancelled, deferral.attachTo(cancelled))

        assertEquals(listOf<Throwable>(alreadyAttached, sameMessage), cancelled.suppressedExceptions)
    }

    /**
     * 測試用的嚴重錯誤，不屬於可隔離的失敗。
     *
     * @param message 錯誤訊息。
     */
    private class TestFatalError(message: String) : Error(message)
}
