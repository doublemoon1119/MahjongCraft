package com.doublemoon1119.mahjongcraft.platform.minecraft.character

import com.doublemoon1119.mahjongcraft.flow.common.error.internal.ExtensionFailurePolicy
import com.doublemoon1119.mahjongcraft.flow.common.game.history.internal.CommittedGameFacts
import com.doublemoon1119.mahjongcraft.flow.common.game.model.Game
import com.doublemoon1119.mahjongcraft.flow.common.game.model.GameFlowConfig
import com.doublemoon1119.mahjongcraft.flow.common.room.model.RoomAdmissionState
import com.doublemoon1119.mahjongcraft.flow.common.room.model.RoomParticipantIdentity
import com.doublemoon1119.mahjongcraft.flow.server.game.repository.GameReading
import com.doublemoon1119.mahjongcraft.flow.server.game.service.DecisionTimerSynchronizationService
import com.doublemoon1119.mahjongcraft.flow.server.game.service.GameAbortEffects
import com.doublemoon1119.mahjongcraft.flow.server.game.service.GameAbortHandler
import com.doublemoon1119.mahjongcraft.flow.server.game.service.GameDecisionAuthorityResolver
import com.doublemoon1119.mahjongcraft.flow.server.game.service.GameDecisionAvailabilityService
import com.doublemoon1119.mahjongcraft.flow.server.game.service.GameDecisionTimerManager
import com.doublemoon1119.mahjongcraft.flow.server.game.service.GameFailureDiagnosticsReporter
import com.doublemoon1119.mahjongcraft.flow.server.game.service.PlayerDecisionTimerFactory
import com.doublemoon1119.mahjongcraft.flow.server.game.service.WinPresentationHandoff
import com.doublemoon1119.mahjongcraft.flow.server.game.usecase.AbortGameUseCase
import com.doublemoon1119.mahjongcraft.flow.server.state.AuthoritativeStateStore
import com.doublemoon1119.mahjongcraft.flow.server.state.AuthoritativeStateUpdate
import com.doublemoon1119.mahjongcraft.flow.server.state.CommittedFactsListener
import com.doublemoon1119.mahjongcraft.flow.server.time.MonotonicClockImpl
import com.doublemoon1119.mahjongcraft.logic.module.internal.MahjongModuleRegistryImpl
import com.doublemoon1119.mahjongcraft.platform.minecraft.api.event.MinecraftMatchAbortReasonIds
import com.doublemoon1119.mahjongcraft.platform.minecraft.config.MissingAiPlayerPolicy
import com.doublemoon1119.mahjongcraft.platform.minecraft.table.TableInteractionReach
import com.doublemoon1119.mahjongcraft.testing.flow.bundled.registerBundledRuleModules
import com.doublemoon1119.mahjongcraft.testing.flow.common.game.repository.FakeGameSnapshotRepository
import com.doublemoon1119.mahjongcraft.testing.flow.common.game.repository.componentValidatedGameRepository
import com.doublemoon1119.mahjongcraft.testing.flow.common.game.service.FakeDecisionTimerUpdatePublisher
import com.doublemoon1119.mahjongcraft.testing.flow.common.game.service.FakeGamePresentationBusyGate
import com.doublemoon1119.mahjongcraft.testing.flow.common.game.service.FakeGamePresentationPublisher
import com.doublemoon1119.mahjongcraft.testing.flow.common.room.repository.FakeRoomSnapshotRepository
import com.doublemoon1119.mahjongcraft.testing.flow.common.room.service.FakeRoomEventPublisher
import com.doublemoon1119.mahjongcraft.testing.logic.table.FakeTableStateFactory
import kotlinx.coroutines.test.runTest
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFailsWith
import kotlin.test.assertNotNull
import kotlin.test.assertNull
import kotlin.test.assertTrue
import kotlin.uuid.Uuid

