package com.doublemoon1119.mahjongcraft.flow.server.game.decision

import com.doublemoon1119.mahjongcraft.flow.common.game.model.Game
import com.doublemoon1119.mahjongcraft.flow.common.game.model.GameFlowConfig
import com.doublemoon1119.mahjongcraft.flow.common.game.service.GamePresentationBusyGate
import com.doublemoon1119.mahjongcraft.flow.common.game.service.PresentationReservation
import com.doublemoon1119.mahjongcraft.flow.common.time.MonotonicClock
import com.doublemoon1119.mahjongcraft.flow.server.game.presence.OfflineMatchPause
import com.doublemoon1119.mahjongcraft.flow.server.game.repository.FakeGameRepository
import com.doublemoon1119.mahjongcraft.flow.server.game.repository.MatchReplacedException
import com.doublemoon1119.mahjongcraft.flow.server.game.repository.VenueWorkSupersededException
import com.doublemoon1119.mahjongcraft.flow.server.game.repository.getGameVersioned
import com.doublemoon1119.mahjongcraft.flow.server.game.repository.withExpectedMatch
import com.doublemoon1119.mahjongcraft.flow.server.game.repository.withProgressionChain
import com.doublemoon1119.mahjongcraft.flow.server.state.AuthoritativeStateStore
import com.doublemoon1119.mahjongcraft.logic.base.Tile
import com.doublemoon1119.mahjongcraft.rules.testing.bundledCoreExtensionRegistries
import com.doublemoon1119.mahjongcraft.testing.flow.common.game.repository.componentValidatedGameRepository
import com.doublemoon1119.mahjongcraft.testing.flow.common.game.service.FakeGamePresentationBusyGate
import com.doublemoon1119.mahjongcraft.testing.flow.server.observer.RecordingObserverVenueSynchronizer
import com.doublemoon1119.mahjongcraft.testing.logic.base.FakeHandFactory
import com.doublemoon1119.mahjongcraft.testing.logic.table.FakeMahjongPlayerFactory
import com.doublemoon1119.mahjongcraft.testing.logic.table.FakeTableStateFactory
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.launch
import kotlinx.coroutines.test.runCurrent
import kotlinx.coroutines.test.runTest
import kotlinx.coroutines.withTimeout
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFailsWith
import kotlin.test.assertFalse
import kotlin.test.assertNotNull
import kotlin.test.assertNull
import kotlin.test.assertTrue
import kotlin.time.Duration
import kotlin.time.Duration.Companion.milliseconds
import kotlin.time.Duration.Companion.minutes
import kotlin.time.Duration.Companion.seconds
import kotlin.uuid.Uuid

/** [GameDecisionAvailabilityService] 的呈現忙碌暫停與恢復測試。 */
class GameDecisionAvailabilityServiceTest {
    /** 驗證 busy 時停止既有 prompt，閒置後才從原剩餘時間恢復。 */
    @Test
    fun `test busy presentation stops and later resumes the same decision time`() = runTest {
        val repository = FakeGameRepository()
        val clock = MutableAvailabilityClock()
        val playerId = Uuid.random()
        val game = Game(
            tableState = FakeTableStateFactory.create(
                players = listOf(
                    element = FakeMahjongPlayerFactory.create(
                        id = playerId,
                        hand = FakeHandFactory.create(lastDrawn = Tile.Honor.East),
                    ),
                ),
            ),
            flowConfig = GameFlowConfig(),
        )
        repository.setGame(game)
        val timerManager = GameDecisionTimerManager(
            gameRepository = repository,
            authorityResolver = GameDecisionAuthorityResolver(),
            timerFactory = PlayerDecisionTimerFactory(clock),
            clock = clock,
        )
        val synchronizer = RecordingObserverVenueSynchronizer()
        val busyGate = FakeGamePresentationBusyGate()
        val service = GameDecisionAvailabilityService(
            busyGate = busyGate,
            timerManager = timerManager,
            synchronizer = synchronizer,
        )
        assertTrue(service.reconcile(game.id))
        clock.now = 2_000.milliseconds
        busyGate.setBusy(game.id, true)

        assertFalse(service.reconcile(game.id))
        assertEquals(emptyMap(), timerManager.samples.value.timersOf(game.id))

        clock.now = 12_000.milliseconds
        busyGate.setBusy(game.id, false)
        assertTrue(service.reconcile(game.id))
        val active = assertNotNull(timerManager.samples.value.timersOf(game.id)[playerId])
        assertEquals(3_000.milliseconds, active.timer.statusAt(clock.now).baseRemaining)
        assertEquals(List(3) { RecordingObserverVenueSynchronizer.Synchronization(game.id, false) }, synchronizer.synchronizations)
    }

