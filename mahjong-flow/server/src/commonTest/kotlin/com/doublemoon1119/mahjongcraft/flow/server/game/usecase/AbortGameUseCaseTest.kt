package com.doublemoon1119.mahjongcraft.flow.server.game.usecase

import com.doublemoon1119.mahjongcraft.flow.api.event.MatchEndedEvent
import com.doublemoon1119.mahjongcraft.flow.api.event.RoundSettledEvent
import com.doublemoon1119.mahjongcraft.flow.common.error.internal.ExtensionFailurePolicy
import com.doublemoon1119.mahjongcraft.flow.common.game.event.internal.GameEventProjector
import com.doublemoon1119.mahjongcraft.flow.common.game.history.HistoryEventDraft
import com.doublemoon1119.mahjongcraft.flow.common.game.history.HistoryFact
import com.doublemoon1119.mahjongcraft.flow.common.game.history.internal.CommittedGameFacts
import com.doublemoon1119.mahjongcraft.flow.common.game.model.Game
import com.doublemoon1119.mahjongcraft.flow.common.game.model.GameError
import com.doublemoon1119.mahjongcraft.flow.common.game.model.GameFlowConfig
import com.doublemoon1119.mahjongcraft.flow.common.game.model.PendingGameTransition
import com.doublemoon1119.mahjongcraft.flow.common.game.model.PendingRuleDecision
import com.doublemoon1119.mahjongcraft.flow.common.game.model.RuleDecisionStep
import com.doublemoon1119.mahjongcraft.flow.common.game.model.RuleDecisionTiming
import com.doublemoon1119.mahjongcraft.flow.common.game.model.internal.GameAbortReasonIds
import com.doublemoon1119.mahjongcraft.flow.common.room.model.internal.Room
import com.doublemoon1119.mahjongcraft.flow.server.api.extension.RuleDecisionResolution
import com.doublemoon1119.mahjongcraft.flow.server.api.extension.RuleDecisionResolver
import com.doublemoon1119.mahjongcraft.flow.server.game.conclusion.RoundConclusionWriteSource
import com.doublemoon1119.mahjongcraft.flow.server.game.orchestration.ControlledGameplayAdmission
import com.doublemoon1119.mahjongcraft.flow.server.game.orchestration.RuleDecisionResolverRegistry
import com.doublemoon1119.mahjongcraft.flow.server.game.repository.ConcludingWrite
import com.doublemoon1119.mahjongcraft.flow.server.game.repository.ExpectedGameResult
import com.doublemoon1119.mahjongcraft.flow.server.game.repository.GameReading
import com.doublemoon1119.mahjongcraft.flow.server.game.repository.GameRepository
import com.doublemoon1119.mahjongcraft.flow.server.game.repository.VersionedGameReader
import com.doublemoon1119.mahjongcraft.flow.server.game.repository.getGameVersioned
import com.doublemoon1119.mahjongcraft.flow.server.game.repository.guarding
import com.doublemoon1119.mahjongcraft.flow.server.game.repository.withExpectedDecision
import com.doublemoon1119.mahjongcraft.flow.server.game.repository.withProgressionChain
import com.doublemoon1119.mahjongcraft.flow.server.game.service.AbortNotAdoptedReason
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
import com.doublemoon1119.mahjongcraft.flow.server.state.MatchOrigin
import com.doublemoon1119.mahjongcraft.flow.server.state.VenueCommitReceipt
import com.doublemoon1119.mahjongcraft.flow.server.state.VenueWriteKind
import com.doublemoon1119.mahjongcraft.flow.server.state.VenueWriteProof
import com.doublemoon1119.mahjongcraft.flow.server.state.VersionedGame
import com.doublemoon1119.mahjongcraft.flow.server.state.updateVenue
import com.doublemoon1119.mahjongcraft.flow.server.time.MonotonicClockImpl
import com.doublemoon1119.mahjongcraft.logic.module.BuiltInRuleModuleIds
import com.doublemoon1119.mahjongcraft.logic.module.MahjongRuleModule
import com.doublemoon1119.mahjongcraft.logic.module.internal.MahjongModuleRegistryImpl
import com.doublemoon1119.mahjongcraft.logic.rules.riichi.RiichiRuleConfig
import com.doublemoon1119.mahjongcraft.logic.table.TableState
import com.doublemoon1119.mahjongcraft.testing.flow.bundled.registerBundledRuleModules
import com.doublemoon1119.mahjongcraft.testing.flow.common.game.repository.componentValidatedGameRepository
import com.doublemoon1119.mahjongcraft.testing.flow.common.game.service.FakeGamePresentationBusyGate
import com.doublemoon1119.mahjongcraft.testing.flow.common.game.service.FakeGamePresentationPublisher
import com.doublemoon1119.mahjongcraft.testing.flow.server.game.service.RecordingGameFailureDiagnosticsReporter
import com.doublemoon1119.mahjongcraft.testing.flow.server.observer.RecordingObserverVenueSynchronizer
import com.doublemoon1119.mahjongcraft.testing.logic.table.FakeTableStateFactory
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.CoroutineStart
import kotlinx.coroutines.Deferred
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.Job
import kotlinx.coroutines.async
import kotlinx.coroutines.cancel
import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.launch
import kotlinx.coroutines.test.runCurrent
import kotlinx.coroutines.test.runTest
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

