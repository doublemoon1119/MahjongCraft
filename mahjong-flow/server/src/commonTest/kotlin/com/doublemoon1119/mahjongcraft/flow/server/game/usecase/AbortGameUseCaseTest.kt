package com.doublemoon1119.mahjongcraft.flow.server.game.usecase

import com.doublemoon1119.mahjongcraft.flow.api.event.MatchEndedEvent
import com.doublemoon1119.mahjongcraft.flow.api.event.RoundSettledEvent
import com.doublemoon1119.mahjongcraft.flow.common.error.internal.ExtensionFailurePolicy
import com.doublemoon1119.mahjongcraft.flow.common.game.event.internal.GameEventProjector
import com.doublemoon1119.mahjongcraft.flow.common.game.history.HistoryEventDraft
import com.doublemoon1119.mahjongcraft.flow.common.game.history.HistoryFact
import com.doublemoon1119.mahjongcraft.flow.common.game.history.internal.CommittedGameFacts
import com.doublemoon1119.mahjongcraft.flow.common.game.model.Game
import com.doublemoon1119.mahjongcraft.flow.common.game.model.GameFlowConfig
import com.doublemoon1119.mahjongcraft.flow.common.game.model.internal.GameAbortReasonIds
import com.doublemoon1119.mahjongcraft.flow.common.game.repository.GameSnapshotRepository
import com.doublemoon1119.mahjongcraft.flow.common.room.model.internal.JoinReason
import com.doublemoon1119.mahjongcraft.flow.server.game.policy.GameVisibilityPolicyImpl
import com.doublemoon1119.mahjongcraft.flow.server.game.repository.ExpectedGameResult
import com.doublemoon1119.mahjongcraft.flow.server.game.repository.GameReading
import com.doublemoon1119.mahjongcraft.flow.server.game.repository.GameRepository
import com.doublemoon1119.mahjongcraft.flow.server.game.repository.VersionedGameReader
import com.doublemoon1119.mahjongcraft.flow.server.game.repository.getGameVersioned
import com.doublemoon1119.mahjongcraft.flow.server.game.repository.withExpectedDecision
import com.doublemoon1119.mahjongcraft.flow.server.game.repository.withProgressionChain
import com.doublemoon1119.mahjongcraft.flow.server.game.service.AbortNotAdoptedReason
import com.doublemoon1119.mahjongcraft.flow.server.game.service.DecisionTimerSynchronizationService
import com.doublemoon1119.mahjongcraft.flow.server.game.service.GameAbortEffects
import com.doublemoon1119.mahjongcraft.flow.server.game.service.GameDecisionAuthorityResolver
import com.doublemoon1119.mahjongcraft.flow.server.game.service.GameDecisionAvailabilityService
import com.doublemoon1119.mahjongcraft.flow.server.game.service.GameDecisionTimerManager
import com.doublemoon1119.mahjongcraft.flow.server.game.service.MatchAbsenceSettings
import com.doublemoon1119.mahjongcraft.flow.server.game.service.OfflinePauseExpiryService
import com.doublemoon1119.mahjongcraft.flow.server.game.service.PlayerDecisionTimerFactory
import com.doublemoon1119.mahjongcraft.flow.server.game.service.WinPresentationHandoff
import com.doublemoon1119.mahjongcraft.flow.server.state.AuthoritativeStateStore
import com.doublemoon1119.mahjongcraft.flow.server.state.AuthoritativeStateUpdate
import com.doublemoon1119.mahjongcraft.flow.server.state.CommittedFactsListener
import com.doublemoon1119.mahjongcraft.flow.server.state.VenueCommitReceipt
import com.doublemoon1119.mahjongcraft.flow.server.state.VersionedGame
import com.doublemoon1119.mahjongcraft.flow.server.time.MonotonicClockImpl
import com.doublemoon1119.mahjongcraft.logic.module.internal.MahjongModuleRegistryImpl
import com.doublemoon1119.mahjongcraft.logic.rules.riichi.RiichiRuleConfig
import com.doublemoon1119.mahjongcraft.testing.flow.bundled.bundledCoreExtensionRegistries
import com.doublemoon1119.mahjongcraft.testing.flow.bundled.registerBundledRuleModules
import com.doublemoon1119.mahjongcraft.testing.flow.common.game.repository.FakeGameSnapshotRepository
import com.doublemoon1119.mahjongcraft.testing.flow.common.game.repository.componentValidatedGameRepository
import com.doublemoon1119.mahjongcraft.testing.flow.common.game.service.FakeDecisionTimerUpdatePublisher
import com.doublemoon1119.mahjongcraft.testing.flow.common.game.service.FakeGamePresentationBusyGate
import com.doublemoon1119.mahjongcraft.testing.flow.common.game.service.FakeGamePresentationPublisher
import com.doublemoon1119.mahjongcraft.testing.flow.common.room.repository.FakeRoomSnapshotRepository
import com.doublemoon1119.mahjongcraft.testing.flow.common.room.service.FakeRoomEventPublisher
import com.doublemoon1119.mahjongcraft.testing.flow.server.game.service.RecordingGameFailureDiagnosticsReporter
import com.doublemoon1119.mahjongcraft.testing.logic.table.FakeTableStateFactory
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.CoroutineStart
import kotlinx.coroutines.Deferred
import kotlinx.coroutines.Job
import kotlinx.coroutines.async
import kotlinx.coroutines.cancel
import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.launch
import kotlinx.coroutines.test.runTest
import kotlinx.coroutines.yield
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFailsWith
import kotlin.test.assertFalse
import kotlin.test.assertIs
import kotlin.test.assertNotNull
import kotlin.test.assertNull
import kotlin.test.assertSame
import kotlin.test.assertTrue
import kotlin.time.Duration
import kotlin.time.Duration.Companion.minutes
import kotlin.uuid.Uuid