    /** 指定暫停時不論場地是否可用都停止計時並同步；之後校正時從原剩餘時間恢復。 */
    @Test
    fun `an explicit pause keeps the time left for the next reconcile`() = runTest {
        val repository = FakeGameRepository()
        val clock = MutableAvailabilityClock()
        val playerId = Uuid.random()
        val game = Game(
            tableState = FakeTableStateFactory.create(
                players = listOf(element = FakeMahjongPlayerFactory.create(id = playerId, hand = FakeHandFactory.create(lastDrawn = Tile.Honor.East))),
            ),
            flowConfig = GameFlowConfig(),
        )
        repository.setGame(game)
        val timerManager = GameDecisionTimerManager(repository, GameDecisionAuthorityResolver(), PlayerDecisionTimerFactory(clock), clock)
        val synchronizer = RecordingObserverVenueSynchronizer()
        val service = GameDecisionAvailabilityService(busyGate = FakeGamePresentationBusyGate(), timerManager = timerManager, synchronizer = synchronizer)
        assertTrue(service.reconcile(game.id))
        clock.now = 2_000.milliseconds

        service.pause(game.id)

        assertEquals(emptyMap(), timerManager.samples.value.timersOf(game.id))
        assertEquals(List(2) { RecordingObserverVenueSynchronizer.Synchronization(game.id, false) }, synchronizer.synchronizations)
        clock.now = 12_000.milliseconds
        assertTrue(service.reconcile(game.id))
        assertEquals(3_000.milliseconds, assertNotNull(timerManager.samples.value.timersOf(game.id)[playerId]).timer.statusAt(clock.now).baseRemaining)
    }

    /** 排隊等待寫入期間才開始的呈現在交易內被看到：計時器暫停，場地回報不可用。 */
    @Test
    fun `a presentation seen inside the reconcile write pauses and reports the venue busy`() = runTest {
        val repository = FakeGameRepository()
        val clock = MutableAvailabilityClock()
        val playerId = Uuid.random()
        val game = Game(
            tableState = FakeTableStateFactory.create(
                players = listOf(element = FakeMahjongPlayerFactory.create(id = playerId, hand = FakeHandFactory.create(lastDrawn = Tile.Honor.East))),
            ),
            flowConfig = GameFlowConfig(),
        )
        repository.setGame(game)
        val timerManager = GameDecisionTimerManager(repository, GameDecisionAuthorityResolver(), PlayerDecisionTimerFactory(clock), clock)
        var startedInside = false
        val busyGate = object : GamePresentationBusyGate {
            override fun isBusy(gameId: Uuid): Boolean = false

            override fun isBusyFor(gameId: Uuid, matchId: Uuid, excluding: PresentationReservation?): Boolean = startedInside
        }
        val service = GameDecisionAvailabilityService(busyGate = busyGate, timerManager = timerManager, synchronizer = RecordingObserverVenueSynchronizer())
        assertTrue(service.reconcile(game.id))
        clock.now = 1_000.milliseconds
        startedInside = true

        assertFalse(service.reconcile(game.id))
        assertEquals(emptyMap(), timerManager.samples.value.timersOf(game.id))
        assertEquals(4_000.milliseconds, repository.getGame(game.id)!!.interruptedBaseByPlayerId.getValue(playerId).base)
    }

