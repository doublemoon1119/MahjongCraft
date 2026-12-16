package com.doublemoon1119.mahjongcraft.platform.minecraft.mod.server.game.decision

import com.doublemoon1119.mahjongcraft.flow.common.concurrency.CoroutineDispatchers
import com.doublemoon1119.mahjongcraft.flow.common.error.platform.ExtensionFailurePolicy
import com.doublemoon1119.mahjongcraft.flow.common.game.model.Game
import com.doublemoon1119.mahjongcraft.flow.common.game.model.GameFlowConfig
import com.doublemoon1119.mahjongcraft.flow.common.time.MonotonicClock
import com.doublemoon1119.mahjongcraft.flow.server.game.abort.AbortGameUseCase
import com.doublemoon1119.mahjongcraft.flow.server.game.abort.GameAbortEffects
import com.doublemoon1119.mahjongcraft.flow.server.game.abort.GameFailureDiagnosticsReporter
import com.doublemoon1119.mahjongcraft.flow.server.game.automation.AutomatedAdvanceManager
import com.doublemoon1119.mahjongcraft.flow.server.game.command.GameplayAdmission
import com.doublemoon1119.mahjongcraft.flow.server.game.decision.GameDecisionAuthorityResolver
import com.doublemoon1119.mahjongcraft.flow.server.game.decision.GameDecisionAvailabilityService
import com.doublemoon1119.mahjongcraft.flow.server.game.decision.GameDecisionTimeoutService
import com.doublemoon1119.mahjongcraft.flow.server.game.decision.GameDecisionTimerManager
import com.doublemoon1119.mahjongcraft.flow.server.game.decision.PlayerDecisionTimerFactory
import com.doublemoon1119.mahjongcraft.flow.server.game.presence.MatchAbsenceSettings
import com.doublemoon1119.mahjongcraft.flow.server.game.presence.OfflineMatchPause
import com.doublemoon1119.mahjongcraft.flow.server.game.presence.OfflinePauseExpiryService
import com.doublemoon1119.mahjongcraft.flow.server.game.presence.PlayerPresence
import com.doublemoon1119.mahjongcraft.flow.server.game.presentation.WinPresentationHandoff
import com.doublemoon1119.mahjongcraft.flow.server.game.repository.GameRepositoryImpl
import com.doublemoon1119.mahjongcraft.flow.server.state.AuthoritativeStateStore
import com.doublemoon1119.mahjongcraft.logic.module.platform.MahjongModuleRegistryImpl
import com.doublemoon1119.mahjongcraft.logic.table.PendingReaction
import com.doublemoon1119.mahjongcraft.platform.minecraft.mod.loader.ServerEvents
import com.doublemoon1119.mahjongcraft.platform.minecraft.mod.server.concurrency.ServerLifecycleAppCoroutineScope
import com.doublemoon1119.mahjongcraft.platform.minecraft.mod.server.runtime.RecordingServerEvents
import com.doublemoon1119.mahjongcraft.platform.minecraft.mod.server.runtime.WorldRuntimeTestSupport
import com.doublemoon1119.mahjongcraft.platform.minecraft.mod.server.time.WorldSimulationTicks
import com.doublemoon1119.mahjongcraft.testing.flow.common.game.service.FakeGamePresentationBusyGate
import com.doublemoon1119.mahjongcraft.testing.flow.common.game.service.FakeGamePresentationPublisher
import com.doublemoon1119.mahjongcraft.testing.flow.server.observer.RecordingObserverVenueSynchronizer
import com.doublemoon1119.mahjongcraft.testing.logic.table.FakeMahjongPlayerFactory
import com.doublemoon1119.mahjongcraft.testing.logic.table.FakeTableStateFactory
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.CoroutineDispatcher
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.launch
import kotlinx.coroutines.test.StandardTestDispatcher
import kotlinx.coroutines.test.TestScope
import kotlinx.coroutines.test.runCurrent
import kotlinx.coroutines.test.runTest
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertTrue
import kotlin.time.Duration
import kotlin.time.Duration.Companion.milliseconds
import kotlin.uuid.Uuid

/**
 * 以實際的計時、可用性、逾時與推進服務驗證 [DecisionTimerScheduler]：一張桌卡住時，另一張桌照常認領逾時並推進，之後的每一輪也照常處理。
 */
