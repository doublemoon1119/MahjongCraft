package com.doublemoon1119.mahjongcraft.platform.minecraft.mod.server.game.debug.scenario

import com.doublemoon1119.mahjongcraft.flow.common.game.history.HistoryEventDraft
import com.doublemoon1119.mahjongcraft.flow.common.game.history.platform.HistoryRecordingDecision
import com.doublemoon1119.mahjongcraft.flow.common.game.history.platform.HistoryRecordingState
import com.doublemoon1119.mahjongcraft.flow.common.game.model.Game
import com.doublemoon1119.mahjongcraft.flow.common.game.model.GameConfig
import com.doublemoon1119.mahjongcraft.flow.common.game.model.InterruptedDecisionBase
import com.doublemoon1119.mahjongcraft.flow.common.game.model.PlayerDecisionIdentity
import com.doublemoon1119.mahjongcraft.flow.common.game.model.PlayerDecisionPhase
import com.doublemoon1119.mahjongcraft.flow.common.game.model.RuleDecisionTiming
import com.doublemoon1119.mahjongcraft.flow.common.result.Outcome
import com.doublemoon1119.mahjongcraft.flow.common.room.model.platform.Room
import com.doublemoon1119.mahjongcraft.flow.common.room.model.platform.RoomError
import com.doublemoon1119.mahjongcraft.flow.common.time.MonotonicClock
import com.doublemoon1119.mahjongcraft.flow.server.game.abort.GameAbortHandler
import com.doublemoon1119.mahjongcraft.flow.server.game.decision.DecisionTimerHold
import com.doublemoon1119.mahjongcraft.flow.server.game.decision.GameDecisionAuthorityResolver
import com.doublemoon1119.mahjongcraft.flow.server.game.decision.GameDecisionAvailabilityService
import com.doublemoon1119.mahjongcraft.flow.server.game.decision.GameDecisionTimerManager
import com.doublemoon1119.mahjongcraft.flow.server.game.decision.PlayerDecisionTimerFactory
import com.doublemoon1119.mahjongcraft.flow.server.game.repository.GameRepository
import com.doublemoon1119.mahjongcraft.flow.server.game.ruledecision.BeginRuleDecisionUseCase
import com.doublemoon1119.mahjongcraft.flow.server.game.ruledecision.RuleDecisionResolverRegistry
import com.doublemoon1119.mahjongcraft.flow.server.membership.repository.PlayerMembershipRepositoryImpl
import com.doublemoon1119.mahjongcraft.flow.server.room.repository.RoomRepositoryImpl
import com.doublemoon1119.mahjongcraft.flow.server.state.AuthoritativeStateSnapshot
import com.doublemoon1119.mahjongcraft.flow.server.state.AuthoritativeStateStore
import com.doublemoon1119.mahjongcraft.flow.server.state.AuthoritativeStateUpdate
import com.doublemoon1119.mahjongcraft.flow.server.state.venue.UnavailableVenueWrite
import com.doublemoon1119.mahjongcraft.flow.server.state.venue.VenueWriteProof
import com.doublemoon1119.mahjongcraft.logic.module.BuiltInAutomaticControlIds
import com.doublemoon1119.mahjongcraft.logic.table.TurnPhase
import com.doublemoon1119.mahjongcraft.platform.minecraft.environment.MinecraftEnvironment
import com.doublemoon1119.mahjongcraft.platform.minecraft.mod.MinecraftTestBootstrap
import com.doublemoon1119.mahjongcraft.platform.minecraft.mod.server.event.GameEventExclusions
import com.doublemoon1119.mahjongcraft.platform.minecraft.mod.server.event.busy.TablePresentationBusyTracker
import com.doublemoon1119.mahjongcraft.platform.minecraft.mod.server.event.context.StorePresentationMatchLookup
import com.doublemoon1119.mahjongcraft.platform.minecraft.mod.server.event.ownership.TrackerGamePresentationBusyGate
import com.doublemoon1119.mahjongcraft.platform.minecraft.mod.server.event.state.PresentationBatchResult
import com.doublemoon1119.mahjongcraft.platform.minecraft.mod.server.event.state.TableActivations
import com.doublemoon1119.mahjongcraft.platform.minecraft.mod.server.game.debug.command.testDebugWorldCommands
import com.doublemoon1119.mahjongcraft.platform.minecraft.room.GameConfigPresentationRegistryImpl
import com.doublemoon1119.mahjongcraft.platform.minecraft.server.game.debug.scenario.DebugGameScenarioLoadResult
import com.doublemoon1119.mahjongcraft.platform.minecraft.server.game.debug.scenario.DebugGameScenarioResult
import com.doublemoon1119.mahjongcraft.platform.minecraft.table.space.TableLocationRegistry
import com.doublemoon1119.mahjongcraft.rules.taiwan.flow.server.TaiwanFlowerRuleDecisionResolver
import com.doublemoon1119.mahjongcraft.rules.testing.bundledCoreExtensionRegistries
import com.doublemoon1119.mahjongcraft.rules.testing.testServerSessionAuthority
import com.doublemoon1119.mahjongcraft.testing.flow.common.game.repository.componentValidatedGameRepository
import com.doublemoon1119.mahjongcraft.testing.flow.common.game.service.FakeGamePresentationBusyGate
import com.doublemoon1119.mahjongcraft.testing.flow.common.game.service.FakeGamePresentationPublisher
import com.doublemoon1119.mahjongcraft.testing.flow.server.observer.RecordingObserverVenueSynchronizer
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.CoroutineStart
import kotlinx.coroutines.Job
import kotlinx.coroutines.async
import kotlinx.coroutines.launch
import kotlinx.coroutines.runBlocking
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertIs
import kotlin.test.assertNotEquals
import kotlin.test.assertNotNull
import kotlin.test.assertNull
import kotlin.test.assertSame
import kotlin.test.assertTrue
import kotlin.test.fail
import kotlin.time.Duration
import kotlin.time.Duration.Companion.hours
import kotlin.time.Duration.Companion.minutes
import kotlin.time.Duration.Companion.seconds
import kotlin.uuid.Uuid

/** [DebugGameScenarioLoader] 走權威儲存載入完整開局情境，被別的情境取代時整個指令停止。 */
class DebugGameScenarioLoaderTest {
    init {
        MinecraftTestBootstrap.ensure()
    }

    /** 單獨載入莊家起手有花的情境：以實際採用的對局提交呈現，權威儲存指派身分後仍以重讀的局面開啟局首選擇，載入器再交接計時並同步場地。 */
    @Test
    fun `a dealer flower load opens the round-start decision`() = runBlocking {
        val fixture = Fixture()
        val before = fixture.storedGame()

        val result = fixture.loader.load(fixture.invokerId, DEALER_FLOWER)

        assertEquals(DebugGameScenarioLoadResult.Success(DEALER_FLOWER), result)
        val admitted = fixture.presenter.admitted.single()
        assertNotEquals(before.matchId, admitted.matchId)
        assertEquals(listOf(before.matchId), fixture.publisher.getRemovedMatchClears(fixture.tableId))
        assertEquals(0L, admitted.openingGeneration)
        val decision = assertNotNull(fixture.storedGame().pendingRuleDecision)
        assertEquals(RuleDecisionTiming.ROUND_START, decision.timing)
        assertEquals(listOf(RecordingObserverVenueSynchronizer.Synchronization(fixture.tableId, correctDecision = false)), fixture.venueSynchronizer.synchronizations)
    }