/** 驗證對局中止的原子移除、回房通知、歷史事實與過期保護。 */
class AbortGameUseCaseTest {
    /** 中止未完成對局後，保留房間資料並只寫入一筆提前終止事實。 */
    @Test
    fun `abort atomically restores room and records one aborted fact`() = runTest {
        val fixtures = Fixtures(historyRecordingEnabled = true)
        val game = fixtures.openGame()
        fixtures.seedSnapshots(game)

        assertTrue(fixtures.useCase.abort(game, "test:broken", "test diagnostic"))

        val room = fixtures.store.getRoom(game.id)
        assertNotNull(room)
        assertNull(fixtures.store.getGame(game.id))
        assertEquals(game.roomPlayerIds, room.playerIds)
        assertEquals(game.aiPlayerStrategyKeys, room.aiPlayerStrategyKeys)
        assertEquals(game.flowConfig, room.gameConfig.flowConfig)
        assertEquals(game.tableState.config, room.gameConfig.ruleConfig)
        assertEquals(JoinReason.MatchAborted, fixtures.roomEvents.getJoinReason(game.id, game.roomPlayerIds.first(), game.roomPlayerIds.first()))
        assertSame(room, fixtures.presentation.getRoomClears(game.id).single())
        assertEquals(1, fixtures.abortedFacts(game).size)
        val events = GameEventProjector(fixtures.moduleRegistry).project(fixtures.abortedFacts(game).single())
        assertEquals(1, events.count { it is MatchEndedEvent })
        assertEquals(
            expected = game.tableState.players.associate { it.id to it.score },
            actual = fixtures.abortedFacts(game).single().previousGame?.tableState?.players?.associate { it.id to it.score },
        )
        assertTrue(events.none { it is RoundSettledEvent })
    }

    /** 中止的提交通知丟出嚴重錯誤時，本場仍移除舊快照、清除牌張並通知回房，錯誤在收尾後才往外丟。 */
    @Test
    fun `a fatal commit notification is rethrown after the abort finishes`() = runTest {
        val fixtures = Fixtures()
        val game = fixtures.openGame()
        fixtures.seedSnapshots(game)
        fixtures.store.setCommittedFactsListener(
            listener = object : CommittedFactsListener {
                override fun onCommitted(sequence: Long, facts: CommittedGameFacts) = throw AbortFatalError()

                override fun onReleased(sequence: Long) = Unit
            },
        )

        assertFailsWith<AbortFatalError> { fixtures.useCase.abort(game, "test:broken", "test diagnostic") }

        assertNull(fixtures.store.getGame(game.id))
        assertSame(fixtures.store.getRoom(game.id), fixtures.presentation.getRoomClears(game.id).single())
        assertNull(fixtures.gameSnapshots.getSnapshot(game.id, game.roomPlayerIds.first()))
        assertEquals(JoinReason.MatchAborted, fixtures.roomEvents.getJoinReason(game.id, game.roomPlayerIds.first(), game.roomPlayerIds.first()))
    }

    /** 測試用的嚴重錯誤，不屬於可隔離的失敗。 */
    private class AbortFatalError : Error("abort fatal error")

    /** 外部清理的可隔離失敗回報後，仍移除舊快照並通知回房，中止結果不變。 */
    @Test
    fun `failed external effects still restore core room notifications`() = runTest {
        val fixtures = Fixtures(effects = GameAbortEffects { _, _, _, _, _ -> error("effect failed") })
        val game = fixtures.openGame()
        fixtures.seedSnapshots(game)

        assertTrue(fixtures.useCase.abort(game, "test:broken", "test diagnostic"))

        assertEquals(listOf("abort-effects"), fixtures.diagnostics.cleanupFailures.map { it.step })

        assertNull(fixtures.store.getGame(game.id))
        assertNotNull(fixtures.store.getRoom(game.id))
        assertNull(fixtures.gameSnapshots.getSnapshot(game.id, game.roomPlayerIds.first()))
        assertEquals(JoinReason.MatchAborted, fixtures.roomEvents.getJoinReason(game.id, game.roomPlayerIds.first(), game.roomPlayerIds.first()))
    }

    /** 外部清理期間呼叫端被取消，仍移除舊快照並通知回房，取消照常結束呼叫端。 */
    @Test
    fun `cancellation during external effects still restores core room notifications`() = runTest {
        val fixtures = Fixtures(
            effects = GameAbortEffects { _, _, _, _, _ ->
                currentCoroutineContext().cancel()
                currentCoroutineContext().ensureActive()
            },
            checksCancellationOnSnapshotRemoval = true,
        )
        val game = fixtures.openGame()
        fixtures.seedSnapshots(game)

        val aborting = launch { fixtures.useCase.abort(game, "test:broken", "test diagnostic") }
        aborting.join()

        assertTrue(aborting.isCancelled)
        assertNull(fixtures.store.getGame(game.id))
        assertNotNull(fixtures.store.getRoom(game.id))
        assertNull(fixtures.gameSnapshots.getSnapshot(game.id, game.roomPlayerIds.first()))
        assertEquals(JoinReason.MatchAborted, fixtures.roomEvents.getJoinReason(game.id, game.roomPlayerIds.first(), game.roomPlayerIds.first()))
    }

    /** 中止只清除目標對局的快照，不影響其他對局。 */
    @Test
    fun `abort removes only target game snapshots`() = runTest {
        val fixtures = Fixtures()
        val game = fixtures.openGame()
        val otherGame = fixtures.openGame(tableId = Uuid.random())
        fixtures.seedSnapshots(game)
        fixtures.seedSnapshots(otherGame)

        assertTrue(fixtures.useCase.abort(game, "test:missing", "missing table"))

        assertNull(fixtures.gameSnapshots.getSnapshot(game.id, game.roomPlayerIds.first()))
        assertNotNull(fixtures.gameSnapshots.getSnapshot(otherGame.id, otherGame.roomPlayerIds.first()))
    }

    /** 舊快照不能移除已經改變的對局。 */
    @Test
    fun `stale expected game cannot abort current game`() = runTest {
        val fixtures = Fixtures()
        val game = fixtures.openGame()
        fixtures.gameRepo.updateGame(game.id) { current -> current!!.copy(isMatchOver = false, automaticControlRevision = 1L) to Unit }

        assertFalse(fixtures.useCase.abort(game, "test:stale", "stale"))
        assertNotNull(fixtures.store.getGame(game.id))
        assertNull(fixtures.store.getRoom(game.id))
    }

    /** 舊場次不能移除同一場地上後來建立的新場次。 */
    @Test
    fun `old match cannot abort replacement game`() = runTest {
        val fixtures = Fixtures(historyRecordingEnabled = true)
        val oldGame = fixtures.openGame()
        fixtures.store.update { state ->
            AuthoritativeStateUpdate(state.copy(games = state.games - oldGame.id), Unit)
        }
        val newGame = fixtures.openGame(tableId = oldGame.id, matchId = Uuid.random())

        assertFalse(fixtures.useCase.abort(oldGame, "test:stale", "old match"))
        assertEquals(newGame, fixtures.store.getGame(oldGame.id))
        assertNull(fixtures.store.getRoom(oldGame.id))
    }

