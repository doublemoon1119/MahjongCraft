package com.doublemoon1119.mahjongcraft.flow.server.game.command

import com.doublemoon1119.mahjongcraft.flow.common.game.model.Game
import com.doublemoon1119.mahjongcraft.flow.common.game.model.GameFlowConfig
import com.doublemoon1119.mahjongcraft.flow.common.time.MonotonicClock
import com.doublemoon1119.mahjongcraft.flow.server.game.decision.AutomaticDecisionEvaluator
import com.doublemoon1119.mahjongcraft.flow.server.game.decision.DecisionTimeoutHold
import com.doublemoon1119.mahjongcraft.flow.server.game.decision.DecisionTimerHold
import com.doublemoon1119.mahjongcraft.flow.server.game.decision.GameDecisionAuthorityResolver
import com.doublemoon1119.mahjongcraft.flow.server.game.decision.GameDecisionTimerManager
import com.doublemoon1119.mahjongcraft.flow.server.game.decision.PlayerDecisionTimerFactory
import com.doublemoon1119.mahjongcraft.flow.server.game.policy.GameVisibilityPolicy
import com.doublemoon1119.mahjongcraft.flow.server.game.policy.GameVisibilityPolicyImpl
import com.doublemoon1119.mahjongcraft.flow.server.game.repository.FakeGameRepository
import com.doublemoon1119.mahjongcraft.flow.server.game.repository.GameRepositoryImpl
import com.doublemoon1119.mahjongcraft.flow.server.game.step.GameplayAdmission
import com.doublemoon1119.mahjongcraft.flow.server.state.AuthoritativeStateFailureReporter
import com.doublemoon1119.mahjongcraft.flow.server.state.AuthoritativeStateStore
import com.doublemoon1119.mahjongcraft.flow.server.state.CommitCallback
import com.doublemoon1119.mahjongcraft.flow.server.state.installRecordingSaveTarget
import com.doublemoon1119.mahjongcraft.logic.config.MahjongRuleConfig
import com.doublemoon1119.mahjongcraft.logic.module.BuiltInAutomaticControlIds
import com.doublemoon1119.mahjongcraft.logic.registry.platform.MahjongModuleRegistryImpl
import com.doublemoon1119.mahjongcraft.logic.table.PendingReaction
import com.doublemoon1119.mahjongcraft.logic.table.TableStateSnapshot
import com.doublemoon1119.mahjongcraft.rules.riichi.logic.config.RiichiRuleConfig
import com.doublemoon1119.mahjongcraft.rules.riichi.testing.FakeRiichiTableStateFactory
import com.doublemoon1119.mahjongcraft.rules.testing.bundledCoreExtensionRegistries
import com.doublemoon1119.mahjongcraft.rules.testing.registerBundledRuleModules
import com.doublemoon1119.mahjongcraft.testing.flow.common.game.service.FakeGamePresentationBusyGate
import com.doublemoon1119.mahjongcraft.testing.logic.table.FakeMahjongPlayerFactory
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.Job
import kotlinx.coroutines.launch
import kotlinx.coroutines.test.StandardTestDispatcher
import kotlinx.coroutines.test.runTest
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFailsWith
import kotlin.test.assertNotNull
import kotlin.test.assertTrue
import kotlin.time.Duration
import kotlin.time.Duration.Companion.milliseconds
import kotlin.uuid.Uuid