    /** 載入的整批呈現提交時，同一牌桌的另一筆寫入排在後面：那筆寫入在整批提交之後才取得場地，載入照常完成。 */
    @Test
    fun `a writer queued during the load admission runs after the whole batch`() = runBlocking {
        val fixture = Fixture()
        val order = mutableListOf<String>()
        var writer: Job? = null
        fixture.presenter.onAdmit = {
            order += "admitted"
            val queued = launch(start = CoroutineStart.UNDISPATCHED) {
                fixture.write { it }
                order += "writer"
            }
            assertTrue(queued.isActive, "The writer waits for the load's venue hold")
            writer = queued
        }

        val result = fixture.loader.load(fixture.invokerId, DEALER_FLOWER)
        checkNotNull(writer).join()

        assertEquals(DebugGameScenarioLoadResult.Success(DEALER_FLOWER), result)
        assertEquals(listOf("admitted", "writer"), order)
    }

    /** 換上的同一次提交讓被換掉的那一場以未完成結束，情境的新場次沒有開場事實而不記錄。 */
    @Test
    fun `the replaced match ends unfinished and the scenario match is not recorded`() = runBlocking {
        val fixture = Fixture(recordsHistory = true)
        val matchId = fixture.storedGame().matchId
        assertEquals(HistoryRecordingDecision.RECORDING, fixture.recordingDecision(matchId))

        val result = fixture.loader.load(fixture.invokerId, DEALER_FLOWER)

        assertEquals(DebugGameScenarioLoadResult.Success(DEALER_FLOWER), result)
        val scenarioMatchId = fixture.storedGame().matchId
        assertNotEquals(matchId, scenarioMatchId)
        val recording = fixture.store.snapshot().historyRecordingState
        assertEquals(false, assertNotNull(recording.terminalByMatchId[matchId]).completed)
        assertEquals(HistoryRecordingDecision.EXCLUDED_NO_OPENING, recording.decisionsByMatchId[scenarioMatchId])
        assertTrue(fixture.exclusions.contains(matchId) && fixture.exclusions.contains(scenarioMatchId))
    }

    /** 對局進行中時恢復載入直接換上，不重開。 */
    @Test
    fun `recover loads directly while the match is running`() = runBlocking {
        val fixture = Fixture()
        val request = fixture.accept(DEALER_FLOWER) { _, _, _ -> fail("A running match must not be restarted") }

        val result = fixture.recovery.load(request)

        assertEquals(DebugScenarioRecoveryResult.Loaded(DEALER_FLOWER, restartedMatchId = null), result)
    }

    /** 等待中這一場結束回房時，以指定座位重開再換上。 */
    @Test
    fun `recover restarts after the match returns to its room`() = runBlocking {
        val fixture = Fixture()
        val original = fixture.storedGame()
        val request = fixture.accept(DEALER_FLOWER, seat = 1) { seatOrder, matchId, expectedRoom ->
            assertEquals(fixture.invokerId, seatOrder[1])
            assertEquals(original.matchId, expectedRoom.lastMatchId)
            assertTrue(fixture.exclusions.contains(matchId), "The new match must be excluded before it starts")
            fixture.startMatch(original, matchId, seatOrder)
            Outcome.Success(fixture.tableId)
        }
        fixture.returnToRoom()

        val result = assertIs<DebugScenarioRecoveryResult.Loaded>(fixture.recovery.load(request))

        val restarted = assertNotNull(result.restartedMatchId)
        val scenarioMatchId = fixture.storedGame().matchId
        assertNotEquals(restarted, scenarioMatchId)
        assertTrue(fixture.exclusions.contains(restarted) && fixture.exclusions.contains(scenarioMatchId))
    }

    /** 受理時已在房間：重開再換上。 */
    @Test
    fun `recover restarts when accepted at the room`() = runBlocking {
        val fixture = Fixture()
        val original = fixture.storedGame()
        fixture.returnToRoom()
        var starts = 0
        val request = fixture.accept(DEALER_FLOWER) { seatOrder, matchId, _ ->
            starts++
            fixture.startMatch(original, matchId, seatOrder)
            Outcome.Success(fixture.tableId)
        }

        val result = assertIs<DebugScenarioRecoveryResult.Loaded>(fixture.recovery.load(request))

        assertEquals(1, starts)
        assertNotNull(result.restartedMatchId)
        assertNotEquals(result.restartedMatchId, fixture.storedGame().matchId)
    }

    /** 重開的一場在換上前又結束時再重開一次。 */
    @Test
    fun `recover restarts again when the restarted match ends before the load`() = runBlocking {
        val fixture = Fixture()
        val original = fixture.storedGame()
        fixture.returnToRoom()
        val started = mutableListOf<Uuid>()
        val request = fixture.accept(DEALER_FLOWER) { seatOrder, matchId, expectedRoom ->
            assertEquals(started.lastOrNull() ?: original.matchId, expectedRoom.lastMatchId)
            started += matchId
            fixture.startMatch(original, matchId, seatOrder)
            if (started.size == 1) fixture.returnToRoom()
            Outcome.Success(fixture.tableId)
        }

        val result = assertIs<DebugScenarioRecoveryResult.Loaded>(fixture.recovery.load(request))

        assertEquals(2, started.size)
        assertEquals(started.last(), result.restartedMatchId)
    }

    /** 開局被拒：不重試，撤銷預先的排除。 */
    @Test
    fun `recover fails without retrying when the start is rejected`() = runBlocking {
        val fixture = Fixture()
        fixture.returnToRoom()
        val attempted = mutableListOf<Uuid>()
        val request = fixture.accept(DEALER_FLOWER) { _, matchId, _ ->
            attempted += matchId
            Outcome.Error(RoomError.RoomLayoutConflict(fixture.tableId))
        }

        assertIs<DebugScenarioRecoveryResult.Rejected>(fixture.recovery.load(request))

        assertEquals(1, attempted.size)
        assertFalse(fixture.exclusions.contains(attempted.single()))
        assertNull(fixture.store.getGame(fixture.tableId))
    }

    /** 中間有人開完另一場時不重開。 */
    @Test
    fun `recover refuses a room whose last match is another one`() = runBlocking {
        val fixture = Fixture()
        val original = fixture.storedGame()
        val request = fixture.accept(DEALER_FLOWER) { _, _, _ -> fail("Another match's room must not be restarted") }
        fixture.returnToRoom()
        fixture.startMatch(original, Uuid.random(), original.roomPlayerIds)
        fixture.returnToRoom()

        val result = fixture.recovery.load(request)

        assertIs<DebugScenarioRecoveryResult.Rejected>(result, result.toString())
        assertNull(fixture.store.getGame(fixture.tableId))
    }

    /** 另一筆載入先換上時拒絕，不再換上。 */
    @Test
    fun `recover refuses once another load replaced the game`() = runBlocking {
        val fixture = Fixture()
        val request = fixture.accept(DEALER_FLOWER) { _, _, _ -> fail("A running match must not be restarted") }
        assertEquals(DebugGameScenarioLoadResult.Success(DEALER_FLOWER), fixture.loader.load(fixture.invokerId, DEALER_FLOWER))
        val loaded = fixture.storedGame()

        assertIs<DebugScenarioRecoveryResult.Rejected>(fixture.recovery.load(request))
        assertEquals(loaded, fixture.storedGame())
    }

    /** 開局被採用後才到期：回報開出的場次，不換上。 */
    @Test
    fun `recover reports the started match when the deadline passes after the start`() = runBlocking {
        val fixture = Fixture()
        val original = fixture.storedGame()
        fixture.returnToRoom()
        val request = fixture.accept(DEALER_FLOWER) { seatOrder, matchId, _ ->
            fixture.startMatch(original, matchId, seatOrder)
            fixture.now = 1.hours
            Outcome.Success(fixture.tableId)
        }

        val result = assertIs<DebugScenarioRecoveryResult.Rejected>(fixture.recovery.load(request))

        val started = fixture.storedGame()
        assertTrue(started.matchId.toString() in result.reason, result.reason)
        assertEquals(original.openingGeneration, started.openingGeneration)
    }