    /** 計時停住的場地照常可用，但計時器暫停、寫回剩餘時間；停住期間時間過了多久都不逾時，解除後從同一筆剩餘時間繼續。 */
    @Test
    fun `test a timer hold pauses the decision time without changing availability`() = runTest {
        val repository = FakeGameRepository()
        val clock = MutableAvailabilityClock()
        val playerId = Uuid.random()
        val game = Game(
            tableState = FakeTableStateFactory.create(
                players = listOf(
                    element = FakeMahjongPlayerFactory.create(
                        id = playerId,
                        hand = FakeHandFactory.create(lastDrawn = Tile.Honor.East),
                    ),
                ),
            ),
            flowConfig = GameFlowConfig(),
        )
        repository.setGame(game)
        val timerManager = GameDecisionTimerManager(
            gameRepository = repository,
            authorityResolver = GameDecisionAuthorityResolver(),
            timerFactory = PlayerDecisionTimerFactory(clock),
            clock = clock,
        )
        var held = false
        val service = GameDecisionAvailabilityService(
            busyGate = FakeGamePresentationBusyGate(),
            timerManager = timerManager,
            synchronizer = RecordingObserverVenueSynchronizer(),
            timerHold = { venueId -> held && venueId == game.id },
        )
        assertTrue(service.reconcile(game.id))
        clock.now = 2_000.milliseconds
        held = true

        assertTrue(service.reconcile(game.id), "A held venue stays available")
        assertEquals(emptyMap(), timerManager.samples.value.timersOf(game.id))
        clock.now = 10.minutes
        assertTrue(service.reconcile(game.id))
        assertEquals(emptyMap(), timerManager.samples.value.timersOf(game.id), "No timer starts while held")
        assertEquals(0, timerManager.claimTimedOutDecisions(game.id) { _, _ -> }.size)

        held = false
        assertTrue(service.reconcile(game.id))
        val active = assertNotNull(timerManager.samples.value.timersOf(game.id)[playerId])
        assertEquals(3_000.milliseconds, active.timer.statusAt(clock.now).baseRemaining)
        assertEquals(emptySet(), repository.getGame(game.id)?.forcedAutoPlayPlayerIds)
    }

    /** 同步在放開場地寫入之後才執行：一次同步卡住時，同一個場地之後的交接照常完成，最後仍同步一次最新的狀態。 */
    @Test
    @OptIn(ExperimentalCoroutinesApi::class)
    fun `a stuck synchronization does not hold the venue write`() = runTest {
        val repository = FakeGameRepository()
        val clock = MutableAvailabilityClock()
        val synchronizer = RecordingObserverVenueSynchronizer()
        val service = GameDecisionAvailabilityService(
            busyGate = FakeGamePresentationBusyGate(),
            timerManager = GameDecisionTimerManager(repository, GameDecisionAuthorityResolver(), PlayerDecisionTimerFactory(clock), clock),
            synchronizer = synchronizer,
        )
        val venueId = Uuid.random()
        val release = CompletableDeferred<Unit>()
        synchronizer.onSynchronize = {
            synchronizer.onSynchronize = null
            release.await()
        }
        val stuck = launch { service.reconcile(venueId) }
        runCurrent()

        assertTrue(withTimeout(1.seconds) { service.reconcile(venueId) })

        release.complete(Unit)
        stuck.join()
        assertEquals(2, synchronizer.synchronizations.size)
    }

    /** 驗證所有真人離線時停止計時並累計暫停時間，有人回來後從原剩餘時間繼續，並回報目前是否暫停。 */
    @Test
    fun `test offline players pause the decision and accumulate the pause time`() = runTest {
        val repository = FakeGameRepository()
        val clock = MutableAvailabilityClock()
        val playerId = Uuid.random()
        val game = Game(
            tableState = FakeTableStateFactory.create(
                players = listOf(
                    element = FakeMahjongPlayerFactory.create(
                        id = playerId,
                        hand = FakeHandFactory.create(lastDrawn = Tile.Honor.East),
                    ),
                ),
            ),
            flowConfig = GameFlowConfig(),
        )
        repository.setGame(game)
        val timerManager = GameDecisionTimerManager(
            gameRepository = repository,
            authorityResolver = GameDecisionAuthorityResolver(),
            timerFactory = PlayerDecisionTimerFactory(clock),
            clock = clock,
        )
        var isOnline = true
        val pause = OfflineMatchPause(repository, { isOnline }, clock)
        val service = GameDecisionAvailabilityService(
            busyGate = FakeGamePresentationBusyGate(),
            timerManager = timerManager,
            synchronizer = RecordingObserverVenueSynchronizer(),
            offlinePause = pause,
        )
        assertTrue(service.reconcile(game.id))
        clock.now = 2_000.milliseconds
        isOnline = false

        assertFalse(service.reconcile(game.id))
        assertEquals(emptyMap(), timerManager.samples.value.timersOf(game.id))
        assertTrue(pause.isPaused(game.id))
        clock.now = 7_000.milliseconds
        assertFalse(service.reconcile(game.id))
        clock.now = 10_000.milliseconds
        assertFalse(service.reconcile(game.id))
        assertEquals(8_000.milliseconds, repository.getGame(game.id)?.offlinePauseElapsed)

        clock.now = 15_000.milliseconds
        isOnline = true
        assertTrue(service.reconcile(game.id))
        val active = assertNotNull(timerManager.samples.value.timersOf(game.id)[playerId])
        assertEquals(3_000.milliseconds, active.timer.statusAt(clock.now).baseRemaining)
        // 重新上線時，最後一段（10 秒到 15 秒）也算進暫停時間。
        assertEquals(13_000.milliseconds, repository.getGame(game.id)?.offlinePauseElapsed)
        assertFalse(pause.isPaused(game.id))

        clock.now = 20_000.milliseconds
        isOnline = false
        assertFalse(service.reconcile(game.id))
        assertEquals(13_000.milliseconds, repository.getGame(game.id)?.offlinePauseElapsed)
    }