/** 驗證對局中止的原子移除、回房後的收尾、歷史事實與過期保護。 */
class AbortGameUseCaseTest {
    /** 中止未完成對局後，保留房間資料、清除舊對局呈現，並只寫入一筆提前終止事實。 */
    /** 離線暫停逾時的中止在不准許遊戲推進時被擋下，對局保留；之後准許的那一輪再判斷並中止。 */
    @Test
    fun `an offline expiry held by gameplay admission aborts on a later admitted pass`() = runTest {
        val fixtures = Fixtures()
        val game = fixtures.openGame()
        fixtures.store.updateVenue(game.id) { state ->
            AuthoritativeStateUpdate(state.copy(games = state.games + (game.id to game.copy(offlinePauseElapsed = 10.minutes))), Unit)
        }
        val expiry = OfflinePauseExpiryService(
            gameRepository = fixtures.gameRepo,
            settings = object : MatchAbsenceSettings {
                override val inactiveRoundLimit: Int = 0
                override val offlinePauseLimit: Duration = 10.minutes
            },
            abortHandler = fixtures.useCase,
        )
        val admission = ControlledGameplayAdmission(initiallyOpen = false)

        assertNull(admission.guarding { expiry.abortExpired(game.id) })
        assertNotNull(fixtures.store.getGame(game.id))
        assertNull(fixtures.store.getRoom(game.id))

        admission.open()
        assertEquals(true, admission.guarding { expiry.abortExpired(game.id) })
        assertNull(fixtures.store.getGame(game.id))
        assertNotNull(fixtures.store.getRoom(game.id))
    }

    @Test
    fun `abort atomically restores room and records one aborted fact`() = runTest {
        val fixtures = Fixtures(historyRecordingEnabled = true)
        val game = fixtures.openGame()

        assertTrue(fixtures.useCase.abort(game, "test:broken", "test diagnostic"))

        val room = fixtures.store.getRoom(game.id)
        assertNotNull(room)
        assertNull(fixtures.store.getGame(game.id))
        assertEquals(game.roomPlayerIds, room.playerIds)
        assertEquals(game.aiPlayerStrategyKeys, room.aiPlayerStrategyKeys)
        assertEquals(game.flowConfig, room.gameConfig.flowConfig)
        assertEquals(game.tableState.config, room.gameConfig.ruleConfig)
        assertEquals(listOf(game.matchId), fixtures.presentation.getRemovedMatchClears(game.id))
        assertEquals(1, fixtures.abortedFacts(game).size)
        val events = GameEventProjector(fixtures.moduleRegistry).project(fixtures.abortedFacts(game).single())
        assertEquals(1, events.count { it is MatchEndedEvent })
        assertEquals(
            expected = game.tableState.players.associate { it.id to it.score },
            actual = fixtures.abortedFacts(game).single().previousGame?.tableState?.players?.associate { it.id to it.score },
        )
        assertTrue(events.none { it is RoundSettledEvent })
    }

    /** 額外收尾收到中止的對局、提交的房間與原因。 */
    @Test
    fun `abort effects receive the committed room`() = runTest {
        val received = mutableListOf<Triple<Game, Room, String>>()
        val fixtures = Fixtures(effects = GameAbortEffects { game, room, _, reasonId, _ -> received += Triple(game, room, reasonId) })
        val game = fixtures.openGame()

        assertTrue(fixtures.useCase.abort(game, "test:broken", "test diagnostic"))

        val (abortedGame, room, reasonId) = received.single()
        assertEquals(game.id, abortedGame.id)
        assertSame(fixtures.store.getRoom(game.id), room)
        assertEquals("test:broken", reasonId)
    }

    /**
     * 額外收尾收到中止提交時的發行者，出自這個 store 的這一次載入；被移除的場次在額外收尾之前已交給清理入口。
     * 之後重新載入的狀態不再出自同一個發行者。
     */
    @Test
    fun `abort effects receive the commit origin after the removed match is handed over`() = runTest {
        lateinit var fixtures: Fixtures
        val origins = mutableListOf<MatchOrigin>()
        val clearsBeforeEffects = mutableListOf<Int>()
        fixtures = Fixtures(
            reloadable = true,
            effects = GameAbortEffects { game, _, origin, _, _ ->
                origins += origin
                clearsBeforeEffects += fixtures.presentation.getRemovedMatchClears(game.id).size
            },
        )
        val game = fixtures.openGame()

        assertTrue(fixtures.useCase.abort(game, "test:broken", "test diagnostic"))

        val origin = origins.single()
        assertSame(fixtures.store.published.value, fixtures.store.publishedFrom(origin))
        assertEquals(listOf(1), clearsBeforeEffects)
        assertNull(AuthoritativeStateStore().publishedFrom(origin))
        fixtures.store.load(fixtures.store.snapshot())
        assertNull(fixtures.store.publishedFrom(origin))
    }

    /** 中止的提交通知丟出嚴重錯誤時，本場仍交出清理並執行中止通知，錯誤在收尾後才往外丟。 */
    @Test
    fun `a fatal commit notification is rethrown after the abort finishes`() = runTest {
        var effectCalls = 0
        val fixtures = Fixtures(effects = GameAbortEffects { _, _, _, _, _ -> effectCalls++ })
        val game = fixtures.openGame()
        fixtures.store.setCommittedFactsListener(
            listener = object : CommittedFactsListener {
                override fun onCommitted(sequence: Long, facts: CommittedGameFacts) = throw AbortFatalError()

                override fun onReleased(sequence: Long) = Unit
            },
        )

        assertFailsWith<AbortFatalError> { fixtures.useCase.abort(game, "test:broken", "test diagnostic") }

        assertNull(fixtures.store.getGame(game.id))
        assertEquals(listOf(game.matchId), fixtures.presentation.getRemovedMatchClears(game.id))
        assertEquals(1, effectCalls)
    }