/** [GameDecisionTimeoutService] 只認領逾時並請求推進，不等待推進完成。 */
@OptIn(ExperimentalCoroutinesApi::class)
class GameDecisionTimeoutServiceTest {
    /** 逾時的對局被請求推進，處理在推進完成前就返回。 */
    @Test
    fun `timeouts request an advance without waiting for it`() = runTest {
        val repository = FakeGameRepository()
        val clock = ManualClock()
        val timers = GameDecisionTimerManager(repository, GameDecisionAuthorityResolver(), PlayerDecisionTimerFactory(clock), clock)
        val gate = CompletableDeferred<Unit>()
        val advanced = mutableListOf<Uuid>()
        val advances = AutomatedAdvanceManager(
            scope = backgroundScope,
            dispatcher = StandardTestDispatcher(testScheduler),
            advanceOnce = { gameId, _ ->
                advanced += gameId
                gate.await()
                null
            },
            failureReporter = { _, error -> throw error },
        )
        val playerId = Uuid.random()
        val game = Game(
            tableState = FakeRiichiTableStateFactory.create(
                players = listOf(FakeMahjongPlayerFactory.create(id = playerId)),
                pendingReaction = PendingReaction(discarderId = Uuid.random(), tileId = Uuid.random(), eligiblePlayerIds = setOf(playerId), ronPlayerIds = setOf(playerId), id = Uuid.random()),
            ),
            flowConfig = GameFlowConfig(),
        )
        repository.setGame(game)
        timers.reconcile(game.id)
        clock.now = 25_000.milliseconds

        val scheduled = GameDecisionTimeoutService(timers, advances, FakeGamePresentationBusyGate(), gameplayAdmission = GameplayAdmission.ALWAYS).processExpiredDecisions()

        assertEquals(setOf(game.id), scheduled)
        assertTrue(advances.isAdvancing(game.id), "The advance is requested")
        testScheduler.runCurrent()
        assertEquals(listOf(game.id), advanced)
        assertTrue(advances.isAdvancing(game.id), "Processing returned before the advance finished")
        gate.complete(Unit)
    }

    /** 呈現在認領交易寫入之前才開始播放時不認領：對局不進入強制自動操作，也不請求推進。 */
    @Test
    fun `a presentation that starts right before the claim keeps the decision`() = runTest {
        val repository = FakeGameRepository()
        val clock = ManualClock()
        val timers = GameDecisionTimerManager(repository, GameDecisionAuthorityResolver(), PlayerDecisionTimerFactory(clock), clock)
        val busyGate = FakeGamePresentationBusyGate()
        val advances = AutomatedAdvanceManager(
            scope = backgroundScope,
            dispatcher = StandardTestDispatcher(testScheduler),
            advanceOnce = { _, _ -> null },
            failureReporter = { _, error -> throw error },
        )
        val game = reactionGame()
        repository.setGame(game)
        timers.reconcile(game.id)
        clock.now = 25_000.milliseconds
        repository.beforeWrite = { busyGate.setBusy(game.id, true) }

        val claimed = GameDecisionTimeoutService(timers, advances, busyGate, gameplayAdmission = GameplayAdmission.ALWAYS).processExpiredDecisions(game.id)

        assertEquals(false, claimed)
        assertEquals(emptySet(), repository.getGame(game.id)!!.forcedAutoPlayPlayerIds)
        assertEquals(false, advances.isAdvancing(game.id))
    }

    /** 計時在認領交易寫入之前才停住時不認領：對局不進入強制自動操作，也不請求推進。 */
    @Test
    fun `a timer hold that starts right before the claim keeps the decision`() = runTest {
        val repository = FakeGameRepository()
        val clock = ManualClock()
        val timers = GameDecisionTimerManager(repository, GameDecisionAuthorityResolver(), PlayerDecisionTimerFactory(clock), clock)
        val advances = AutomatedAdvanceManager(
            scope = backgroundScope,
            dispatcher = StandardTestDispatcher(testScheduler),
            advanceOnce = { _, _ -> null },
            failureReporter = { _, error -> throw error },
        )
        val game = reactionGame()
        repository.setGame(game)
        timers.reconcile(game.id)
        clock.now = 25_000.milliseconds
        var held = false
        repository.beforeWrite = { held = true }
        val service = GameDecisionTimeoutService(
            timerManager = timers,
            advanceManager = advances,
            busyGate = FakeGamePresentationBusyGate(),
            gameplayAdmission = GameplayAdmission.ALWAYS,
            timerHold = DecisionTimerHold { venueId -> held && venueId == game.id },
        )

        assertEquals(false, service.processExpiredDecisions(game.id))
        assertEquals(emptySet(), repository.getGame(game.id)!!.forcedAutoPlayPlayerIds)
        assertEquals(false, advances.isAdvancing(game.id))
    }