/** 用權威對局與假的世界查詢測試缺席政策，不模擬原生世界或加入斷線計時。 */
class WorldParticipantPresenceMonitorTest {
    /** 同一筆對局即使有多個缺席者，也只中止一次，不產生正常勝負。 */
    @Test
    fun `missing world participants abort once per match through the existing handler`() = runTest {
        val game = game()
        val calls = mutableListOf<Game>()
        val monitor = WorldParticipantPresenceMonitor(
            active = { true },
            policy = { MissingAiPlayerPolicy.ABORT_MATCH },
            tableActive = { true },
            available = { _, _ -> false },
            abortHandler = GameAbortHandler { expected, reason, diagnostic ->
                assertEquals(MinecraftMatchAbortReasonIds.AI_PLAYER_MISSING, reason)
                assertTrue(diagnostic.contains("memberId="))
                calls += expected
                true
            },
        )
        monitor.reconcile(readingsOf(game))
        assertEquals(listOf(game), calls)
    }

    /** 繼續政策不查找替身、不變更成員，也不呼叫中止。 */
    @Test
    fun `continue policy leaves the game unchanged without replacing or aborting actors`() = runTest {
        val game = game()
        WorldParticipantPresenceMonitor(
            active = { true },
            policy = { MissingAiPlayerPolicy.CONTINUE_MATCH },
            tableActive = { error("Continue policy does not require a world scan") },
            available = { _, _ -> error("No replacement lookup") },
            abortHandler = GameAbortHandler { _, _, _ -> error("Continue policy cannot abort") },
        ).reconcile(readingsOf(game))
    }

    /** 桌子卸載時不把無法查詢的實體當作缺席。 */
    @Test
    fun `an inactive table never triggers missing participant policy`() = runTest {
        WorldParticipantPresenceMonitor(
            active = { true },
            policy = { MissingAiPlayerPolicy.ABORT_MATCH },
            tableActive = { false },
            available = { _, _ -> error("An inactive table must not query entities") },
            abortHandler = GameAbortHandler { _, _, _ -> error("An unloaded table cannot abort") },
        ).reconcile(readingsOf(game()))
    }

    /** 玩家、內建自有代理與其他來源不套用世界實體政策。仍存在的離座者也不缺席。 */
    @Test
    fun `present actors and non world sources never abort`() = runTest {
        val game = game()
        val other = game.copy(roomAdmission = RoomAdmissionState(memberIdentities = game.roomPlayerIds.associateWith { RoomParticipantIdentity("example:other", it) }))
        var checked = 0
        WorldParticipantPresenceMonitor(
            active = { true },
            policy = { MissingAiPlayerPolicy.ABORT_MATCH },
            tableActive = { true },
            available = { _, identity ->
                assertEquals(SeatedParticipantSources.WORLD_ENTITY, identity.sourceId)
                checked++
                true
            },
            abortHandler = GameAbortHandler { _, _, _ -> error("Present actors cannot abort") },
        ).reconcile(readingsOf(game, other))
        assertEquals(game.roomAdmission.memberIdentities.size, checked)
    }

    /** 正常完賽與關服不再依缺席政策變更結果。 */
    @Test
    fun `completed matches and stopped sessions do not query or abort`() = runTest {
        var active = true
        val monitor = WorldParticipantPresenceMonitor(
            active = { active },
            policy = { MissingAiPlayerPolicy.ABORT_MATCH },
            tableActive = { error("No query after completion or shutdown") },
            available = { _, _ -> error("No entity query") },
            abortHandler = GameAbortHandler { _, _, _ -> error("No abort after completion or shutdown") },
        )
        monitor.reconcile(readingsOf(game().copy(isMatchOver = true)))
        active = false
        monitor.reconcile(readingsOf(game()))
    }

    /** 舊檢查中止一桌後若 session 已改變，不會繼續操作下一桌。 */
    @Test
    fun `a session change during a suspended handler stops the remaining batch`() = runTest {
        var active = true
        var count = 0
        val monitor = WorldParticipantPresenceMonitor(
            active = { active },
            policy = { MissingAiPlayerPolicy.ABORT_MATCH },
            tableActive = { true },
            available = { _, _ -> false },
            abortHandler = GameAbortHandler { _, _, _ ->
                count++
                active = false
                true
            },
        )
        monitor.reconcile(readingsOf(game(), game()))
        assertEquals(1, count)
    }