    /** 換上的交易內到期時不寫入。 */
    @Test
    fun `an expected load past its deadline does not write`() = runBlocking {
        val fixture = Fixture()
        val before = fixture.storedGame()
        fixture.insideUpdate = { fixture.now = 1.minutes }

        val result = fixture.loader.loadExpecting(
            playerId = fixture.invokerId,
            scenarioId = DEALER_FLOWER,
            tableId = fixture.tableId,
            expected = ExpectedLoad(before.matchId, fixture.loader.loadSerial(fixture.tableId)),
            deadline = 1.minutes,
        )

        assertIs<ExpectedLoadResult.Rejected>(result)
        assertEquals(before, fixture.storedGame())
    }

    /** 建立情境期間到期：不寫入，也不排除原本的場次。 */
    @Test
    fun `an expected load that expires while building the scenario does not write`() = runBlocking {
        val fixture = Fixture()
        val before = fixture.storedGame()
        var buildStarted = 0
        fixture.insideUpdate = { buildStarted = fixture.clockReads }
        // 交易內第一次讀取是建立前的檢查，第二次是建立之後的檢查。
        fixture.timeline = { read -> if (buildStarted > 0 && read > buildStarted + 1) 1.minutes else Duration.ZERO }

        val result = fixture.loader.loadExpecting(
            playerId = fixture.invokerId,
            scenarioId = DEALER_FLOWER,
            tableId = fixture.tableId,
            expected = ExpectedLoad(before.matchId, fixture.loader.loadSerial(fixture.tableId)),
            deadline = 1.minutes,
        )

        assertIs<ExpectedLoadResult.Rejected>(result)
        assertEquals(before, fixture.storedGame())
        assertFalse(fixture.exclusions.contains(before.matchId))
    }

    /** 換上之後提交呈現丟出例外：回報為已換上、之後失敗，不當作沒有換上。 */
    @Test
    fun `an expected load whose presentation admission throws reports the installed scenario`() = runBlocking {
        val fixture = Fixture()
        val before = fixture.storedGame()
        fixture.presenter.onAdmit = { error("The presentation could not be admitted") }

        val result = fixture.loader.loadExpecting(
            playerId = fixture.invokerId,
            scenarioId = DEALER_FLOWER,
            tableId = fixture.tableId,
            expected = ExpectedLoad(before.matchId, fixture.loader.loadSerial(fixture.tableId)),
            deadline = 1.minutes,
        )

        assertIs<DebugGameScenarioLoadResult.Rejected>(assertIs<ExpectedLoadResult.Loaded>(result).result)
        assertNotEquals(before.matchId, fixture.storedGame().matchId)
    }

    /** 重開並換上之後呈現失敗：回報註明情境已換上與重開的場次。 */
    @Test
    fun `recover reports the installed scenario when its presentation fails`() = runBlocking {
        val fixture = Fixture()
        val original = fixture.storedGame()
        fixture.returnToRoom()
        fixture.presenter.outcome = { PresentationBatchResult.FAILED }
        var restarted: Uuid? = null
        val request = fixture.accept(DEALER_FLOWER) { seatOrder, matchId, _ ->
            restarted = matchId
            fixture.startMatch(original, matchId, seatOrder)
            Outcome.Success(fixture.tableId)
        }

        val result = assertIs<DebugScenarioRecoveryResult.Rejected>(fixture.recovery.load(request))

        assertTrue("installed" in result.reason && checkNotNull(restarted).toString() in result.reason, result.reason)
        assertFalse("not loaded" in result.reason, result.reason)
        assertNotEquals(restarted, fixture.storedGame().matchId)
    }

    /** 開局的結果不明（開局工作丟出例外）：回報可能已開出的場次，保留預先的排除。 */
    @Test
    fun `recover reports a start whose result is unknown`() = runBlocking {
        val fixture = Fixture()
        fixture.returnToRoom()
        var attempted: Uuid? = null
        val request = fixture.accept(DEALER_FLOWER) { _, matchId, _ ->
            attempted = matchId
            error("The start job failed")
        }

        val result = assertIs<DebugScenarioRecoveryResult.Rejected>(fixture.recovery.load(request))

        val matchId = checkNotNull(attempted)
        assertTrue(matchId.toString() in result.reason, result.reason)
        assertTrue(fixture.exclusions.contains(matchId))
    }

    /** 指令樹在 `load <情境>` 之後有 `recover <座位>`。 */
    @Test
    fun `the load command takes a recover seat`() {
        val load = DebugScenarioCommand.build(commands = testDebugWorldCommands(), registry = DebugGameScenarioRegistry())
            .build().getChild(DebugScenarioCommand.LOAD_SUBCOMMAND)
        val scenario = load.getChild(DebugScenarioCommand.SCENARIO_ID_ARGUMENT)
        val seat = assertNotNull(scenario.getChild(DebugScenarioCommand.RECOVER_SUBCOMMAND)?.getChild(DebugScenarioCommand.SEAT_ARGUMENT))
        assertNotNull(seat.command)
    }

    /**
     * 壓力重播的每一次重複都換上新的一場，以那一次實際採用的對局提交呈現。
     *
     * 每次提交呈現時，牌桌的忙碌標記屬於那一次的場次，且只有一個；重播結束後放開。
     */
    @Test
    fun `each stress replay presents its own new match`() = runBlocking {
        val fixture = Fixture()
        val before = fixture.storedGame()
        val pendingAtAdmission = mutableListOf<Int>()
        fixture.presenter.onAdmit = { pendingAtAdmission += fixture.busyTracker.pendingOperations(fixture.tableId).size }

        val result = fixture.loader.stress(fixture.invokerId, DEALER_FLOWER, presentationCount = 3)

        assertEquals(DebugGameScenarioLoadResult.Success(DEALER_FLOWER, 3), result)
        val matchIds = fixture.presenter.admitted.map(Game::matchId)
        assertEquals(3, (matchIds + before.matchId).distinct().size - 1)
        assertEquals(listOf(0L, 0L, 0L), fixture.presenter.admitted.map(Game::openingGeneration))
        assertEquals(matchIds.last(), fixture.storedGame().matchId)
        assertEquals(listOf(1, 1, 1), pendingAtAdmission)
        assertEquals(listOf(before.matchId) + matchIds.dropLast(1), fixture.publisher.getRemovedMatchClears(fixture.tableId))
        assertTrue(fixture.busyTracker.pendingOperations(fixture.tableId).isEmpty())
    }

    /** 重播之間別的情境換上新的一場，或對局有公開或不公開的其他寫入：不再重播、不開局首選擇、不同步，對局維持別人寫入的那一個。 */
    @Test
    fun `a stress replay stops when another write changed the game`() = runBlocking {
        val writes = listOf<Pair<String, (Game) -> Game>>(
            "matchId" to { current -> current.copy(matchId = Uuid.random()) },
            "tableState" to { current -> current.copy(tableState = current.tableState.copy(comboCount = current.tableState.comboCount + 1)) },
            "inactiveRoundStreak" to { current -> current.copy(inactiveRoundStreak = current.inactiveRoundStreak + 1) },
        )
        writes.forEach { (changedPart, change) ->
            val fixture = Fixture()
            var written: Game? = null
            fixture.presenter.outcome = { call ->
                if (call == 1) written = fixture.write(change)
                PresentationBatchResult.COMPLETED
            }

            val result = fixture.loader.stress(fixture.invokerId, DEALER_FLOWER, presentationCount = 3)

            assertEquals(
                expected = DebugGameScenarioLoadResult.Rejected("The game moved on before the scenario was presented again; changed: $changedPart"),
                actual = result,
            )
            assertEquals(1, fixture.presenter.admitted.size)
            assertSame(assertNotNull(written), fixture.storedGame())
            assertTrue(fixture.venueSynchronizer.synchronizations.isEmpty())
        }
    }