    /** 認領採用後請求的推進只接受認領的那一場，場地之後換成另一場時不推進那一場。 */
    @Test
    fun `a claim requests the advance of the claimed match only`() = runTest {
        val repository = FakeGameRepository()
        val clock = ManualClock()
        val timers = GameDecisionTimerManager(repository, GameDecisionAuthorityResolver(), PlayerDecisionTimerFactory(clock), clock)
        val accepted = mutableListOf<Set<Uuid>?>()
        val advances = AutomatedAdvanceManager(
            scope = backgroundScope,
            dispatcher = StandardTestDispatcher(testScheduler),
            advanceOnce = { _, acceptedMatches ->
                accepted += acceptedMatches
                null
            },
            failureReporter = { _, error -> throw error },
        )
        val game = reactionGame()
        repository.setGame(game)
        timers.reconcile(game.id)
        clock.now = 25_000.milliseconds

        assertEquals(true, GameDecisionTimeoutService(timers, advances, FakeGamePresentationBusyGate(), gameplayAdmission = GameplayAdmission.ALWAYS).processExpiredDecisions(game.id))
        testScheduler.runCurrent()

        assertEquals(listOf<Set<Uuid>?>(setOf(game.matchId)), accepted)
    }

    /** 不准許遊戲推進時不認領：對局不進入強制自動操作，也不請求推進；准許之後認領一次。 */
    @Test
    fun `a held gameplay keeps the expired decision until admitted`() = runTest {
        val repository = FakeGameRepository()
        val clock = ManualClock()
        val timers = GameDecisionTimerManager(repository, GameDecisionAuthorityResolver(), PlayerDecisionTimerFactory(clock), clock)
        val admission = ControlledGameplayAdmission(initiallyOpen = false)
        val advances = AutomatedAdvanceManager(
            scope = backgroundScope,
            dispatcher = StandardTestDispatcher(testScheduler),
            advanceOnce = { _, _ -> null },
            failureReporter = { _, error -> throw error },
        )
        val game = reactionGame()
        repository.setGame(game)
        timers.reconcile(game.id)
        clock.now = 25_000.milliseconds
        val service = GameDecisionTimeoutService(timers, advances, FakeGamePresentationBusyGate(), gameplayAdmission = admission)

        assertEquals(false, service.processExpiredDecisions(game.id))
        assertEquals(emptySet(), repository.getGame(game.id)!!.forcedAutoPlayPlayerIds)
        assertEquals(false, advances.isAdvancing(game.id))

        admission.open()
        assertEquals(true, service.processExpiredDecisions(game.id))
        assertEquals(false, service.processExpiredDecisions(game.id), "The decision is claimed once")
    }

    /** 逾時被擋住時不認領：計時照常到期，對局不進入強制自動操作，也不請求推進；解除之後認領一次。 */
    @Test
    fun `a timeout hold keeps the expired decision until released`() = runTest {
        val repository = FakeGameRepository()
        val clock = ManualClock()
        val timers = GameDecisionTimerManager(repository, GameDecisionAuthorityResolver(), PlayerDecisionTimerFactory(clock), clock)
        val advances = AutomatedAdvanceManager(
            scope = backgroundScope,
            dispatcher = StandardTestDispatcher(testScheduler),
            advanceOnce = { _, _ -> null },
            failureReporter = { _, error -> throw error },
        )
        val game = reactionGame()
        repository.setGame(game)
        timers.reconcile(game.id)
        clock.now = 25_000.milliseconds
        var held = true
        val service = GameDecisionTimeoutService(
            timerManager = timers,
            advanceManager = advances,
            busyGate = FakeGamePresentationBusyGate(),
            gameplayAdmission = GameplayAdmission.ALWAYS,
            timeoutHold = DecisionTimeoutHold { venueId -> held && venueId == game.id },
        )

        assertEquals(false, service.processExpiredDecisions(game.id))
        assertEquals(emptySet(), repository.getGame(game.id)!!.forcedAutoPlayPlayerIds)
        assertEquals(false, advances.isAdvancing(game.id))

        held = false
        assertEquals(true, service.processExpiredDecisions(game.id))
        assertEquals(false, service.processExpiredDecisions(game.id), "The decision is claimed once")
    }

