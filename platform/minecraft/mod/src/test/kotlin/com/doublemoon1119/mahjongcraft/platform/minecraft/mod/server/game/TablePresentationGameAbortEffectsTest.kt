package com.doublemoon1119.mahjongcraft.platform.minecraft.mod.server.game

import com.doublemoon1119.mahjongcraft.flow.common.game.model.Game
import com.doublemoon1119.mahjongcraft.flow.common.game.model.GameConfig
import com.doublemoon1119.mahjongcraft.flow.common.game.model.GameFlowConfig
import com.doublemoon1119.mahjongcraft.flow.common.room.model.internal.Room
import com.doublemoon1119.mahjongcraft.flow.server.game.service.CleanupSteps
import com.doublemoon1119.mahjongcraft.flow.server.state.AuthoritativeStateSnapshot
import com.doublemoon1119.mahjongcraft.flow.server.state.AuthoritativeStateStore
import com.doublemoon1119.mahjongcraft.platform.minecraft.mod.server.ServerHolder
import com.doublemoon1119.mahjongcraft.platform.minecraft.mod.server.event.PresentedTable
import com.doublemoon1119.mahjongcraft.platform.minecraft.mod.server.event.PresentedTables
import com.doublemoon1119.mahjongcraft.platform.minecraft.mod.server.event.StorePresentationMatchLookup
import com.doublemoon1119.mahjongcraft.platform.minecraft.mod.server.event.TablePresentationBusyTracker
import com.doublemoon1119.mahjongcraft.platform.minecraft.mod.server.event.opening.OpeningControls
import com.doublemoon1119.mahjongcraft.platform.minecraft.mod.server.event.opening.RetirementObligation
import com.doublemoon1119.mahjongcraft.platform.minecraft.mod.server.event.opening.WallOutcome
import com.doublemoon1119.mahjongcraft.platform.minecraft.mod.server.runtime.MainOnlyDispatchers
import com.doublemoon1119.mahjongcraft.platform.minecraft.mod.server.runtime.QueuedDispatcher
import com.doublemoon1119.mahjongcraft.platform.minecraft.mod.server.runtime.WorldRuntimeTestSupport
import com.doublemoon1119.mahjongcraft.platform.minecraft.table.TableLocation
import com.doublemoon1119.mahjongcraft.platform.minecraft.table.TableLocationRegistry
import com.doublemoon1119.mahjongcraft.platform.minecraft.text.MinecraftPlayerFeedback
import com.doublemoon1119.mahjongcraft.platform.minecraft.text.MinecraftPlayerFeedbackPublisher
import com.doublemoon1119.mahjongcraft.testing.logic.config.FakeMahjongRuleConfig
import com.doublemoon1119.mahjongcraft.testing.logic.table.FakeTableStateFactory
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.launch
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.test.TestScope
import kotlinx.coroutines.test.runCurrent
import kotlinx.coroutines.test.runTest
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertNull
import kotlin.test.assertSame
import kotlin.test.assertTrue
import kotlin.uuid.Uuid

/** 驗證對局中止後的桌面清理與中止通知：通知只送給房間的真人成員，伺服器替換時全部略過；開新場時只清中止那一場的東西（包括已轉給新場開局的）；開新場或房間修改時不送通知。 */
@OptIn(ExperimentalCoroutinesApi::class)
class TablePresentationGameAbortEffectsTest {
    /** 桌面照常清理，房間的真人成員各收到一次中止通知，AI 成員與不在房間的旁觀者都不會收到。 */
    @Test
    fun `the abort notice goes to the room's human members only`() = runTest {
        val fixture = Fixture()

        fixture.applyAndDrain(this)

        assertTrue(fixture.tableCleared())
        assertEquals(listOf(fixture.game.id), fixture.clearedEntities)
        assertEquals<List<Pair<Uuid, MinecraftPlayerFeedback>>>(
            expected = fixture.room.humanPlayerIds.map { it to MinecraftPlayerFeedback.MatchAborted(REASON_ID) },
            actual = fixture.feedback,
        )
        assertTrue(fixture.feedback.none { (playerId, _) -> playerId == fixture.aiId || playerId == fixture.spectatorId })
    }

    /** 主執行緒工作執行前伺服器已被替換時，不清理也不送中止通知。 */
    @Test
    fun `a replaced server is left untouched`() = runTest {
        val fixture = Fixture()

        fixture.applyAndDrain(this) { fixture.serverHolder.set(WorldRuntimeTestSupport.server()) }

        assertFalse(fixture.tableCleared())
        assertTrue(fixture.clearedEntities.isEmpty())
        assertTrue(fixture.feedback.isEmpty())
    }