    /**
     * 壓力重播從第一次載入的提交到最後一次重建結束，經由正式的忙碌判斷，牌桌對其他人一直算忙碌，結束後不再忙碌。
     *
     * - 第一次提交整批呈現時（仍在載入的場地寫入持有內）就已經忙碌。
     * - 每一批等結果時與兩批之間都忙碌。
     * - 開局首的規則選擇之前（重讀場地對局時）已不再忙碌。
     */
    @Test
    fun `a stress replay keeps the table busy for others from the first admission to the last rebuild`() = runBlocking {
        val fixture = Fixture()
        val gate = TrackerGamePresentationBusyGate(fixture.busyTracker, TableActivations.UNTRACKED)
        val busyAtAdmissions = mutableListOf<Boolean>()
        val busyDuringBatches = mutableListOf<Boolean>()
        fixture.presenter.onAdmit = { busyAtAdmissions += gate.isBusy(fixture.tableId) }
        fixture.presenter.outcome = { _ ->
            busyDuringBatches += gate.isBusy(fixture.tableId)
            PresentationBatchResult.COMPLETED
        }
        val busyAtReReads = mutableListOf<Boolean>()
        fixture.afterReRead = { busyAtReReads += gate.isBusy(fixture.tableId) }

        val result = fixture.loader.stress(fixture.invokerId, DEALER_FLOWER, presentationCount = 3)

        assertEquals(DebugGameScenarioLoadResult.Success(DEALER_FLOWER, 3), result)
        assertEquals(listOf(true, true, true), busyAtAdmissions)
        assertEquals(listOf(true, true, true), busyDuringBatches)
        assertTrue(busyAtReReads.isNotEmpty())
        assertTrue(busyAtReReads.none { it }, "busy at re-reads: $busyAtReReads")
        assertFalse(gate.isBusy(fixture.tableId))
    }

    /** 單次載入不取得壓力重播的忙碌標記。 */
    @Test
    fun `a single load takes no stress hold`() = runBlocking {
        val fixture = Fixture()
        val operations = mutableListOf<List<String>>()
        fixture.presenter.onAdmit = { operations += fixture.busyTracker.pendingOperations(fixture.tableId) }
        fixture.presenter.outcome = { _ ->
            operations += fixture.busyTracker.pendingOperations(fixture.tableId)
            PresentationBatchResult.COMPLETED
        }

        fixture.loader.load(fixture.invokerId, DEALER_FLOWER)

        assertEquals(listOf(emptyList(), emptyList()), operations)
    }

    /** 第一次提交整批呈現失敗時，已在載入寫入內取得的忙碌標記同樣釋放。 */
    @Test
    fun `a stress replay whose first admission fails frees the table`() = runBlocking {
        val fixture = Fixture()
        fixture.presenter.onAdmit = { error("admission failed") }

        val result = fixture.loader.stress(fixture.invokerId, DEALER_FLOWER, presentationCount = 2)

        assertEquals(DebugGameScenarioLoadResult.Rejected("admission failed"), result)
        assertTrue(fixture.busyTracker.pendingOperations(fixture.tableId).isEmpty())
    }

    /** 重播之間被拒絕時同樣釋放忙碌標記。 */
    @Test
    fun `a rejected stress replay frees the table`() = runBlocking {
        val fixture = Fixture()
        fixture.presenter.outcome = { call ->
            if (call == 1) fixture.write { current -> current.copy(inactiveRoundStreak = current.inactiveRoundStreak + 1) }
            PresentationBatchResult.COMPLETED
        }

        val result = fixture.loader.stress(fixture.invokerId, DEALER_FLOWER, presentationCount = 2)

        assertIs<DebugGameScenarioLoadResult.Rejected>(result)
        assertFalse(fixture.busyTracker.isBusy(fixture.tableId))
    }

    /** 重播之間對局被移除：不再重播，回報對局已移除。 */
    @Test
    fun `a stress replay stops when the game was removed`() = runBlocking {
        val fixture = Fixture()
        fixture.presenter.outcome = { call ->
            if (call == 1) fixture.gameRepository.removeTableState(fixture.tableId)
            PresentationBatchResult.COMPLETED
        }

        val result = fixture.loader.stress(fixture.invokerId, DEALER_FLOWER, presentationCount = 2)

        assertEquals(
            expected = DebugGameScenarioLoadResult.Rejected("The game moved on before the scenario was presented again; changed: game removed"),
            actual = result,
        )
        assertEquals(1, fixture.presenter.admitted.size)
    }

    /** 比較時不看計時狀態，其他屬性依宣告順序回報。 */
    @Test
    fun `changed parts skip the timer state and list the other parts in order`() = runBlocking {
        val fixture = Fixture()
        val game = fixture.storedGame()
        val interrupted = InterruptedDecisionBase(
            decision = PlayerDecisionIdentity(
                matchId = game.matchId,
                roundSerial = game.tableState.roundSerial,
                openingGeneration = game.openingGeneration,
                phase = PlayerDecisionPhase.OWN_TURN,
                occasionId = null,
                ownTurnRevision = 0L,
            ),
            base = 2.seconds,
        )
        val timerOnly = game.copy(
            remainingReserveByPlayerId = game.remainingReserveByPlayerId.mapValues { 1.seconds },
            interruptedBaseByPlayerId = mapOf(fixture.invokerId to interrupted),
            offlinePauseElapsed = 3.seconds,
            decisionRevision = game.decisionRevision + 1L,
        )
        assertNotEquals(game.interruptedBaseByPlayerId, timerOnly.interruptedBaseByPlayerId)
        val changed = timerOnly.copy(
            forcedAutoPlayPlayerIds = setOf(fixture.invokerId),
            openingGeneration = game.openingGeneration + 1L,
        )

        assertEquals(emptyList(), timerOnly.changedPartsExceptTimerState(game))
        assertEquals(listOf("forcedAutoPlayPlayerIds", "openingGeneration"), changed.changedPartsExceptTimerState(game))
    }

    /** 重播之間只有計時狀態被寫入（例如計時暫停）：照常重播，下一次以寫入後的對局換上新開局，計時狀態保留。 */
    @Test
    fun `a stress replay continues over a timer-only write`() = runBlocking {
        val fixture = Fixture()
        val reserve = 7.seconds
        fixture.presenter.outcome = { call ->
            if (call == 1) {
                fixture.write { current -> current.copy(remainingReserveByPlayerId = current.remainingReserveByPlayerId.mapValues { reserve }) }
            }
            PresentationBatchResult.COMPLETED
        }

        val result = fixture.loader.stress(fixture.invokerId, DEALER_FLOWER, presentationCount = 2)

        assertEquals(DebugGameScenarioLoadResult.Success(DEALER_FLOWER, 2), result)
        assertEquals(2, fixture.presenter.admitted.size)
        assertTrue(fixture.presenter.admitted.last().remainingReserveByPlayerId.values.all { it == reserve })
    }