    /** 找到逾時的決策之後、認領的交易執行之前變成不准許時不認領，決策仍然逾時；准許之後認領一次。 */
    @Test
    fun `a timeout found before admission closes is claimed only once admitted`() = runTest {
        val repository = FakeGameRepository()
        val clock = ManualClock()
        val timers = GameDecisionTimerManager(repository, GameDecisionAuthorityResolver(), PlayerDecisionTimerFactory(clock), clock)
        val admission = ControlledGameplayAdmission(initiallyOpen = true)
        val advances = AutomatedAdvanceManager(
            scope = backgroundScope,
            dispatcher = StandardTestDispatcher(testScheduler),
            advanceOnce = { _, _ -> null },
            failureReporter = { _, error -> throw error },
        )
        val game = reactionGame()
        repository.setGame(game)
        timers.reconcile(game.id)
        clock.now = 25_000.milliseconds
        val service = GameDecisionTimeoutService(timers, advances, FakeGamePresentationBusyGate(), gameplayAdmission = admission)
        repository.beforeWrite = { admission.close() }

        assertEquals(false, service.processExpiredDecisions(game.id))
        assertEquals(emptySet(), repository.getGame(game.id)!!.forcedAutoPlayPlayerIds)

        repository.beforeWrite = null
        admission.open()
        assertEquals(true, service.processExpiredDecisions(game.id))
        assertEquals(false, service.processExpiredDecisions(game.id), "The decision is claimed once")
    }

    /** 之後的對局認領失敗時，已認領的對局已請求推進；重試只為失敗的對局請求推進。 */
    @Test
    fun `a claimed game is advanced even when a later game fails`() = runTest {
        val repository = FakeGameRepository()
        val clock = ManualClock()
        val timers = GameDecisionTimerManager(repository, GameDecisionAuthorityResolver(), PlayerDecisionTimerFactory(clock), clock)
        val requested = mutableListOf<Uuid>()
        val advances = AutomatedAdvanceManager(
            scope = backgroundScope,
            dispatcher = StandardTestDispatcher(testScheduler),
            advanceOnce = { gameId, _ ->
                requested += gameId
                null
            },
            failureReporter = { _, error -> throw error },
        )
        val first = reactionGame()
        val second = reactionGame()
        repository.setGame(first)
        repository.setGame(second)
        timers.reconcile(first.id)
        timers.reconcile(second.id)
        clock.now = 25_000.milliseconds
        var writes = 0
        repository.beforeWrite = { if (++writes == 2) throw IllegalStateException("second game failed") }
        val service = GameDecisionTimeoutService(timers, advances, FakeGamePresentationBusyGate(), gameplayAdmission = GameplayAdmission.ALWAYS)

        assertFailsWith<IllegalStateException> { service.processExpiredDecisions() }
        testScheduler.runCurrent()

        assertEquals(listOf(first.id), requested)
        assertEquals(emptyMap(), timers.getStatuses(first.id))
        assertEquals(Duration.ZERO, repository.getGame(first.id)!!.remainingReserveByPlayerId.values.single())
        assertEquals(1, timers.getStatuses(second.id).size)

        repository.beforeWrite = null
        assertEquals(setOf(second.id), service.processExpiredDecisions())
        testScheduler.runCurrent()

        assertEquals(listOf(first.id, second.id), requested)
    }