    /** 與原生管理器相同的桌邊範圍，讓鄰格下座與真正離場有不同結果。 */
    @Test
    fun `nearby dismounts remain present while an actor outside table reach is missing`() = runTest {
        var x = 3.5
        var aborts = 0
        val game = game()
        val monitor = WorldParticipantPresenceMonitor(
            active = { true },
            policy = { MissingAiPlayerPolicy.ABORT_MATCH },
            tableActive = { true },
            available = { _, _ -> TableInteractionReach.distance(x, 64.0, 0.5, 0, 64, 0) <= TableInteractionReach.SURVIVAL },
            abortHandler = GameAbortHandler { _, _, _ ->
                aborts++
                true
            },
        )
        monitor.reconcile(readingsOf(game))
        assertEquals(0, aborts)
        x = 20.0
        monitor.reconcile(readingsOf(game))
        assertEquals(1, aborts)
    }

    /**
     * 正式的中止用例以單場為延後範圍：同一輪有兩場要中止、第一場的提交通知丟出嚴重錯誤時，第一場完成回房後錯誤往外丟，
     * 第二場不在這一輪中止。
     */
    @Test
    fun `a fatal commit notification stops the round after the first aborted match`() = runTest {
        val store = AuthoritativeStateStore()
        val first = game()
        val second = game()
        store.update { state -> AuthoritativeStateUpdate(state.copy(games = state.games + (first.id to first) + (second.id to second)), Unit) }
        store.setCommittedFactsListener(
            listener = object : CommittedFactsListener {
                override fun onCommitted(sequence: Long, facts: CommittedGameFacts) = throw AbortFatalError()

                override fun onReleased(sequence: Long) = Unit
            },
        )
        val repository = componentValidatedGameRepository(store)
        val abort = formalAbort(store)
        val monitor = WorldParticipantPresenceMonitor(
            active = { true },
            policy = { MissingAiPlayerPolicy.ABORT_MATCH },
            tableActive = { true },
            available = { _, _ -> false },
            abortHandler = abort,
        )

        assertFailsWith<AbortFatalError> { monitor.reconcile(listOf(first.id, second.id).map { assertNotNull(repository.readGame(it)) }) }

        assertNull(store.getGame(first.id))
        assertNotNull(store.getRoom(first.id))
        assertEquals(second, store.getGame(second.id))
    }

    /** 正式的中止只結束有成員缺席的那一場並回到房間，別桌不受影響；用同一批讀取點再檢查一次不會再中止。 */
    @Test
    fun `a missing actor aborts only its own match through the formal abort`() = runTest {
        val store = AuthoritativeStateStore()
        val missing = game()
        val present = game()
        store.update { state -> AuthoritativeStateUpdate(state.copy(games = state.games + (missing.id to missing) + (present.id to present)), Unit) }
        val repository = componentValidatedGameRepository(store)
        val readings = listOf(missing.id, present.id).map { assertNotNull(repository.readGame(it)) }
        val monitor = WorldParticipantPresenceMonitor(
            active = { true },
            policy = { MissingAiPlayerPolicy.ABORT_MATCH },
            tableActive = { true },
            available = { game, _ -> game.id == present.id },
            abortHandler = formalAbort(store),
        )

        monitor.reconcile(readings)
        val afterAbort = store.snapshot()
        monitor.reconcile(readings)

        assertNull(store.getGame(missing.id))
        assertNotNull(store.getRoom(missing.id))
        assertEquals(present, store.getGame(present.id))
        assertEquals(afterAbort, store.snapshot())
    }

