package com.doublemoon1119.mahjongcraft.flow.server.game.automation

import com.doublemoon1119.mahjongcraft.flow.common.error.platform.ExtensionFailurePolicy
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.CoroutineDispatcher
import kotlinx.coroutines.CoroutineStart
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.NonCancellable
import kotlinx.coroutines.Runnable
import kotlinx.coroutines.async
import kotlinx.coroutines.awaitCancellation
import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.delay
import kotlinx.coroutines.isActive
import kotlinx.coroutines.test.StandardTestDispatcher
import kotlinx.coroutines.test.TestScope
import kotlinx.coroutines.test.runTest
import kotlinx.coroutines.withContext
import kotlinx.coroutines.yield
import kotlin.coroutines.ContinuationInterceptor
import kotlin.coroutines.CoroutineContext
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFailsWith
import kotlin.test.assertFalse
import kotlin.test.assertNull
import kotlin.test.assertSame
import kotlin.test.assertTrue
import kotlin.time.Duration
import kotlin.time.Duration.Companion.milliseconds
import kotlin.time.Duration.Companion.seconds
import kotlin.uuid.Uuid

/** [AiDecisionExecutor] 的背景執行、等待上限、名額與同一局的呼叫限制。 */
@OptIn(ExperimentalCoroutinesApi::class)
class AiDecisionExecutorTest {
    /** 第一場受測對局。 */
    private val gameId = Uuid.random()

    /** 驗證跨局名額限制的另一場對局。 */
    private val otherGameId = Uuid.random()

    /** 提出請求時的那一場，只用於回報。 */
    private val matchId = Uuid.random()

    /** 提交決策的受測玩家。 */
    private val playerId = Uuid.random()

    /** 策略在執行器的調度器上計算，結果原樣回傳。 */
    @Test
    fun `the strategy runs on the decision dispatcher`() = runTest {
        val dispatcher = RecordingDispatcher(StandardTestDispatcher(testScheduler))
        val executor = AiDecisionExecutor(dispatcher, capacity = 1, failurePolicy = ExtensionFailurePolicy.Default)
        var interceptor: ContinuationInterceptor? = null

        val result = executor.decide(gameId = gameId, matchId = matchId, playerId = playerId, strategyKey = STRATEGY_KEY, decide = {
            interceptor = currentCoroutineContext()[ContinuationInterceptor]
            "decided"
        }, fallback = { "fallback" })

        assertEquals("decided", result)
        assertSame(dispatcher, interceptor)
        assertTrue(dispatcher.dispatches > 0)
    }

    /** 一般策略例外會使用固定結果並留下診斷，但不把例外當成權威提交錯誤。 */
    @Test
    fun `a strategy exception uses the fallback and reports the failure`() = runTest {
        val fixture = Fixture(this)

        assertEquals(
            expected = "fallback",
            actual = fixture.executor.decide(
                gameId = gameId,
                matchId = matchId,
                playerId = playerId,
                strategyKey = STRATEGY_KEY,
                decide = { error("strategy failed") },
                fallback = { "fallback" },
            ),
        )
        assertEquals(listOf("failed:$gameId:IllegalStateException"), fixture.reporter.events)
    }

    /** 致命錯誤不可被策略 fallback 捕捉。 */
    @Test
    fun `an error from a strategy is propagated`() = runTest {
        val fixture = Fixture(this)

        assertFailsWith<AssertionError> {
            fixture.executor.decide(
                gameId = gameId,
                matchId = matchId,
                playerId = playerId,
                strategyKey = STRATEGY_KEY,
                decide = { throw AssertionError("fatal strategy failure") },
                fallback = { "fallback" },
            )
        }
        assertEquals(emptyList(), fixture.reporter.events)
    }

    /** 平台判斷規則接受隔離的錯誤（例如 JVM 的類別連結錯誤）也改用固定結果並留下診斷。 */
    @Test
    fun `an error the failure policy isolates uses the fallback`() = runTest {
        val fixture = Fixture(this, failurePolicy = ExtensionFailurePolicy { it is IsolatableStrategyError })

        assertEquals(
            expected = "fallback",
            actual = fixture.executor.decide(
                gameId = gameId,
                matchId = matchId,
                playerId = playerId,
                strategyKey = STRATEGY_KEY,
                decide = { throw IsolatableStrategyError() },
                fallback = { "fallback" },
            ),
        )
        assertEquals(listOf("failed:$gameId:IsolatableStrategyError"), fixture.reporter.events)
    }