    /**
     * 認領的交易被權威狀態採用之後、返回之前取消認領的工作時，強制自動操作與保留思考時間已寫入、計時器已移除，推進照常請求一次；
     * 重試不再認領同一場。
     */
    @Test
    fun `a claim cancelled after adoption still requests the advance once`() = runTest {
        val store = AuthoritativeStateStore()
        val repository = GameRepositoryImpl(store) { }
        val clock = ManualClock()
        val timers = GameDecisionTimerManager(repository, GameDecisionAuthorityResolver(), PlayerDecisionTimerFactory(clock), clock)
        val requested = mutableListOf<Uuid>()
        val advances = AutomatedAdvanceManager(
            scope = backgroundScope,
            dispatcher = StandardTestDispatcher(testScheduler),
            advanceOnce = { gameId, _ ->
                requested += gameId
                null
            },
            failureReporter = { _, error -> throw error },
        )
        val game = reactionGame()
        val playerId = game.tableState.players.single().id
        repository.updateGame(game.id) { game to Unit }
        timers.reconcile(game.id)
        clock.now = 25_000.milliseconds
        val service = GameDecisionTimeoutService(timers, advances, FakeGamePresentationBusyGate(), gameplayAdmission = GameplayAdmission.ALWAYS)
        lateinit var claimer: Job
        val target = store.installRecordingSaveTarget()
        target.onPublish = { claimer.cancel() }

        claimer = launch { service.processExpiredDecisions() }
        claimer.join()
        testScheduler.runCurrent()

        assertTrue(claimer.isCancelled)
        assertEquals(listOf(game.id), requested)
        val claimed = assertNotNull(repository.getGame(game.id))
        assertEquals(setOf(playerId), claimed.forcedAutoPlayPlayerIds)
        assertEquals(Duration.ZERO, claimed.remainingReserveByPlayerId.getValue(playerId))
        assertEquals(emptyMap(), timers.getStatuses(game.id))

        target.onPublish = {}
        assertEquals(emptySet(), service.processExpiredDecisions())
        testScheduler.runCurrent()
        assertEquals(listOf(game.id), requested)
    }

    /** 認領的交易被權威狀態採用之後，提交通知的嚴重錯誤在交易返回時才丟出：推進照常請求一次，重試不再認領同一場。 */
    @Test
    fun `a claim failing after adoption still requests the advance once`() = runTest {
        val store = AuthoritativeStateStore(
            failureReporter = object : AuthoritativeStateFailureReporter {
                override fun onHistoryRecordingFailed(matchId: Uuid, failure: Throwable) = Unit

                override fun onHistoryTableChangeUnavailable(matchId: Uuid, failure: Throwable) = Unit

                override fun onCommitCallbackFailed(callback: CommitCallback, failure: Throwable) = throw PostCommitError()
            },
        )
        val repository = GameRepositoryImpl(store) { }
        val clock = ManualClock()
        val timers = GameDecisionTimerManager(repository, GameDecisionAuthorityResolver(), PlayerDecisionTimerFactory(clock), clock)
        val requested = mutableListOf<Uuid>()
        val advances = AutomatedAdvanceManager(
            scope = backgroundScope,
            dispatcher = StandardTestDispatcher(testScheduler),
            advanceOnce = { gameId, _ ->
                requested += gameId
                null
            },
            failureReporter = { _, error -> throw error },
        )
        val game = reactionGame()
        repository.updateGame(game.id) { game to Unit }
        timers.reconcile(game.id)
        clock.now = 25_000.milliseconds
        val service = GameDecisionTimeoutService(timers, advances, FakeGamePresentationBusyGate(), gameplayAdmission = GameplayAdmission.ALWAYS)
        // 存檔準備的可隔離失敗交給回報器，回報器丟出的嚴重錯誤在交易採用之後才往外丟。
        val target = store.installRecordingSaveTarget()
        target.onPrepare = { error("save") }

        assertFailsWith<PostCommitError> { service.processExpiredDecisions() }
        testScheduler.runCurrent()

        assertEquals(listOf(game.id), requested)
        assertEquals(emptyMap(), timers.getStatuses(game.id))
        val claimed = assertNotNull(repository.getGame(game.id))
        val playerId = game.tableState.players.single().id
        assertEquals(setOf(playerId), claimed.forcedAutoPlayPlayerIds)
        assertEquals(Duration.ZERO, claimed.remainingReserveByPlayerId.getValue(playerId))

        target.onPrepare = {}
        assertEquals(emptySet(), service.processExpiredDecisions())
        testScheduler.runCurrent()
        assertEquals(listOf(game.id), requested)
    }