    /** 重複中止不會重複移除或再次提交提前終止事實。 */
    @Test
    fun `repeated abort does not create duplicate fact`() = runTest {
        val fixtures = Fixtures(historyRecordingEnabled = true)
        val game = fixtures.openGame()

        assertTrue(fixtures.useCase.abort(game, "test:broken", "first"))
        assertFalse(fixtures.useCase.abort(game, "test:broken", "second"))
        assertEquals(1, fixtures.abortedFacts(game).size)
    }

    /** 已正常結束的對局不會被誤記為中止。 */
    @Test
    fun `completed game is not aborted`() = runTest {
        val fixtures = Fixtures(historyRecordingEnabled = true)
        val game = fixtures.openGame()
        fixtures.gameRepo.updateGame(game.id) { game.copy(isMatchOver = true) to Unit }
        val completed = checkNotNull(fixtures.store.getGame(game.id))

        assertFalse(fixtures.useCase.abort(completed, "test:broken", "already completed"))
        assertEquals(completed, fixtures.store.getGame(game.id))
        assertTrue(fixtures.abortedFacts(game).isEmpty())
    }

    /**
     * 中止提交後第一位玩家的回房通知失敗：仍回報已中止，診斷在其他收尾之前回報，其他玩家照常收到通知，牌譜只有一筆提前終止。
     */
    @Test
    fun `a failed first join keeps the aborted result and still notifies the others`() = runTest {
        var failingPlayer: Uuid? = null
        val joinFailure = IllegalStateException("join failed")
        var diagnosticsBeforeEffects = 0
        lateinit var fixtures: Fixtures
        fixtures = Fixtures(
            historyRecordingEnabled = true,
            effects = GameAbortEffects { _, _, _, _, _ -> diagnosticsBeforeEffects = fixtures.diagnostics.abortedMatches.size },
            beforeJoin = { playerId -> if (playerId == failingPlayer) throw joinFailure },
        )
        val game = fixtures.openGame()
        fixtures.seedSnapshots(game)
        failingPlayer = game.roomPlayerIds.first()

        assertTrue(fixtures.useCase.abort(game, "test:broken", "test diagnostic"))

        assertEquals(1, diagnosticsBeforeEffects)
        assertEquals(
            expected = listOf(
                element = RecordingGameFailureDiagnosticsReporter.MatchAborted(
                    gameId = game.id,
                    matchId = game.matchId,
                    ruleModuleId = fixtures.moduleRegistry.getModule(game.tableState.config).id,
                    reasonId = "test:broken",
                    diagnostic = "test diagnostic",
                ),
            ),
            actual = fixtures.diagnostics.abortedMatches,
        )
        assertEquals(
            expected = listOf(RecordingGameFailureDiagnosticsReporter.CleanupFailure(game.id, "room-join", failingPlayer, joinFailure)),
            actual = fixtures.diagnostics.cleanupFailures,
        )
        assertNull(fixtures.roomEvents.getJoinReason(game.id, game.roomPlayerIds.first(), game.roomPlayerIds.first()))
        game.roomPlayerIds.drop(1).forEach { playerId ->
            assertEquals(JoinReason.MatchAborted, fixtures.roomEvents.getJoinReason(game.id, playerId, playerId))
        }
        assertEquals(1, fixtures.abortedFacts(game).size)
    }

    /** 某位玩家的房間快照寫入失敗時，不以舊快照通知這位玩家回房，其他玩家照常寫入並通知。 */
    @Test
    fun `a failed room snapshot skips only that player's join`() = runTest {
        var failingPlayer: Uuid? = null
        val fixtures = Fixtures(beforeRoomSnapshot = { playerId -> if (playerId == failingPlayer) error("snapshot failed") })
        val game = fixtures.openGame()
        failingPlayer = game.roomPlayerIds.first()

        assertTrue(fixtures.useCase.abort(game, "test:broken", "test diagnostic"))

        assertEquals(listOf("room-snapshot"), fixtures.diagnostics.cleanupFailures.map { it.step })
        assertNull(fixtures.roomEvents.getJoinReason(game.id, game.roomPlayerIds.first(), game.roomPlayerIds.first()))
        game.roomPlayerIds.drop(1).forEach { playerId ->
            assertNotNull(fixtures.roomSnapshots.getSnapshot(game.id, playerId))
            assertEquals(JoinReason.MatchAborted, fixtures.roomEvents.getJoinReason(game.id, playerId, playerId))
        }
    }

    /** 等待寫入某位玩家的房間快照時房間已被修改：不以舊房間覆蓋這位玩家的快照，也不通知他以舊快照回房。 */
    @Test
    fun `a room changed while writing a snapshot keeps the newer room`() = runTest {
        var changed = false
        lateinit var fixtures: Fixtures
        fixtures = Fixtures(
            beforeRoomSnapshot = {
                if (!changed) {
                    changed = true
                    fixtures.store.update { state -> AuthoritativeStateUpdate(state.copy(rooms = state.rooms.mapValues { it.value.copy(hostId = Uuid.random()) }), Unit) }
                }
            },
        )
        val game = fixtures.openGame()

        assertTrue(fixtures.useCase.abort(game, "test:broken", "test diagnostic"))

        assertTrue(changed)
        assertEquals(emptyList(), fixtures.diagnostics.cleanupFailures)
        game.roomPlayerIds.forEach { playerId ->
            assertNull(fixtures.roomSnapshots.getSnapshot(game.id, playerId))
            assertNull(fixtures.roomEvents.getJoinReason(game.id, playerId, playerId))
        }
    }

    /** 回房通知丟出嚴重錯誤時，其餘玩家仍收到通知，收尾後丟出第一個錯誤，第二個附在其 suppressed 中。 */
    @Test
    fun `fatal join failures are thrown in order after every player is notified`() = runTest {
        val failures = mutableMapOf<Uuid, AbortFatalError>()
        val fixtures = Fixtures(beforeJoin = { playerId -> failures[playerId]?.let { throw it } })
        val game = fixtures.openGame()
        val (first, second) = game.roomPlayerIds.take(2)
        failures[first] = AbortFatalError()
        failures[second] = AbortFatalError()

        val thrown = assertFailsWith<AbortFatalError> { fixtures.useCase.abort(game, "test:broken", "test diagnostic") }

        assertSame(failures.getValue(first), thrown)
        assertEquals(listOf<Throwable>(failures.getValue(second)), thrown.suppressedExceptions)
        assertNotNull(fixtures.store.getRoom(game.id))
        game.roomPlayerIds.drop(2).forEach { playerId ->
            assertEquals(JoinReason.MatchAborted, fixtures.roomEvents.getJoinReason(game.id, playerId, playerId))
        }
    }

