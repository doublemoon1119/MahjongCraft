package com.doublemoon1119.mahjongcraft.platform.minecraft.mod.server.game.debug.stress

import com.doublemoon1119.mahjongcraft.flow.common.error.internal.ExtensionFailurePolicy
import com.doublemoon1119.mahjongcraft.flow.server.game.orchestration.AiDecisionExecutor
import com.doublemoon1119.mahjongcraft.flow.server.game.orchestration.AiDecisionObserver
import com.doublemoon1119.mahjongcraft.flow.server.game.orchestration.AiDecisionOutcome
import com.doublemoon1119.mahjongcraft.platform.minecraft.server.game.debug.stress.StressAiDecisions
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.NonCancellable
import kotlinx.coroutines.async
import kotlinx.coroutines.test.StandardTestDispatcher
import kotlinx.coroutines.test.TestScope
import kotlinx.coroutines.test.runTest
import kotlinx.coroutines.withContext
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.time.Duration
import kotlin.time.Duration.Companion.seconds
import kotlin.uuid.Uuid

/** [StressAiDecisions] 讓各輪共用名額，並把決策結果只交給建立該對局的那一輪。 */
@OptIn(ExperimentalCoroutinesApi::class)
class StressAiDecisionsTest {
    /** 各輪測試共用的策略玩家識別碼。 */
    private val playerId = Uuid.random()

    /** 上一輪停止後仍不理會取消的策略工作占著名額，下一輪不會因此多出新的名額。 */
    @Test
    fun `an uncooperative call left by the previous run still holds a shared permit`() = runTest {
        val decisions = decisions(this, capacity = 1)
        val previous = RecordingObserver()
        val next = RecordingObserver()
        val previousGame = Uuid.random()
        val gate = CompletableDeferred<Unit>()
        decisions.register(previousGame, previous)
        val waiting = async { decisions.executor.decide(previousGame, Uuid.random(), playerId, null, decide = { uncooperative(gate) }, fallback = { "fallback" }) }
        testScheduler.runCurrent()

        // 上一輪停止：取消登記並取消等待中的推進；策略工作不理會取消而繼續執行。
        decisions.unregister(previousGame, previous)
        waiting.cancel()
        testScheduler.runCurrent()
        val nextGame = Uuid.random()
        decisions.register(nextGame, next)

        assertEquals(1, decisions.executor.unfinishedStrategyCalls)
        assertEquals("fallback", decisions.executor.decide(nextGame, Uuid.random(), playerId, null, decide = { "decided" }, fallback = { "fallback" }))
        assertEquals(listOf(AiDecisionOutcome.TIMED_OUT), next.outcomes, "The next run waited for the permit held by the previous run")

        gate.complete(Unit)
        testScheduler.runCurrent()
        assertEquals("decided", decisions.executor.decide(nextGame, Uuid.random(), playerId, null, decide = { "decided" }, fallback = { "fallback" }))
        assertEquals(emptyList(), previous.outcomes)
    }

    /** 在上一輪開始、下一輪開始後才有結果的決策，不算進任何一輪。下一輪自己的決策照常算進下一輪。 */
    @Test
    fun `a decision started by the previous run is not counted by the next run`() = runTest {
        val decisions = decisions(this, capacity = 4)
        val previous = RecordingObserver()
        val next = RecordingObserver()
        val previousGame = Uuid.random()
        val gate = CompletableDeferred<String>()
        decisions.register(previousGame, previous)
        val late = async { decisions.executor.decide(previousGame, Uuid.random(), playerId, null, decide = { gate.await() }, fallback = { "fallback" }) }
        testScheduler.runCurrent()

        decisions.unregister(previousGame, previous)
        val nextGame = Uuid.random()
        decisions.register(nextGame, next)
        gate.complete("decided")
        assertEquals("decided", late.await())
        decisions.executor.decide(nextGame, Uuid.random(), playerId, null, decide = { "decided" }, fallback = { "fallback" })

        assertEquals(emptyList(), previous.outcomes)
        assertEquals(listOf(AiDecisionOutcome.DECIDED), next.outcomes)
    }

    /** 取消登記時登記的接收者已換成別的，不移除現有的登記。轉送時帶上原本的對局與那一場。 */
    @Test
    fun `unregistering with another observer keeps the registration`() = runTest {
        val decisions = decisions(this, capacity = 4)
        val owner = RecordingObserver()
        val gameId = Uuid.random()
        decisions.register(gameId, owner)

        decisions.unregister(gameId, RecordingObserver())
        val matchId = Uuid.random()
        decisions.executor.decide(gameId, matchId, playerId, null, decide = { "decided" }, fallback = { "fallback" })

        assertEquals(listOf(AiDecisionOutcome.DECIDED), owner.outcomes)
        assertEquals(listOf(gameId to matchId), owner.sources)
    }

    /**
     * 以指定虛擬時間與策略呼叫名額建立測試執行器。
     *
     * @param scope 提供虛擬時間排程器的測試協程作用域。
     * @param capacity 同時執行策略工作的共用名額。
     * @return 使用測試 dispatcher 的壓力決策協調器。
     */
    private fun decisions(scope: TestScope, capacity: Int) = StressAiDecisions { observer ->
        AiDecisionExecutor(
            dispatcher = StandardTestDispatcher(scope.testScheduler),
            capacity = capacity,
            timeout = TIMEOUT,
            observer = observer,
            failurePolicy = ExtensionFailurePolicy.Default,
        )
    }

    /**
     * 不理會取消、直到 [gate] 完成才返回的策略。
     *
     * @param gate 控制策略何時完成的測試閘門。
     * @return 閘門完成後固定回傳的結果。
     */
    private suspend fun uncooperative(gate: CompletableDeferred<Unit>): String = withContext(NonCancellable) {
        gate.await()
        "late"
    }

    /** 依序記錄收到的決策結果來源與所屬的對局和那一場。 */
    private class RecordingObserver : AiDecisionObserver {
        /** 按通知順序保存的決策結果。 */
        val outcomes = mutableListOf<AiDecisionOutcome>()

        /** 按通知順序保存的對局與那一場。 */
        val sources = mutableListOf<Pair<Uuid, Uuid>>()

        override fun onDecision(gameId: Uuid, matchId: Uuid, outcome: AiDecisionOutcome, latency: Duration) {
            outcomes += outcome
            sources += gameId to matchId
        }
    }

    /** 決策執行器的測試用時間設定。 */
    private companion object {
        /** 等待一次決策的上限。 */
        val TIMEOUT = 5.seconds
    }
}
