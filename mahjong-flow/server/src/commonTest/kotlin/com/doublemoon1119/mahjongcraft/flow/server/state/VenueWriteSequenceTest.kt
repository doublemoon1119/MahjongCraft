package com.doublemoon1119.mahjongcraft.flow.server.state

import com.doublemoon1119.mahjongcraft.flow.common.error.internal.ExtensionFailurePolicy
import com.doublemoon1119.mahjongcraft.flow.server.game.service.GameFailureDiagnosticsReporter
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.CopyableThrowable
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.NonCancellable
import kotlinx.coroutines.async
import kotlinx.coroutines.awaitCancellation
import kotlinx.coroutines.cancel
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.delay
import kotlinx.coroutines.job
import kotlinx.coroutines.launch
import kotlinx.coroutines.test.StandardTestDispatcher
import kotlinx.coroutines.test.TestScope
import kotlinx.coroutines.test.runTest
import kotlinx.coroutines.withContext
import kotlinx.coroutines.yield
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFailsWith
import kotlin.test.assertFalse
import kotlin.test.assertIs
import kotlin.test.assertSame
import kotlin.test.assertTrue
import kotlin.time.Duration
import kotlin.time.Duration.Companion.seconds
import kotlin.uuid.Uuid

/** [VenueWriteSequence] 的排隊、巢狀、寫入範圍、交接、中止與排空。 */
@OptIn(ExperimentalCoroutinesApi::class)
class VenueWriteSequenceTest {
    /** 受測場地。 */
    private val venue = Uuid.random()

    /** 另一個場地。 */
    private val otherVenue = Uuid.random()

    /** 同一場地的寫入依進入等待的順序一次一個執行。 */
    @Test
    fun `writes to the same venue run one at a time in arrival order`() = runTest {
        val fixture = Fixture(this)
        val gate = CompletableDeferred<Unit>()
        val order = mutableListOf<String>()
        var holders = 0
        var maxHolders = 0
        listOf("A", "B", "C").forEach { name ->
            launch {
                fixture.sequence.write(venue) {
                    holders++
                    maxHolders = maxOf(maxHolders, holders)
                    order += name
                    if (name == "A") gate.await()
                    holders--
                }
            }
            testScheduler.runCurrent()
        }
        assertEquals(listOf("A"), order)

        gate.complete(Unit)
        testScheduler.runCurrent()
        assertEquals(listOf("A", "B", "C"), order)
        assertEquals(1, maxHolders)
    }

    /** 不同場地互不等待。 */
    @Test
    fun `writes to different venues do not wait for each other`() = runTest {
        val fixture = Fixture(this)
        val gate = CompletableDeferred<Unit>()
        val holder = launch { fixture.sequence.write(venue) { gate.await() } }
        testScheduler.runCurrent()

        val other = async { fixture.sequence.write(otherVenue) { "done" } }
        testScheduler.runCurrent()
        assertEquals("done", other.await())
        assertTrue(holder.isActive)
        gate.complete(Unit)
    }

    /** 排隊中被取消的寫入不執行區塊，也不留下登記。 */
    @Test
    fun `a write cancelled while waiting never runs and leaves nothing registered`() = runTest {
        val fixture = Fixture(this)
        val gate = CompletableDeferred<Unit>()
        var ran = false
        launch { fixture.sequence.write(venue) { gate.await() } }
        testScheduler.runCurrent()
        val waiting = launch { fixture.sequence.write(venue) { ran = true } }
        testScheduler.runCurrent()

        waiting.cancel()
        gate.complete(Unit)
        testScheduler.runCurrent()
        assertFalse(ran)
        assertEquals(0, fixture.sequence.registeredVenueCount)
    }