    /** 等待超過上限時改用固定結果並回報，不等待不理會取消的策略結束。 */
    @Test
    fun `a decision past the timeout uses the fallback without waiting for the strategy`() = runTest {
        val fixture = Fixture(this)
        val gate = CompletableDeferred<Unit>()

        val result = fixture.executor.decide(gameId, matchId, playerId, STRATEGY_KEY, decide = { fixture.uncooperative(gate) }, fallback = { "fallback" })

        assertEquals("fallback", result)
        assertEquals(listOf("timeout:$gameId"), fixture.reporter.events)
        assertEquals(TIMEOUT.inWholeMilliseconds, testScheduler.currentTime)
        assertFalse(gate.isCompleted, "The strategy must still be running")
        gate.complete(Unit)
    }

    /** 真實時間下，一直計算但定期讓出執行的策略也會在上限到時停止，包括只有一條執行緒的平台。 */
    @Test
    fun `a strategy that keeps yielding is stopped at the timeout in real time`() = runTest {
        val reporter = RecordingReporter()
        val executor = AiDecisionExecutor(
            dispatcher = Dispatchers.Default,
            capacity = 1,
            failurePolicy = ExtensionFailurePolicy.Default,
            timeout = 50.milliseconds,
            reporter = reporter,
        )
        val ended = CompletableDeferred<Unit>()

        val result = withContext(Dispatchers.Default) {
            executor.decide(
                gameId = gameId,
                matchId = matchId,
                playerId = playerId,
                strategyKey = STRATEGY_KEY,
                decide = {
                    try {
                        while (currentCoroutineContext().isActive) yield()
                        "late"
                    } finally {
                        ended.complete(Unit)
                    }
                },
                fallback = { "fallback" },
            )
        }

        assertEquals("fallback", result)
        assertEquals(listOf("timeout:$gameId"), reporter.events)
        ended.await()
    }

    /** 換掉等待上限的對局依換上的上限等待；其他對局照用執行器的上限。 */
    @Test
    fun `a per-game timeout replaces the executor timeout`() = runTest {
        val executor = AiDecisionExecutor(
            dispatcher = StandardTestDispatcher(testScheduler),
            capacity = 4,
            timeout = TIMEOUT,
            timeouts = { game, default -> if (game == gameId) Duration.INFINITE else default },
            failurePolicy = ExtensionFailurePolicy.Default,
        )
        val slowStrategy: suspend () -> String = {
            delay(TIMEOUT * 10)
            "decided"
        }
        val slow = async { executor.decide(gameId, matchId, playerId, STRATEGY_KEY, decide = slowStrategy, fallback = { "fallback" }) }
        val other = async { executor.decide(otherGameId, matchId, playerId, STRATEGY_KEY, decide = slowStrategy, fallback = { "fallback" }) }

        assertEquals("fallback", other.await())
        assertEquals("decided", slow.await())
        assertEquals((TIMEOUT * 10).inWholeMilliseconds, testScheduler.currentTime)
    }

    /** 逾時但尚未結束的策略工作仍占用名額，名額要等它真正結束才釋放。 */
    @Test
    fun `an abandoned strategy keeps its permit until it ends`() = runTest {
        val fixture = Fixture(this, capacity = 1)
        val gate = CompletableDeferred<Unit>()
        fixture.executor.decide(gameId, matchId, playerId, STRATEGY_KEY, decide = { fixture.uncooperative(gate) }, fallback = { "fallback" })

        var otherRan = false
        val blocked = fixture.executor.decide(gameId = otherGameId, matchId = matchId, playerId = playerId, strategyKey = STRATEGY_KEY, decide = {
            otherRan = true
            "decided"
        }, fallback = { "fallback" })
        assertEquals("fallback", blocked, "Another game must wait for the permit until the timeout")
        assertFalse(otherRan, "Work waiting for a permit must not start after the timeout")

        gate.complete(Unit)
        testScheduler.runCurrent()
        val afterRelease = fixture.executor.decide(otherGameId, matchId, playerId, STRATEGY_KEY, decide = { "decided" }, fallback = { "fallback" })
        assertEquals("decided", afterRelease)
    }

    /** 同一局已有策略正在正常計算時，這次不決策、不呼叫策略，也不改用固定結果。 */
    @Test
    fun `a game with a strategy still computing is skipped`() = runTest {
        val fixture = Fixture(this)
        val gate = CompletableDeferred<String>()
        val first = async { fixture.executor.decide(gameId, matchId, playerId, STRATEGY_KEY, decide = { gate.await() }, fallback = { "fallback" }) }
        testScheduler.runCurrent()

        var secondCalled = false
        val second = fixture.executor.decide(gameId = gameId, matchId = matchId, playerId = playerId, strategyKey = STRATEGY_KEY, decide = {
            secondCalled = true
            "second"
        }, fallback = { "fallback" })

        assertNull(second)
        assertFalse(secondCalled)
        assertEquals(emptyList(), fixture.reporter.events)
        gate.complete("first")
        assertEquals("first", first.await())
    }