    /** 驗證只有 AI 的對局不因沒有真人在線而暫停。 */
    @Test
    fun `test offline pause never applies to a match without human players`() = runTest {
        val repository = FakeGameRepository()
        val ai = FakeMahjongPlayerFactory.create()
        val game = Game(
            tableState = FakeTableStateFactory.create(players = listOf(ai)),
            flowConfig = GameFlowConfig(),
            aiPlayerStrategyKeys = mapOf(ai.id to "test:ai"),
        )
        repository.setGame(game)
        val pause = OfflineMatchPause(repository, { false }, MutableAvailabilityClock())

        assertFalse(pause.update(game.id))
        assertFalse(pause.isPaused(game.id))
    }

    /** 驗證清除後不再回報暫停，第一次判斷只重新記下時刻，不把清除前後的間隔算進暫停時間。 */
    @Test
    fun `test offline pause restarts measuring after clear`() = runTest {
        val repository = FakeGameRepository()
        val clock = MutableAvailabilityClock()
        val game = Game(
            tableState = FakeTableStateFactory.create(players = listOf(FakeMahjongPlayerFactory.create())),
            flowConfig = GameFlowConfig(),
        )
        repository.setGame(game)
        val pause = OfflineMatchPause(repository, { false }, clock)

        assertTrue(pause.update(game.id))
        pause.clear()
        assertFalse(pause.isPaused(game.id))
        clock.now = 30_000.milliseconds
        assertTrue(pause.update(game.id))
        assertEquals(Duration.ZERO, repository.getGame(game.id)?.offlinePauseElapsed)

        clock.now = 31_000.milliseconds
        assertTrue(pause.update(game.id))
        assertEquals(1_000.milliseconds, repository.getGame(game.id)?.offlinePauseElapsed)
    }

    /** 驗證同一張桌子的下一場不沿用上一場暫停中留下的時刻。 */
    @Test
    fun `test offline pause of a previous match does not count toward the next match`() = runTest {
        val repository = FakeGameRepository()
        val clock = MutableAvailabilityClock()
        val first = Game(
            tableState = FakeTableStateFactory.create(players = listOf(FakeMahjongPlayerFactory.create())),
            flowConfig = GameFlowConfig(),
        )
        repository.setGame(first)
        val pause = OfflineMatchPause(repository, { false }, clock)
        assertTrue(pause.update(first.id))

        val next = first.copy(matchId = Uuid.random(), offlinePauseElapsed = Duration.ZERO)
        repository.setGame(next)
        clock.now = 600_000.milliseconds
        assertTrue(pause.update(next.id))
        assertEquals(Duration.ZERO, repository.getGame(next.id)?.offlinePauseElapsed)

        clock.now = 601_000.milliseconds
        assertTrue(pause.update(next.id))
        assertEquals(1_000.milliseconds, repository.getGame(next.id)?.offlinePauseElapsed)
    }