    /** 持有者解鎖的同時排隊者被取消：排隊者不執行區塊，之後同一場地仍可寫入。 */
    @Test
    fun `a write cancelled as the venue is released never runs`() = runTest {
        val fixture = Fixture(this)
        val gate = CompletableDeferred<Unit>()
        var ran = false
        launch { fixture.sequence.write(venue) { gate.await() } }
        testScheduler.runCurrent()
        val waiting = launch { fixture.sequence.write(venue) { ran = true } }
        testScheduler.runCurrent()

        gate.complete(Unit)
        waiting.cancel()
        testScheduler.runCurrent()
        assertFalse(ran)
        assertEquals("again", fixture.sequence.write(venue) { "again" })
    }

    /** 呼叫端在寫入前已被取消：場地沒有人持有、可以立即取得時也不執行區塊，之後同一場地仍可寫入。 */
    @Test
    fun `a write from an already cancelled caller never runs`() = runTest {
        val fixture = Fixture(this)
        var ran = false
        val cancelled = launch {
            coroutineContext.job.cancel()
            fixture.sequence.write(venue) { ran = true }
        }
        cancelled.join()
        assertFalse(ran)
        assertEquals(0, fixture.sequence.registeredVenueCount)
        assertEquals("again", fixture.sequence.write(venue) { "again" })
    }

    /**
     * 關閉之後：
     * - 仍在排隊的寫入取得序列時被拒絕，不執行區塊。
     * - 新的寫入立即被拒絕。
     * - 已在持有的寫入照常完成，關閉後登記的交接也照常執行並計入排空。
     */
    @Test
    fun `closing rejects queued and new writes but lets the holder finish`() = runTest {
        val fixture = Fixture(this)
        val gate = CompletableDeferred<Unit>()
        val handedOff = mutableListOf<String>()
        launch {
            fixture.sequence.write(venue) {
                gate.await()
                handOff("after close") { handedOff += "after close" }
            }
        }
        testScheduler.runCurrent()
        var queuedRan = false
        val queued = async { runCatching { fixture.sequence.write(venue) { queuedRan = true } } }
        testScheduler.runCurrent()

        fixture.sequence.close()
        assertFailsWith<VenueWriteSequenceClosedException> { fixture.sequence.write(otherVenue) { } }
        gate.complete(Unit)
        testScheduler.runCurrent()
        assertIs<VenueWriteSequenceClosedException>(queued.await().exceptionOrNull())
        assertFalse(queuedRan)
        assertEquals(listOf("after close"), handedOff)
        assertTrue(fixture.sequence.awaitDrained(1.seconds))
        fixture.sequence.handoffJob.join()
        assertFalse(fixture.sequence.handoffJob.isCancelled)
        assertEquals(0L, fixture.sequence.abandonedSteps)
    }

    /**
     * 持有序列的協程、它的子協程與交接步驟都不能再寫入或等待排空，呼叫立即失敗。
     * 經由另一個序列的寫入間接回到同一個序列也一樣。
     */
    @Test
    fun `writing again from inside the sequence fails immediately`() = runTest {
        val fixture = Fixture(this)
        val other = Fixture(this).sequence
        fixture.sequence.write(venue) {
            assertFailsWith<IllegalStateException> { fixture.sequence.write(venue) { } }
            assertFailsWith<IllegalStateException> { fixture.sequence.write(otherVenue) { } }
            coroutineScope {
                val child = async { runCatching { fixture.sequence.write(otherVenue) { } } }
                assertIs<IllegalStateException>(child.await().exceptionOrNull())
            }
            assertFailsWith<IllegalStateException> { fixture.sequence.awaitDrained(1.seconds) }
            other.write(venue) {
                assertFailsWith<IllegalStateException> { fixture.sequence.write(otherVenue) { } }
            }
        }
        // 關閉後再檢查排空，被拒絕的原因只能是重入，而不是序列仍開放；零時限讓缺少檢查時立即回傳而不是丟錯。
        fixture.sequence.write(venue) {
            handOff("nested write") { fixture.sequence.write(otherVenue) { } }
            handOff("drain inside") { fixture.sequence.awaitDrained(Duration.ZERO) }
            fixture.sequence.close()
            assertFailsWith<IllegalStateException> { fixture.sequence.awaitDrained(Duration.ZERO) }
        }
        testScheduler.runCurrent()
        assertEquals(listOf("nested write", "drain inside"), fixture.reporter.failures.map { it.first })
        fixture.reporter.failures.forEach { (_, failure) -> assertEquals(IllegalStateException::class, failure::class) }
    }