    /** 回房通知丟出嚴重錯誤後呼叫端被取消：其餘玩家的通知即使會掛起也照常送出，取消往外傳並附上該錯誤。 */
    @Test
    fun `a fatal join failure followed by cancellation still notifies the others`() = runTest {
        var failingPlayer: Uuid? = null
        val fatal = AbortFatalError()
        val fixtures = Fixtures(
            beforeJoin = { playerId ->
                if (playerId == failingPlayer) {
                    currentCoroutineContext().cancel()
                    throw fatal
                }
                yield()
            },
        )
        val game = fixtures.openGame()
        failingPlayer = game.roomPlayerIds.first()
        var thrown: Throwable? = null

        val aborting = launch {
            try {
                fixtures.useCase.abort(game, "test:broken", "test diagnostic")
            } catch (cancelled: CancellationException) {
                thrown = cancelled
                throw cancelled
            }
        }
        aborting.join()

        assertTrue(aborting.isCancelled)
        assertTrue(assertIs<CancellationException>(thrown).suppressedExceptions.any { it === fatal })
        game.roomPlayerIds.drop(1).forEach { playerId ->
            assertEquals(JoinReason.MatchAborted, fixtures.roomEvents.getJoinReason(game.id, playerId, playerId))
        }
    }

    /** 無法解析規則模組時，中止診斷仍以 null 規則 ID 回報，其他收尾照常進行。 */
    @Test
    fun `an unresolvable rule module still reports the diagnostic`() = runTest {
        val fixtures = Fixtures(resolvesRuleModules = false)
        val game = fixtures.openGame()

        assertTrue(fixtures.useCase.abort(game, "test:broken", "test diagnostic"))

        assertNull(fixtures.diagnostics.abortedMatches.single().ruleModuleId)
        assertEquals("test diagnostic", fixtures.diagnostics.abortedMatches.single().diagnostic)
        assertEquals(listOf("resolve-rule-module"), fixtures.diagnostics.cleanupFailures.map { it.step })
        assertEquals(JoinReason.MatchAborted, fixtures.roomEvents.getJoinReason(game.id, game.roomPlayerIds.first(), game.roomPlayerIds.first()))
    }

    /** 某位觀察者的對局快照移除失敗時，其他觀察者的快照照常移除，房間照常通知。 */
    @Test
    fun `a failed game snapshot removal does not stop the other cleanup`() = runTest {
        var failingPlayer: Uuid? = null
        val fixtures = Fixtures(beforeGameSnapshotRemoval = { playerId -> if (playerId == failingPlayer) error("removal failed") })
        val game = fixtures.openGame()
        fixtures.seedSnapshots(game)
        failingPlayer = game.roomPlayerIds.first()

        assertTrue(fixtures.useCase.abort(game, "test:broken", "test diagnostic"))

        assertEquals(listOf("remove-game-snapshot"), fixtures.diagnostics.cleanupFailures.map { it.step })
        game.roomPlayerIds.drop(1).forEach { playerId -> assertNull(fixtures.gameSnapshots.getSnapshot(game.id, playerId)) }
        game.roomPlayerIds.forEach { playerId ->
            assertEquals(JoinReason.MatchAborted, fixtures.roomEvents.getJoinReason(game.id, playerId, playerId))
        }
    }

    /** 提交通知與回房通知都丟出嚴重錯誤時，先發生的提交通知錯誤在最外層，回房通知的錯誤附在其 suppressed 中。 */
    @Test
    fun `a fatal commit notification stays ahead of later fatal cleanup failures`() = runTest {
        var failingPlayer: Uuid? = null
        val joinFatal = AbortFatalError()
        val fixtures = Fixtures(beforeJoin = { playerId -> if (playerId == failingPlayer) throw joinFatal })
        val game = fixtures.openGame()
        failingPlayer = game.roomPlayerIds.first()
        val commitFatal = AbortFatalError()
        fixtures.store.setCommittedFactsListener(
            listener = object : CommittedFactsListener {
                override fun onCommitted(sequence: Long, facts: CommittedGameFacts) = throw commitFatal

                override fun onReleased(sequence: Long) = Unit
            },
        )

        val thrown = assertFailsWith<AbortFatalError> { fixtures.useCase.abort(game, "test:broken", "test diagnostic") }

        assertSame(commitFatal, thrown)
        assertEquals(listOf<Throwable>(joinFatal), thrown.suppressedExceptions)
    }

    /** 規則故障的診斷產生失敗時，中止照常提交並以只含類別名稱的備用診斷回報，其他收尾照常進行。 */
    @Test
    fun `a failing diagnostic falls back without blocking the abort`() = runTest {
        val fixtures = Fixtures()
        val game = fixtures.openGame()
        val failure = UnprintableFailure(IllegalStateException("cannot print"))

        assertTrue(fixtures.useCase.abortAfterFailure(game, "test:broken", failure))

        assertNotNull(fixtures.store.getRoom(game.id))
        assertEquals("${UnprintableFailure::class.simpleName}: diagnostic unavailable", fixtures.diagnostics.abortedMatches.single().diagnostic)
        assertEquals(listOf("format-diagnostic"), fixtures.diagnostics.cleanupFailures.map { it.step })
        assertEquals(JoinReason.MatchAborted, fixtures.roomEvents.getJoinReason(game.id, game.roomPlayerIds.first(), game.roomPlayerIds.first()))
    }

    /** 規則故障的診斷產生丟出嚴重錯誤時，中止與收尾照常完成並回報備用診斷，錯誤在收尾後才丟出。 */
    @Test
    fun `a fatal diagnostic failure is thrown after the abort finishes`() = runTest {
        val fixtures = Fixtures()
        val game = fixtures.openGame()
        val fatal = AbortFatalError()

        val thrown = assertFailsWith<AbortFatalError> { fixtures.useCase.abortAfterFailure(game, "test:broken", UnprintableFailure(fatal)) }

        assertSame(fatal, thrown)
        assertNotNull(fixtures.store.getRoom(game.id))
        assertEquals("${UnprintableFailure::class.simpleName}: diagnostic unavailable", fixtures.diagnostics.abortedMatches.single().diagnostic)
        assertEquals(JoinReason.MatchAborted, fixtures.roomEvents.getJoinReason(game.id, game.roomPlayerIds.first(), game.roomPlayerIds.first()))
    }

    /** 版本條件式中止在依據的版本仍是目前版本時採用。 */
    @Test
    fun `a version conditional abort is adopted while the version is unchanged`() = runTest {
        val fixtures = Fixtures(historyRecordingEnabled = true)
        val game = fixtures.openGame()
        val basis = fixtures.store.getGameVersioned(game.id)

        assertTrue(fixtures.useCase.abortIfCurrent(basis, "test:broken", "test diagnostic"))

        assertNull(fixtures.store.getGame(game.id))
        assertNotNull(fixtures.store.getRoom(game.id))
        assertEquals(1, fixtures.abortedFacts(game).size)
        assertTrue(fixtures.diagnostics.notAdoptedAborts.isEmpty())
    }