    /** 驗證已被取代那一場的校正在呈現忙碌而只暫停時，不同步場地，也不停止新一場正在計時的決策。 */
    @Test
    fun `test a paused reconcile for a replaced match does not stop the timers of the next match`() = runTest {
        val repository = FakeGameRepository()
        val clock = MutableAvailabilityClock()
        val playerId = Uuid.random()
        val replaced = Game(
            tableState = FakeTableStateFactory.create(players = listOf(FakeMahjongPlayerFactory.create(id = playerId, hand = FakeHandFactory.create(lastDrawn = Tile.Honor.East)))),
            flowConfig = GameFlowConfig(),
        )
        val next = replaced.copy(matchId = Uuid.random())
        repository.setGame(next)
        val timerManager = GameDecisionTimerManager(
            gameRepository = repository,
            authorityResolver = GameDecisionAuthorityResolver(),
            timerFactory = PlayerDecisionTimerFactory(clock),
            clock = clock,
        )
        val synchronizer = RecordingObserverVenueSynchronizer()
        val busyGate = FakeGamePresentationBusyGate()
        val service = GameDecisionAvailabilityService(busyGate = busyGate, timerManager = timerManager, synchronizer = synchronizer)
        assertTrue(service.reconcile(next.id))
        val shown = timerManager.samples.value
        assertNotNull(shown.timersOf(next.id)[playerId])
        busyGate.setBusy(next.id, true)
        synchronizer.synchronizations.clear()

        assertFailsWith<MatchReplacedException> { withExpectedMatch(replaced.id, replaced.matchId, repository.getGameVersioned(replaced.id).version.loadGeneration) { service.reconcile(replaced.id) } }

        assertEquals(shown, timerManager.samples.value)
        assertEquals(emptyList(), synchronizer.synchronizations)
    }

    /** 驗證替已被取代的那一場判斷時，不移動新一場已在計算的暫停時刻。 */
    @Test
    fun `test offline pause for a replaced match keeps the running pause of the next match`() = runTest {
        val repository = FakeGameRepository()
        val clock = MutableAvailabilityClock()
        val first = Game(
            tableState = FakeTableStateFactory.create(players = listOf(FakeMahjongPlayerFactory.create())),
            flowConfig = GameFlowConfig(),
        )
        val next = first.copy(matchId = Uuid.random())
        repository.setGame(next)
        val pause = OfflineMatchPause(repository, { false }, clock)
        assertTrue(pause.update(next.id))

        clock.now = 10_000.milliseconds
        assertFailsWith<MatchReplacedException> { withExpectedMatch(first.id, first.matchId, repository.getGameVersioned(first.id).version.loadGeneration) { pause.update(first.id) } }

        clock.now = 11_000.milliseconds
        assertTrue(pause.update(next.id))
        assertEquals(11_000.milliseconds, repository.getGame(next.id)?.offlinePauseElapsed)
    }

    /** 驗證替已被取代的那一場判斷時，不替新一場開始暫停。 */
    @Test
    fun `test offline pause for a replaced match does not start a pause of the next match`() = runTest {
        val repository = FakeGameRepository()
        val clock = MutableAvailabilityClock()
        val first = Game(
            tableState = FakeTableStateFactory.create(players = listOf(FakeMahjongPlayerFactory.create())),
            flowConfig = GameFlowConfig(),
        )
        repository.setGame(first.copy(matchId = Uuid.random()))
        val pause = OfflineMatchPause(repository, { false }, clock)

        assertFailsWith<MatchReplacedException> { withExpectedMatch(first.id, first.matchId, repository.getGameVersioned(first.id).version.loadGeneration) { pause.update(first.id) } }
        assertFalse(pause.isPaused(first.id))
    }

    /**
     * 驗證暫停持續與重新上線兩種累加，在寫入被採用之後才取消或通知失敗時，暫停時刻照樣前進：重試只補之後的區間，不重複累加。
     */
    @Test
    fun `test an adopted pause write moves the mark even when the caller fails afterwards`() = runTest {
        val failures = listOf(CancellationException("cancelled after adoption"), IllegalStateException("notification failed"))
        for (reconnect in listOf(false, true)) {
            for (failure in failures) {
                val case = "reconnect=$reconnect, failure=${failure::class.simpleName}"
                val scenario = PauseScenario().start()
                scenario.repository.afterUpdateGame = {
                    scenario.repository.afterUpdateGame = null
                    throw failure
                }
                scenario.clock.now = 5_000.milliseconds
                scenario.online = reconnect
                assertFailsWith<Throwable>(case) { scenario.pause.update(scenario.game.id) }
                assertEquals(5_000.milliseconds, scenario.elapsed(), case)

                scenario.online = false
                scenario.clock.now = 7_000.milliseconds
                scenario.pause.update(scenario.game.id)
                // 重新上線那一支已結束暫停，再次離線只重新記下時刻；暫停持續那一支只補 5 秒到 7 秒。
                assertEquals(if (reconnect) 5_000.milliseconds else 7_000.milliseconds, scenario.elapsed(), case)
            }
        }
    }