    /**
     * 寫入範圍只在持有者協程中、區塊執行期間有效：
     * - 一般掛起之後仍可使用。
     * - 在 `coroutineScope`、`withContext(NonCancellable)` 中使用、場地不符，或區塊結束後使用都失敗。
     */
    @Test
    fun `the write scope is usable only by its holder while the block runs`() = runTest {
        val fixture = Fixture(this)
        var escaped: VenueWriteScope? = null
        fixture.sequence.write(venue) {
            delay(1.seconds)
            checkUsable(venue)
            assertFailsWith<IllegalStateException> { checkUsable(otherVenue) }
            assertFailsWith<IllegalStateException> { coroutineScope { checkUsable(venue) } }
            assertFailsWith<IllegalStateException> { withContext(NonCancellable) { handOff("inside") { } } }
            escaped = this
        }
        val scope = checkNotNull(escaped)
        assertFailsWith<IllegalStateException> { scope.checkUsable(venue) }
        assertFailsWith<IllegalStateException> { scope.handOff("late") { } }
    }

    /** 同步提交通知以登記器登記交接：寫入期間有效，場地不符或寫入結束後失敗。 */
    @Test
    fun `the commit registrar works only for its venue while the write holds`() = runTest {
        val fixture = Fixture(this)
        val handedOff = mutableListOf<String>()
        var registrar: VenueCommitRegistrar? = null
        fixture.sequence.write(venue) {
            val current = commitRegistrar()
            val onCommitted = { current.register(venue, "committed") { handedOff += "committed" } }
            onCommitted()
            assertFailsWith<IllegalStateException> { current.register(otherVenue, "wrong venue") { } }
            registrar = current
        }
        assertFailsWith<IllegalStateException> { checkNotNull(registrar).register(venue, "late") { } }
        testScheduler.runCurrent()
        assertEquals(listOf("committed"), handedOff)
    }

    /**
     * 交接在解鎖後才執行，同一場地一批執行完才執行下一批：
     * - A 持有期間，A 登記的交接不會開始。
     * - A 的交接還在執行時，B 可以寫入並登記交接，但 B 的交接等 A 的交接結束才開始。
     * - 其他場地的交接不受影響。
     */
    @Test
    fun `handoffs run after unlocking in acquisition order per venue`() = runTest {
        val fixture = Fixture(this)
        val holding = CompletableDeferred<Unit>()
        val stepGate = CompletableDeferred<Unit>()
        val order = mutableListOf<String>()
        launch {
            fixture.sequence.write(venue) {
                handOff("A") {
                    order += "A start"
                    stepGate.await()
                    order += "A end"
                }
                holding.await()
            }
        }
        testScheduler.runCurrent()
        assertEquals(emptyList(), order)

        holding.complete(Unit)
        testScheduler.runCurrent()
        assertEquals(listOf("A start"), order)
        fixture.sequence.write(venue) { handOff("B") { order += "B" } }
        fixture.sequence.write(otherVenue) { handOff("other") { order += "other" } }
        testScheduler.runCurrent()
        assertEquals(listOf("A start", "other"), order)

        stepGate.complete(Unit)
        testScheduler.runCurrent()
        assertEquals(listOf("A start", "other", "A end", "B"), order)
    }

