package com.doublemoon1119.mahjongcraft.flow.server.game.orchestration

import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.Job
import kotlinx.coroutines.cancel
import kotlinx.coroutines.test.StandardTestDispatcher
import kotlinx.coroutines.test.TestScope
import kotlinx.coroutines.test.runTest
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertNull
import kotlin.test.assertTrue
import kotlin.uuid.Uuid

/** [AutomatedAdvanceManager] 的單局推進、補跑、失敗與 session 隔離。 */
@OptIn(ExperimentalCoroutinesApi::class)
class AutomatedAdvanceManagerTest {
    /** 受測對局識別碼。 */
    private val gameId = Uuid.random()

    /** 請求後立即返回，推進在自己的協程中進行。推進期間視為推進中，結束後釋放。 */
    @Test
    fun `a request advances the game without waiting`() = runTest {
        val fixture = Fixture(this)
        val gate = CompletableDeferred<Unit>()
        fixture.onAdvance = { gate.await() }

        fixture.manager.request(gameId)
        assertTrue(fixture.manager.isAdvancing(gameId), "The game is registered before the coroutine starts")
        testScheduler.runCurrent()
        assertEquals(1, fixture.advances)

        gate.complete(Unit)
        testScheduler.runCurrent()
        assertFalse(fixture.manager.isAdvancing(gameId))
    }

    /** 任何一場登記推進時為 true，推進結束之後回到 false。 */
    @Test
    fun `any advancing reports a registered game until it finishes`() = runTest {
        val fixture = Fixture(this)
        val gate = CompletableDeferred<Unit>()
        fixture.onAdvance = { gate.await() }
        assertFalse(fixture.manager.isAnyAdvancing())

        fixture.manager.request(gameId)
        assertTrue(fixture.manager.isAnyAdvancing())
        testScheduler.runCurrent()
        assertTrue(fixture.manager.isAnyAdvancing())

        gate.complete(Unit)
        testScheduler.runCurrent()
        assertFalse(fixture.manager.isAnyAdvancing())
    }

    /** 不同呼叫端在推進期間請求同一局時，同一時間只有一個推進，推進結束後補跑一輪。 */
    @Test
    fun `requests during an advance run it once more afterwards`() = runTest {
        val fixture = Fixture(this)
        val gates = mutableListOf<CompletableDeferred<Unit>>()
        fixture.onAdvance = { CompletableDeferred<Unit>().also { gates += it }.await() }

        fixture.manager.request(gameId)
        testScheduler.runCurrent()
        repeat(3) { fixture.manager.request(gameId) }
        testScheduler.runCurrent()
        assertEquals(1, fixture.advances, "Requests during an advance must not start another one")
        assertEquals(1, fixture.maxConcurrent)

        gates.last().complete(Unit)
        testScheduler.runCurrent()
        assertEquals(2, fixture.advances, "The requests are served by one more round")
        gates.last().complete(Unit)
        testScheduler.runCurrent()
        assertEquals(2, fixture.advances)
        assertEquals(1, fixture.maxConcurrent)
        assertFalse(fixture.manager.isAdvancing(gameId))
    }

    /** 指定場次的請求只推進那一場；推進期間收到的請求合併成下一輪，任一請求不限場次時不限。 */
    @Test
    fun `requests bound to a match advance only that match`() = runTest {
        val fixture = Fixture(this)
        val gates = mutableListOf<CompletableDeferred<Unit>>()
        fixture.onAdvance = { CompletableDeferred<Unit>().also { gates += it }.await() }
        val first = Uuid.random()
        val second = Uuid.random()

        fixture.manager.request(gameId, first)
        testScheduler.runCurrent()
        fixture.manager.request(gameId, second)
        fixture.manager.request(gameId, first)
        gates.last().complete(Unit)
        testScheduler.runCurrent()
        fixture.manager.request(gameId, second)
        fixture.manager.request(gameId)
        gates.last().complete(Unit)
        testScheduler.runCurrent()
        gates.last().complete(Unit)
        testScheduler.runCurrent()

        assertEquals(listOf(setOf(first), setOf(first, second), null), fixture.accepted)
        assertFalse(fixture.manager.isAdvancing(gameId))
    }