    /** 推進鏈開啟、未斷時，以鏈內自己寫入後的版本中止照常採用。 */
    @Test
    fun `an abort inside an open chain is adopted`() = runTest {
        val fixtures = Fixtures()
        val game = fixtures.openGame()

        val adopted = withProgressionChain(fixtures.store.getGameVersioned(game.id), game.matchId) { chain ->
            fixtures.gameRepo.updateGame(game.id) { current -> current!!.copy(automaticControlRevision = 1L) to Unit }
            fixtures.useCase.abortIfCurrent(chain.tip, "test:broken", "inside the chain")
        }

        assertEquals(true, adopted)
        assertNull(fixtures.store.getGame(game.id))
    }

    /**
     * 推進鏈內的中止沒有被採用時（依據是鏈內較早的版本、鏈其後由自己的寫入前進，或依據沒有對局），鏈記下過期；
     * 採用時不記。
     */
    @Test
    fun `an abort not adopted inside a chain marks the chain stale`() = runTest {
        val fixtures = Fixtures()
        val game = fixtures.openGame()

        withProgressionChain(fixtures.store.getGameVersioned(game.id), game.matchId) { chain ->
            val earlier = chain.tip
            fixtures.gameRepo.updateGame(game.id) { current -> current!!.copy(automaticControlRevision = 1L) to Unit }
            assertFalse(chain.stale)

            assertFalse(fixtures.useCase.abortIfCurrent(earlier, "test:broken", "earlier basis"))

            assertTrue(chain.stale)
        }
        assertEquals(AbortNotAdoptedReason.SUPERSEDED, fixtures.diagnostics.notAdoptedAborts.single().notAdoptedReason)

        withProgressionChain(fixtures.store.getGameVersioned(game.id), game.matchId) { chain ->
            assertFalse(fixtures.useCase.abortIfCurrent(VersionedGame(null, chain.tip.version), "test:broken", "no game"))
            assertTrue(chain.stale)
        }
        assertNotNull(fixtures.store.getGame(game.id))
    }

    /** 推進鏈已知過期時，即使依據就是鏈尾、也是目前版本，中止也不採用並回報 SUPERSEDED。 */
    @Test
    fun `an abort through a stale chain is not adopted at the tip`() = runTest {
        val fixtures = Fixtures()
        val game = fixtures.openGame()

        val adopted = withProgressionChain(fixtures.store.getGameVersioned(game.id), game.matchId) { chain ->
            chain.markStale()
            assertEquals(chain.tip, fixtures.store.getGameVersioned(game.id))
            fixtures.useCase.abortIfCurrent(chain.tip, "test:broken", "stale chain")
        }

        assertEquals(false, adopted)
        assertEquals(game, fixtures.store.getGame(game.id))
        assertEquals(AbortNotAdoptedReason.SUPERSEDED, fixtures.diagnostics.notAdoptedAborts.single().notAdoptedReason)
    }

    /** 中止沒有被採用、回報診斷時丟出無法隔離的錯誤：錯誤照常往外丟，推進鏈仍記下過期。 */
    @Test
    fun `a not adopted abort marks the chain stale before its diagnostic fails`() = runTest {
        val fixtures = Fixtures()
        val game = fixtures.openGame()
        val fatal = AbortFatalError()

        withProgressionChain(fixtures.store.getGameVersioned(game.id), game.matchId) { chain ->
            val earlier = chain.tip
            fixtures.gameRepo.updateGame(game.id) { current -> current!!.copy(automaticControlRevision = 1L) to Unit }

            assertSame(fatal, assertFailsWith<AbortFatalError> { fixtures.useCase.abortIfCurrent(earlier, "test:broken", UnprintableFailure(fatal)) })

            assertTrue(chain.stale)
        }
        assertNotNull(fixtures.store.getGame(game.id))
    }

    /** 上限等依據已選定之後、中止取得交易鎖之前，推進鏈之外有寫入時：鏈仍開啟，但依據的版本已不是目前版本，中止不採用。 */
    @Test
    fun `an outside write before the abort transaction rejects a chained abort`() = runTest {
        val fixtures = Fixtures()
        val game = fixtures.openGame()

        withProgressionChain(fixtures.store.getGameVersioned(game.id), game.matchId) { chain ->
            fixtures.gameRepo.updateGame(game.id) { current -> current!!.copy(automaticControlRevision = 1L) to Unit }
            val basis = chain.tip
            async { fixtures.gameRepo.updateGame(game.id) { current -> current!!.copy(automaticControlRevision = 2L) to Unit } }.await()
            assertFalse(chain.closed || chain.broken)

            assertFalse(fixtures.useCase.abortIfCurrent(basis, "test:broken", "outside write first"))

            assertTrue(chain.stale)
        }
        assertEquals(2L, fixtures.store.getGame(game.id)?.automaticControlRevision)
        assertEquals(AbortNotAdoptedReason.SUPERSEDED, fixtures.diagnostics.notAdoptedAborts.single().notAdoptedReason)
    }

    /** 帶著已關閉推進鏈逸出的工作，即使依據的版本仍是目前版本，中止也不採用並回報 SUPERSEDED。 */
    @Test
    fun `an abort escaping a closed chain is not adopted at the same version`() = runTest {
        val fixtures = Fixtures()
        val game = fixtures.openGame()
        val basis = fixtures.store.getGameVersioned(game.id)
        lateinit var escaped: Deferred<Boolean>
        withProgressionChain(basis, game.matchId) {
            escaped = CoroutineScope(currentCoroutineContext() + Job()).async(start = CoroutineStart.LAZY) {
                fixtures.useCase.abortIfCurrent(basis, "test:broken", "escaped")
            }
        }
        assertEquals(basis, fixtures.store.getGameVersioned(game.id))

        assertFalse(escaped.await())

        assertEquals(game, fixtures.store.getGame(game.id))
        assertEquals(AbortNotAdoptedReason.SUPERSEDED, fixtures.diagnostics.notAdoptedAborts.single().notAdoptedReason)
    }

