package com.doublemoon1119.mahjongcraft.flow.server.game.service

import com.doublemoon1119.mahjongcraft.flow.common.error.internal.ExtensionFailurePolicy
import com.doublemoon1119.mahjongcraft.flow.server.state.deferringCommitFailures
import com.doublemoon1119.mahjongcraft.testing.flow.server.game.service.RecordingGameFailureDiagnosticsReporter
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.TimeoutCancellationException
import kotlinx.coroutines.cancel
import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.delay
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.launch
import kotlinx.coroutines.test.runTest
import kotlinx.coroutines.withContext
import kotlinx.coroutines.withTimeout
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFailsWith
import kotlin.test.assertFalse
import kotlin.test.assertIs
import kotlin.test.assertNotNull
import kotlin.test.assertSame
import kotlin.test.assertTrue
import kotlin.uuid.Uuid

/** 驗證提交後收尾步驟的失敗隔離、取消與嚴重錯誤的處理順序。 */
class CleanupStepRunnerTest {
    /** 測試用的場地。 */
    private val venueId = Uuid.random()

    /** 可隔離的失敗回報後，其後的步驟照常執行，收尾結束時不往外丟。 */
    @Test
    fun `an isolatable failure is reported and later steps still run`() = runTest {
        val reporter = RecordingGameFailureDiagnosticsReporter()
        val recipient = Uuid.random()
        val failure = IllegalStateException("step failed")
        var laterRan = false
        val steps = CleanupStepRunner.create(venueId, reporter, ExtensionFailurePolicy.Default)

        assertFalse(steps.step("failing", recipient) { throw failure })
        assertTrue(steps.step("later") { laterRan = true })
        steps.finish()

        assertTrue(laterRan)
        assertEquals(listOf(RecordingGameFailureDiagnosticsReporter.CleanupFailure(venueId, "failing", recipient, failure)), reporter.cleanupFailures)
    }

    /** 收尾開始前呼叫端已被取消：每個步驟仍在不可取消的情境中各執行一次，全部結束後才丟出取消。 */
    @Test
    fun `steps still run once when the caller was cancelled before the first step`() = runTest {
        val ran = mutableListOf<String>()
        var thrown: Throwable? = null
        launch {
            val steps = CleanupStepRunner.create(venueId, RecordingGameFailureDiagnosticsReporter(), ExtensionFailurePolicy.Default)
            currentCoroutineContext().cancel()
            try {
                steps.step("first") {
                    delay(1)
                    ran += "first"
                }
                steps.step("second") { ran += "second" }
                steps.finish()
            } catch (cancelled: CancellationException) {
                thrown = cancelled
                throw cancelled
            }
        }.join()

        assertEquals(listOf("first", "second"), ran)
        assertIs<CancellationException>(thrown)
    }

    /** 步驟做完副作用後才發現取消：這一步不重做，下一步在不可取消的情境中照常執行，最後丟出同一個取消。 */
    @Test
    fun `a step cancelled after its side effect is not repeated and the next step runs`() = runTest {
        var sideEffects = 0
        var nextRan = false
        var thrown: Throwable? = null
        val firstCancellation = mutableListOf<CancellationException>()
        launch {
            val steps = CleanupStepRunner.create(venueId, RecordingGameFailureDiagnosticsReporter(), ExtensionFailurePolicy.Default)
            try {
                steps.step("side-effect") {
                    sideEffects++
                    currentCoroutineContext().cancel()
                    try {
                        currentCoroutineContext().ensureActive()
                    } catch (cancelled: CancellationException) {
                        firstCancellation += cancelled
                        throw cancelled
                    }
                }
                steps.step("next") {
                    delay(1)
                    nextRan = true
                }
                steps.finish()
            } catch (cancelled: CancellationException) {
                thrown = cancelled
                throw cancelled
            }
        }.join()

        assertEquals(1, sideEffects)
        assertTrue(nextRan)
        assertSame(firstCancellation.single(), thrown)
    }