    /** 同一局先前的呼叫逾時但尚未結束時，之後直接使用固定結果並只回報一次。呼叫結束後恢復詢問策略。 */
    @Test
    fun `a game with an abandoned strategy uses the fallback until it ends`() = runTest {
        val fixture = Fixture(this)
        val gate = CompletableDeferred<Unit>()
        fixture.executor.decide(gameId, matchId, playerId, STRATEGY_KEY, decide = { fixture.uncooperative(gate) }, fallback = { "fallback" })

        var called = 0
        repeat(2) {
            val result = fixture.executor.decide(gameId = gameId, matchId = matchId, playerId = playerId, strategyKey = STRATEGY_KEY, decide = {
                called++
                "decided"
            }, fallback = { "fallback" })
            assertEquals("fallback", result)
        }
        assertEquals(0, called)
        assertEquals(listOf("timeout:$gameId", "still-running:$gameId"), fixture.reporter.events)

        gate.complete(Unit)
        testScheduler.runCurrent()
        val afterEnd = fixture.executor.decide(gameId, matchId, playerId, STRATEGY_KEY, decide = { "decided" }, fallback = { "fallback" })
        assertEquals("decided", afterEnd)
    }

    /** 取得名額後、策略工作開始執行前被取消時，策略本文不執行，名額與這一局的記錄恰好釋放一次。 */
    @Test
    fun `a decision cancelled before the strategy starts releases its permit`() = runTest {
        val held = HeldDispatcher()
        val executor = AiDecisionExecutor(held, capacity = 1, timeout = TIMEOUT, failurePolicy = ExtensionFailurePolicy.Default)
        var started = false
        val waiting = async(start = CoroutineStart.UNDISPATCHED) {
            executor.decide(gameId = gameId, matchId = matchId, playerId = playerId, strategyKey = STRATEGY_KEY, decide = {
                started = true
                "decided"
            }, fallback = { "fallback" })
        }
        // 呼叫端已取得名額並建立工作，工作停在調度器中尚未執行；此時取消呼叫端。
        waiting.cancel()
        testScheduler.runCurrent()
        held.runAll()

        assertFalse(started)
        assertTrue(waiting.isCancelled)
        held.runEach = true
        assertEquals("next", executor.decide(gameId, matchId, playerId, STRATEGY_KEY, decide = { "next" }, fallback = { "fallback" }))
        assertEquals("other", executor.decide(otherGameId, matchId, playerId, STRATEGY_KEY, decide = { "other" }, fallback = { "fallback" }))
    }

    /** 等待結果的協程被取消（例如 server session 結束）時，合作的策略跟著取消，這一局之後照常詢問策略。 */
    @Test
    fun `a cancelled caller cancels a cooperative strategy`() = runTest {
        val fixture = Fixture(this)
        val waiting = async { fixture.executor.decide(gameId, matchId, playerId, STRATEGY_KEY, decide = { awaitCancellation() }, fallback = { "fallback" }) }
        testScheduler.runCurrent()
        waiting.cancel()
        testScheduler.runCurrent()

        assertEquals("next", fixture.executor.decide(gameId, matchId, playerId, STRATEGY_KEY, decide = { "next" }, fallback = { "fallback" }))
        assertEquals(emptyList(), fixture.reporter.events)
    }

    /**
     * 等待結果的協程被取消、而策略不理會取消時，結果不會交給任何人。這一局在它結束前使用固定結果，名額也一直占用。
     *
     * 這是舊 server session 留下不合作工作的情況：它不能提交結果，但仍計入名額上限。
     */
    @Test
    fun `an uncooperative strategy outliving its caller still counts`() = runTest {
        val fixture = Fixture(this, capacity = 1)
        val gate = CompletableDeferred<Unit>()
        val waiting = async { fixture.executor.decide(gameId, matchId, playerId, STRATEGY_KEY, decide = { fixture.uncooperative(gate) }, fallback = { "fallback" }) }
        testScheduler.runCurrent()
        waiting.cancel()
        testScheduler.runCurrent()

        assertEquals("fallback", fixture.executor.decide(gameId, matchId, playerId, STRATEGY_KEY, decide = { "decided" }, fallback = { "fallback" }))
        assertEquals("fallback", fixture.executor.decide(otherGameId, matchId, playerId, STRATEGY_KEY, decide = { "decided" }, fallback = { "fallback" }))

        gate.complete(Unit)
        testScheduler.runCurrent()
        assertEquals("decided", fixture.executor.decide(otherGameId, matchId, playerId, STRATEGY_KEY, decide = { "decided" }, fallback = { "fallback" }))
    }