    /** 整批呈現沒有成功：依結果回覆，不開局首選擇，不同步。 */
    @Test
    fun `an unsuccessful presentation rejects the load without a decision`() = runBlocking {
        val expected = mapOf(
            PresentationBatchResult.REJECTED to "The presentation queue is closed",
            PresentationBatchResult.ADMISSION_FAILED to "The scenario presentation could not be queued; load the scenario again",
            PresentationBatchResult.NOT_STARTED to "The scenario presentation stopped before it started; load the scenario again",
            PresentationBatchResult.CANCELLED to "The scenario presentation was cancelled; load the scenario again",
            PresentationBatchResult.FAILED to "The scenario presentation failed; load the scenario again",
        )
        expected.forEach { (outcome, reason) ->
            val fixture = Fixture()
            fixture.presenter.outcome = { outcome }

            val result = fixture.loader.load(fixture.invokerId, DEALER_FLOWER)

            assertEquals(DebugGameScenarioLoadResult.Rejected(reason), result)
            assertNull(fixture.storedGame().pendingRuleDecision)
            assertTrue(fixture.venueSynchronizer.synchronizations.isEmpty())
        }
    }

    /** 提交時場地已不是這次採用的開局：不提交，回覆被取代，不開局首選擇。 */
    @Test
    fun `a superseded admission rejects the load`() = runBlocking {
        val fixture = Fixture()
        fixture.presenter.superseded = true

        val result = fixture.loader.load(fixture.invokerId, DEALER_FLOWER)

        assertEquals(DebugGameScenarioLoadResult.Rejected("The table moved on before the scenario was presented"), result)
        assertNull(fixture.storedGame().pendingRuleDecision)
        assertTrue(fixture.venueSynchronizer.synchronizations.isEmpty())
    }

    /** 呈現後重讀到這一局、開窗前別的情境換上新的一場：交易拒絕舊依據，新開局不開局首選擇，指令不同步。 */
    @Test
    fun `a load replaced between the re-read and the window stops`() = runBlocking {
        val fixture = Fixture()
        var replacement: Game? = null
        fixture.afterReRead = { replacement = fixture.replaceWithNewMatch() }

        val result = fixture.loader.load(fixture.invokerId, DEALER_FLOWER)

        assertEquals(DebugGameScenarioLoadResult.Rejected("The table moved on before the round-start decision opened"), result)
        assertNull(fixture.storedGame().pendingRuleDecision)
        assertEquals(replacement, fixture.storedGame())
        assertTrue(fixture.venueSynchronizer.synchronizations.isEmpty())
    }

    /** 呈現後重讀到這一局、開窗前對局被移除：拒絕載入，不同步。 */
    @Test
    fun `a game removed before the window rejects the load`() = runBlocking {
        val fixture = Fixture()
        fixture.afterReRead = { fixture.gameRepository.removeTableState(fixture.tableId) }

        val result = fixture.loader.load(fixture.invokerId, DEALER_FLOWER)

        assertEquals(DebugGameScenarioLoadResult.Rejected("The game was removed before the round-start decision opened"), result)
        assertTrue(fixture.venueSynchronizer.synchronizations.isEmpty())
    }

    /** 保持局面的載入：呈現完成後牌桌仍忙碌，回傳換上的局面；持有結束後才放開。 */
    @Test
    fun `a held load keeps the table busy until its hold closes`() = runBlocking {
        val fixture = Fixture()
        val before = fixture.storedGame()
        val hold = DebugScenarioFixtureHold()

        val held = assertIs<DebugHeldScenarioOutcome.Held>(fixture.loader.loadHeld(fixture.invokerId, BEFORE_PAO_PON, hold, DebugHeldScenarioShape.DISCARD_REACTION))

        val stored = fixture.storedGame()
        val phase = assertIs<TurnPhase.AwaitingDiscardReaction>(stored.tableState.turnPhase)
        val hand = stored.tableState.players.single { it.id == fixture.invokerId }.hand.standingTiles.map { it.id }
        assertEquals(
            expected = DebugHeldScenarioOutcome.Held(
                tableId = fixture.tableId,
                loadGeneration = fixture.store.published.value.loadGeneration,
                matchId = stored.matchId,
                openingGeneration = stored.openingGeneration,
                roundSerial = stored.tableState.roundSerial,
                wait = DebugHeldScenarioWait.DiscardReaction(phase.reaction.id),
                handTileIds = hand,
            ),
            actual = held,
        )
        assertNotEquals(before.matchId, stored.matchId)
        assertEquals(0L, stored.openingGeneration)
        assertEquals(listOf(before.matchId), fixture.publisher.getRemovedMatchClears(fixture.tableId))
        assertTrue(fixture.exclusions.contains(before.matchId) && fixture.exclusions.contains(stored.matchId))
        assertEquals(1, fixture.busyTracker.pendingOperations(fixture.tableId).size)
        hold.close()
        assertTrue(fixture.busyTracker.pendingOperations(fixture.tableId).isEmpty())
    }

    /** 持有在載入之前、或等牌桌空下來時結束：不寫入、不排除場次。 */
    @Test
    fun `a hold closed before or while waiting for the table rejects with no write`() = runBlocking {
        val closedFirst = Fixture()
        val before = closedFirst.storedGame()
        val early = DebugScenarioFixtureHold().apply { close() }
        val rejected = DebugHeldScenarioOutcome.Rejected("The fixture hold was closed before the scenario was loaded", committed = false)
        assertEquals(rejected, closedFirst.loader.loadHeld(closedFirst.invokerId, BEFORE_PAO_PON, early, DebugHeldScenarioShape.DISCARD_REACTION))
        assertEquals(before, closedFirst.storedGame())
        assertFalse(closedFirst.exclusions.contains(before.matchId))

        val waiting = Fixture()
        val waitingBefore = waiting.storedGame()
        val busy = waiting.busyTracker.beginPending(waiting.tableId, waitingBefore.matchId, "test")
        val hold = DebugScenarioFixtureHold()
        val load = async(start = CoroutineStart.UNDISPATCHED) { waiting.loader.loadHeld(waiting.invokerId, BEFORE_PAO_PON, hold, DebugHeldScenarioShape.DISCARD_REACTION) }
        hold.close()
        assertEquals(rejected, load.await())
        busy.complete()
        assertEquals(waitingBefore, waiting.storedGame())
        assertFalse(waiting.exclusions.contains(waitingBefore.matchId))
    }

    /** 排在別的場地寫入之後時結束：輪到它時照常進入更新，在預留時停下，不寫入、不排除場次。 */
    @Test
    fun `a hold closed while queued behind another venue write rejects with no write`() = runBlocking {
        val fixture = Fixture()
        val before = fixture.storedGame()
        val occupied = CompletableDeferred<Unit>()
        val occupant = launch(start = CoroutineStart.UNDISPATCHED) { fixture.store.writeVenue(fixture.tableId) { occupied.await() } }
        var updates = 0
        fixture.beforeUpdate = { updates++ }
        val hold = DebugScenarioFixtureHold()
        val load = try {
            async(start = CoroutineStart.UNDISPATCHED) { fixture.loader.loadHeld(fixture.invokerId, BEFORE_PAO_PON, hold, DebugHeldScenarioShape.DISCARD_REACTION) }.also {
                assertEquals(0, updates)
                hold.close()
            }
        } finally {
            occupied.complete(Unit)
        }
        occupant.join()

        assertEquals(DebugHeldScenarioOutcome.Rejected("The fixture hold was closed before the scenario was loaded", committed = false), load.await())
        assertEquals(1, updates)
        assertEquals(before, fixture.storedGame())
        assertFalse(fixture.exclusions.contains(before.matchId))
        assertTrue(fixture.presenter.admitted.isEmpty())
    }