    /** 一輪要求立即再推進時，下一輪只推進這一輪選定的那一場，即使原本的請求不限場次。 */
    @Test
    fun `an advance asking for another round stays on its selected match`() = runTest {
        val fixture = Fixture(this)
        fixture.again = { fixture.advances < 2 }

        fixture.manager.request(gameId)
        testScheduler.runCurrent()

        assertEquals(listOf(null, setOf(fixture.selectedMatch)), fixture.accepted)
    }

    /** 逐步推進期間收到的請求，在逐步推進結束後依那些請求的場次補跑。 */
    @Test
    fun `requests during an exclusive run keep their match afterwards`() = runTest {
        val fixture = Fixture(this)
        val match = Uuid.random()

        fixture.manager.runExclusive(gameId) { fixture.manager.request(gameId, match) }
        testScheduler.runCurrent()

        assertEquals<List<Set<Uuid>?>>(listOf(setOf(match)), fixture.accepted)
    }

    /** 推進回報需要再一輪時立即再推進。 */
    @Test
    fun `an advance asking for another round runs again`() = runTest {
        val fixture = Fixture(this)
        fixture.again = { fixture.advances < 3 }

        fixture.manager.request(gameId)
        testScheduler.runCurrent()

        assertEquals(3, fixture.advances)
        assertFalse(fixture.manager.isAdvancing(gameId))
    }

    /** 推進失敗時，失敗期間其他場次登記的請求仍會補跑。 */
    @Test
    fun `a request made during a failing advance still runs`() = runTest {
        val fixture = Fixture(this)
        val gate = CompletableDeferred<Unit>()
        fixture.onAdvance = {
            if (fixture.advances == 1) {
                gate.await()
                error("boom")
            }
        }
        val failing = Uuid.random()
        val replacement = Uuid.random()

        fixture.manager.request(gameId, failing)
        testScheduler.runCurrent()
        fixture.manager.request(gameId, replacement)
        gate.complete(Unit)
        testScheduler.runCurrent()

        assertEquals(listOf(gameId), fixture.failures)
        assertEquals<List<Set<Uuid>?>>(listOf(setOf(failing), setOf(replacement)), fixture.accepted)
        assertFalse(fixture.manager.isAdvancing(gameId))
    }

    /** 推進失敗時回報並釋放，之後的請求照常推進。 */
    @Test
    fun `a failing advance is reported and released`() = runTest {
        val fixture = Fixture(this)
        fixture.onAdvance = { error("boom") }

        fixture.manager.request(gameId)
        testScheduler.runCurrent()

        assertEquals(listOf(gameId), fixture.failures)
        assertFalse(fixture.manager.isAdvancing(gameId))
        fixture.onAdvance = {}
        fixture.manager.request(gameId)
        testScheduler.runCurrent()
        assertEquals(2, fixture.advances)
    }

    /** 登記後、推進協程開始前作用域就被取消時，推進不執行，登記仍被釋放。 */
    @Test
    fun `an advance cancelled before it starts is released`() = runTest {
        val scope = CoroutineScope(Job() + StandardTestDispatcher(testScheduler))
        val fixture = Fixture(this, scope)

        fixture.manager.request(gameId)
        assertTrue(fixture.manager.isAdvancing(gameId))
        scope.cancel()
        testScheduler.runCurrent()

        assertEquals(0, fixture.advances)
        assertFalse(fixture.manager.isAdvancing(gameId))
    }

    /** 逐步推進在推進中的對局略過。逐步推進期間收到的請求在它結束後推進。 */
    @Test
    fun `exclusive steps skip advancing games and defer requests`() = runTest {
        val fixture = Fixture(this)
        val gate = CompletableDeferred<Unit>()
        fixture.onAdvance = { gate.await() }
        fixture.manager.request(gameId)
        testScheduler.runCurrent()

        assertNull(fixture.manager.runExclusive(gameId) { "step" })
        gate.complete(Unit)
        testScheduler.runCurrent()

        val stepped = fixture.manager.runExclusive(gameId) {
            fixture.manager.request(gameId)
            "step"
        }
        assertEquals("step", stepped)
        testScheduler.runCurrent()
        assertEquals(2, fixture.advances, "The request made during the step is served after it")
    }