    /** 推進鏈已斷時，即使依據的版本仍是目前版本，中止也不採用並回報 SUPERSEDED。 */
    @Test
    fun `an abort through a broken chain is not adopted`() = runTest {
        val fixtures = Fixtures()
        val game = fixtures.openGame()
        val basis = fixtures.store.getGameVersioned(game.id)

        val adopted = withProgressionChain(basis, game.matchId) { chain ->
            // 交易前版本不是鏈尾（取自另一個場地）的回執。
            val unrelated = fixtures.store.getGameVersioned(Uuid.random()).version
            chain.onCommitted(VenueCommitReceipt(venueId = game.id, before = game, after = game, beforeVersion = unrelated, afterVersion = basis.version))
            assertTrue(chain.broken)
            fixtures.useCase.abortIfCurrent(basis, "test:broken", "broken chain")
        }

        assertEquals(false, adopted)
        assertEquals(game, fixtures.store.getGame(game.id))
        assertEquals(AbortNotAdoptedReason.SUPERSEDED, fixtures.diagnostics.notAdoptedAborts.single().notAdoptedReason)
    }

    /** 依據之後改成別的內容再改回來，版本已不同，中止不採用並以 SUPERSEDED 回報原本的診斷。 */
    @Test
    fun `a write back to the same content still supersedes the abort`() = runTest {
        val fixtures = Fixtures(historyRecordingEnabled = true)
        val game = fixtures.openGame()
        val basis = fixtures.store.getGameVersioned(game.id)
        fixtures.gameRepo.updateGame(game.id) { current -> current!!.copy(automaticControlRevision = 1L) to Unit }
        fixtures.gameRepo.updateGame(game.id) { current -> current!!.copy(automaticControlRevision = game.automaticControlRevision) to Unit }
        assertEquals(game, fixtures.store.getGame(game.id))

        assertFalse(fixtures.useCase.abortIfCurrent(basis, "test:broken", IllegalStateException("rule broke")))

        assertEquals(game, fixtures.store.getGame(game.id))
        assertNull(fixtures.store.getRoom(game.id))
        assertTrue(fixtures.abortedFacts(game).isEmpty())
        assertTrue(fixtures.diagnostics.abortedMatches.isEmpty())
        val notAdopted = fixtures.diagnostics.notAdoptedAborts.single()
        assertEquals(AbortNotAdoptedReason.SUPERSEDED, notAdopted.notAdoptedReason)
        assertEquals(game.id, notAdopted.gameId)
        assertEquals(game.matchId, notAdopted.matchId)
        assertNotNull(notAdopted.ruleModuleId)
        assertEquals("test:broken", notAdopted.reasonId)
        assertTrue("rule broke" in notAdopted.diagnostic)
    }

    /**
     * 公開的讀取點中止比對讀取時的版本：版本未變時採用一次；之後改成別的內容再改回來，或以同樣內容重新載入時都不採用。
     */
    @Test
    fun `a reading conditional abort follows the version of the reading`() = runTest {
        val changedBack = Fixtures()
        val game = changedBack.openGame()
        val reading = assertNotNull(changedBack.gameRepo.readGame(game.id))
        changedBack.gameRepo.updateGame(game.id) { current -> current!!.copy(automaticControlRevision = 1L) to Unit }
        changedBack.gameRepo.updateGame(game.id) { current -> current!!.copy(automaticControlRevision = game.automaticControlRevision) to Unit }

        assertFalse(changedBack.useCase.abortIfCurrent(reading, "test:missing", "changed back"))
        assertEquals(game, changedBack.store.getGame(game.id))

        val reloaded = Fixtures()
        val reloadedGame = reloaded.openGame()
        val beforeReload = assertNotNull(reloaded.gameRepo.readGame(reloadedGame.id))
        reloaded.store.load(reloaded.store.snapshot())

        assertFalse(reloaded.useCase.abortIfCurrent(beforeReload, "test:missing", "reloaded"))
        assertEquals(reloadedGame, reloaded.store.getGame(reloadedGame.id))

        val current = assertNotNull(reloaded.gameRepo.readGame(reloadedGame.id))
        assertTrue(reloaded.useCase.abortIfCurrent(current, "test:missing", "current"))
        assertNull(reloaded.store.getGame(reloadedGame.id))
        assertEquals("test:missing", reloaded.diagnostics.abortedMatches.single().reasonId)
    }

    /** 依據之後對局被移除，或依據裡本來就沒有對局，都以 REMOVED 回報。 */
    @Test
    fun `a removed game reports removed`() = runTest {
        val fixtures = Fixtures()
        val game = fixtures.openGame()
        val basis = fixtures.store.getGameVersioned(game.id)
        fixtures.store.update { state -> AuthoritativeStateUpdate(state.copy(games = state.games - game.id), Unit) }
        val absent = fixtures.store.getGameVersioned(game.id)

        assertFalse(fixtures.useCase.abortIfCurrent(basis, "test:broken", "present basis"))
        assertFalse(fixtures.useCase.abortIfCurrent(absent, "test:broken", "absent basis"))

        assertNull(fixtures.store.getRoom(game.id))
        val (present, empty) = fixtures.diagnostics.notAdoptedAborts
        assertEquals(AbortNotAdoptedReason.REMOVED, present.notAdoptedReason)
        assertEquals(game.matchId, present.matchId)
        assertEquals("present basis", present.diagnostic)
        assertEquals(AbortNotAdoptedReason.REMOVED, empty.notAdoptedReason)
        assertNull(empty.matchId)
        assertNull(empty.ruleModuleId)
        assertEquals("absent basis", empty.diagnostic)
    }

    /** 場地換成新場次時以 REPLACED 回報，新場次不受影響。 */
    @Test
    fun `a replacement match reports replaced`() = runTest {
        val fixtures = Fixtures()
        val oldGame = fixtures.openGame()
        val basis = fixtures.store.getGameVersioned(oldGame.id)
        fixtures.store.update { state -> AuthoritativeStateUpdate(state.copy(games = state.games - oldGame.id), Unit) }
        val newGame = fixtures.openGame(tableId = oldGame.id, matchId = Uuid.random())

        assertFalse(fixtures.useCase.abortIfCurrent(basis, "test:broken", "old match"))

        assertEquals(newGame, fixtures.store.getGame(oldGame.id))
        assertEquals(AbortNotAdoptedReason.REPLACED, fixtures.diagnostics.notAdoptedAborts.single().notAdoptedReason)
        assertEquals(oldGame.matchId, fixtures.diagnostics.notAdoptedAborts.single().matchId)
    }