    /** 提交之後呼叫端被取消，或區塊丟出錯誤時，已登記的交接照常執行。 */
    @Test
    fun `handoffs run when the caller is cancelled or the block fails after registering`() = runTest {
        val fixture = Fixture(this)
        val handedOff = mutableListOf<String>()
        val caller = launch {
            fixture.sequence.write(venue) {
                handOff("cancelled") { handedOff += "cancelled" }
                awaitCancellation()
            }
        }
        testScheduler.runCurrent()
        caller.cancel()
        val failure = IllegalArgumentException("block failed")
        val thrown = runCatching {
            fixture.sequence.write(venue) {
                handOff("failed") { handedOff += "failed" }
                throw failure
            }
        }.exceptionOrNull()
        testScheduler.runCurrent()

        assertDescribes(failure, thrown)
        assertEquals(listOf("cancelled", "failed"), handedOff)
    }

    /**
     * 交接步驟的失敗：
     * - 可隔離的失敗與步驟自己的取消（丟出取消或取消自己的範圍）交給回報器，同一批後面的步驟照常執行。
     * - 不可隔離的錯誤與回報器本身的失敗在該批結算時依發生順序一次交給接收點。
     * - 接收點丟錯不影響下一批；同一個錯誤物件在下一批再次出現時，只交付下一批自己的錯誤。
     */
    @Test
    fun `handoff failures are isolated, reported and delivered per batch`() = runTest {
        val fixture = Fixture(this)
        val isolated = IllegalStateException("isolated")
        val fatal = SharedFailure()
        val reporterFailure = IllegalArgumentException("reporter failed")
        val handedOff = mutableListOf<String>()
        fixture.reporter.failOn = "reporter fails"
        fixture.sink.throwOnDelivery = true
        fixture.sequence.write(venue) {
            handOff("isolated") { throw isolated }
            handOff("self cancelled") { throw CancellationException("step cancelled itself") }
            handOff("scope cancelled") {
                currentCoroutineContext().cancel()
                yield()
            }
            handOff("fatal") { throw fatal }
            handOff("reporter fails") { throw reporterFailure }
            handOff("last") { handedOff += "last" }
        }
        fixture.sequence.write(venue) {
            handOff("next batch") {
                handedOff += "next batch"
                throw fatal
            }
        }
        testScheduler.runCurrent()

        assertEquals(listOf("last", "next batch"), handedOff)
        assertEquals(
            expected = listOf("isolated", "self cancelled", "scope cancelled", "reporter fails"),
            actual = fixture.reporter.failures.map { it.first },
        )
        val (first, second) = fixture.sink.deliveries
        assertEquals(venue, first.first)
        assertEquals(2, first.second.size)
        assertSame(fatal, first.second[0])
        assertIs<IllegalStateException>(first.second[1])
        assertSame(fatal, second.second.single())
        assertTrue(fatal.suppressedExceptions.isEmpty())
    }

    /** 失敗分類本身丟錯時，該失敗與分類的錯誤依序交給接收點，後續步驟照常執行。 */
    @Test
    fun `a failing failure policy delivers both failures to the sink`() = runTest {
        val policyFailure = IllegalStateException("policy failed")
        val fixture = Fixture(this, policy = { throw policyFailure })
        val stepFailure = IllegalArgumentException("step failed")
        val handedOff = mutableListOf<String>()
        fixture.sequence.write(venue) {
            handOff("failing") { throw stepFailure }
            handOff("after") { handedOff += "after" }
        }
        testScheduler.runCurrent()

        assertEquals(listOf("after"), handedOff)
        val delivered = fixture.sink.deliveries.single().second
        assertEquals(2, delivered.size)
        assertDescribes(stepFailure, delivered[0])
        assertDescribes(policyFailure, delivered[1])
    }