    /** 進入寫入對局的交易之後、預留之前結束：不寫入、不排除場次。 */
    @Test
    fun `a hold closed inside the update before its reservation rejects with no write`() = runBlocking {
        val fixture = Fixture()
        val before = fixture.storedGame()
        val hold = DebugScenarioFixtureHold()
        fixture.insideUpdate = hold::close

        val result = fixture.loader.loadHeld(fixture.invokerId, BEFORE_PAO_PON, hold, DebugHeldScenarioShape.DISCARD_REACTION)

        assertEquals(DebugHeldScenarioOutcome.Rejected("The fixture hold was closed before the scenario was loaded", committed = false), result)
        assertEquals(before, fixture.storedGame())
        assertFalse(fixture.exclusions.contains(before.matchId))
        assertTrue(fixture.presenter.admitted.isEmpty())
    }

    /** 預留之後才結束：照常寫入、取得忙碌標記並提交呈現，交接結束時放開。 */
    @Test
    fun `a hold closed right after its reservation publishes and releases at the handoff`() = runBlocking {
        val fixture = Fixture()
        val before = fixture.storedGame()
        lateinit var hold: DebugScenarioFixtureHold
        hold = DebugScenarioFixtureHold(afterReserve = { hold.close() })
        val pendingAtAdmission = mutableListOf<List<String>>()
        fixture.presenter.onAdmit = { pendingAtAdmission += fixture.busyTracker.pendingOperations(fixture.tableId) }

        fixture.loader.loadHeld(fixture.invokerId, BEFORE_PAO_PON, hold, DebugHeldScenarioShape.DISCARD_REACTION)

        assertNotEquals(before.matchId, fixture.storedGame().matchId)
        assertEquals(1, fixture.presenter.admitted.size)
        assertEquals(1, pendingAtAdmission.single().size)
        assertTrue(fixture.busyTracker.pendingOperations(fixture.tableId).isEmpty())
    }

    /** 提交呈現期間結束：忙碌標記保留到交接結束才放開，換上與提交都保留。 */
    @Test
    fun `a hold closed during the admission keeps the lease until the handoff ends`() = runBlocking {
        val fixture = Fixture()
        val hold = DebugScenarioFixtureHold()
        val pendingAfterClose = mutableListOf<List<String>>()
        fixture.presenter.onAdmit = {
            hold.close()
            pendingAfterClose += fixture.busyTracker.pendingOperations(fixture.tableId)
        }

        fixture.loader.loadHeld(fixture.invokerId, BEFORE_PAO_PON, hold, DebugHeldScenarioShape.DISCARD_REACTION)

        assertEquals(1, pendingAfterClose.single().size)
        assertEquals(1, fixture.presenter.admitted.size)
        assertTrue(fixture.busyTracker.pendingOperations(fixture.tableId).isEmpty())
    }

    /** 提交時已被取代：在同一次場地寫入內就放開忙碌標記，不等載入結束時的收尾。 */
    @Test
    fun `a superseded admission releases the lease inside the venue write`() = runBlocking {
        val fixture = Fixture()
        fixture.presenter.superseded = true
        val pendingAtHandoff = mutableListOf<Int>()
        val hold = DebugScenarioFixtureHold(afterHandoff = { pendingAtHandoff += fixture.busyTracker.pendingOperations(fixture.tableId).size })

        fixture.loader.loadHeld(fixture.invokerId, BEFORE_PAO_PON, hold, DebugHeldScenarioShape.DISCARD_REACTION)

        assertEquals(listOf(0), pendingAtHandoff)
    }

    /** 換上之後失敗（提交例外、更新完成後例外、被取代、整批不成功）：回報可能已換上，忙碌標記已放開。 */
    @Test
    fun `failures after the reservation report a possible replacement and free the table`() = runBlocking {
        val failures = mapOf<String, (Fixture) -> Unit>(
            "admission failed" to { it.presenter.onAdmit = { error("admission failed") } },
            "after the update" to { it.afterUpdate = { error("after the update") } },
            "The table moved on before the scenario was presented" to { it.presenter.superseded = true },
            "The scenario presentation failed; load the scenario again" to { it.presenter.outcome = { PresentationBatchResult.FAILED } },
        )
        failures.forEach { (reason, arrange) ->
            val fixture = Fixture()
            arrange(fixture)

            val result = fixture.loader.loadHeld(fixture.invokerId, BEFORE_PAO_PON, DebugScenarioFixtureHold(), DebugHeldScenarioShape.DISCARD_REACTION)

            assertEquals(DebugHeldScenarioOutcome.Rejected(reason, committed = true), result)
            assertTrue(fixture.busyTracker.pendingOperations(fixture.tableId).isEmpty(), reason)
        }
    }

    /** 不能保持的情境（完整開局呈現）：拒絕，不寫入、不排除場次。 */
    @Test
    fun `an unsupported scenario is rejected with no write`() = runBlocking {
        val fixture = Fixture()
        val before = fixture.storedGame()

        val result = assertIs<DebugHeldScenarioOutcome.Rejected>(fixture.loader.loadHeld(fixture.invokerId, DEALER_FLOWER, DebugScenarioFixtureHold(), DebugHeldScenarioShape.DISCARD_REACTION))

        assertFalse(result.committed)
        assertEquals(before, fixture.storedGame())
        assertFalse(fixture.exclusions.contains(before.matchId))
        assertTrue(fixture.busyTracker.pendingOperations(fixture.tableId).isEmpty())
    }

    /** 等自己打牌的局面：以剛摸的牌回報，局面同樣保持到持有結束。 */
    @Test
    fun `a held load of the own discard shape reports the drawn tile`() = runBlocking {
        val fixture = Fixture()
        val hold = DebugScenarioFixtureHold()

        val held = assertIs<DebugHeldScenarioOutcome.Held>(fixture.loader.loadHeld(fixture.invokerId, NOTEN_DRAW, hold, DebugHeldScenarioShape.OWN_DISCARD))

        val drawn = assertNotNull(fixture.storedGame().tableState.players.single { it.id == fixture.invokerId }.hand.lastDrawn)
        assertEquals(DebugHeldScenarioWait.OwnDiscard(drawn.id), held.wait)
        assertEquals(1, fixture.busyTracker.pendingOperations(fixture.tableId).size)
        hold.close()
    }

    /** 牌桌的對局不是指定的那一場：拒絕，不預留、不寫入、不排除場次；是那一場時照常換上。 */
    @Test
    fun `a held load for another match is rejected with no write`() = runBlocking {
        val fixture = Fixture()
        val before = fixture.storedGame()
        val hold = DebugScenarioFixtureHold()

        val outcome = fixture.loader.loadHeld(fixture.invokerId, NOTEN_DRAW, hold, DebugHeldScenarioShape.OWN_DISCARD, expectedMatchId = Uuid.random())
        val result = assertIs<DebugHeldScenarioOutcome.Rejected>(outcome)

        assertFalse(result.committed)
        assertNull(hold.closeAndReservedMatchId())
        assertEquals(before, fixture.storedGame())
        assertFalse(fixture.exclusions.contains(before.matchId))

        val expected = DebugScenarioFixtureHold()
        assertIs<DebugHeldScenarioOutcome.Held>(fixture.loader.loadHeld(fixture.invokerId, NOTEN_DRAW, expected, DebugHeldScenarioShape.OWN_DISCARD, expectedMatchId = before.matchId))
        expected.close()
    }

    /** 局面不符合要求的種類：拒絕，不寫入、不排除場次。 */
    @Test
    fun `a scenario of another shape is rejected with no write`() = runBlocking {
        val fixture = Fixture()
        val before = fixture.storedGame()

        val outcome = fixture.loader.loadHeld(fixture.invokerId, BEFORE_PAO_PON, DebugScenarioFixtureHold(), DebugHeldScenarioShape.OWN_DISCARD)
        val result = assertIs<DebugHeldScenarioOutcome.Rejected>(outcome)

        assertFalse(result.committed)
        assertEquals(before, fixture.storedGame())
        assertFalse(fixture.exclusions.contains(before.matchId))
    }