    /** 驗證暫停持續與重新上線兩種累加，在寫入被採用之前取消時暫停時刻不動：重試補齊原本的整段區間。 */
    @Test
    fun `test a pause write cancelled before adoption keeps the mark`() = runTest {
        for (reconnect in listOf(false, true)) {
            val scenario = PauseScenario().start()
            scenario.repository.beforeWrite = {
                scenario.repository.beforeWrite = null
                throw CancellationException("cancelled before adoption")
            }
            scenario.clock.now = 5_000.milliseconds
            scenario.online = reconnect
            assertFailsWith<CancellationException>("reconnect=$reconnect") { scenario.pause.update(scenario.game.id) }
            assertEquals(Duration.ZERO, scenario.elapsed(), "reconnect=$reconnect")
            assertTrue(scenario.pause.isPaused(scenario.game.id), "reconnect=$reconnect")

            scenario.clock.now = 7_000.milliseconds
            scenario.pause.update(scenario.game.id)
            assertEquals(7_000.milliseconds, scenario.elapsed(), "reconnect=$reconnect")
        }
    }

    /** 第一次進入離線暫停時，計時的寫回在採用前失敗：不記下暫停，計時照舊；下一次校正暫停計時並記下暫停。 */
    @Test
    fun `a failed timer write back records no offline pause`() = runTest {
        val repository = FakeGameRepository()
        val clock = MutableAvailabilityClock()
        val playerId = Uuid.random()
        val game = Game(
            tableState = FakeTableStateFactory.create(
                players = listOf(element = FakeMahjongPlayerFactory.create(id = playerId, hand = FakeHandFactory.create(lastDrawn = Tile.Honor.East))),
            ),
            flowConfig = GameFlowConfig(),
        )
        repository.setGame(game)
        val timerManager = GameDecisionTimerManager(repository, GameDecisionAuthorityResolver(), PlayerDecisionTimerFactory(clock), clock)
        var isOnline = true
        val pause = OfflineMatchPause(repository, { isOnline }, clock)
        val service = GameDecisionAvailabilityService(
            busyGate = FakeGamePresentationBusyGate(),
            timerManager = timerManager,
            synchronizer = RecordingObserverVenueSynchronizer(),
            offlinePause = pause,
        )
        assertTrue(service.reconcile(game.id))
        isOnline = false
        repository.beforeWrite = {
            repository.beforeWrite = null
            throw IllegalStateException("write back failed")
        }

        assertFailsWith<IllegalStateException> { service.reconcile(game.id) }
        assertFalse(pause.isPaused(game.id))
        assertNotNull(timerManager.samples.value.timersOf(game.id)[playerId])

        assertFalse(service.reconcile(game.id))
        assertTrue(pause.isPaused(game.id))
        assertEquals(emptyMap(), timerManager.samples.value.timersOf(game.id))
    }

    /** 暫停紀錄由沒有暫停計時的入口記下時，之後的校正仍暫停計時並寫回，暫停期間沒有仍在走的計時。 */
    @Test
    fun `a pause marked without settling timers still pauses them on the next reconcile`() = runTest {
        val repository = FakeGameRepository()
        val clock = MutableAvailabilityClock()
        val playerId = Uuid.random()
        val game = Game(
            tableState = FakeTableStateFactory.create(
                players = listOf(element = FakeMahjongPlayerFactory.create(id = playerId, hand = FakeHandFactory.create(lastDrawn = Tile.Honor.East))),
            ),
            flowConfig = GameFlowConfig(),
        )
        repository.setGame(game)
        val timerManager = GameDecisionTimerManager(repository, GameDecisionAuthorityResolver(), PlayerDecisionTimerFactory(clock), clock)
        var isOnline = true
        val pause = OfflineMatchPause(repository, { isOnline }, clock)
        val service = GameDecisionAvailabilityService(
            busyGate = FakeGamePresentationBusyGate(),
            timerManager = timerManager,
            synchronizer = RecordingObserverVenueSynchronizer(),
            offlinePause = pause,
        )
        assertTrue(service.reconcile(game.id))
        isOnline = false
        assertTrue(pause.update(game.id))
        assertNotNull(timerManager.samples.value.timersOf(game.id)[playerId])

        assertFalse(service.reconcile(game.id))

        assertEquals(emptyMap(), timerManager.samples.value.timersOf(game.id))
    }