    /**
     * 中止：
     * - 執行中的步驟收到取消。同一批與後面批次尚未開始的步驟都放棄，各呼叫一次放棄回呼並計入放棄數。
     * - 執行中的步驟被取消，不當作步驟失敗回報。
     * - 仍在排隊的寫入被拒絕；中止後持有者登記的交接也放棄。
     * - 放棄回呼丟錯時其他回呼照常執行，錯誤交給接收點。
     * - 排空回傳時放棄數已是最終值，交接的父 Job 已取消。
     */
    @Test
    fun `aborting cancels running steps and abandons the rest`() = runTest {
        val fixture = Fixture(this)
        val returned = mutableListOf<String>()
        var runningCancelled = false
        val abandonFailure = IllegalStateException("return failed")
        fixture.sequence.write(venue) {
            handOff("running") {
                try {
                    awaitCancellation()
                } finally {
                    runningCancelled = true
                }
            }
            handOff("same batch", onAbandoned = { returned += "same batch" }) { }
        }
        fixture.sequence.write(venue) {
            handOff("next batch", onAbandoned = { throw abandonFailure }) { }
            handOff("next batch second", onAbandoned = { returned += "next batch second" }) { }
        }
        testScheduler.runCurrent()
        val holderGate = CompletableDeferred<Unit>()
        launch {
            fixture.sequence.write(otherVenue) {
                holderGate.await()
                handOff("after abort", onAbandoned = { returned += "after abort" }) { returned += "ran after abort" }
            }
        }
        testScheduler.runCurrent()
        val queued = async { runCatching { fixture.sequence.write(otherVenue) { } } }
        testScheduler.runCurrent()

        fixture.sequence.abort()
        holderGate.complete(Unit)
        testScheduler.runCurrent()
        assertTrue(fixture.sequence.awaitDrained(1.seconds))

        assertTrue(runningCancelled)
        assertTrue(fixture.reporter.failures.isEmpty())
        // 同一場地依批次順序交還；不同場地之間沒有順序。
        assertEquals(listOf("same batch", "next batch second"), returned.filter { it != "after abort" })
        assertEquals(setOf("same batch", "next batch second", "after abort"), returned.toSet())
        assertEquals(3, returned.size)
        assertEquals(4L, fixture.sequence.abandonedSteps)
        assertIs<VenueWriteSequenceClosedException>(queued.await().exceptionOrNull())
        assertDescribes(abandonFailure, fixture.sink.deliveries.single().second.single())
        assertTrue(fixture.sequence.handoffJob.isCancelled)
    }

    /**
     * 排空：
     * - 序列仍開放時不能等待。
     * - 交接還在執行時逾時回 false，可以再等；結束後回 true。
     * - 已排空時零時限也回 true。
     */
    @Test
    fun `draining waits for running handoffs and can be retried`() = runTest {
        val fixture = Fixture(this)
        val stepGate = CompletableDeferred<Unit>()
        fixture.sequence.write(venue) { handOff("slow") { stepGate.await() } }
        testScheduler.runCurrent()
        assertFailsWith<IllegalStateException> { fixture.sequence.awaitDrained(1.seconds) }

        fixture.sequence.close()
        assertFalse(fixture.sequence.awaitDrained(1.seconds))
        stepGate.complete(Unit)
        testScheduler.runCurrent()
        assertTrue(fixture.sequence.awaitDrained(1.seconds))
        assertTrue(fixture.sequence.awaitDrained(Duration.ZERO))
        fixture.sequence.handoffJob.join()
    }

    /** 中止後已開始的步驟仍在收尾時排空逾時，收尾完成後才回 true；已開始的步驟不算放棄。 */
    @Test
    fun `draining after an abort waits for started steps to finish cleaning up`() = runTest {
        val fixture = Fixture(this)
        val cleanupGate = CompletableDeferred<Unit>()
        var cleanedUp = false
        fixture.sequence.write(venue) {
            handOff("cleaning up") {
                try {
                    awaitCancellation()
                } finally {
                    withContext(NonCancellable) { cleanupGate.await() }
                    cleanedUp = true
                }
            }
        }
        testScheduler.runCurrent()

        fixture.sequence.abort()
        testScheduler.runCurrent()
        assertFalse(fixture.sequence.awaitDrained(1.seconds))
        cleanupGate.complete(Unit)
        testScheduler.runCurrent()
        assertTrue(fixture.sequence.awaitDrained(1.seconds))
        assertTrue(cleanedUp)
        assertEquals(0L, fixture.sequence.abandonedSteps)
    }