    /** 每次有結果的決策都回報提出請求時的那一場、結果的來源與延遲。同一局正在計算而略過的請求不回報。尚未結束的策略工作數包含逾時後仍在執行的工作。 */
    @Test
    fun `decisions with a result are observed with the match of their request and their latency`() = runTest {
        val observed = mutableListOf<Triple<Uuid, AiDecisionOutcome, Long>>()
        val executor = AiDecisionExecutor(
            dispatcher = StandardTestDispatcher(testScheduler),
            capacity = 4,
            timeout = TIMEOUT,
            observer = { _, match, outcome, latency -> observed += Triple(match, outcome, latency.inWholeMilliseconds) },
            timeSource = testScheduler.timeSource,
            failurePolicy = ExtensionFailurePolicy.Default,
        )
        val gate = CompletableDeferred<Unit>()

        assertEquals("decided", executor.decide(gameId, matchId, playerId, STRATEGY_KEY, decide = { "decided" }, fallback = { "fallback" }))
        executor.decide(gameId = gameId, matchId = matchId, playerId = playerId, strategyKey = STRATEGY_KEY, decide = {
            withContext(NonCancellable) { gate.await() }
            "late"
        }, fallback = { "fallback" })
        assertEquals(1, executor.unfinishedStrategyCalls, "The timed out call is still running")
        val nextMatchId = Uuid.random()
        executor.decide(gameId, nextMatchId, playerId, STRATEGY_KEY, decide = { "decided" }, fallback = { "fallback" })

        assertEquals(
            expected = listOf(
                Triple(matchId, AiDecisionOutcome.DECIDED, 0L),
                Triple(matchId, AiDecisionOutcome.TIMED_OUT, TIMEOUT.inWholeMilliseconds),
                Triple(nextMatchId, AiDecisionOutcome.PREVIOUS_STILL_RUNNING, 0L),
            ),
            actual = observed,
        )
        gate.complete(Unit)
        testScheduler.runCurrent()
        assertEquals(0, executor.unfinishedStrategyCalls)
        assertEquals(3, observed.size, "The timed out call finishing later is not reported again")
    }

    /** 兩次讀取峰值之間開始又全部結束的策略工作仍計入峰值。讀取後從當下的數量重新起算。 */
    @Test
    fun `a short burst between two peak reads is counted`() = runTest {
        val executor = AiDecisionExecutor(StandardTestDispatcher(testScheduler), capacity = 4, timeout = TIMEOUT, failurePolicy = ExtensionFailurePolicy.Default)
        val gate = CompletableDeferred<String>()
        assertEquals(0, executor.takeUnfinishedStrategyPeak())

        val burst = List(3) { async { executor.decide(Uuid.random(), matchId, playerId, STRATEGY_KEY, decide = { gate.await() }, fallback = { "fallback" }) } }
        testScheduler.runCurrent()
        gate.complete("decided")
        burst.forEach { assertEquals("decided", it.await()) }
        testScheduler.runCurrent()

        assertEquals(0, executor.unfinishedStrategyCalls)
        assertEquals(3, executor.takeUnfinishedStrategyPeak(), "The burst ended before the read but must still be counted")
        assertEquals(0, executor.takeUnfinishedStrategyPeak())
    }

    /** 讀取峰值時仍未結束的工作成為下一段的起算點，不會被歸零漏掉。 */
    @Test
    fun `the peak restarts from the calls still running`() = runTest {
        val executor = AiDecisionExecutor(StandardTestDispatcher(testScheduler), capacity = 4, timeout = TIMEOUT, failurePolicy = ExtensionFailurePolicy.Default)
        val first = CompletableDeferred<String>()
        val second = CompletableDeferred<String>()
        val running = listOf(first, second).map { gate ->
            async { executor.decide(Uuid.random(), matchId, playerId, STRATEGY_KEY, decide = { gate.await() }, fallback = { "fallback" }) }
        }
        testScheduler.runCurrent()
        assertEquals(2, executor.takeUnfinishedStrategyPeak())

        first.complete("decided")
        running.first().await()
        testScheduler.runCurrent()
        assertEquals(1, executor.unfinishedStrategyCalls)
        assertEquals(2, executor.takeUnfinishedStrategyPeak(), "Both calls were still running when this period began")
        assertEquals(1, executor.takeUnfinishedStrategyPeak())

        second.complete("decided")
        running.last().await()
    }