    /** 讀取之後對局改成別的內容又改回來時，正式的中止比對讀取時的版本，不中止。 */
    @Test
    fun `a game changed and changed back after reading is not aborted`() = runTest {
        val store = AuthoritativeStateStore()
        val game = game()
        store.update { state -> AuthoritativeStateUpdate(state.copy(games = state.games + (game.id to game)), Unit) }
        val repository = componentValidatedGameRepository(store)
        val reading = assertNotNull(repository.readGame(game.id))
        repository.updateGame(game.id) { current -> current!!.copy(automaticControlRevision = 1L) to Unit }
        repository.updateGame(game.id) { current -> current!!.copy(automaticControlRevision = game.automaticControlRevision) to Unit }

        WorldParticipantPresenceMonitor(
            active = { true },
            policy = { MissingAiPlayerPolicy.ABORT_MATCH },
            tableActive = { true },
            available = { _, _ -> false },
            abortHandler = formalAbort(store),
        ).reconcile(listOf(reading))

        assertEquals(game, store.getGame(game.id))
        assertNull(store.getRoom(game.id))
    }

    /** 讀取時不在場、檢查到該場時已回到桌邊的 AI 玩家不算缺席。 */
    @Test
    fun `an actor back before the check is present`() = runTest {
        var back = false
        val readings = readingsOf(game())
        back = true

        WorldParticipantPresenceMonitor(
            active = { true },
            policy = { MissingAiPlayerPolicy.ABORT_MATCH },
            tableActive = { true },
            available = { _, _ -> back },
            abortHandler = GameAbortHandler { _, _, _ -> error("A returned actor cannot abort") },
        ).reconcile(readings)
    }

    /** 測試用的嚴重錯誤，不屬於可隔離的失敗。 */
    private class AbortFatalError : Error("abort fatal error")

    /**
     * 以 [store] 組成正式的中止用例。
     *
     * @param store 權威狀態。
     * @return 中止用例。
     */
    private fun formalAbort(store: AuthoritativeStateStore): AbortGameUseCase {
        val repository = componentValidatedGameRepository(store)
        val clock = MonotonicClockImpl()
        val timers = GameDecisionTimerManager(repository, GameDecisionAuthorityResolver(), PlayerDecisionTimerFactory(clock), clock)
        return AbortGameUseCase(
            store = store,
            gameSnapshots = FakeGameSnapshotRepository(),
            roomSnapshots = FakeRoomSnapshotRepository(),
            roomEvents = FakeRoomEventPublisher(),
            presentation = FakeGamePresentationPublisher(),
            availability = GameDecisionAvailabilityService(
                busyGate = FakeGamePresentationBusyGate(),
                timerManager = timers,
                synchronizationService = DecisionTimerSynchronizationService(timers, repository, FakeDecisionTimerUpdatePublisher()),
            ),
            winHandoff = WinPresentationHandoff(),
            effects = GameAbortEffects.NONE,
            moduleRegistry = MahjongModuleRegistryImpl().apply { registerBundledRuleModules() },
            diagnostics = GameFailureDiagnosticsReporter.NONE,
            failurePolicy = ExtensionFailurePolicy.Default,
        )
    }

    /**
     * 把 [games] 各自放進一份權威狀態，再讀回讀取點。各場分開放，同一場的不同版本也能並列。
     *
     * @param games 要放入的對局。
     * @return 讀取點，順序與 [games] 相同。
     */
    private suspend fun readingsOf(vararg games: Game): List<GameReading> = games.map { game ->
        val store = AuthoritativeStateStore()
        store.update { state -> AuthoritativeStateUpdate(state.copy(games = state.games + (game.id to game)), Unit) }
        assertNotNull(componentValidatedGameRepository(store).readGame(game.id))
    }

    /** 建立兩名世界實體與其他正常席位共用的權威對局。 */
    private fun game(): Game {
        val table = FakeTableStateFactory.create()
        val ids = table.players.map { it.id }
        return Game(
            tableState = table,
            flowConfig = GameFlowConfig(),
            roomPlayerIds = ids,
            aiPlayerStrategyKeys = ids.take(2).associateWith { "example:ai" },
            roomAdmission = RoomAdmissionState(memberIdentities = ids.take(2).associateWith { RoomParticipantIdentity(SeatedParticipantSources.WORLD_ENTITY, Uuid.random()) }),
        )
    }
}