    /** 開始新的 session 後，舊 session 的推進結束時不會清掉新 session 的登記。 */
    @Test
    fun `an old session advance does not release the new one`() = runTest {
        val fixture = Fixture(this)
        val oldGate = CompletableDeferred<Unit>()
        val newGate = CompletableDeferred<Unit>()
        val gates = ArrayDeque(listOf(oldGate, newGate))
        fixture.onAdvance = { gates.removeFirst().await() }
        fixture.manager.request(gameId)
        testScheduler.runCurrent()

        fixture.manager.startSession()
        assertFalse(fixture.manager.isAdvancing(gameId))
        fixture.manager.request(gameId)
        testScheduler.runCurrent()
        oldGate.complete(Unit)
        testScheduler.runCurrent()

        assertTrue(fixture.manager.isAdvancing(gameId), "The new session's advance is still running")
        newGate.complete(Unit)
        testScheduler.runCurrent()
        assertFalse(fixture.manager.isAdvancing(gameId))
    }

    /** 停止接受推進後，持續推進的對局做完目前這一輪就結束，新的請求與逐步推進都略過。 */
    @Test
    fun `stopping the session ends continuing advances and ignores new requests`() = runTest {
        val fixture = Fixture(this)
        val gate = CompletableDeferred<Unit>()
        fixture.onAdvance = { if (fixture.advances == 1) gate.await() }
        fixture.again = { true }
        fixture.manager.request(gameId)
        testScheduler.runCurrent()

        fixture.manager.stopSession()
        gate.complete(Unit)
        testScheduler.runCurrent()

        assertEquals(1, fixture.advances, "The running round finishes and no further round starts")
        assertFalse(fixture.manager.isAdvancing(gameId))
        fixture.manager.request(gameId)
        testScheduler.runCurrent()
        assertEquals(1, fixture.advances, "Requests after stopping are ignored")
        assertNull(fixture.manager.runExclusive(gameId) { "step" })

        fixture.manager.startSession()
        fixture.again = { false }
        fixture.manager.request(gameId)
        testScheduler.runCurrent()
        assertEquals(2, fixture.advances, "A new session accepts advances again")
    }

    /** 關閉之後與停止相同地結束推進，而且之後開始新的 session 也不再接受推進。 */
    @Test
    fun `closing stops advances for good`() = runTest {
        val fixture = Fixture(this)
        val gate = CompletableDeferred<Unit>()
        fixture.onAdvance = { if (fixture.advances == 1) gate.await() }
        fixture.again = { true }
        fixture.manager.request(gameId)
        testScheduler.runCurrent()

        fixture.manager.close()
        gate.complete(Unit)
        testScheduler.runCurrent()
        assertEquals(1, fixture.advances, "The running round finishes and no further round starts")

        fixture.manager.startSession()
        fixture.again = { false }
        fixture.manager.request(gameId)
        testScheduler.runCurrent()
        assertEquals(1, fixture.advances, "A new session after closing still ignores requests")
        assertNull(fixture.manager.runExclusive(gameId) { "step" })
    }

    /**
     * 記錄推進次數與同時推進數的管理器。
     *
     * @param test 提供虛擬時間的測試作用域。
     * @param scope 啟動推進協程的作用域。
     * @property onAdvance 每輪推進執行的測試操作。
     * @property again 判斷是否立即再推進一輪的測試操作。
     * @property advances 已開始的推進次數。
     * @property maxConcurrent 同時執行推進的最大數量。
     * @property failures 已回報失敗的對局識別碼。
     * @property running 目前正在執行的推進數。
     * @property manager 受測推進管理器。
     */
    private class Fixture(test: TestScope, scope: CoroutineScope = test.backgroundScope) {
        var onAdvance: suspend () -> Unit = {}
        var again: () -> Boolean = { false }

        /** 要求再推進時回報的這一輪場次。 */
        var selectedMatch: Uuid = Uuid.random()

        /** 每一輪收到的接受場次。 */
        val accepted = mutableListOf<Set<Uuid>?>()
        var advances = 0
        var maxConcurrent = 0
        val failures = mutableListOf<Uuid>()
        private var running = 0

        val manager = AutomatedAdvanceManager(
            scope = scope,
            dispatcher = StandardTestDispatcher(test.testScheduler),
            advanceOnce = { _, acceptedMatches ->
                accepted += acceptedMatches
                advances++
                running++
                maxConcurrent = maxOf(maxConcurrent, running)
                try {
                    onAdvance()
                } finally {
                    running--
                }
                selectedMatch.takeIf { again() }
            },
            failureReporter = { gameId, _ -> failures += gameId },
        )
    }
}
