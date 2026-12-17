package com.doublemoon1119.mahjongcraft.platform.minecraft.participant

import com.doublemoon1119.mahjongcraft.flow.common.error.platform.ExtensionFailurePolicy
import com.doublemoon1119.mahjongcraft.flow.common.game.history.platform.CommittedGameFacts
import com.doublemoon1119.mahjongcraft.flow.common.game.model.Game
import com.doublemoon1119.mahjongcraft.flow.common.game.model.GameFlowConfig
import com.doublemoon1119.mahjongcraft.flow.common.game.model.RoomAdmissionState
import com.doublemoon1119.mahjongcraft.flow.common.game.model.RoomParticipantIdentity
import com.doublemoon1119.mahjongcraft.flow.server.game.abort.AbortGameUseCase
import com.doublemoon1119.mahjongcraft.flow.server.game.abort.GameAbortEffects
import com.doublemoon1119.mahjongcraft.flow.server.game.cleanup.GameFailureDiagnosticsReporter
import com.doublemoon1119.mahjongcraft.flow.server.game.presentation.WinPresentationHandoff
import com.doublemoon1119.mahjongcraft.flow.server.state.AuthoritativeStateStore
import com.doublemoon1119.mahjongcraft.flow.server.state.AuthoritativeStateUpdate
import com.doublemoon1119.mahjongcraft.flow.server.state.result.CommittedFactsListener
import com.doublemoon1119.mahjongcraft.logic.registry.platform.MahjongModuleRegistryImpl
import com.doublemoon1119.mahjongcraft.platform.minecraft.api.event.v0.MinecraftMatchAbortReasonIds
import com.doublemoon1119.mahjongcraft.platform.minecraft.config.MissingAiPlayerPolicy
import com.doublemoon1119.mahjongcraft.platform.minecraft.table.space.TableInteractionReach
import com.doublemoon1119.mahjongcraft.rules.testing.bundledCoreExtensionRegistries
import com.doublemoon1119.mahjongcraft.rules.testing.registerBundledRuleModules
import com.doublemoon1119.mahjongcraft.testing.flow.common.game.repository.componentValidatedGameRepository
import com.doublemoon1119.mahjongcraft.testing.flow.common.game.service.FakeGamePresentationPublisher
import com.doublemoon1119.mahjongcraft.testing.logic.table.FakeTableStateFactory
import kotlinx.coroutines.Job
import kotlinx.coroutines.launch
import kotlinx.coroutines.test.runTest
import kotlin.coroutines.cancellation.CancellationException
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
    fun `missing world participants abort once per match`() = runTest {
        val game = game()
        val abort = RecordingAbort(game)
        val monitor = monitor(available = { _, _ -> false }, abort = abort)
        monitor.reconcile(listOf(game))
        assertEquals(listOf(game.id), abort.aborted)
        assertEquals(MinecraftMatchAbortReasonIds.AI_PLAYER_MISSING, abort.reasons.single())
        assertTrue(abort.diagnostics.single().contains("matchId="))
    }

    /** 繼續政策不查找替身、不變更成員，也不呼叫中止。 */
    @Test
    fun `continue policy leaves the game unchanged without replacing or aborting actors`() = runTest {
        WorldParticipantPresenceMonitor(
            active = { true },
            policy = { MissingAiPlayerPolicy.CONTINUE_MATCH },
            tableActive = { error("Continue policy does not require a world scan") },
            available = { _, _ -> error("No replacement lookup") },
            abortWhile = { _, _, _, _ -> error("Continue policy cannot abort") },
        ).reconcile(listOf(game()))
    }

    /** 桌子卸載時不把無法查詢的實體當作缺席。 */
    @Test
    fun `an inactive table never triggers missing participant policy`() = runTest {
        val game = game()
        val abort = RecordingAbort(game)
        monitor(tableActive = { false }, available = { _, _ -> error("An inactive table must not query entities") }, abort = abort).reconcile(listOf(game))
        assertEquals(emptyList(), abort.aborted)
    }

    /** 玩家、內建自有代理與其他來源不套用世界實體政策。仍存在的離座者也不缺席。 */
    @Test
    fun `present actors and non world sources never abort`() = runTest {
        val game = game()
        val other = game().let { base -> base.copy(roomAdmission = RoomAdmissionState(memberIdentities = base.roomPlayerIds.associateWith { RoomParticipantIdentity("example:other", it) })) }
        val abort = RecordingAbort(game, other)
        var checked = 0
        monitor(
            available = { _, identity ->
                assertEquals(SeatedParticipantSources.WORLD_ENTITY, identity.sourceId)
                checked++
                true
            },
            abort = abort,
        ).reconcile(listOf(game, other))
        assertEquals(listOf(game.id), abort.held)
        assertEquals(emptyList(), abort.aborted)
        assertEquals(game.roomAdmission.memberIdentities.size, checked)
    }

    /** 正常完賽與關服不再依缺席政策變更結果。 */
    @Test
    fun `completed matches and stopped sessions do not query or abort`() = runTest {
        var active = true
        val over = game().copy(isMatchOver = true)
        val running = game()
        val abort = RecordingAbort(over, running)
        val monitor = monitor(
            active = { active },
            tableActive = { error("No query after completion or shutdown") },
            available = { _, _ -> error("No entity query") },
            abort = abort,
        )
        monitor.reconcile(listOf(over))
        active = false
        monitor.reconcile(listOf(running))
        assertEquals(emptyList(), abort.aborted)
    }

    /** 舊檢查中止一桌後若 session 已改變，不會繼續操作下一桌。 */
    @Test
    fun `a session change during a suspended abort stops the remaining batch`() = runTest {
        var active = true
        val first = game()
        val second = game()
        val abort = RecordingAbort(first, second, afterAbort = { active = false })
        monitor(active = { active }, available = { _, _ -> false }, abort = abort).reconcile(listOf(first, second))
        assertEquals(listOf(first.id), abort.aborted)
    }

    /** 與原生管理器相同的桌邊範圍，讓鄰格下座與真正離場有不同結果。 */
    @Test
    fun `nearby dismounts remain present while an actor outside table reach is missing`() = runTest {
        var x = 3.5
        val game = game()
        val abort = RecordingAbort(game)
        val monitor = monitor(
            available = { _, _ -> TableInteractionReach.distance(x, 64.0, 0.5, 0, 64, 0) <= TableInteractionReach.SURVIVAL },
            abort = abort,
        )
        monitor.reconcile(listOf(game))
        assertEquals(emptyList(), abort.aborted)
        x = 20.0
        monitor.reconcile(listOf(game))
        assertEquals(listOf(game.id), abort.aborted)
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
        val cleaned = mutableListOf<Uuid>()
        val abort = formalAbort(store, effects = { removed, _, _, _, _ -> cleaned += removed.id })
        val monitor = monitor(available = { _, _ -> false }, abort = abort::abortWhile)

        assertFailsWith<AbortFatalError> { monitor.reconcile(listOf(first, second)) }

        assertEquals(listOf(first.id), cleaned)
        assertNull(store.getGame(first.id))
        assertNotNull(store.getRoom(first.id))
        assertEquals(second, store.getGame(second.id))
    }

    /** 正式的中止只結束有成員缺席的那一場並回到房間，別桌不受影響；用同一批對局再檢查一次不會再中止。 */
    @Test
    fun `a missing actor aborts only its own match through the formal abort`() = runTest {
        val store = AuthoritativeStateStore()
        val missing = game()
        val present = game()
        store.update { state -> AuthoritativeStateUpdate(state.copy(games = state.games + (missing.id to missing) + (present.id to present)), Unit) }
        val monitor = monitor(available = { game, _ -> game.id == present.id }, abort = formalAbort(store)::abortWhile)

        monitor.reconcile(listOf(missing, present))
        val afterAbort = store.snapshot()
        monitor.reconcile(listOf(missing, present))

        assertNull(store.getGame(missing.id))
        assertNotNull(store.getRoom(missing.id))
        assertEquals(present, store.getGame(present.id))
        assertEquals(afterAbort, store.snapshot())
    }

    /** 讀取之後同一場有無關的寫入時，中止以持有期間的判斷為準，仍中止。 */
    @Test
    fun `an unrelated write after reading does not stop the abort`() = runTest {
        val store = AuthoritativeStateStore()
        val game = game()
        store.update { state -> AuthoritativeStateUpdate(state.copy(games = state.games + (game.id to game)), Unit) }
        val repository = componentValidatedGameRepository(store, bundledCoreExtensionRegistries().componentRegistry)
        repository.updateGame(game.id) { current -> current!!.copy(automaticControlRevision = 1L) to Unit }

        monitor(available = { _, _ -> false }, abort = formalAbort(store)::abortWhile).reconcile(listOf(game))

        assertNull(store.getGame(game.id))
        assertNotNull(store.getRoom(game.id))
    }

    /** 持有期間判斷為缺席、提交中止的交易內 AI 玩家已回到桌邊時，不中止。 */
    @Test
    fun `an actor back by the abort transaction keeps the match`() = runTest {
        val store = AuthoritativeStateStore()
        val game = game()
        store.update { state -> AuthoritativeStateUpdate(state.copy(games = state.games + (game.id to game)), Unit) }
        var samples = 0

        monitor(available = { _, _ -> samples++ > 0 }, abort = formalAbort(store)::abortWhile).reconcile(listOf(game))

        assertEquals(game, store.getGame(game.id))
        assertNull(store.getRoom(game.id))
    }

    /** 等待場地寫入期間場地換了新場時，舊一輪的檢查不中止新場。 */
    @Test
    fun `a match replaced while waiting for the venue is not aborted`() = runTest {
        val store = AuthoritativeStateStore()
        val old = game()
        val replacement = old.copy(matchId = Uuid.random())
        store.update { state -> AuthoritativeStateUpdate(state.copy(games = state.games + (old.id to replacement)), Unit) }

        monitor(available = { _, _ -> false }, abort = formalAbort(store)::abortWhile).reconcile(listOf(old))

        assertEquals(replacement, store.getGame(old.id))
        assertNull(store.getRoom(old.id))
    }

    /** 提交中止後呼叫端被取消時，中止的收尾仍完成，取消照樣往外傳。 */
    @Test
    fun `an adopted abort finishes its cleanup when the caller is cancelled`() = runTest {
        val store = AuthoritativeStateStore()
        val game = game()
        store.update { state -> AuthoritativeStateUpdate(state.copy(games = state.games + (game.id to game)), Unit) }
        var caller: Job? = null
        store.setCommittedFactsListener(
            listener = object : CommittedFactsListener {
                override fun onCommitted(sequence: Long, facts: CommittedGameFacts) {
                    checkNotNull(caller).cancel()
                }

                override fun onReleased(sequence: Long) = Unit
            },
        )
        val cleaned = mutableListOf<Uuid>()
        val abort = formalAbort(store, effects = { removed, _, _, _, _ -> cleaned += removed.id })
        var thrown: Throwable? = null
        val job = launch {
            try {
                monitor(available = { _, _ -> false }, abort = abort::abortWhile).reconcile(listOf(game))
            } catch (cause: CancellationException) {
                thrown = cause
                throw cause
            }
        }
        caller = job

        job.join()

        assertTrue(job.isCancelled)
        assertNotNull(thrown)
        assertEquals(listOf(game.id), cleaned)
        assertNull(store.getGame(game.id))
        assertNotNull(store.getRoom(game.id))
    }

    /** 持有期間桌子可用、提交中止的交易內桌子已不可用（例如來源回到等待重建）時，不中止。 */
    @Test
    fun `a table that stops being usable by the abort transaction keeps the match`() = runTest {
        val store = AuthoritativeStateStore()
        val game = game()
        store.update { state -> AuthoritativeStateUpdate(state.copy(games = state.games + (game.id to game)), Unit) }
        var checks = 0

        monitor(tableActive = { checks++ == 0 }, available = { _, _ -> false }, abort = formalAbort(store)::abortWhile).reconcile(listOf(game))

        assertEquals(game, store.getGame(game.id))
        assertNull(store.getRoom(game.id))
    }

    /** 持有期間對局可以推進、提交中止的交易內已不能推進（例如世界凍結）時，不中止。 */
    @Test
    fun `gameplay closing by the abort transaction keeps the match`() = runTest {
        val store = AuthoritativeStateStore()
        val game = game()
        store.update { state -> AuthoritativeStateUpdate(state.copy(games = state.games + (game.id to game)), Unit) }
        var open = true

        monitor(
            active = { open },
            tableActive = { true },
            available = { _, _ ->
                // 持有期間的判斷之後關閉推進，之後交易內的判斷看到已關閉。
                open = false
                false
            },
            abort = formalAbort(store)::abortWhile,
        ).reconcile(listOf(game))

        assertEquals(game, store.getGame(game.id))
        assertNull(store.getRoom(game.id))
    }

    /** 讀到對局時不在場、檢查到該場時已回到桌邊的 AI 玩家不算缺席。 */
    @Test
    fun `an actor back before the check is present`() = runTest {
        var back = false
        val game = game()
        val abort = RecordingAbort(game)
        back = true

        monitor(available = { _, _ -> back }, abort = abort).reconcile(listOf(game))

        assertEquals(emptyList(), abort.aborted)
    }

    /** 測試用的嚴重錯誤，不屬於可隔離的失敗。 */
    private class AbortFatalError : Error("abort fatal error")

    /**
     * 以假的中止記錄每一場的判斷，條件成立時記為中止。
     *
     * @param games 中止時查得到的對局。
     * @property afterAbort 每次記為中止之後執行。
     */
    private class RecordingAbort(vararg games: Game, private val afterAbort: () -> Unit = {}) : WorldParticipantAbort {
        /** 依場地的對局。 */
        private val games = games.associateBy { it.id }

        /** 進入持有的場地。 */
        val held = mutableListOf<Uuid>()

        /** 記為中止的場地。 */
        val aborted = mutableListOf<Uuid>()

        /** 中止的原因。 */
        val reasons = mutableListOf<String>()

        /** 中止的診斷說明。 */
        val diagnostics = mutableListOf<String>()

        override suspend fun abort(gameId: Uuid, reasonId: String, diagnostic: (Game) -> String, eligible: (Game) -> Boolean): Boolean {
            held += gameId
            val game = games.getValue(gameId)
            if (game.isMatchOver || !eligible(game)) return false
            aborted += gameId
            reasons += reasonId
            diagnostics += diagnostic(game)
            afterAbort()
            return true
        }
    }

    /**
     * 建立中止政策的監看。
     *
     * @param active 本輪是否仍有效。
     * @param tableActive 桌子是否已載入。
     * @param available AI 玩家是否在場。
     * @param abort 中止。
     * @return 監看。
     */
    private fun monitor(
        active: () -> Boolean = { true },
        tableActive: (Game) -> Boolean = { true },
        available: (Game, RoomParticipantIdentity) -> Boolean,
        abort: WorldParticipantAbort,
    ) = WorldParticipantPresenceMonitor(
        active = active,
        policy = { MissingAiPlayerPolicy.ABORT_MATCH },
        tableActive = tableActive,
        available = available,
        abortWhile = abort,
    )

    /**
     * 以 [store] 組成正式的中止用例。
     *
     * @param store 權威狀態。
     * @param effects 中止的收尾。
     * @return 中止用例。
     */
    private fun formalAbort(store: AuthoritativeStateStore, effects: GameAbortEffects = GameAbortEffects.NONE): AbortGameUseCase = AbortGameUseCase(
        store = store,
        presentation = FakeGamePresentationPublisher(),
        winHandoff = WinPresentationHandoff(),
        effects = effects,
        moduleRegistry = MahjongModuleRegistryImpl().also(::registerBundledRuleModules),
        diagnostics = GameFailureDiagnosticsReporter.NONE,
        failurePolicy = ExtensionFailurePolicy.Default,
    )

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