@OptIn(ExperimentalCoroutinesApi::class)
class DecisionTimerSchedulerTest {
    /** A 桌卡在等待自己的場地寫入時（另有呼叫端也在排隊），B 桌照常建立計時、認領逾時、請求推進，下一輪也照常推進。 */
    @Test
    fun `a table waiting for its venue does not hold up another table`() = runTest {
        val fixture = Fixture(this)
        fixture.insertGames()
        val release = CompletableDeferred<Unit>()
        val holder = backgroundScope.launch { fixture.store.writeVenue(fixture.stuck.id) { release.await() } }
        runCurrent()
        // 另一個呼叫端也在 A 桌的場地寫入前排隊。
        val contender = backgroundScope.launch { fixture.availability.reconcile(fixture.stuck.id) }
        runCurrent()

        fixture.assertOtherTableProceeds()

        assertTrue(holder.isActive)
        assertTrue(contender.isActive)
        assertEquals(emptySet(), fixture.forcedAutoPlay(fixture.stuck))
        release.complete(Unit)
        fixture.cycle()
        fixture.appScope.cancel()
    }

    /** 倒數速率改變（暫停、恢復）的那個伺服器 tick 結束時就開始校正，呼叫同步的校正所有倒數；速率不變時不另外校正。 */
    @Test
    fun `a countdown pace change starts a correction at that tick end`() = runTest {
        val fixture = Fixture(this)
        val events = RecordingServerEvents()
        val server = WorldRuntimeTestSupport.server()
        var simulates = true
        val ticks = WorldSimulationTicks(simulatesThisTick = { simulates }, ranThisTick = { simulates }, timePace = { 1.0 }, frozen = { false }, sprinting = { false })
        ticks.registerEvents(events)
        fixture.registerEvents(events, ticks)
        val tick = {
            events.fire("tickStart", server)
            events.fire("tickEnd", server)
            runCurrent()
        }

        tick()
        assertEquals(0, fixture.synchronizer.correctAllCount)
        simulates = false
        tick()
        assertEquals(1, fixture.synchronizer.correctAllCount, "Pausing starts a correction at once")
        tick()
        assertEquals(1, fixture.synchronizer.correctAllCount)
        simulates = true
        tick()
        assertEquals(2, fixture.synchronizer.correctAllCount, "Resuming starts a correction at once")
        fixture.appScope.cancel()
    }

    /** A 桌卡在同步觀察者時，B 桌照常認領逾時與推進。 */
    @Test
    fun `a table stuck in observer synchronization does not hold up another table`() = runTest {
        val fixture = Fixture(this)
        fixture.insertGames()
        val release = CompletableDeferred<Unit>()
        fixture.synchronizer.onSynchronize = { venueId -> if (venueId == fixture.stuck.id) release.await() }

        fixture.assertOtherTableProceeds()

        release.complete(Unit)
        fixture.cycle()
        fixture.appScope.cancel()
    }

    /**
     * 兩張各有一位真人在等回應的牌桌與實際的服務。排程器在 session 開始之前建立，與世界啟動的順序相同。
     *
     * @property scope 測試作用域。
     */
    private class Fixture(private val scope: TestScope) {
        /** 所有工作共用的測試調度器。 */
        private val dispatcher = StandardTestDispatcher(scope.testScheduler)

        /** 權威狀態。 */
        val store = AuthoritativeStateStore()

        /** 權威對局倉庫。 */
        private val repository = GameRepositoryImpl(store) { }

        /** 可由測試推進的時間。 */
        private val clock = ManualClock()

        /** 記錄同步並可讓同步卡住的觀察者同步。 */
        val synchronizer = RecordingObserverVenueSynchronizer()

        /** 隨 session 重建的應用作用域。 */
        val appScope = ServerLifecycleAppCoroutineScope(dispatchers(dispatcher))

        /** 已推進的對局，依推進順序。每次推進都寫入一次權威狀態，讓推進的結果出現在對局上。 */
        val advanced = mutableListOf<Uuid>()

        /** 依呈現與真人在線狀態暫停或恢復計時的服務。 */
        val availability: GameDecisionAvailabilityService

        /** 卡住的牌桌。 */
        val stuck = reactionGame()

        /** 照常進行的牌桌。 */
        val other = reactionGame()

        /** 受測的排程器。 */
        private val scheduler: DecisionTimerScheduler