    /**
     * 主執行緒工作執行前場地已開新場、中止那一場的開局還在場地上時：
     *
     * - 不清桌上的實體，也不送中止通知，新場的東西都留著。
     * - 中止那一場的開局照常退休，呈現結果照常移除，它留下的骰子與桌中央預約不會留到新場。
     */
    @Test
    fun `a new match keeps the table but the aborted opening is still retired`() = runTest {
        val fixture = Fixture()
        val next = fixture.game.copy(matchId = Uuid.random())

        fixture.applyAndDrain(this) { fixture.store.load(AuthoritativeStateSnapshot(games = mapOf(next.id to next))) }

        assertTrue(fixture.clearedEntities.isEmpty())
        assertTrue(fixture.feedback.isEmpty())
        assertTrue(fixture.tableCleared())
        assertEquals(WallOutcome.Failed(time = null), fixture.opening.wall.getCompleted())
        assertNull(fixture.presentedTables[fixture.game.id])
    }

    /** 主執行緒工作執行前房間已有成員離開時，照常清理桌面，但不送中止通知。 */
    @Test
    fun `a changed room is cleared without an abort notice`() = runTest {
        val fixture = Fixture()

        fixture.applyAndDrain(this) {
            val guestLeft = fixture.room.copy(playerIds = fixture.room.playerIds - fixture.guestId)
            fixture.store.load(AuthoritativeStateSnapshot(rooms = mapOf(fixture.room.id to guestLeft)))
        }

        assertTrue(fixture.tableCleared())
        assertEquals(listOf(fixture.game.id), fixture.clearedEntities)
        assertTrue(fixture.feedback.isEmpty())
    }

    /** 中止那一場的開局退休：掛起項目在等的牌牆結果補上失敗，那一場的呈現結果移除。 */
    @Test
    fun `the aborted opening is retired and its presentation dropped`() = runTest {
        val fixture = Fixture()

        fixture.applyAndDrain(this)

        assertTrue(fixture.opening.invalidated)
        assertEquals(WallOutcome.Failed(time = null), fixture.opening.wall.getCompleted())
        assertNull(fixture.presentedTables[fixture.game.id])
    }

    /** 場地上的開局與呈現結果已屬於別場時（例如已預約的下一場）不受影響。 */
    @Test
    fun `another match's opening and presentation are left alone`() = runTest {
        val fixture = Fixture()
        val nextMatchId = Uuid.random()
        val next = checkNotNull(fixture.openingControls.joinOrInstall(fixture.game.id, nextMatchId, 0L, 0) { true })
        val nextPresented = fixture.presented(nextMatchId)
        fixture.presentedTables[fixture.game.id] = nextPresented

        fixture.applyAndDrain(this)

        assertTrue(fixture.openingControls.isCurrent(next))
        assertFalse(next.wall.isCompleted)
        assertSame(nextPresented, fixture.presentedTables[fixture.game.id])
    }

    /** 前面的步驟期間場地已提交新的對局時，清除暫時實體的步驟略過，也不送中止通知。 */
    @Test
    fun `a match committed during the batch keeps its temporary entities and gets no abort notice`() = runTest {
        val fixture = Fixture(
            beforeStep = { name, store, game ->
                if (name == "presentation") {
                    val next = game.copy(matchId = Uuid.random())
                    runBlocking { store.load(AuthoritativeStateSnapshot(games = mapOf(next.id to next))) }
                }
            },
        )

        fixture.applyAndDrain(this)

        assertTrue(fixture.clearedEntities.isEmpty())
        assertTrue(fixture.feedback.isEmpty())
    }

    /**
     * 主執行緒工作執行前新場的開局已取代中止那一場的開局，並繼承了它還沒清理的東西時：
     *
     * - 中止那一場轉過去的清理（例如它的骰子與桌中央預約）照常履行。
     * - 新場的開局仍是目前的開局，它自己的清理與掛起項目不受影響。
     */
    @Test
    fun `the aborted match's cleanup inherited by the next opening still runs`() = runTest {
        val fixture = Fixture()
        val log = mutableListOf<String>()
        val abortedDice = RetirementObligation(name = "dice of the aborted match", matchId = fixture.game.matchId, steps = listOf(element = "clear" to { log += "aborted" }))
        assertTrue(fixture.openingControls.publishResource(fixture.opening, abortedDice))
        val next = fixture.game.copy(matchId = Uuid.random())
        val nextOpening = checkNotNull(fixture.openingControls.joinOrInstall(next.id, next.matchId, 0L, next.tableState.roundSerial) { true })
        val nextReset = RetirementObligation(name = "reset of the next match", matchId = null, steps = listOf(element = "reset" to { log += "next" }))
        assertTrue(fixture.openingControls.addObligation(nextOpening, nextReset))

        fixture.applyAndDrain(this) { fixture.store.load(AuthoritativeStateSnapshot(games = mapOf(next.id to next))) }

        assertEquals(listOf("aborted"), log)
        assertTrue(fixture.openingControls.isCurrent(nextOpening))
        assertFalse(nextOpening.wall.isCompleted)
        assertEquals(listOf(nextReset), fixture.openingControls.obligations(nextOpening))
    }