    /** 權威寫入讓暫停中的那一場離開場地時，暫停紀錄隨即移除；之後回到場地的同一場從下一次判斷重新開始計算。 */
    @Test
    fun `test a departing match retires its pause mark`() = runTest {
        val scenario = PauseScenario().start()
        scenario.repository.updateGame(scenario.game.id) { _ -> null to Unit }

        assertFalse(scenario.pause.isPaused(scenario.game.id))
        assertFalse(scenario.pause.isPaused(scenario.game))

        scenario.repository.setGame(scenario.game)
        scenario.clock.now = 5_000.milliseconds
        assertTrue(scenario.pause.update(scenario.game.id))
        assertEquals(Duration.ZERO, scenario.elapsed(), "The departed interval is not counted")
        scenario.clock.now = 7_000.milliseconds
        assertTrue(scenario.pause.update(scenario.game.id))
        assertEquals(2_000.milliseconds, scenario.elapsed())
    }

    /**
     * 在推進鏈內累加時，交易前有推進鏈之外的寫入：寫入被拒、例外往外丟，暫停時刻維持原樣；之後在鏈外重試補齊整段時間。
     * 暫停持續與重新上線兩支都一樣。
     */
    @Test
    fun `test a pause write rejected by the progression chain keeps the mark`() = runTest {
        for (reconnect in listOf(false, true)) {
            val label = "reconnect=$reconnect"
            val scenario = PauseScenario().start()
            withProgressionChain(scenario.repository.getGameVersioned(scenario.game.id), scenario.game.matchId) {
                scenario.repository.beforeWrite = {
                    scenario.repository.beforeWrite = null
                    val current = assertNotNull(scenario.repository.peekGame(scenario.game.id))
                    scenario.repository.setGame(current.copy(automaticControlRevision = current.automaticControlRevision + 1))
                }
                scenario.clock.now = 5_000.milliseconds
                scenario.online = reconnect
                assertFailsWith<VenueWorkSupersededException>(label) { scenario.pause.update(scenario.game.id) }
                assertNull(scenario.repository.beforeWrite, label)
            }
            assertEquals(Duration.ZERO, scenario.elapsed(), label)

            scenario.online = false
            scenario.clock.now = 7_000.milliseconds
            assertTrue(scenario.pause.update(scenario.game.id), label)
            assertEquals(7_000.milliseconds, scenario.elapsed(), label)
        }
    }

    /** 合法的鎖順序（可用性場地鎖、離線暫停鎖或計時鎖、場地寫入）經過真實倉庫寫入，並帶著證明。 */
    @Test
    fun `the legal lock order writes through a proof-checking store`() = runTest {
        val store = AuthoritativeStateStore(enforcesVenueWriteProofs = true)
        val repository = componentValidatedGameRepository(store, bundledCoreExtensionRegistries().componentRegistry)
        val clock = MutableAvailabilityClock()
        val playerId = Uuid.random()
        val game = Game(
            tableState = FakeTableStateFactory.create(
                players = listOf(element = FakeMahjongPlayerFactory.create(id = playerId, hand = FakeHandFactory.create(lastDrawn = Tile.Honor.East))),
            ),
            flowConfig = GameFlowConfig(),
        )
        repository.updateGame(game.id) { game to Unit }
        var isOnline = false
        val timerManager = GameDecisionTimerManager(repository, GameDecisionAuthorityResolver(), PlayerDecisionTimerFactory(clock), clock)
        val service = GameDecisionAvailabilityService(
            busyGate = FakeGamePresentationBusyGate(),
            timerManager = timerManager,
            synchronizer = RecordingObserverVenueSynchronizer(),
            offlinePause = OfflineMatchPause(repository, { isOnline }, clock),
        )

        assertFalse(service.reconcile(game.id))
        clock.now = 2_000.milliseconds
        assertFalse(service.reconcile(game.id))
        assertEquals(2_000.milliseconds, store.getGame(game.id)?.offlinePauseElapsed)

        isOnline = true
        assertTrue(service.reconcile(game.id))

        assertNotNull(timerManager.samples.value.timersOf(game.id)[playerId])
    }

