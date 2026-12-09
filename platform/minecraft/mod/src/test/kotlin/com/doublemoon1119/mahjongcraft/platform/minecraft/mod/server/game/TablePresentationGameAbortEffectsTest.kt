package com.doublemoon1119.mahjongcraft.platform.minecraft.mod.server.game

import com.doublemoon1119.mahjongcraft.flow.common.game.model.Game
import com.doublemoon1119.mahjongcraft.flow.common.game.model.GameConfig
import com.doublemoon1119.mahjongcraft.flow.common.game.model.GameFlowConfig
import com.doublemoon1119.mahjongcraft.flow.common.room.model.internal.Room
import com.doublemoon1119.mahjongcraft.flow.server.game.service.CleanupSteps
import com.doublemoon1119.mahjongcraft.flow.server.state.AuthoritativeStateSnapshot
import com.doublemoon1119.mahjongcraft.flow.server.state.AuthoritativeStateStore
import com.doublemoon1119.mahjongcraft.platform.minecraft.mod.server.ServerHolder
import com.doublemoon1119.mahjongcraft.platform.minecraft.mod.server.runtime.MainOnlyDispatchers
import com.doublemoon1119.mahjongcraft.platform.minecraft.mod.server.runtime.QueuedDispatcher
import com.doublemoon1119.mahjongcraft.platform.minecraft.mod.server.runtime.WorldRuntimeTestSupport
import com.doublemoon1119.mahjongcraft.platform.minecraft.text.MinecraftPlayerFeedback
import com.doublemoon1119.mahjongcraft.platform.minecraft.text.MinecraftPlayerFeedbackPublisher
import com.doublemoon1119.mahjongcraft.testing.logic.config.FakeMahjongRuleConfig
import com.doublemoon1119.mahjongcraft.testing.logic.table.FakeTableStateFactory
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.launch
import kotlinx.coroutines.test.TestScope
import kotlinx.coroutines.test.runCurrent
import kotlinx.coroutines.test.runTest
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertTrue
import kotlin.uuid.Uuid

/** 驗證對局中止的通知：只送給房間的真人成員；伺服器替換、場地開新場或房間修改時不送。 */
@OptIn(ExperimentalCoroutinesApi::class)
class TablePresentationGameAbortEffectsTest {
    /** 房間的真人成員各收到一次中止通知，AI 成員與不在房間的旁觀者都不會收到。 */
    @Test
    fun `the abort notice goes to the room's human members only`() = runTest {
        val fixture = Fixture()

        fixture.applyAndDrain(this)

        assertEquals<List<Pair<Uuid, MinecraftPlayerFeedback>>>(
            expected = fixture.room.humanPlayerIds.map { it to MinecraftPlayerFeedback.MatchAborted(REASON_ID) },
            actual = fixture.feedback,
        )
        assertTrue(fixture.feedback.none { (playerId, _) -> playerId == fixture.aiId || playerId == fixture.spectatorId })
    }

    /** 主執行緒工作執行前伺服器已被替換時不送中止通知。 */
    @Test
    fun `a replaced server gets no abort notice`() = runTest {
        val fixture = Fixture()

        fixture.applyAndDrain(this) { fixture.serverHolder.set(WorldRuntimeTestSupport.server()) }

        assertTrue(fixture.feedback.isEmpty())
    }

    /** 主執行緒工作執行前場地已開新場時不送中止通知。 */
    @Test
    fun `a new match gets no abort notice`() = runTest {
        val fixture = Fixture()
        val next = fixture.game.copy(matchId = Uuid.random())

        fixture.applyAndDrain(this) { fixture.store.load(AuthoritativeStateSnapshot(games = mapOf(next.id to next))) }

        assertTrue(fixture.feedback.isEmpty())
    }

    /** 主執行緒工作執行前房間已有成員離開時不送中止通知。 */
    @Test
    fun `a changed room gets no abort notice`() = runTest {
        val fixture = Fixture()

        fixture.applyAndDrain(this) {
            val guestLeft = fixture.room.copy(playerIds = fixture.room.playerIds - fixture.guestId)
            fixture.store.load(AuthoritativeStateSnapshot(rooms = mapOf(fixture.room.id to guestLeft)))
        }

        assertTrue(fixture.feedback.isEmpty())
    }

    /**
     * 中止後已改回房間的權威狀態，以及只把主執行緒工作排隊、由測試決定何時執行的中止收尾。
     */
    private class Fixture {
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

        /** 只排隊的主執行緒。 */
        private val main = QueuedDispatcher()

        /** 受測的中止收尾。 */
        private val effects = TablePresentationGameAbortEffects(
            store = store,
            serverHolder = serverHolder,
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
            val steps = DirectSteps()
            val job = scope.launch { effects.apply(game, room, REASON_ID, steps) }
            scope.runCurrent()
            beforeMainThread()
            main.drain()
            job.join()
        }
    }

    /** 直接執行步驟的收尾步驟，步驟失敗照原樣往外傳。 */
    private class DirectSteps : CleanupSteps {
        override suspend fun step(name: String, recipientId: Uuid?, block: suspend () -> Unit): Boolean {
            block()
            return true
        }

        override fun runSynchronously(name: String, recipientId: Uuid?, block: () -> Unit): Boolean {
            block()
            return true
        }
    }

    private companion object {
        /** 測試使用的中止原因。 */
        const val REASON_ID = "mahjongcraft:test_abort"
    }
}