    /** 測試用的嚴重錯誤，不屬於可隔離的失敗。 */
    private class AbortFatalError : Error("abort fatal error")

    /** 外部清理的可隔離失敗回報後，仍清除舊對局呈現，中止結果不變。 */
    @Test
    fun `failed external effects still clear the table`() = runTest {
        val fixtures = Fixtures(effects = GameAbortEffects { _, _, _, _, _ -> error("effect failed") })
        val game = fixtures.openGame()

        assertTrue(fixtures.useCase.abort(game, "test:broken", "test diagnostic"))

        assertEquals(listOf("abort-effects"), fixtures.diagnostics.cleanupFailures.map { it.step })
        assertNull(fixtures.store.getGame(game.id))
        assertEquals(listOf(game.matchId), fixtures.presentation.getRemovedMatchClears(game.id))
    }

    /** 外部清理期間呼叫端被取消，仍清除舊對局呈現，取消照常結束呼叫端。 */
    @Test
    fun `cancellation during external effects still clears the table`() = runTest {
        val fixtures = Fixtures(
            effects = GameAbortEffects { _, _, _, _, _ ->
                currentCoroutineContext().cancel()
                currentCoroutineContext().ensureActive()
            },
        )
        val game = fixtures.openGame()

        val aborting = launch { fixtures.useCase.abort(game, "test:broken", "test diagnostic") }
        aborting.join()

        assertTrue(aborting.isCancelled)
        assertNull(fixtures.store.getGame(game.id))
        assertEquals(listOf(game.matchId), fixtures.presentation.getRemovedMatchClears(game.id))
    }