    /** 一個場地的離線暫停累加卡住時，另一個場地照常判斷與累加。 */
    @Test
    @OptIn(ExperimentalCoroutinesApi::class)
    fun `a stuck offline pause does not hold up another venue`() = runTest {
        val repository = FakeGameRepository()
        val clock = MutableAvailabilityClock()
        val pause = OfflineMatchPause(repository, { false }, clock)
        val games = List(2) { Game(tableState = FakeTableStateFactory.create(players = listOf(FakeMahjongPlayerFactory.create())), flowConfig = GameFlowConfig()) }
        games.forEach { game ->
            repository.setGame(game)
            check(pause.update(game.id))
        }
        clock.now = 1.seconds
        val gate = CompletableDeferred<Unit>()
        repository.beforeWrite = {
            repository.beforeWrite = null
            gate.await()
        }
        val stuck = launch { pause.update(games[0].id) }
        runCurrent()

        assertTrue(withTimeout(1.seconds) { pause.update(games[1].id) })

        assertEquals(1.seconds, repository.peekGame(games[1].id)?.offlinePauseElapsed)
        assertTrue(stuck.isActive)
        gate.complete(Unit)
        stuck.join()
    }

    /** 持有場地寫入的協程（包括它的子協程）不能再取得可用性場地鎖、計時鎖或離線暫停鎖，立即失敗而不是等待。 */
    @Test
    fun `outer locks are refused while a venue write is held`() = runTest {
        val repository = FakeGameRepository()
        val clock = MutableAvailabilityClock()
        val game = Game(tableState = FakeTableStateFactory.create(), flowConfig = GameFlowConfig())
        repository.setGame(game)
        val timerManager = GameDecisionTimerManager(repository, GameDecisionAuthorityResolver(), PlayerDecisionTimerFactory(clock), clock)
        val pause = OfflineMatchPause(repository, { false }, clock)
        val service = GameDecisionAvailabilityService(
            busyGate = FakeGamePresentationBusyGate(),
            timerManager = timerManager,
            synchronizer = RecordingObserverVenueSynchronizer(),
            offlinePause = pause,
        )

        AuthoritativeStateStore().venueWrites.write(game.id) {
            assertFailsWith<IllegalStateException> { service.reconcile(game.id) }
            assertFailsWith<IllegalStateException> { timerManager.reconcile(game.id) }
            assertFailsWith<IllegalStateException> { pause.update(game.id) }
            coroutineScope { launch { assertFailsWith<IllegalStateException> { timerManager.reconcile(game.id) } } }
        }

        service.reconcile(game.id)
        pause.update(game.id)
    }

    /**
     * 一位真人離線、已在 0 毫秒開始暫停的對局。
     *
     * @property repository 對局倉庫。
     * @property clock 時間來源。
     * @property game 暫停中的對局。
     * @property online 真人是否在線。
     * @property pause 受測的暫停判斷。
     */
    private class PauseScenario {
        val repository = FakeGameRepository()
        val clock = MutableAvailabilityClock()
        val game = Game(
            tableState = FakeTableStateFactory.create(players = listOf(FakeMahjongPlayerFactory.create())),
            flowConfig = GameFlowConfig(),
        )
        var online = false
        val pause = OfflineMatchPause(repository, { online }, clock)

        /**
         * 寫入對局並第一次判斷，在 0 毫秒記下暫停時刻。
         *
         * @return 這個情境。
         */
        suspend fun start(): PauseScenario {
            repository.setGame(game)
            check(pause.update(game.id))
            return this
        }

        /**
         * 目前累計的暫停時間。
         *
         * @return 對局的暫停時間。
         */
        fun elapsed(): Duration? = repository.peekGame(game.id)?.offlinePauseElapsed
    }
}

/** 可由 availability 測試直接推進的單調時間來源。 */
private class MutableAvailabilityClock : MonotonicClock {
    /** 目前回傳的單調時間毫秒數。 */
    var now: Duration = Duration.ZERO

    /** 回傳目前測試指定的單調時間。 */
    override fun now(): Duration = now
}