    /** 最後一個步驟取消了呼叫端卻正常返回，結束收尾時仍丟出取消。 */
    @Test
    fun `a cancellation by the last step is noticed when finishing`() = runTest {
        var thrown: Throwable? = null
        launch {
            val steps = CleanupStepRunner.create(venueId, RecordingGameFailureDiagnosticsReporter(), ExtensionFailurePolicy.Default)
            try {
                steps.step("last") { currentCoroutineContext().cancel() }
                steps.finish()
            } catch (cancelled: CancellationException) {
                thrown = cancelled
                throw cancelled
            }
        }.join()

        assertIs<CancellationException>(thrown)
    }

    /** 沒有提交後錯誤容器時，嚴重錯誤在全部步驟之後依序丟出：第一個在最外層，其餘附在其 suppressed 中。 */
    @Test
    fun `fatal failures without a deferral are thrown in order after every step`() = runTest {
        val first = TestFatalError("first")
        val second = TestFatalError("second")
        var lastRan = false
        val steps = CleanupStepRunner.create(venueId, RecordingGameFailureDiagnosticsReporter(), ExtensionFailurePolicy.Default)

        steps.step("first") { throw first }
        steps.step("second") { throw second }
        steps.step("last") { lastRan = true }
        val thrown = assertFailsWith<TestFatalError> { steps.finish() }

        assertTrue(lastRan)
        assertSame(first, thrown)
        assertEquals(listOf<Throwable>(second), thrown.suppressedExceptions)
    }

    /** 有提交後錯誤容器時，嚴重錯誤交給容器，收尾結束時不丟出，由容器在呼叫端結束後丟出。 */
    @Test
    fun `fatal failures inside a deferral are left to the deferral`() = runTest {
        val fatal = TestFatalError("fatal")
        var finished = false

        val thrown = assertFailsWith<TestFatalError> {
            deferringCommitFailures {
                val steps = CleanupStepRunner.create(venueId, RecordingGameFailureDiagnosticsReporter(), ExtensionFailurePolicy.Default)
                steps.step("fatal") { throw fatal }
                steps.finish()
                finished = true
            }
        }

        assertTrue(finished)
        assertSame(fatal, thrown)
    }

    /** 嚴重錯誤之後呼叫端被取消：其餘步驟照常執行，丟出取消並把錯誤附在其 suppressed 中。 */
    @Test
    fun `a fatal failure followed by cancellation stays attached to the cancellation`() = runTest {
        val fatal = TestFatalError("fatal")
        var lastRan = false
        var thrown: Throwable? = null
        launch {
            val steps = CleanupStepRunner.create(venueId, RecordingGameFailureDiagnosticsReporter(), ExtensionFailurePolicy.Default)
            try {
                steps.step("fatal") {
                    currentCoroutineContext().cancel()
                    throw fatal
                }
                steps.step("last") { lastRan = true }
                steps.finish()
            } catch (cancelled: CancellationException) {
                thrown = cancelled
                throw cancelled
            }
        }.join()

        assertTrue(lastRan)
        val cancellation = assertIs<CancellationException>(thrown)
        assertEquals(listOf<Throwable>(fatal), cancellation.suppressedExceptions)
    }

    /** 不掛起的步驟丟出的取消不代表呼叫端被取消，與可隔離的失敗一樣回報。 */
    @Test
    fun `a cancellation thrown by a synchronous step is isolated`() = runTest {
        val reporter = RecordingGameFailureDiagnosticsReporter()
        val cancelled = CancellationException("synchronous")
        val steps = CleanupStepRunner.create(venueId, reporter, ExtensionFailurePolicy.Default)

        assertFalse(steps.runSynchronously("synchronous") { throw cancelled })
        steps.finish()

        assertSame(cancelled, reporter.cleanupFailures.single().failure)
    }