    /** 同一局正在計算而略過的請求不回報。 */
    @Test
    fun `a skipped request is not observed`() = runTest {
        var observed = 0
        val executor = AiDecisionExecutor(StandardTestDispatcher(testScheduler), capacity = 4, timeout = TIMEOUT, observer = { _, _, _, _ -> observed++ }, failurePolicy = ExtensionFailurePolicy.Default)
        val gate = CompletableDeferred<String>()
        val first = async { executor.decide(gameId, matchId, playerId, STRATEGY_KEY, decide = { gate.await() }, fallback = { "fallback" }) }
        testScheduler.runCurrent()

        assertNull(executor.decide(gameId, matchId, playerId, STRATEGY_KEY, decide = { "second" }, fallback = { "fallback" }))
        assertEquals(0, observed)
        gate.complete("first")
        first.await()
        assertEquals(1, observed)
    }

    /**
     * 使用虛擬時間的執行器與回報紀錄。
     *
     * @param scope 測試的作用域，提供虛擬時間。
     * @param capacity 名額。
     * @param failurePolicy 判斷策略失敗能否隔離的規則。
     * @property reporter 記錄決策逾時與舊工作未結束的回報。
     * @property executor 使用虛擬時間調度器的受測執行器。
     */
    private class Fixture(
        scope: TestScope,
        capacity: Int = 4,
        failurePolicy: ExtensionFailurePolicy = ExtensionFailurePolicy.Default,
    ) {
        val reporter = RecordingReporter()
        val executor = AiDecisionExecutor(
            dispatcher = StandardTestDispatcher(scope.testScheduler),
            capacity = capacity,
            timeout = TIMEOUT,
            reporter = reporter,
            failurePolicy = failurePolicy,
        )

        /**
         * 不理會取消、直到閘門開啟才返回的策略。
         *
         * @param gate 控制工作何時結束的閘門。
         * @return 固定的延遲結果。
         */
        suspend fun uncooperative(gate: CompletableDeferred<Unit>): String = withContext(NonCancellable) {
            gate.await()
            "late"
        }
    }

    /**
     * 依序記錄回報的事件。
     *
     * @property events 依呼叫順序累積的診斷記錄。
     */
    private class RecordingReporter : AiDecisionReporter {
        val events = mutableListOf<String>()

        override fun onTimedOut(gameId: Uuid, playerId: Uuid, strategyKey: String?) {
            events += "timeout:$gameId"
        }

        override fun onPreviousStillRunning(gameId: Uuid, playerId: Uuid, strategyKey: String?) {
            events += "still-running:$gameId"
        }

        override fun onStrategyFailed(
            gameId: Uuid,
            playerId: Uuid,
            strategyKey: String?,
            failure: Throwable,
        ) {
            events += "failed:$gameId:${failure::class.simpleName}"
        }
    }

    /**
     * 記錄排程次數的調度器。
     *
     * @property delegate 實際執行的調度器。
     * @property dispatches 已接收的排程次數。
     */
    private class RecordingDispatcher(private val delegate: CoroutineDispatcher) : CoroutineDispatcher() {
        var dispatches = 0
            private set

        override fun dispatch(context: CoroutineContext, block: Runnable) {
            dispatches++
            delegate.dispatch(context, block)
        }
    }

    /** 收到的工作先保留，直到 [runAll]。[runEach] 為 true 後收到就立即執行。 */
    private class HeldDispatcher : CoroutineDispatcher() {
        /** 尚未執行的排程工作。 */
        private val held = ArrayDeque<Runnable>()

        /** 是否收到工作就立即執行。 */
        var runEach = false

        override fun dispatch(context: CoroutineContext, block: Runnable) {
            if (runEach) block.run() else held.addLast(block)
        }

        /** 執行目前保留的所有工作。 */
        fun runAll() {
            while (held.isNotEmpty()) held.removeFirst().run()
        }
    }

    /** 決策測試共用的策略識別碼與等待上限。 */
    private companion object {
        /** 回報中使用的測試策略識別碼。 */
        const val STRATEGY_KEY = "test:strategy"

        /** 虛擬時間中的決策等待上限。 */
        val TIMEOUT = 5.seconds
    }

    /** 測試用、由判斷規則明確接受隔離的策略錯誤。 */
    private class IsolatableStrategyError : Error("isolatable strategy error")
}