    /** 最後一個登記釋放後場地的登記即移除，之後同一場地仍可寫入並依序交接。 */
    @Test
    fun `a venue registration is removed when unused and can be created again`() = runTest {
        val fixture = Fixture(this)
        val handedOff = mutableListOf<String>()
        fixture.sequence.write(venue) { handOff("first") { handedOff += "first" } }
        assertEquals(1, fixture.sequence.registeredVenueCount)
        testScheduler.runCurrent()
        assertEquals(0, fixture.sequence.registeredVenueCount)

        fixture.sequence.write(venue) { handOff("second") { handedOff += "second" } }
        testScheduler.runCurrent()
        assertEquals(listOf("first", "second"), handedOff)
        assertEquals(0, fixture.sequence.registeredVenueCount)
    }

    /**
     * 確認 [actual] 是 [expected] 本身，或協程為補上堆疊而複製的同型別、同訊息錯誤。
     *
     * @param expected 預期的錯誤。
     * @param actual 實際收到的錯誤。
     */
    private fun assertDescribes(expected: Throwable, actual: Throwable?) {
        assertEquals(expected::class, actual?.let { it::class })
        assertEquals(expected.message, actual?.message)
    }

    /**
     * 受測序列與記錄失敗的回報器、接收點。
     *
     * @param scope 測試作用域，交接在它的排程器上執行。
     * @param policy 判斷失敗能否隔離。
     */
    private class Fixture(scope: TestScope, policy: ExtensionFailurePolicy = ExtensionFailurePolicy.Default) {
        /** 記錄可隔離失敗的回報器。 */
        val reporter = RecordingReporter()

        /** 記錄交付錯誤的接收點。 */
        val sink = RecordingSink()

        /** 受測序列。 */
        val sequence = VenueWriteSequence(
            dispatcher = StandardTestDispatcher(scope.testScheduler),
            reporter = reporter,
            failurePolicy = policy,
            failureSink = sink,
        )
    }

    /** 記錄可隔離的交接失敗，可指定在某個步驟丟錯。 */
    private class RecordingReporter : GameFailureDiagnosticsReporter {
        /** 依回報順序記錄的步驟名稱與失敗。 */
        val failures = mutableListOf<Pair<String, Throwable>>()

        /** 回報這個步驟時丟出收到的失敗。 */
        var failOn: String? = null

        override fun onMatchAborted(gameId: Uuid, matchId: Uuid, ruleModuleId: String?, reasonId: String, diagnostic: String) = Unit

        override fun onCleanupStepFailed(venueId: Uuid, step: String, recipientId: Uuid?, failure: Throwable) {
            failures += step to failure
            if (step == failOn) throw IllegalStateException("reporter failed for $step")
        }
    }

    /** 不可隔離、協程不會複製的錯誤，讓同一個物件在不同批次出現。 */
    @OptIn(ExperimentalCoroutinesApi::class)
    private class SharedFailure :
        Error("shared failure"),
        CopyableThrowable<SharedFailure> {
        override fun createCopy(): SharedFailure? = null
    }

    /** 記錄交付的錯誤，可設定交付後丟錯。 */
    private class RecordingSink : VenueHandoffFailureSink {
        /** 依交付順序記錄的場地與錯誤。 */
        val deliveries = mutableListOf<Pair<Uuid, List<Throwable>>>()

        /** 交付後是否丟錯。 */
        var throwOnDelivery = false

        override fun onHandoffFailed(venueId: Uuid, failures: List<Throwable>) {
            deliveries += venueId to failures
            if (throwOnDelivery) throw IllegalStateException("sink failed")
        }
    }
}