    /** 步驟內的不掛起子步驟各自隔離，一個子步驟失敗不影響同一步驟的其餘子步驟。 */
    @Test
    fun `nested synchronous steps fail independently`() = runTest {
        val reporter = RecordingGameFailureDiagnosticsReporter()
        var secondRan = false
        val steps = CleanupStepRunner.create(venueId, reporter, ExtensionFailurePolicy.Default)

        val outer = steps.step("outer") {
            steps.runSynchronously("first") { error("first failed") }
            steps.runSynchronously("second") { secondRan = true }
        }
        steps.finish()

        assertTrue(outer)
        assertTrue(secondRan)
        assertEquals(listOf("first"), reporter.cleanupFailures.map { it.step })
    }

    /** 回報器本身的可隔離失敗不再回報給回報器，其後的步驟照常執行。 */
    @Test
    fun `an isolatable reporter failure is not reported again`() = runTest {
        val reporter = RecordingGameFailureDiagnosticsReporter(onCleanupFailure = { error("reporter failed") })
        var laterRan = false
        val steps = CleanupStepRunner.create(venueId, reporter, ExtensionFailurePolicy.Default)

        steps.step("failing") { error("step failed") }
        steps.step("later") { laterRan = true }
        steps.finish()

        assertTrue(laterRan)
        assertEquals(listOf("failing"), reporter.cleanupFailures.map { it.step })
    }

    /** 回報器本身丟出嚴重錯誤時，其後的步驟照常執行，錯誤在收尾結束時丟出。 */
    @Test
    fun `a fatal reporter failure is thrown after the remaining steps`() = runTest {
        val fatal = TestFatalError("reporter")
        val reporter = RecordingGameFailureDiagnosticsReporter(onCleanupFailure = { throw fatal })
        var laterRan = false
        val steps = CleanupStepRunner.create(venueId, reporter, ExtensionFailurePolicy.Default)

        steps.step("failing") { error("step failed") }
        steps.step("later") { laterRan = true }
        val thrown = assertFailsWith<TestFatalError> { steps.finish() }

        assertTrue(laterRan)
        assertSame(fatal, thrown)
        assertEquals(1, reporter.cleanupFailures.size)
    }

    /** 回報器丟出的取消與呼叫端被取消一樣處理：之後的步驟在不可取消的情境中執行，結束收尾時丟出同一個取消。 */
    @Test
    fun `a cancellation thrown by the reporter is kept as the cancellation`() = runTest {
        val cancelled = CancellationException("reporter")
        val reporter = RecordingGameFailureDiagnosticsReporter(onCleanupFailure = { throw cancelled })
        var laterRan = false
        val steps = CleanupStepRunner.create(venueId, reporter, ExtensionFailurePolicy.Default)

        steps.step("failing") { error("step failed") }
        steps.step("later") {
            withContext(Dispatchers.Default) { currentCoroutineContext().ensureActive() }
            laterRan = true
        }
        val thrown = assertFailsWith<CancellationException> { steps.finish() }

        assertTrue(laterRan)
        assertSame(cancelled, thrown)
        assertEquals(1, reporter.cleanupFailures.size)
    }

    /** 步驟自己的逾時丟出的取消當成呼叫端被取消：之後的步驟照常執行，結束收尾時丟出這個取消。 */
    @Test
    fun `a timeout inside a step is kept as the cancellation`() = runTest {
        var laterRan = false
        val steps = CleanupStepRunner.create(venueId, RecordingGameFailureDiagnosticsReporter(), ExtensionFailurePolicy.Default)

        assertFalse(steps.step("timeout") { withTimeout(1) { delay(10) } })
        steps.step("later") {
            delay(1)
            laterRan = true
        }
        val thrown = assertFailsWith<TimeoutCancellationException> { steps.finish() }

        assertTrue(laterRan)
        assertNotNull(thrown)
    }

    /** 測試用的嚴重錯誤，不屬於可隔離的失敗。 */
    private class TestFatalError(message: String) : Error(message)
}