    /**
     * 之後的對局在交易內評估自動操作時丟錯（還沒算出要寫入的對局）時，已認領的對局已請求推進；失敗的對局不變、計時器保留，
     * 修好之後重試只推進失敗的對局。
     */
    @Test
    fun `a game whose automatic control evaluation fails keeps its timer`() = runTest {
        val repository = FakeGameRepository()
        val clock = ManualClock()
        val failing = object : GameVisibilityPolicy by GameVisibilityPolicyImpl(MahjongModuleRegistryImpl(), componentRegistry = bundledCoreExtensionRegistries().componentRegistry) {
            override fun snapshotFor(game: Game, observerId: Uuid): TableStateSnapshot = throw IllegalStateException("evaluation failed")
        }
        val modules = MahjongModuleRegistryImpl().also(::registerBundledRuleModules)
        val resolver = GameDecisionAuthorityResolver(automaticDecisionEvaluator = AutomaticDecisionEvaluator(modules, failing))
        val timers = GameDecisionTimerManager(repository, resolver, PlayerDecisionTimerFactory(clock), clock)
        val requested = mutableListOf<Uuid>()
        val advances = AutomatedAdvanceManager(
            scope = backgroundScope,
            dispatcher = StandardTestDispatcher(testScheduler),
            advanceOnce = { gameId, _ ->
                requested += gameId
                null
            },
            failureReporter = { _, error -> throw error },
        )
        val first = reactionGame(RiichiRuleConfig())
        val second = reactionGame(RiichiRuleConfig())
        repository.setGame(first)
        repository.setGame(second)
        timers.reconcile(first.id)
        timers.reconcile(second.id)
        val secondId = second.tableState.players.single().id
        val evaluating = second.copy(enabledAutomaticControlIdsByPlayerId = mapOf(secondId to setOf(BuiltInAutomaticControlIds.DECLINE_CALLS)))
        repository.setGame(evaluating)
        clock.now = 25_000.milliseconds
        val service = GameDecisionTimeoutService(timers, advances, FakeGamePresentationBusyGate(), gameplayAdmission = GameplayAdmission.ALWAYS)

        assertEquals("evaluation failed", assertFailsWith<IllegalStateException> { service.processExpiredDecisions() }.message)
        testScheduler.runCurrent()

        assertEquals(listOf(first.id), requested)
        assertEquals(evaluating, repository.peekGame(second.id))
        assertEquals(setOf(secondId), timers.getStatuses(second.id).keys)

        repository.setGame(second)
        assertEquals(setOf(second.id), service.processExpiredDecisions())
        testScheduler.runCurrent()

        assertEquals(listOf(first.id, second.id), requested)
    }

    /** 提交通知丟出、不能隔離的嚴重錯誤。 */
    private class PostCommitError : Error("post-commit failure")

    /**
     * 建立一位玩家正在回應打牌的對局。
     *
     * @param config 規則設定。
     * @return 對局。
     */
    private fun reactionGame(config: MahjongRuleConfig = FakeRiichiTableStateFactory.create().config): Game {
        val playerId = Uuid.random()
        return Game(
            tableState = FakeRiichiTableStateFactory.create(
                players = listOf(FakeMahjongPlayerFactory.create(id = playerId)),
                config = config,
                pendingReaction = PendingReaction(discarderId = Uuid.random(), tileId = Uuid.random(), eligiblePlayerIds = setOf(playerId), ronPlayerIds = setOf(playerId), id = Uuid.random()),
            ),
            flowConfig = GameFlowConfig(),
        )
    }

    /** 可手動調整的單調時間來源。 */
    private class ManualClock : MonotonicClock {
        /** 目前由測試指定的單調時間，單位為毫秒。 */
        var now: Duration = Duration.ZERO

        override fun now(): Duration = now
    }
}