    /** 中止只清除目標桌子的呈現，不影響其他對局。 */
    @Test
    fun `abort clears only the target table`() = runTest {
        val fixtures = Fixtures()
        val game = fixtures.openGame()
        val otherGame = fixtures.openGame(tableId = Uuid.random())

        assertTrue(fixtures.useCase.abort(game, "test:missing", "missing table"))

        assertEquals(listOf(game.matchId), fixtures.presentation.getRemovedMatchClears(game.id))
        assertEquals(emptyList(), fixtures.presentation.getRemovedMatchClears(otherGame.id))
        assertNotNull(fixtures.store.getGame(otherGame.id))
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
        fixtures.store.updateVenue(oldGame.id) { state ->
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

    /** 以場次中止時不比對讀到的局面：同一場之後又有更新，仍中止這一場並還原房間，牌譜只有一筆提前終止。 */
    @Test
    fun `aborting by match ignores later updates of the same match`() = runTest {
        val fixtures = Fixtures(historyRecordingEnabled = true)
        val game = fixtures.openGame()
        fixtures.gameRepo.updateGame(game.id) { current -> current!!.copy(automaticControlRevision = 1L) to Unit }

        assertEquals(MatchAbortResult.ABORTED, fixtures.useCase.abortMatch(game.id, game.matchId, "test:debug", "debug"))
        assertNull(fixtures.store.getGame(game.id))
        assertEquals(game.matchId, fixtures.store.getRoom(game.id)?.lastMatchId)
        assertEquals(1, fixtures.abortedFacts(game).size)
        assertEquals(listOf(game.matchId), fixtures.presentation.getRemovedMatchClears(game.id))
    }

    /** 這一場已經結束、等著回房時不中止，對局原樣保留。 */
    @Test
    fun `aborting by match leaves an ended match to return on its own`() = runTest {
        val fixtures = Fixtures(historyRecordingEnabled = true)
        val game = fixtures.openGame()
        fixtures.gameRepo.updateGame(game.id) { game.copy(isMatchOver = true) to Unit }
        val completed = checkNotNull(fixtures.store.getGame(game.id))

        assertEquals(MatchAbortResult.MATCH_OVER, fixtures.useCase.abortMatch(game.id, game.matchId, "test:debug", "debug"))
        assertEquals(completed, fixtures.store.getGame(game.id))
        assertTrue(fixtures.abortedFacts(game).isEmpty())
    }

    /** 場地上是別的場次時不中止，新場次原樣保留。 */
    @Test
    fun `aborting by match leaves a replacement match untouched`() = runTest {
        val fixtures = Fixtures(historyRecordingEnabled = true)
        val oldGame = fixtures.openGame()
        fixtures.store.updateVenue(oldGame.id) { state ->
            AuthoritativeStateUpdate(state.copy(games = state.games - oldGame.id), Unit)
        }
        val newGame = fixtures.openGame(tableId = oldGame.id, matchId = Uuid.random())

        assertEquals(MatchAbortResult.NOT_AT_VENUE, fixtures.useCase.abortMatch(oldGame.id, oldGame.matchId, "test:debug", "debug"))
        assertEquals(newGame, fixtures.store.getGame(oldGame.id))
        assertNull(fixtures.store.getRoom(oldGame.id))
        assertTrue(fixtures.abortedFacts(newGame).isEmpty())
    }

    /** 場地已經回到房間時不中止，房間原樣保留。 */
    @Test
    fun `aborting by match keeps a room`() = runTest {
        val fixtures = Fixtures()
        val game = fixtures.openGame()
        assertEquals(MatchAbortResult.ABORTED, fixtures.useCase.abortMatch(game.id, game.matchId, "test:debug", "first"))
        val room = fixtures.store.getRoom(game.id)

        assertEquals(MatchAbortResult.NOT_AT_VENUE, fixtures.useCase.abortMatch(game.id, game.matchId, "test:debug", "second"))
        assertEquals(room, fixtures.store.getRoom(game.id))
    }

    /** 推進鏈內不能以場次中止，對局原樣保留。 */
    @Test
    fun `aborting by match is refused inside a progression chain`() = runTest {
        val fixtures = Fixtures()
        val game = fixtures.openGame()

        withProgressionChain(fixtures.store.getGameVersioned(game.id), game.matchId) {
            assertFailsWith<IllegalStateException> { fixtures.useCase.abortMatch(game.id, game.matchId, "test:debug", "debug") }
        }
        assertEquals(game, fixtures.store.getGame(game.id))
    }

    /** 中止診斷在規則模組解析之後、其他收尾之前回報，牌譜只有一筆提前終止。 */
    @Test
    fun `the abort diagnostic is reported before the venue cleanup`() = runTest {
        var diagnosticsBeforeEffects = 0
        lateinit var fixtures: Fixtures
        fixtures = Fixtures(
            historyRecordingEnabled = true,
            effects = GameAbortEffects { _, _, _, _, _ -> diagnosticsBeforeEffects = fixtures.diagnostics.abortedMatches.size },
        )
        val game = fixtures.openGame()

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
        assertEquals(emptyList(), fixtures.diagnostics.cleanupFailures)
        assertEquals(1, fixtures.abortedFacts(game).size)
    }

    /** 被移除的場次在交易採用時、仍持有場地時交出，早於計時退休與診斷；計時退休時場地已放開，可以再取得。 */
    @Test
    fun `the removed match is handed over before timer retirement and the diagnostic`() = runTest {
        val fixtures = Fixtures()
        val game = fixtures.openGame()
        var venuesHeldAtClear: Int? = null
        fixtures.presentation.onRemovedMatchCleared = { venuesHeldAtClear = fixtures.store.venueWrites.registeredVenueCount }
        var clearsAtRetirement: List<Uuid>? = null
        var venuesHeldAtRetirement: Int? = null
        fixtures.venueSync.onSynchronize = { venueId ->
            clearsAtRetirement = fixtures.presentation.getRemovedMatchClears(venueId)
            venuesHeldAtRetirement = fixtures.store.venueWrites.registeredVenueCount
        }

        var clearsAtDiagnostic: List<Uuid>? = null
        val failure = object : RuntimeException() {
            override val message: String
                get() {
                    clearsAtDiagnostic = fixtures.presentation.getRemovedMatchClears(game.id)
                    return "observed failure"
                }
        }

        assertTrue(fixtures.useCase.abortAfterFailure(game, "test:broken", failure))

        assertEquals(listOf(game.matchId), clearsAtDiagnostic)
        assertEquals(listOf(game.matchId), clearsAtRetirement)
        assertEquals(1, venuesHeldAtClear)
        assertEquals(0, venuesHeldAtRetirement)
        assertEquals(listOf(game.matchId), fixtures.presentation.getRemovedMatchClears(game.id))
    }

    /** 診斷先丟出嚴重錯誤、清桌之後也丟出時，即使清桌實際上先執行，診斷這一步在前，它的錯誤在最外層。 */
    @Test
    fun `an earlier fatal diagnostic stays ahead of a fatal table clear`() = runTest {
        val diagnosticFatal = AbortFatalError()
        val clearFatal = AbortFatalError()
        val fixtures = Fixtures(clearFailure = clearFatal)
        val game = fixtures.openGame()

        val thrown = assertFailsWith<AbortFatalError> { fixtures.useCase.abortAfterFailure(game, "test:broken", UnprintableFailure(diagnosticFatal)) }

        assertSame(diagnosticFatal, thrown)
        assertEquals(listOf<Throwable>(clearFatal), thrown.suppressedExceptions)
        assertNotNull(fixtures.store.getRoom(game.id))
    }

    /** 清桌丟出一般失敗或取消（呼叫端沒有被取消）時，只回報清桌這一步，之後的額外收尾照常執行。 */
    @Test
    fun `a failed or cancelled table clear is reported as that step and later cleanup runs`() = runTest {
        listOf(IllegalStateException("clear failed"), CancellationException("clear cancelled")).forEach { clearFailure ->
            var effectCalls = 0
            val fixtures = Fixtures(effects = GameAbortEffects { _, _, _, _, _ -> effectCalls++ }, clearFailure = clearFailure)
            val game = fixtures.openGame()

            assertTrue(fixtures.useCase.abort(game, "test:broken", "test diagnostic"))

            assertEquals(1, effectCalls)
            assertEquals(
                expected = listOf(RecordingGameFailureDiagnosticsReporter.CleanupFailure(game.id, "clear-removed-match", null, clearFailure)),
                actual = fixtures.diagnostics.cleanupFailures,
            )
            assertNotNull(fixtures.store.getRoom(game.id))
        }
    }

    /** 清桌與額外收尾都丟出嚴重錯誤時，清桌在原本的步驟位置，所以它的錯誤在最外層，額外收尾的錯誤附在其 suppressed 中。 */
    @Test
    fun `a fatal table clear keeps its step position among fatal cleanup failures`() = runTest {
        val clearFatal = AbortFatalError()
        val effectFatal = AbortFatalError()
        val fixtures = Fixtures(effects = GameAbortEffects { _, _, _, _, _ -> throw effectFatal }, clearFailure = clearFatal)
        val game = fixtures.openGame()

        val thrown = assertFailsWith<AbortFatalError> { fixtures.useCase.abort(game, "test:broken", "test diagnostic") }

        assertSame(clearFatal, thrown)
        assertEquals(listOf<Throwable>(effectFatal), thrown.suppressedExceptions)
        assertEquals(emptyList(), fixtures.diagnostics.cleanupFailures)
        assertNotNull(fixtures.store.getRoom(game.id))
    }

    /** 額外收尾期間房間被修改但沒有開新場：照常清桌。 */
    @Test
    fun `a room changed during the abort effects still clears the table`() = runTest {
        lateinit var fixtures: Fixtures
        fixtures = Fixtures(
            effects = GameAbortEffects { _, room, _, _, _ ->
                fixtures.store.updateVenue(room.id) { state -> AuthoritativeStateUpdate(state.copy(rooms = state.rooms.mapValues { it.value.copy(hostId = Uuid.random()) }), Unit) }
            },
        )
        val game = fixtures.openGame()

        assertTrue(fixtures.useCase.abort(game, "test:broken", "test diagnostic"))

        assertEquals(emptyList(), fixtures.diagnostics.cleanupFailures)
        assertEquals(listOf(game.matchId), fixtures.presentation.getRemovedMatchClears(game.id))
    }

    /** 提交後、額外收尾前房間被修改但沒有開新場時，額外收尾與清桌照常執行。 */
    @Test
    fun `a room changed after the commit still runs the venue cleanup`() = runTest {
        var effectCalls = 0
        lateinit var fixtures: Fixtures
        fixtures = Fixtures(effects = GameAbortEffects { _, _, _, _, _ -> effectCalls++ })
        fixtures.venueSync.onSynchronize = { venueId ->
            fixtures.store.updateVenue(venueId) { state -> AuthoritativeStateUpdate(state.copy(rooms = state.rooms.mapValues { it.value.copy(hostId = Uuid.random()) }), Unit) }
        }
        val game = fixtures.openGame()

        assertTrue(fixtures.useCase.abort(game, "test:broken", "test diagnostic"))

        assertEquals(1, effectCalls)
        assertEquals(listOf(game.matchId), fixtures.presentation.getRemovedMatchClears(game.id))
    }

    /** 額外收尾丟出嚴重錯誤時，仍清除舊對局呈現，錯誤在收尾後才往外丟。 */
    @Test
    fun `a fatal effect failure is thrown after the table is cleared`() = runTest {
        val fatal = AbortFatalError()
        val fixtures = Fixtures(effects = GameAbortEffects { _, _, _, _, _ -> throw fatal })
        val game = fixtures.openGame()

        val thrown = assertFailsWith<AbortFatalError> { fixtures.useCase.abort(game, "test:broken", "test diagnostic") }

        assertSame(fatal, thrown)
        assertEquals(listOf(game.matchId), fixtures.presentation.getRemovedMatchClears(game.id))
    }

    /** 額外收尾丟出嚴重錯誤後呼叫端被取消：仍清除舊對局呈現，取消往外傳並附上該錯誤。 */
    @Test
    fun `a fatal effect failure followed by cancellation still clears the table`() = runTest {
        val fatal = AbortFatalError()
        val fixtures = Fixtures(
            effects = GameAbortEffects { _, _, _, _, _ ->
                currentCoroutineContext().cancel()
                throw fatal
            },
        )
        val game = fixtures.openGame()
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
        assertEquals(listOf(game.matchId), fixtures.presentation.getRemovedMatchClears(game.id))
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
        assertEquals(listOf(game.matchId), fixtures.presentation.getRemovedMatchClears(game.id))
    }

    /** 提交通知與額外收尾都丟出嚴重錯誤時，先發生的提交通知錯誤在最外層，額外收尾的錯誤附在其 suppressed 中。 */
    @Test
    fun `a fatal commit notification stays ahead of later fatal cleanup failures`() = runTest {
        val effectFatal = AbortFatalError()
        val fixtures = Fixtures(effects = GameAbortEffects { _, _, _, _, _ -> throw effectFatal })
        val game = fixtures.openGame()
        val commitFatal = AbortFatalError()
        fixtures.store.setCommittedFactsListener(
            listener = object : CommittedFactsListener {
                override fun onCommitted(sequence: Long, facts: CommittedGameFacts) = throw commitFatal

                override fun onReleased(sequence: Long) = Unit
            },
        )

        val thrown = assertFailsWith<AbortFatalError> { fixtures.useCase.abort(game, "test:broken", "test diagnostic") }

        assertSame(commitFatal, thrown)
        assertEquals(listOf<Throwable>(effectFatal), thrown.suppressedExceptions)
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
        assertEquals(listOf(game.matchId), fixtures.presentation.getRemovedMatchClears(game.id))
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
        assertEquals(listOf(game.matchId), fixtures.presentation.getRemovedMatchClears(game.id))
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
            chain.onCommitted(VenueCommitReceipt(venueId = game.id, before = game, after = game, beforeVersion = unrelated, afterVersion = basis.version, kind = VenueWriteKind.REGULAR))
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

        val reloaded = Fixtures(reloadable = true)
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
        fixtures.store.updateVenue(game.id) { state -> AuthoritativeStateUpdate(state.copy(games = state.games - game.id), Unit) }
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
        fixtures.store.updateVenue(oldGame.id) { state -> AuthoritativeStateUpdate(state.copy(games = state.games - oldGame.id), Unit) }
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

    /** 提交後、額外收尾前場地已開始新場次時，額外收尾與清除照常呼叫，清除只交出中止的那一場，新場次不受影響。 */
    @Test
    fun `a new match after the commit still clears only the aborted match`() = runTest {
        var effectCalls = 0
        var reopened: Game? = null
        lateinit var fixtures: Fixtures
        fixtures = Fixtures(effects = GameAbortEffects { _, _, _, _, _ -> effectCalls++ })
        fixtures.venueSync.onSynchronize = { venueId ->
            if (reopened == null) {
                fixtures.store.updateVenue(venueId) { state -> AuthoritativeStateUpdate(state.copy(rooms = state.rooms - venueId), Unit) }
                reopened = fixtures.openGame(tableId = venueId, matchId = Uuid.random())
            }
        }
        val game = fixtures.openGame()

        assertTrue(fixtures.useCase.abort(game, "test:broken", "test diagnostic"))

        assertEquals(1, effectCalls)
        assertEquals(reopened, fixtures.store.getGame(game.id))
        assertEquals(listOf(game.matchId), fixtures.presentation.getRemovedMatchClears(game.id))
        assertEquals(1, fixtures.diagnostics.abortedMatches.size)
    }

    /** 額外收尾期間場地已開始新場次時，清除仍只交出中止的那一場，新場次留著。 */
    @Test
    fun `a new match during the abort effects still clears only the aborted match`() = runTest {
        var reopened: Game? = null
        lateinit var fixtures: Fixtures
        fixtures = Fixtures(
            effects = GameAbortEffects { _, _, _, _, _ ->
                fixtures.store.updateVenue(fixtures.venueId) { state -> AuthoritativeStateUpdate(state.copy(rooms = state.rooms - fixtures.venueId), Unit) }
                reopened = fixtures.openGame(tableId = fixtures.venueId, matchId = Uuid.random())
            },
        )
        val game = fixtures.openGame(tableId = fixtures.venueId)

        assertTrue(fixtures.useCase.abort(game, "test:broken", "test diagnostic"))

        assertEquals(reopened, fixtures.store.getGame(game.id))
        assertEquals(listOf(game.matchId), fixtures.presentation.getRemovedMatchClears(game.id))
    }

    /**
     * 中止先取得場地時，排在它後面的本局收尾排定讀到已移除的對局，不排定，也不向規則要求開窗。
     *
     * 先以一筆寫入佔住場地，讓中止與排定依序排隊，放開後中止先採用。
     */
    @OptIn(ExperimentalCoroutinesApi::class)
    @Test
    fun `a schedule queued behind an abort finds the match gone and opens no window`() = runTest {
        val fixtures = Fixtures()
        val game = fixtures.seedRoundEnd()
        val step = ScheduleRoundConclusionStepUseCase.Step.RoundChange(game, roundEnd, loadGeneration = fixtures.gameRepo.loadGeneration())
        val resolver = RecordingWindowResolver()
        val schedule = fixtures.schedule(resolver = resolver)
        val holderEntered = CompletableDeferred<Unit>()
        val holderRelease = CompletableDeferred<Unit>()
        val holder = launch {
            fixtures.store.venueWrites.write(game.id) {
                holderEntered.complete(Unit)
                holderRelease.await()
            }
        }
        holderEntered.await()

        val aborted = async { fixtures.useCase.abort(game, "test:broken", "test diagnostic") }
        runCurrent()
        val scheduled = async { schedule(game.id, step) }
        runCurrent()
        assertFalse(aborted.isCompleted, "the abort waits behind the holder")
        assertFalse(scheduled.isCompleted, "the schedule waits behind the holder")
        holderRelease.complete(Unit)
        holder.join()

        assertTrue(aborted.await())
        assertEquals(ScheduleRoundConclusionStepUseCase.Result.NotApplicable, scheduled.await())
        assertEquals(0, resolver.begun)
        assertNull(fixtures.store.getGame(game.id))
        assertEquals(1, fixtures.abortFactCount(game))
        assertEquals(0, fixtures.store.venueWrites.registeredVenueCount)
    }

    /**
     * 排定先取得場地時，中止要等排定的寫入結束才會採用；這時對局已經是排定後的版本，中止依它讀到的版本不採用。
     *
     * 排定在取得場地之後、進入權威交易之前停住，這段期間交易鎖是空的，中止只會被場地擋住；放開後排定照常開窗。
     */
    @OptIn(ExperimentalCoroutinesApi::class)
    @Test
    fun `an abort waits for a schedule holding the venue and then finds a newer game`() = runTest {
        val fixtures = Fixtures()
        val game = fixtures.seedRoundEnd()
        val step = ScheduleRoundConclusionStepUseCase.Step.RoundChange(game, roundEnd, loadGeneration = fixtures.gameRepo.loadGeneration())
        val entered = CompletableDeferred<Unit>()
        val release = CompletableDeferred<Unit>()
        val paused = PausingConcludingRepository(fixtures.store, fixtures.gameRepo) {
            entered.complete(Unit)
            release.await()
        }
        val schedule = fixtures.schedule(resolver = AutoWindowResolver, repository = paused)

        val scheduled = async { schedule(game.id, step) }
        entered.await()
        val aborted = async { fixtures.useCase.abort(game, "test:broken", "test diagnostic") }
        runCurrent()

        assertFalse(aborted.isCompleted, "the abort waits while the schedule holds the venue")
        assertEquals(game, fixtures.store.getGame(game.id), "the store is free while the schedule holds the venue")
        release.complete(Unit)

        assertEquals(ScheduleRoundConclusionStepUseCase.Result.Opened, scheduled.await())
        assertFalse(aborted.await())
        val opened = assertNotNull(fixtures.store.getGame(game.id))
        assertEquals(RuleDecisionTiming.ROUND_END, assertNotNull(opened.pendingRuleDecision).timing)
        assertEquals(0, fixtures.abortFactCount(game))
        assertEquals(0, fixtures.store.venueWrites.registeredVenueCount)
    }

    /**
     * 排定開窗時規則違反契約：排定的寫入不採用，放開場地後由正式的中止流程依排定讀到的版本中止，只採用一次，之後沒有留下場地持有。
     *
     * 中止要自己取得同一個場地；在仍持有場地的協程中取得時會立即失敗，中止不會被採用。
     */
    @Test
    fun `a window contract violation aborts after the schedule releases the venue`() = runTest {
        val fixtures = Fixtures()
        val game = fixtures.seedRoundEnd()
        val step = ScheduleRoundConclusionStepUseCase.Step.RoundChange(game, roundEnd, loadGeneration = fixtures.gameRepo.loadGeneration())
        val schedule = fixtures.schedule(resolver = FailingWindowResolver)

        val result = schedule(game.id, step)

        assertEquals(ScheduleRoundConclusionStepUseCase.Result.Aborted(GameAbortReasonIds.RULE_EXECUTION_FAILED), result)
        assertNull(fixtures.store.getGame(game.id))
        assertEquals(1, fixtures.abortFactCount(game))
        assertEquals(game, fixtures.abortedFacts(game).single().previousGame)
        assertEquals(0, fixtures.store.venueWrites.registeredVenueCount)
    }

    /**
     * 換局帶著讀到它時的載入代數。重新載入後，帶著舊代數的換局不排定，即使重新載入後的待完成流程與原本相同；
     * 以版本化讀取取得的新代數則照常排定。
     */
    @Test
    fun `a round change carries the generation of its read across a reload`() = runTest {
        val fixtures = Fixtures(reloadable = true)
        val game = fixtures.seedRoundEnd()
        val before = fixtures.gameRepo.getGameVersioned(game.id)
        fixtures.store.load(fixtures.store.snapshot())
        val after = fixtures.gameRepo.getGameVersioned(game.id)
        val schedule = fixtures.schedule(resolver = AutoWindowResolver)

        assertTrue(after.version.loadGeneration > before.version.loadGeneration)
        assertEquals(before.game, after.game)
        val stale = ScheduleRoundConclusionStepUseCase.Step.RoundChange(game, roundEnd, loadGeneration = before.version.loadGeneration)
        assertEquals(ScheduleRoundConclusionStepUseCase.Result.NotApplicable, schedule(game.id, stale))
        assertEquals(game, fixtures.store.getGame(game.id))
        val current = ScheduleRoundConclusionStepUseCase.Step.RoundChange(checkNotNull(after.game), roundEnd, loadGeneration = after.version.loadGeneration)
        assertEquals(ScheduleRoundConclusionStepUseCase.Result.Opened, schedule(game.id, current))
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
     * @param resolvesRuleModules 中止診斷能否解析規則模組。
     * @param clearFailure 清桌時丟出的失敗。null 時照常清桌。
     * @param reloadable 是否允許測試在對局中途重新載入權威狀態。正式執行階段只在開檔時載入，所以可重新載入的 store 不要求寫入證明。
     */
    internal class Fixtures(
        historyRecordingEnabled: Boolean = false,
        effects: GameAbortEffects = GameAbortEffects.NONE,
        resolvesRuleModules: Boolean = true,
        clearFailure: Throwable? = null,
        reloadable: Boolean = false,
    ) {
        /** 需要事先知道場地時使用的桌子。 */
        val venueId: Uuid = Uuid.random()
        val store = AuthoritativeStateStore(historyRecordingEnabled = historyRecordingEnabled, maxPendingHistoryEvents = 10_000, enforcesVenueWriteProofs = !reloadable)
        val gameRepo = componentValidatedGameRepository(store)
        val diagnostics = RecordingGameFailureDiagnosticsReporter()
        val presentation = FakeGamePresentationPublisher()
        val moduleRegistry = MahjongModuleRegistryImpl().apply { registerBundledRuleModules() }

        /** 退役決策時收到場地同步請求的觀察者同步，可在提交後、額外收尾前寫入。 */
        val venueSync = RecordingObserverVenueSynchronizer()
        val useCase = AbortGameUseCase(
            store = store,
            presentation = FailingClearPresentation(presentation, clearFailure),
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
            return store.updateVenue(game.id) { state ->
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

        fun abortedFacts(game: Game): List<CommittedGameFacts> = committedFacts
            .filter { it.venueId == game.id && it.facts.any { draft -> draft.fact is HistoryFact.MatchAborted } }

        /**
         * 已提交的中止事實筆數，逐筆計算。
         *
         * @param game 對局。
         * @return 這個場地已提交的 [HistoryFact.MatchAborted] 筆數。
         */
        fun abortFactCount(game: Game): Int = abortedFacts(game).sumOf { committed -> committed.facts.count { draft -> draft.fact is HistoryFact.MatchAborted } }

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
                synchronizer = venueSync,
            )
        }
    }
}

/**
 * 讀到對局與版本之後先執行 [afterRead]，再回傳讀到的結果，其餘照 [delegate] 處理。
 *
 * @property delegate 實際保存對局的倉庫。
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

/** 本局收尾排定測試等待中的換局待完成流程。 */
private val roundEnd = PendingGameTransition.BeginRoundEndDecision(instance = 3L)

/**
 * 寫入掛著 [roundEnd] 的日麻新場次，停在第三局的換局之前。
 *
 * @receiver 測試依賴。
 * @return 寫入後的權威對局，包括 store 配發的場次身分。
 */
private suspend fun AbortGameUseCaseTest.Fixtures.seedRoundEnd(): Game {
    val game = Game(
        tableState = FakeTableStateFactory.create(config = RiichiRuleConfig()).copy(roundSerial = 2),
        flowConfig = GameFlowConfig(),
        pendingTransition = roundEnd,
        decisionRevision = roundEnd.instance,
    )
    store.updateVenue(game.id) { state -> AuthoritativeStateUpdate(state.copy(games = state.games + (game.id to game)), Unit) }
    return checkNotNull(store.getGame(game.id))
}

/**
 * 以這組依賴的倉庫與中止流程建立本局收尾排定。
 *
 * @receiver 測試依賴。
 * @param resolver 開窗時使用的規則選擇流程。
 * @param repository 排定使用的倉庫。
 * @return 本局收尾排定。
 */
private fun AbortGameUseCaseTest.Fixtures.schedule(
    resolver: RuleDecisionResolver,
    repository: GameRepository = gameRepo,
): ScheduleRoundConclusionStepUseCase = ScheduleRoundConclusionStepUseCase(
    gameRepository = repository,
    moduleRegistry = moduleRegistry,
    resolverRegistry = RuleDecisionResolverRegistry().apply { register(resolver) },
    abortGameHandler = useCase,
    failurePolicy = ExtensionFailurePolicy.Default,
)

/** 在任何時間點都只建立自動步驟的規則選擇流程。 */
private object AutoWindowResolver : RuleDecisionResolver {
    override val ruleModuleId: String = BuiltInRuleModuleIds.RIICHI

    override fun begin(timing: RuleDecisionTiming, tableState: TableState, ruleModule: MahjongRuleModule<*>) = RuleDecisionStep(
        stepId = "test:auto_${timing.name.lowercase()}",
        stepIndex = 0,
        inputSpecsByPlayerId = emptyMap(),
    )

    override fun resolve(tableState: TableState, decision: PendingRuleDecision, ruleModule: MahjongRuleModule<*>) = RuleDecisionResolution(tableState, null)
}

/** 記下開窗次數、只建立自動步驟的規則選擇流程。 */
private class RecordingWindowResolver : RuleDecisionResolver by AutoWindowResolver {
    /** 已要求開窗的次數。 */
    var begun = 0
        private set

    override fun begin(timing: RuleDecisionTiming, tableState: TableState, ruleModule: MahjongRuleModule<*>): RuleDecisionStep {
        begun++
        return AutoWindowResolver.begin(timing, tableState, ruleModule)
    }
}

/** 開窗時丟出可隔離失敗的規則選擇流程。 */
private object FailingWindowResolver : RuleDecisionResolver {
    override val ruleModuleId: String = BuiltInRuleModuleIds.RIICHI

    override fun begin(timing: RuleDecisionTiming, tableState: TableState, ruleModule: MahjongRuleModule<*>): RuleDecisionStep = throw IllegalStateException("broken window")

    override fun resolve(tableState: TableState, decision: PendingRuleDecision, ruleModule: MahjongRuleModule<*>) = RuleDecisionResolution(tableState, null)
}

/**
 * 收尾寫入先自己取得場地，在進入權威交易之前執行 [beforeTransaction]，再帶著這次持有交給 [delegate]。
 *
 * @property store [delegate] 使用的權威儲存。
 * @property delegate 實際保存對局的倉庫。
 * @property beforeTransaction 持有場地、交易鎖仍空著時執行，可在這裡停住寫入。
 */
private class PausingConcludingRepository(
    private val store: AuthoritativeStateStore,
    private val delegate: GameRepository,
    private val beforeTransaction: suspend () -> Unit,
) : GameRepository by delegate {
    override suspend fun <T> updateGameConcluding(
        gameId: Uuid,
        history: (Game?, Game?, T) -> List<HistoryEventDraft>,
        source: RoundConclusionWriteSource,
        afterReleased: (Game?, T) -> (() -> Unit)?,
        afterUnchanged: (Game?, T) -> (() -> Unit)?,
        exhaustedWall: (T) -> GameError.WallExhausted?,
        held: VenueWriteProof?,
        block: suspend (Game?) -> Pair<Game?, T>,
    ): ConcludingWrite<T> {
        check(held == null) { "The paused write acquires the venue itself" }
        return store.writeVenue(gameId) { proof ->
            beforeTransaction()
            delegate.updateGameConcluding(
                gameId = gameId,
                history = history,
                source = source,
                afterReleased = afterReleased,
                afterUnchanged = afterUnchanged,
                exhaustedWall = exhaustedWall,
                held = proof,
                block = block,
            )
        }
    }
}