    /** 換上的局面中，發起的玩家沒有啟用的自動操作；其他玩家接續原本的設定。 */
    @Test
    fun `a held load clears only the invoker's automatic controls`() = runBlocking {
        val enabled = setOf(BuiltInAutomaticControlIds.AUTO_WIN)
        val fixture = Fixture { game -> game.copy(enabledAutomaticControlIdsByPlayerId = game.tableState.players.associate { it.id to enabled }) }
        val hold = DebugScenarioFixtureHold()

        assertIs<DebugHeldScenarioOutcome.Held>(fixture.loader.loadHeld(fixture.invokerId, BEFORE_PAO_PON, hold, DebugHeldScenarioShape.DISCARD_REACTION))

        val stored = fixture.storedGame()
        val others = stored.tableState.players.map { it.id } - fixture.invokerId
        assertEquals(others.associateWith { enabled }, stored.enabledAutomaticControlIdsByPlayerId)
        assertEquals(emptySet(), stored.forcedAutoPlayPlayerIds)
        hold.close()
    }

    /** 整理發起的玩家的自動操作：移出強制自動操作、清掉啟用的控制，其他玩家不變。 */
    @Test
    fun `the invoker's automation is removed from a scenario result`() {
        val result = assertNotNull(DebugGameScenarioRegistry().get(BEFORE_PAO_PON)).build(createRiichiScenarioContext())
        val ids = result.game.tableState.players.map { it.id }
        val invokerId = ids.first()
        val enabled = setOf(BuiltInAutomaticControlIds.AUTO_WIN)
        val automated = result.copy(
            game = result.game.copy(forcedAutoPlayPlayerIds = ids.toSet(), enabledAutomaticControlIdsByPlayerId = ids.associateWith { enabled }),
        )

        val cleared = automated.withoutAutomationFor(invokerId).game

        assertEquals((ids - invokerId).toSet(), cleared.forcedAutoPlayPlayerIds)
        assertEquals((ids - invokerId).associateWith { enabled }, cleared.enabledAutomaticControlIdsByPlayerId)
    }

    /** 決策計時停住時載入：換上的局面沒有執行中的計時器；沒有停住時有。 */
    @Test
    fun `a timer hold open during the load leaves the fixture without a running timer`() = runBlocking {
        val held = Fixture().apply { timersHeld = true }
        val heldHold = DebugScenarioFixtureHold()
        assertIs<DebugHeldScenarioOutcome.Held>(held.loader.loadHeld(held.invokerId, BEFORE_PAO_PON, heldHold, DebugHeldScenarioShape.DISCARD_REACTION))
        heldHold.close()
        held.availability.reconcile(held.tableId)
        assertEquals(emptyMap(), held.timerManager.samples.value.timersOf(held.tableId))

        val free = Fixture()
        val freeHold = DebugScenarioFixtureHold()
        assertIs<DebugHeldScenarioOutcome.Held>(free.loader.loadHeld(free.invokerId, BEFORE_PAO_PON, freeHold, DebugHeldScenarioShape.DISCARD_REACTION))
        freeHold.close()
        free.availability.reconcile(free.tableId)
        assertTrue(free.invokerId in free.timerManager.samples.value.timersOf(free.tableId))
    }

    /** 記錄提交的對局，結果由測試決定的呈現器。 */
    private class RecordingPresenter : DebugGameScenarioPresenter {
        /** 每次提交的對局，依提交順序。 */
        val admitted = mutableListOf<Game>()

        /** 為 true 時每次都回傳被取代。 */
        var superseded = false

        /** 第幾次提交的整批結果，在載入器等結果時（場地寫入持有之外）執行。 */
        var outcome: suspend (Int) -> PresentationBatchResult = { PresentationBatchResult.COMPLETED }

        /** 每次提交整批之後執行。 */
        var onAdmit: () -> Unit = {}

        override fun admit(result: DebugGameScenarioResult): DebugGameScenarioAdmission {
            if (superseded) return DebugGameScenarioAdmission.Superseded
            admitted += result.game
            onAdmit()
            val call = admitted.size
            return DebugGameScenarioAdmission.Admitted { outcome(call) }
        }
    }

    /** 以權威儲存、正式開窗用例與台灣麻將補花流程組成的載入器。 */
    private class Fixture(recordsHistory: Boolean = false, seed: (Game) -> Game = { it }) {
        /** 情境輸入，提供開局前的對局與呼叫者。 */
        private val context = createRiichiScenarioContext()

        /** 呼叫者。 */
        val invokerId: Uuid = context.invokingPlayerId

        /** 牌桌。 */
        val tableId: Uuid = context.currentGame.id

        /** 權威儲存。 */
        val store = AuthoritativeStateStore(enforcesVenueWriteProofs = true, startsInitializing = true)

        /** 權威對局存取。 */
        val gameRepository: GameRepository = componentValidatedGameRepository(store, bundledCoreExtensionRegistries().componentRegistry)

        /** 載入器重讀場地對局之後執行。 */
        var afterReRead: suspend () -> Unit = {}

        /** 載入器開始一次對局更新、進入交易之前執行。 */
        var beforeUpdate: () -> Unit = {}

        /** 載入器的一次對局更新完成之後執行。 */
        var afterUpdate: () -> Unit = {}

        /** 載入器的一次對局更新已進入交易、建立情境之前執行。 */
        var insideUpdate: () -> Unit = {}

        /** 為 true 時場地的決策計時停住，見 [DecisionTimerHold]。 */
        var timersHeld = false

        /** 載入器使用的對局存取：讀取場地對局之後執行 [afterReRead]，更新前後執行 [beforeUpdate] 與 [afterUpdate]，交易內執行 [insideUpdate]。 */
        private val observedRepository = object : GameRepository by gameRepository {
            override suspend fun getGame(gameId: Uuid): Game? = gameRepository.getGame(gameId).also { afterReRead() }

            override suspend fun <T> updateGame(
                gameId: Uuid,
                history: (Game?, Game?, T) -> List<HistoryEventDraft>,
                afterReleased: (Game?, T) -> (() -> Unit)?,
                held: VenueWriteProof?,
                unavailableWrite: UnavailableVenueWrite?,
                block: suspend (Game?) -> Pair<Game?, T>,
            ): T {
                beforeUpdate()
                return gameRepository.updateGame(
                    gameId = gameId,
                    history = history,
                    afterReleased = afterReleased,
                    held = held,
                    unavailableWrite = unavailableWrite,
                ) { game ->
                    insideUpdate()
                    block(game)
                }.also { afterUpdate() }
            }
        }

        /** 成就與事件掛勾共用的排除名單。 */
        val exclusions = GameEventExclusions()

        /** 記錄載入器交接計時時的場地同步。 */
        val venueSynchronizer = RecordingObserverVenueSynchronizer()

        /** 呈現器。 */
        val presenter = RecordingPresenter()

        /** 記下清除被換掉的場次的發布出口。 */
        val publisher = FakeGamePresentationPublisher()

        /** 載入器查詢與標記牌桌忙碌的追蹤器。 */
        val busyTracker = TablePresentationBusyTracker(StorePresentationMatchLookup(store), TableLocationRegistry()).apply { markSeeded() }

        /** 台灣麻將的規則選擇流程。 */
        private val resolverRegistry = RuleDecisionResolverRegistry().apply {
            register(TaiwanFlowerRuleDecisionResolver)
            freeze()
        }

        /** 載入器使用的決策計時。 */
        val timerManager: GameDecisionTimerManager