    /** 依據之後這一場正常結束時以 MATCH_OVER 回報，不因版本改變而回報 SUPERSEDED。 */
    @Test
    fun `a finished match reports match over`() = runTest {
        val fixtures = Fixtures(historyRecordingEnabled = true)
        val game = fixtures.openGame()
        val basis = fixtures.store.getGameVersioned(game.id)
        fixtures.gameRepo.updateGame(game.id) { current -> current!!.copy(isMatchOver = true) to Unit }

        assertFalse(fixtures.useCase.abortIfCurrent(basis, "test:broken", "finished"))

        assertTrue(fixtures.abortedFacts(game).isEmpty())
        assertEquals(AbortNotAdoptedReason.MATCH_OVER, fixtures.diagnostics.notAdoptedAborts.single().notAdoptedReason)
    }

    /** 公開入口過期時同樣回報未採用的原因。 */
    @Test
    fun `a stale public abort reports superseded`() = runTest {
        val fixtures = Fixtures()
        val game = fixtures.openGame()
        fixtures.gameRepo.updateGame(game.id) { current -> current!!.copy(automaticControlRevision = 1L) to Unit }

        assertFalse(fixtures.useCase.abort(game, "test:stale", "stale"))

        assertEquals(AbortNotAdoptedReason.SUPERSEDED, fixtures.diagnostics.notAdoptedAborts.single().notAdoptedReason)
        assertEquals("stale", fixtures.diagnostics.notAdoptedAborts.single().diagnostic)
    }

    /** 離線暫停逾時讀到對局之後有寫入（即使改回原本的內容）時不中止，沒有寫入的對局照常中止。 */
    @Test
    fun `an offline pause expiry follows the version it read`() = runTest {
        val fixtures = Fixtures()
        val interrupted = fixtures.openPausedGame()
        val untouched = fixtures.openPausedGame()
        val repository = WritingAfterReadRepository(fixtures.gameRepo) { gameId ->
            if (gameId == interrupted.id) {
                fixtures.gameRepo.updateGame(gameId) { current -> current!!.copy(automaticControlRevision = 1L) to Unit }
                fixtures.gameRepo.updateGame(gameId) { current -> current!!.copy(automaticControlRevision = interrupted.automaticControlRevision) to Unit }
            }
        }
        val service = OfflinePauseExpiryService(
            gameRepository = repository,
            settings = object : MatchAbsenceSettings {
                override val inactiveRoundLimit: Int = 0
                override val offlinePauseLimit: Duration = 1.minutes
            },
            abortHandler = fixtures.useCase,
        )

        service.abortExpired()

        assertEquals(interrupted, fixtures.store.getGame(interrupted.id))
        assertNull(fixtures.store.getGame(untouched.id))
        val notAdopted = fixtures.diagnostics.notAdoptedAborts.single()
        assertEquals(interrupted.id, notAdopted.gameId)
        assertEquals(AbortNotAdoptedReason.SUPERSEDED, notAdopted.notAdoptedReason)
        assertEquals(GameAbortReasonIds.PLAYERS_OFFLINE, notAdopted.reasonId)
        assertEquals(listOf(untouched.id), fixtures.diagnostics.abortedMatches.map { it.gameId })
    }

    /** 取得觀察者失敗時只回報這一步，仍清除房間玩家的快照並通知回房。 */
    @Test
    fun `a failed observer lookup falls back to the room players`() = runTest {
        val fixtures = Fixtures(observers = { error("observers failed") })
        val game = fixtures.openGame()
        fixtures.seedSnapshots(game)

        assertTrue(fixtures.useCase.abort(game, "test:broken", "test diagnostic"))

        assertEquals(listOf("collect-observers"), fixtures.diagnostics.cleanupFailures.map { it.step })
        game.roomPlayerIds.forEach { playerId ->
            assertNull(fixtures.gameSnapshots.getSnapshot(game.id, playerId))
            assertEquals(JoinReason.MatchAborted, fixtures.roomEvents.getJoinReason(game.id, playerId, playerId))
        }
    }

    /** 提交後場地已開始新場次時，略過額外清理、快照移除與回房通知，不清掉新場次。 */
    @Test
    fun `a new match after the commit skips the venue cleanup`() = runTest {
        var effectCalls = 0
        var reopened: Game? = null
        lateinit var fixtures: Fixtures
        fixtures = Fixtures(
            effects = GameAbortEffects { _, _, _, _, _ -> effectCalls++ },
            observers = { venueId ->
                fixtures.store.update { state -> AuthoritativeStateUpdate(state.copy(rooms = state.rooms - venueId), Unit) }
                reopened = fixtures.openGame(tableId = venueId, matchId = Uuid.random())
                emptySet()
            },
        )
        val game = fixtures.openGame()
        fixtures.seedSnapshots(game)

        assertTrue(fixtures.useCase.abort(game, "test:broken", "test diagnostic"))

        assertEquals(0, effectCalls)
        assertEquals(reopened, fixtures.store.getGame(game.id))
        assertNotNull(fixtures.gameSnapshots.getSnapshot(game.id, game.roomPlayerIds.first()))
        assertNull(fixtures.roomEvents.getJoinReason(game.id, game.roomPlayerIds.first(), game.roomPlayerIds.first()))
        assertEquals(1, fixtures.diagnostics.abortedMatches.size)
    }

    /**
     * 取得訊息時丟出 [printFailure] 的失敗，模擬無法產生診斷的規則例外。
     *
     * @property printFailure 取得訊息時丟出的失敗。
     */
    private class UnprintableFailure(private val printFailure: Throwable) : RuntimeException() {
        override val message: String get() = throw printFailure
    }