        init {
            val busyGate = FakeGamePresentationBusyGate()
            val timerManager = GameDecisionTimerManager(repository, GameDecisionAuthorityResolver(), PlayerDecisionTimerFactory(clock), clock)
            availability = GameDecisionAvailabilityService(busyGate, timerManager, synchronizer)
            val advanceManager = AutomatedAdvanceManager(
                scope = appScope,
                dispatcher = dispatcher,
                advanceOnce = { gameId, _ ->
                    // 推進一輪：以一筆權威寫入代替自動操作，讓這一局的狀態真的往前走。
                    repository.updateGame(gameId) { game -> game?.copy(offlinePauseElapsed = game.offlinePauseElapsed + 1.milliseconds) to Unit }
                    advanced += gameId
                    null
                },
                failureReporter = { _, error -> throw error },
            )
            scheduler = DecisionTimerScheduler(
                appScope = appScope,
                dispatchers = dispatchers(dispatcher),
                failurePolicy = ExtensionFailurePolicy.Default,
                availabilityService = availability,
                timeoutService = GameDecisionTimeoutService(timerManager, advanceManager, busyGate, gameplayAdmission = GameplayAdmission.ALWAYS),
                timerManager = timerManager,
                // 時限為 0：這裡的排程不中止對局。
                offlinePauseExpiryService = OfflinePauseExpiryService(
                    gameRepository = repository,
                    settings = MatchAbsenceSettings.DISABLED,
                    offlinePause = OfflineMatchPause(repository, PlayerPresence.ALWAYS_ONLINE, clock),
                    admission = GameplayAdmission.ALWAYS,
                    abortGame = AbortGameUseCase(
                        store = store,
                        presentation = FakeGamePresentationPublisher(),
                        winHandoff = WinPresentationHandoff(),
                        effects = GameAbortEffects.NONE,
                        moduleRegistry = MahjongModuleRegistryImpl(),
                        diagnostics = GameFailureDiagnosticsReporter.NONE,
                        failurePolicy = ExtensionFailurePolicy.Default,
                    ),
                ),
                store = store,
                advanceManager = advanceManager,
                synchronizer = synchronizer,
                busyGate = busyGate,
                gameplayAdmission = GameplayAdmission.ALWAYS,
            )
            appScope.startSession()
        }

        /**
         * 以伺服器 tick 事件與世界模擬的 tick 登記排程器。
         *
         * @param events 伺服器 tick 事件。
         * @param ticks 世界模擬的 tick。
         */
        fun registerEvents(events: ServerEvents, ticks: WorldSimulationTicks) = scheduler.registerEvents(events, ticks)

        /** 寫入兩張牌桌。 */
        suspend fun insertGames() {
            listOf(stuck, other).forEach { game -> repository.updateGame(game.id) { game to Unit } }
        }

        /**
         * 跑一個週期讓兩張桌建立計時，推進時間到逾時之後再跑兩個週期：B 認領逾時並推進，下一輪再推進一次。
         */
        fun assertOtherTableProceeds() {
            cycle()
            val before = advanced.count { it == other.id }
            clock.now = 25_000.milliseconds
            cycle()

            val playerId = other.tableState.players.single().id
            assertEquals(setOf(playerId), forcedAutoPlay(other), "The other table claims its timeout")
            assertEquals(before + 1, advanced.count { it == other.id }, "The claim requests an advance")
            cycle()
            assertEquals(before + 2, advanced.count { it == other.id }, "The next round requests an advance again")
            assertEquals((before + 2).milliseconds, game(other).offlinePauseElapsed, "Every advance of the other table is committed")
            assertTrue(stuck.id !in advanced)
        }

        /** 跑一個完整週期（一秒的 tick），每個 tick 讓啟動的工作跑到暫停點。 */
        fun cycle() {
            repeat(TICKS_PER_SECOND) {
                scheduler.tick()
                scope.runCurrent()
            }
        }

        /**
         * 對局目前被強制自動操作的玩家。
         *
         * @param game 對局。
         * @return 玩家識別碼。
         */
        fun forcedAutoPlay(game: Game): Set<Uuid> = game(game).forcedAutoPlayPlayerIds

        /**
         * 對局目前已發布的權威狀態。
         *
         * @param game 對局。
         * @return 已發布的對局。
         */
        fun game(game: Game): Game = store.published.value.snapshot.games.getValue(game.id)

        /** 建立一位玩家正在回應打牌的對局。 */
        private fun reactionGame(): Game {
            val playerId = Uuid.random()
            return Game(
                tableState = FakeTableStateFactory.create(
                    players = listOf(FakeMahjongPlayerFactory.create(id = playerId)),
                    pendingReaction = PendingReaction(discarderId = Uuid.random(), tileId = Uuid.random(), eligiblePlayerIds = setOf(playerId), ronPlayerIds = setOf(playerId), id = Uuid.random()),
                ),
                flowConfig = GameFlowConfig(),
            )
        }
    }

    /** 可手動調整的單調時間來源。 */
    private class ManualClock : MonotonicClock {
        /** 目前由測試指定的單調時間。 */
        var now: Duration = Duration.ZERO

        override fun now(): Duration = now
    }

    private companion object {
        /** 排程器每秒的 tick 數。 */
        const val TICKS_PER_SECOND = 20

        /**
         * 全部使用同一個測試調度器的調度器集合。
         *
         * @param dispatcher 測試調度器。
         * @return 調度器集合。
         */
        fun dispatchers(dispatcher: CoroutineDispatcher): CoroutineDispatchers = object : CoroutineDispatchers {
            override val default: CoroutineDispatcher = dispatcher
            override val io: CoroutineDispatcher = dispatcher
            override val main: CoroutineDispatcher = dispatcher
            override val aiDecision: CoroutineDispatcher = dispatcher
            override val aiDecisionParallelism = 1
        }
    }
}