        /** 載入器交接計時使用的服務，計時依 [timersHeld] 停住。 */
        val availability: GameDecisionAvailabilityService

        /** 載入器與恢復載入的期限所用的時間。 */
        var now: Duration = Duration.ZERO

        /** 期限的時鐘讀了幾次。 */
        var clockReads = 0

        /** 期限的時鐘第幾次讀取（從 1 起算）時的時間，預設為 [now]。 */
        var timeline: (Int) -> Duration = { now }

        /** 期限的時鐘，讀 [timeline]。 */
        private val deadlineClock = object : MonotonicClock {
            override fun now(): Duration = timeline(++clockReads)
        }

        /** 呼叫者所在的牌桌。 */
        val membership: PlayerMembershipRepositoryImpl

        /** 牌桌上的房間。 */
        val roomRepository = RoomRepositoryImpl(store)

        /** 受測物件。 */
        val loader: DebugGameScenarioLoader

        /** 恢復載入的受測物件。 */
        val recovery: DebugScenarioRecovery

        init {
            val componentRegistry = bundledCoreExtensionRegistries().componentRegistry
            runBlocking {
                store.initializeVenueWrites { store.load(seededState(seed(context.currentGame), recordsHistory)) }
                store.openVenueWrites()
                PlayerMembershipRepositoryImpl().also { it.claim(invokerId, tableId) }
            }.let { claimed ->
                membership = claimed
                val clock = object : MonotonicClock {
                    override fun now(): Duration = Duration.ZERO
                }
                timerManager = GameDecisionTimerManager(gameRepository, GameDecisionAuthorityResolver(), PlayerDecisionTimerFactory(clock), clock)
                availability = GameDecisionAvailabilityService(
                    busyGate = FakeGamePresentationBusyGate(),
                    timerManager = timerManager,
                    synchronizer = venueSynchronizer,
                    timerHold = { timersHeld },
                )
                loader = DebugGameScenarioLoader(
                    minecraftEnvironment = object : MinecraftEnvironment {
                        override val isDevelopment: Boolean = true
                    },
                    registry = DebugGameScenarioRegistry(),
                    validator = DebugGameScenarioValidator(scenarioModuleRegistry),
                    authority = testServerSessionAuthority(store, membership, games = observedRepository),
                    busyTracker = busyTracker,
                    presentationSynchronizer = presenter,
                    decisionAvailabilityService = availability,
                    exclusions = exclusions,
                    moduleRegistry = scenarioModuleRegistry,
                    gameConfigPresentationRegistry = GameConfigPresentationRegistryImpl(resolverRegistry::findDefaultConfig),
                    beginRuleDecisionUseCase = BeginRuleDecisionUseCase(
                        gameRepository = gameRepository,
                        moduleRegistry = scenarioModuleRegistry,
                        resolverRegistry = resolverRegistry,
                        abortGameHandler = GameAbortHandler { _, reasonId, diagnostic -> fail("Unexpected match abort $reasonId: $diagnostic") },
                    ),
                    componentRegistry = componentRegistry,
                    clock = deadlineClock,
                    presentationPublisher = publisher,
                )
                recovery = DebugScenarioRecovery(
                    loader = loader,
                    registry = DebugGameScenarioRegistry(),
                    authority = testServerSessionAuthority(store, membership, games = gameRepository, rooms = roomRepository),
                    exclusions = exclusions,
                    clock = deadlineClock,
                )
            }
        }

        /**
         * 場地目前的對局。
         *
         * @return 權威儲存中的對局。
         */
        suspend fun storedGame(): Game = assertNotNull(store.getGame(tableId))

        /**
         * 場次目前的歷史記錄決策。
         *
         * @param matchId 場次。
         * @return 記錄決策；沒有決策時為 null。
         */
        suspend fun recordingDecision(matchId: Uuid): HistoryRecordingDecision? = store.snapshot().historyRecordingState.decisionsByMatchId[matchId]

        /**
         * 以 [change] 寫入場地目前的對局。
         *
         * @param change 由目前的對局算出要寫入的對局。
         * @return 寫入後的權威對局。
         */
        suspend fun write(change: (Game) -> Game): Game {
            gameRepository.updateGame(tableId) { game -> change(assertNotNull(game)) to Unit }
            return storedGame()
        }

        /**
         * 模擬這一場結束並回房：場地換成上一場是它的房間。
         *
         * @return 回房後的房間。
         */
        suspend fun returnToRoom(): Room {
            val game = storedGame()
            val room = Room(id = tableId, hostId = game.hostId, gameConfig = GameConfig(ruleConfig = game.tableState.config, flowConfig = game.flowConfig), playerIds = game.roomPlayerIds, lastMatchId = game.matchId)
            store.writeVenue(tableId) { proof ->
                store.update(held = proof) { state ->
                    AuthoritativeStateUpdate(state = state.copy(games = state.games - tableId, rooms = state.rooms + (tableId to room)), result = Unit)
                }
            }
            return room
        }

        /**
         * 模擬開局：房間換成新的一場。
         *
         * @param base 新的一場以這一場為底。
         * @param matchId 新場次。
         * @param seatOrder 開場的座位順序。
         */
        suspend fun startMatch(base: Game, matchId: Uuid, seatOrder: List<Uuid>) {
            check(seatOrder.toSet() == base.roomPlayerIds.toSet()) { "The seat order must list the room members" }
            store.writeVenue(tableId) { proof ->
                store.update(held = proof) { state ->
                    AuthoritativeStateUpdate(state = state.copy(games = state.games + (tableId to base.copy(matchId = matchId)), rooms = state.rooms - tableId), result = Unit)
                }
            }
        }

        /**
         * 受理一次恢復載入。
         *
         * @param scenarioId 情境。
         * @param seat 重開時的座位。
         * @param start 開局。
         * @return 受理的請求。
         */
        fun accept(scenarioId: String, seat: Int = 0, start: DebugScenarioRecovery.MatchStart): DebugScenarioRecovery.RecoveryRequest {
            val accepted = recovery.accept(invokerId, scenarioId, seat, start)
            return assertIs<DebugScenarioRecovery.Accepted.Request>(accepted, accepted.toString()).request
        }

        /**
         * 模擬別的情境換上：新的一場。
         *
         * @return 換上後的權威對局。
         */
        suspend fun replaceWithNewMatch(): Game {
            gameRepository.updateGame(tableId) { game ->
                assertNotNull(game).copy(matchId = Uuid.random(), openingGeneration = 0L) to Unit
            }
            return storedGame()
        }
    }

    private companion object {
        /** 莊家起手有花、載入後要補花的情境。 */
        const val DEALER_FLOWER = "mahjongcraft:taiwan/debug/dealer_flower"

        /** 停在只有呼叫者能反應的打牌反應、可以保持的情境。 */
        const val BEFORE_PAO_PON = "mahjongcraft:riichi/debug/before_pao_pon"

        /** 輪到呼叫者打出剛摸的牌、之後流局的情境。 */
        const val NOTEN_DRAW = "mahjongcraft:riichi/debug/noten_declaration_exhaustive_draw"
    }
}

/**
 * 載入器測試的初始權威狀態：牌桌上只有 [game]。
 *
 * @param game 牌桌上的對局。
 * @param recordsHistory 為 true 時這一場正在記錄歷史。
 * @return 初始狀態。
 */
private fun seededState(game: Game, recordsHistory: Boolean) = AuthoritativeStateSnapshot(
    games = mapOf(game.id to game),
    historyRecordingState = if (recordsHistory) HistoryRecordingState(decisionsByMatchId = mapOf(game.matchId to HistoryRecordingDecision.RECORDING)) else HistoryRecordingState(),
)
