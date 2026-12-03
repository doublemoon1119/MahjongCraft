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
import com.doublemoon1119.mahjongcraft.flow.common.game.repository.GameSnapshotRepository
import com.doublemoon1119.mahjongcraft.flow.common.room.model.internal.JoinReason
import com.doublemoon1119.mahjongcraft.flow.server.game.policy.GameVisibilityPolicyImpl
import com.doublemoon1119.mahjongcraft.flow.server.game.service.DecisionTimerSynchronizationService
import com.doublemoon1119.mahjongcraft.flow.server.game.service.GameAbortEffects
import com.doublemoon1119.mahjongcraft.flow.server.game.service.GameDecisionAuthorityResolver
import com.doublemoon1119.mahjongcraft.flow.server.game.service.GameDecisionAvailabilityService
import com.doublemoon1119.mahjongcraft.flow.server.game.service.GameDecisionTimerManager
import com.doublemoon1119.mahjongcraft.flow.server.game.service.PlayerDecisionTimerFactory
import com.doublemoon1119.mahjongcraft.flow.server.game.service.WinPresentationHandoff
import com.doublemoon1119.mahjongcraft.flow.server.state.AuthoritativeStateStore
import com.doublemoon1119.mahjongcraft.flow.server.state.AuthoritativeStateUpdate
import com.doublemoon1119.mahjongcraft.flow.server.state.CommittedFactsListener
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
        assertTrue(fixtures.presentation.werePlayerTilesCleared(game.id))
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
        assertNotNull(fixtures.store.getRoom(game.id))
        assertNull(fixtures.gameSnapshots.getSnapshot(game.id, game.roomPlayerIds.first()))
        assertTrue(fixtures.presentation.werePlayerTilesCleared(game.id))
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
     */
    private class Fixtures(
        historyRecordingEnabled: Boolean = false,
        effects: GameAbortEffects = GameAbortEffects.NONE,
        checksCancellationOnSnapshotRemoval: Boolean = false,
        resolvesRuleModules: Boolean = true,
        beforeJoin: suspend (Uuid) -> Unit = {},
        beforeRoomSnapshot: suspend (Uuid) -> Unit = {},
        beforeGameSnapshotRemoval: suspend (Uuid) -> Unit = {},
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
            gameSnapshots = HookedGameSnapshots(
                delegate = if (checksCancellationOnSnapshotRemoval) CancellationCheckingGameSnapshots(gameSnapshots) else gameSnapshots,
                beforeRemoval = beforeGameSnapshotRemoval,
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