    /**
     * 測試用的中止流程依賴，使用正式權威儲存與遊戲 repository。
     *
     * @param historyRecordingEnabled 是否同時驗證中止後的歷史事實。
     * @param effects 額外清理出口，可模擬外部失敗。
     * @param checksCancellationOnSnapshotRemoval 移除對局快照前是否先經過會檢查取消的掛起點，例如正式實作等待鎖。
     * @param resolvesRuleModules 中止診斷能否解析規則模組。
     * @param beforeJoin 通知某位玩家回房前執行，可模擬通知失敗。
     * @param beforeRoomSnapshot 寫入某位玩家的房間快照前執行，可模擬寫入失敗。
     * @param beforeGameSnapshotRemoval 移除某位觀察者的對局快照前執行，可模擬移除失敗。
     * @param observers 取代取得觀察者的動作，可模擬取得失敗。null 時照實際快照取得。
     */
    private class Fixtures(
        historyRecordingEnabled: Boolean = false,
        effects: GameAbortEffects = GameAbortEffects.NONE,
        checksCancellationOnSnapshotRemoval: Boolean = false,
        resolvesRuleModules: Boolean = true,
        beforeJoin: suspend (Uuid) -> Unit = {},
        beforeRoomSnapshot: suspend (Uuid) -> Unit = {},
        beforeGameSnapshotRemoval: suspend (Uuid) -> Unit = {},
        observers: (suspend (Uuid) -> Set<Uuid>)? = null,
    ) {
        val store = AuthoritativeStateStore(historyRecordingEnabled = historyRecordingEnabled, maxPendingHistoryEvents = 10_000)
        val gameRepo = componentValidatedGameRepository(store)
        val gameSnapshots = FakeGameSnapshotRepository()
        val roomSnapshots = FakeRoomSnapshotRepository()
        val roomEvents = FakeRoomEventPublisher()
        val diagnostics = RecordingGameFailureDiagnosticsReporter()
        val presentation = FakeGamePresentationPublisher()
        val moduleRegistry = MahjongModuleRegistryImpl().apply { registerBundledRuleModules() }
        val useCase = AbortGameUseCase(
            store = store,
            gameSnapshots = ObserverOverridingGameSnapshots(
                delegate = HookedGameSnapshots(
                    delegate = if (checksCancellationOnSnapshotRemoval) CancellationCheckingGameSnapshots(gameSnapshots) else gameSnapshots,
                    beforeRemoval = beforeGameSnapshotRemoval,
                ),
                observers = observers,
            ),
            roomSnapshots = HookedRoomSnapshots(roomSnapshots, beforeRoomSnapshot),
            roomEvents = HookedRoomEvents(roomEvents, beforeJoin),
            presentation = presentation,
            availability = availabilityService(),
            winHandoff = WinPresentationHandoff(),
            effects = effects,
            moduleRegistry = if (resolvesRuleModules) moduleRegistry else MahjongModuleRegistryImpl(),
            diagnostics = diagnostics,
            failurePolicy = ExtensionFailurePolicy.Default,
        )

        suspend fun openGame(
            tableId: Uuid = Uuid.random(),
            matchId: Uuid = Uuid.random(),
        ): Game {
            val table = FakeTableStateFactory.create(id = tableId, config = RiichiRuleConfig())
            val scoredTable = table.copy(
                players = table.players.mapIndexed { index, player ->
                    player.copy(score = 25_000 + index * 1_000)
                },
            )
            val base = Game(tableState = scoredTable, flowConfig = GameFlowConfig(), matchId = matchId)
            val game = base.copy(aiPlayerStrategyKeys = base.tableState.players.take(1).associate { it.id to "test:ai" })
            return store.update { state ->
                AuthoritativeStateUpdate(
                    state = state.copy(games = state.games + (game.id to game)),
                    result = game,
                    historyDraftsByVenueId = mapOf(
                        pair = game.id to listOf(
                            element = HistoryEventDraft(
                                actorPlayerId = null,
                                fact = HistoryFact.MatchStarted(game.tableState, game.flowConfig, game.aiPlayerStrategyKeys),
                            ),
                        ),
                    ),
                )
            }
        }

        suspend fun openPausedGame(): Game {
            val game = openGame()
            gameRepo.updateGame(game.id) { current -> current!!.copy(offlinePauseElapsed = 10.minutes) to Unit }
            return checkNotNull(store.getGame(game.id))
        }

        suspend fun seedSnapshots(game: Game) {
            val visibility = GameVisibilityPolicyImpl(moduleRegistry, componentRegistry = bundledCoreExtensionRegistries().componentRegistry)
            game.roomPlayerIds.forEach { observerId ->
                gameSnapshots.setSnapshot(observerId, visibility.snapshotFor(game, observerId))
            }
        }

        fun abortedFacts(game: Game): List<CommittedGameFacts> = committedFacts
            .filter { it.venueId == game.id && it.facts.any { draft -> draft.fact is HistoryFact.MatchAborted } }

        private val committedFacts = mutableListOf<CommittedGameFacts>()

        init {
            store.setCommittedFactsListener(
                listener = object : CommittedFactsListener {
                    override fun onCommitted(sequence: Long, facts: CommittedGameFacts) {
                        committedFacts += facts
                    }

                    override fun onReleased(sequence: Long) = Unit
                },
            )
        }

        private fun availabilityService(): GameDecisionAvailabilityService {
            val repository = componentValidatedGameRepository(store)
            val clock = MonotonicClockImpl()
            val manager = GameDecisionTimerManager(repository, GameDecisionAuthorityResolver(), PlayerDecisionTimerFactory(clock), clock)
            return GameDecisionAvailabilityService(
                busyGate = FakeGamePresentationBusyGate(),
                timerManager = manager,
                synchronizationService = DecisionTimerSynchronizationService(manager, repository, FakeDecisionTimerUpdatePublisher()),
            )
        }
    }
}

/**
 * 讀到對局與版本之後先執行 [afterRead]，再回傳讀到的結果，其餘照 [delegate] 處理。
 *
 * @property delegate 實際的遊戲 repository。
 * @property afterRead 讀取之後執行的動作，可在讀取與使用之間寫入。
 */
private class WritingAfterReadRepository(
    private val delegate: GameRepository,
    private val afterRead: suspend (Uuid) -> Unit,
) : GameRepository by delegate,
    VersionedGameReader {
    override suspend fun getGameVersioned(gameId: Uuid): VersionedGame = delegate.getGameVersioned(gameId).also { afterRead(gameId) }

    override suspend fun <T> withExpectedDecision(reading: GameReading, command: suspend () -> T): ExpectedGameResult<T> = delegate.withExpectedDecision(reading, command)
}

/**
 * 以 [observers] 取代取得觀察者，其餘照 [delegate] 處理。
 *
 * @property delegate 實際保存快照的 repository。
 * @property observers 取代取得觀察者的動作。null 時照 [delegate] 取得。
 */
private class ObserverOverridingGameSnapshots(
    private val delegate: GameSnapshotRepository,
    private val observers: (suspend (Uuid) -> Set<Uuid>)?,
) : GameSnapshotRepository by delegate {
    override suspend fun getAllObservers(gameId: Uuid): Set<Uuid> = observers?.invoke(gameId) ?: delegate.getAllObservers(gameId)
}

/**
 * 移除快照前先經過會檢查取消的掛起點，其餘照 [delegate] 處理。
 *
 * @property delegate 實際保存快照的 repository。
 */
private class CancellationCheckingGameSnapshots(private val delegate: GameSnapshotRepository) : GameSnapshotRepository by delegate {
    override suspend fun removeSnapshotIf(
        gameId: Uuid,
        observerId: Uuid,
        isStillValid: () -> Boolean,
    ): Boolean {
        yield()
        return delegate.removeSnapshotIf(gameId, observerId, isStillValid)
    }
}