    /**
     * 中止後已改回房間的權威狀態，以及只把主執行緒工作排隊、由測試決定何時執行的中止收尾。
     *
     * @property beforeStep 每個收尾步驟執行之前，收到步驟名稱、權威狀態與中止的對局。
     */
    private class Fixture(private val beforeStep: (String, AuthoritativeStateStore, Game) -> Unit = { _, _, _ -> }) {
        /** 房主，真人成員。 */
        val hostId: Uuid = Uuid.random()

        /** 另一位真人成員。 */
        val guestId: Uuid = Uuid.random()

        /** AI 成員。 */
        val aiId: Uuid = Uuid.random()

        /** 不在房間內的旁觀者。 */
        val spectatorId: Uuid = Uuid.random()

        /** 中止的對局。 */
        val game = Game(tableState = FakeTableStateFactory.create(), flowConfig = GameFlowConfig())

        /** 中止後改回的房間。 */
        val room = Room(
            id = game.id,
            hostId = hostId,
            gameConfig = GameConfig(FakeMahjongRuleConfig()),
            playerIds = listOf(hostId, aiId, guestId),
            aiPlayerStrategyKeys = mapOf(aiId to "mahjongcraft:random"),
        )

        /** 權威狀態。 */
        val store = AuthoritativeStateStore()

        /** 目前伺服器的來源。 */
        val serverHolder = ServerHolder().apply { set(WorldRuntimeTestSupport.server()) }

        /** 依序收到的中止通知。 */
        val feedback = mutableListOf<Pair<Uuid, MinecraftPlayerFeedback>>()

        /** 依序清除過世界實體的桌子。 */
        val clearedEntities = mutableListOf<Uuid>()

        /** 只排隊的主執行緒。 */
        private val main = QueuedDispatcher()

        /** 開局控制，中止那一場的開局在清理時退休。 */
        val openingControls = OpeningControls()

        /** 中止那一場尚在進行的開局。 */
        val opening = checkNotNull(openingControls.joinOrInstall(game.id, game.matchId, game.openingGeneration, game.tableState.roundSerial) { true })

        /** 呈現結果，中止前記著中止那一場的呈現。 */
        val presentedTables = PresentedTables().apply { set(game.id, presented(game.matchId)) }

        /** 受測的中止收尾。 */
        private val effects = TablePresentationGameAbortEffects(
            store = store,
            serverHolder = serverHolder,
            locations = TableLocationRegistry().apply { put(game.id, TableLocation("minecraft:overworld", 0, 64, 0)) },
            presentationClearer = { _, tableId, _, tableGone ->
                check(!tableGone) { "An aborted match keeps its table" }
                clearedEntities += tableId
            },
            busyTracker = TablePresentationBusyTracker(ServerHolder(), TableLocationRegistry(), StorePresentationMatchLookup(store)),
            openingControls = openingControls,
            presentedTables = presentedTables,
            feedbackPublisher = object : MinecraftPlayerFeedbackPublisher {
                override fun publish(playerId: Uuid, feedback: MinecraftPlayerFeedback) {
                    this@Fixture.feedback += playerId to feedback
                }
            },
            dispatchers = MainOnlyDispatchers(main),
        )

        /**
         * 寫入中止後的權威狀態並執行中止收尾，在主執行緒工作排隊後先執行 [beforeMainThread]，再執行主執行緒工作。
         *
         * @param scope 執行收尾的測試範圍。
         * @param beforeMainThread 主執行緒工作執行前要做的變更。
         */
        suspend fun applyAndDrain(scope: TestScope, beforeMainThread: suspend () -> Unit = {}) {
            store.load(AuthoritativeStateSnapshot(rooms = mapOf(room.id to room)))
            val steps = DirectSteps { name -> beforeStep(name, store, game) }
            val job = scope.launch { effects.apply(game, room, REASON_ID, steps) }
            scope.runCurrent()
            beforeMainThread()
            main.drain()
            job.join()
        }

        /** 桌面清理是否已執行：中止那一場的開局已退休。 */
        fun tableCleared(): Boolean = !openingControls.isCurrent(opening)

        /**
         * 一份已呈現的桌況。
         *
         * @param matchId 呈現所屬的場次。
         * @return 沒有擺放的呈現結果。
         */
        fun presented(matchId: Uuid) = PresentedTable(matchId = matchId, openingGeneration = 0L, tableState = game.tableState, arrangement = null)
    }

    /**
     * 直接執行步驟的收尾步驟，步驟失敗照原樣往外傳。
     *
     * @property beforeStep 每個步驟執行之前收到步驟名稱。
     */
    private class DirectSteps(private val beforeStep: (String) -> Unit) : CleanupSteps {
        override suspend fun step(name: String, recipientId: Uuid?, block: suspend () -> Unit): Boolean {
            beforeStep(name)
            block()
            return true
        }

        override fun runSynchronously(name: String, recipientId: Uuid?, block: () -> Unit): Boolean {
            beforeStep(name)
            block()
            return true
        }
    }

    private companion object {
        /** 測試使用的中止原因。 */
        const val REASON_ID = "mahjongcraft:test_abort"
    }
}
