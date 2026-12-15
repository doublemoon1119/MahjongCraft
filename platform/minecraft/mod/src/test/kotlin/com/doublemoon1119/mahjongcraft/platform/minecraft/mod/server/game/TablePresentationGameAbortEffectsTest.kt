@file:OptIn(MahjongCraftInternalApi::class)

package com.doublemoon1119.mahjongcraft.platform.minecraft.mod.server.game

import com.doublemoon1119.mahjongcraft.flow.common.game.model.Game
import com.doublemoon1119.mahjongcraft.flow.common.game.model.GameConfig
import com.doublemoon1119.mahjongcraft.flow.common.game.model.GameFlowConfig
import com.doublemoon1119.mahjongcraft.flow.common.room.model.platform.Room
import com.doublemoon1119.mahjongcraft.flow.server.game.service.CleanupSteps
import com.doublemoon1119.mahjongcraft.flow.server.state.AuthoritativeStateSnapshot
import com.doublemoon1119.mahjongcraft.flow.server.state.AuthoritativeStateStore
import com.doublemoon1119.mahjongcraft.flow.server.state.AuthoritativeStateUpdate
import com.doublemoon1119.mahjongcraft.platform.minecraft.api.MahjongCraftInternalApi
import com.doublemoon1119.mahjongcraft.platform.minecraft.mod.server.ServerHolder
import com.doublemoon1119.mahjongcraft.platform.minecraft.mod.server.notification.ImmediatePlayerFeedback
import com.doublemoon1119.mahjongcraft.platform.minecraft.mod.server.persistence.AuthoritativeStatePersistence
import com.doublemoon1119.mahjongcraft.platform.minecraft.mod.server.runtime.MainOnlyDispatchers
import com.doublemoon1119.mahjongcraft.platform.minecraft.mod.server.runtime.QueuedDispatcher
import com.doublemoon1119.mahjongcraft.platform.minecraft.mod.server.runtime.WorldEntryServices
import com.doublemoon1119.mahjongcraft.platform.minecraft.mod.server.runtime.WorldRuntime
import com.doublemoon1119.mahjongcraft.platform.minecraft.mod.server.runtime.WorldRuntimeHolder
import com.doublemoon1119.mahjongcraft.platform.minecraft.mod.server.runtime.WorldRuntimeTestSupport
import com.doublemoon1119.mahjongcraft.platform.minecraft.text.MinecraftPlayerFeedback
import com.doublemoon1119.mahjongcraft.testing.flow.server.session.testServerSessionAuthority
import com.doublemoon1119.mahjongcraft.testing.logic.config.FakeMahjongRuleConfig
import com.doublemoon1119.mahjongcraft.testing.logic.table.FakeTableStateFactory
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.launch
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.test.TestScope
import kotlinx.coroutines.test.runCurrent
import kotlinx.coroutines.test.runTest
import net.minecraft.server.MinecraftServer
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertTrue
import kotlin.uuid.Uuid

/**
 * 驗證對局中止的通知：只送給房間的真人成員；狀態不再出自中止的發行者、場地開新場或房間修改時整批不送；
 * 決定送出之後逐位送出，送出途中的變更與前一位的失敗都不影響後面的收件者。
 */
@OptIn(ExperimentalCoroutinesApi::class)
class TablePresentationGameAbortEffectsTest {
    /** 房間的真人成員各收到一次中止通知，AI 成員與不在房間的旁觀者都不會收到。 */
    @Test
    fun `the abort notice goes to the room's human members only`() = runTest {
        val fixture = Fixture()

        fixture.applyAndDrain(this)

        assertEquals<List<Pair<Uuid, MinecraftPlayerFeedback>>>(fixture.expectedNotices(), fixture.feedback)
        assertTrue(fixture.feedback.none { (playerId, _) -> playerId == fixture.aiId || playerId == fixture.spectatorId })
    }

    /** 通知排進主執行緒之後、執行之前呼叫端被取消，仍送給每位真人成員各一次。 */
    @Test
    fun `a caller cancelled while the notice is queued still sends it once`() = runTest {
        val fixture = Fixture()

        fixture.applyAndDrain(this, cancelCaller = true)

        assertEquals<List<Pair<Uuid, MinecraftPlayerFeedback>>>(fixture.expectedNotices(), fixture.feedback)
    }

    /** 主執行緒工作執行前擷取的伺服器已換成另一個伺服器的執行期時不送。 */
    @Test
    fun `a replaced server gets no abort notice`() = runTest {
        val fixture = Fixture()

        fixture.applyAndDrain(this) { fixture.replaceRuntime(server = WorldRuntimeTestSupport.server(), store = fixture.store) }

        assertTrue(fixture.feedback.isEmpty())
    }

    /** 同一個伺服器換成另一個 store，載入代數數字相同、房間物件相同、沒有對局時仍不送。 */
    @Test
    fun `another store with the same load generation gets no abort notice`() = runTest {
        val fixture = Fixture()
        val other = AuthoritativeStateStore()

        fixture.applyAndDrain(this) {
            other.load(AuthoritativeStateSnapshot(rooms = mapOf(fixture.room.id to fixture.room)))
            assertEquals(fixture.store.published.value.loadGeneration, other.published.value.loadGeneration)
            fixture.replaceRuntime(server = fixture.server, store = other)
        }

        assertTrue(fixture.feedback.isEmpty())
    }

    /** 同一個 store 重新載入同樣的內容後不送。 */
    @Test
    fun `a reloaded store gets no abort notice`() = runTest {
        val fixture = Fixture()

        fixture.applyAndDrain(this) { fixture.store.load(fixture.store.snapshot()) }

        assertTrue(fixture.feedback.isEmpty())
    }

    /** 主執行緒工作執行前場地已開新場時不送。 */
    @Test
    fun `a new match gets no abort notice`() = runTest {
        val fixture = Fixture()
        val next = fixture.game.copy(matchId = Uuid.random())

        fixture.applyAndDrain(this) {
            fixture.store.update { state ->
                AuthoritativeStateUpdate(state.copy(games = state.games + (next.id to next), rooms = state.rooms - next.id), Unit)
            }
        }

        assertTrue(fixture.feedback.isEmpty())
    }

    /** 主執行緒工作執行前房間已有成員離開時不送。 */
    @Test
    fun `a changed room gets no abort notice`() = runTest {
        val fixture = Fixture()

        fixture.applyAndDrain(this) { fixture.editRoom() }

        assertTrue(fixture.feedback.isEmpty())
    }

    /** 送出途中房間被修改，已決定的這一批仍全部送出。 */
    @Test
    fun `a room edit during the batch does not stop the remaining notices`() = runTest {
        val fixture = Fixture()
        fixture.onSend = { if (fixture.feedback.size == 1) runBlocking { fixture.editRoom() } }

        fixture.applyAndDrain(this)

        assertEquals<List<Pair<Uuid, MinecraftPlayerFeedback>>>(fixture.expectedNotices(), fixture.feedback)
    }

    /** 前一位收件者送出失敗時，後一位仍實際送出，失敗由步驟回報。 */
    @Test
    fun `a failed recipient does not skip the next one`() = runTest {
        val fixture = Fixture()
        fixture.onSend = { playerId -> if (playerId == fixture.hostId) error("send failed") }

        fixture.applyAndDrain(this)

        assertEquals<List<Pair<Uuid, MinecraftPlayerFeedback>>>(listOf(fixture.guestId to MinecraftPlayerFeedback.MatchAborted(REASON_ID)), fixture.feedback)
        assertEquals<List<Uuid?>>(listOf(fixture.hostId), fixture.steps.failedRecipients)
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

        /** 中止時的伺服器。 */
        val server: MinecraftServer = WorldRuntimeTestSupport.server()

        /** 目前的執行期。 */
        private val runtimes = WorldRuntimeHolder().also { it.publish(runtimeOf(server, store)) }

        /** 依序實際送出的中止通知。 */
        val feedback = mutableListOf<Pair<Uuid, MinecraftPlayerFeedback>>()

        /** 每次送出前呼叫，可丟出失敗或修改狀態。 */
        var onSend: (Uuid) -> Unit = {}

        /** 隔離每個步驟失敗的收尾步驟。 */
        val steps = IsolatingSteps()

        /** 只排隊的主執行緒。 */
        private val main = QueuedDispatcher()

        /** 受測的中止收尾。 */
        private val effects = TablePresentationGameAbortEffects(
            serverHolder = ServerHolder().apply { set(server) },
            runtimes = runtimes,
            feedback = ImmediatePlayerFeedback { _, playerId, feedback ->
                onSend(playerId)
                this.feedback += playerId to feedback
            },
            dispatchers = MainOnlyDispatchers(main),
        )

        /** 房間每位真人成員各一則中止通知。 */
        fun expectedNotices(): List<Pair<Uuid, MinecraftPlayerFeedback>> = room.humanPlayerIds.map { it to MinecraftPlayerFeedback.MatchAborted(REASON_ID) }

        /**
         * 撤除目前的執行期，改發布 [server] 與 [store] 組成的執行期。
         *
         * @param server 新執行期的伺服器。
         * @param store 新執行期的權威狀態。
         */
        fun replaceRuntime(server: MinecraftServer, store: AuthoritativeStateStore) {
            runtimes.findOwnedBy(this.server)?.let(runtimes::clear)
            runtimes.publish(runtimeOf(server, store))
        }

        /** 讓訪客離開房間，房間換成另一個實例。 */
        suspend fun editRoom() {
            store.update { state ->
                AuthoritativeStateUpdate(state.copy(rooms = state.rooms + (room.id to room.copy(playerIds = room.playerIds - guestId))), Unit)
            }
        }

        /**
         * 寫入中止後的權威狀態並執行中止收尾，在主執行緒工作排隊後先執行 [beforeMainThread]，再執行主執行緒工作。
         *
         * @param scope 執行收尾的測試範圍。
         * @param cancelCaller 主執行緒工作執行前是否取消呼叫端。
         * @param beforeMainThread 主執行緒工作執行前要做的變更。
         */
        suspend fun applyAndDrain(scope: TestScope, cancelCaller: Boolean = false, beforeMainThread: suspend () -> Unit = {}) {
            store.load(AuthoritativeStateSnapshot(rooms = mapOf(room.id to room)))
            val origin = store.currentOrigin()
            val job = scope.launch { effects.apply(game, room, origin, REASON_ID, steps) }
            scope.runCurrent()
            if (cancelCaller) job.cancel()
            beforeMainThread()
            main.drain()
            job.join()
        }

        /**
         * 建立以 [store] 為權威狀態、屬於 [server] 的執行期。
         *
         * @param server 執行期的伺服器。
         * @param store 執行期的權威狀態。
         * @return 執行期。
         */
        private fun runtimeOf(server: MinecraftServer, store: AuthoritativeStateStore): WorldRuntime = WorldRuntimeTestSupport.runtime(server).also {
            val persistence = WorldRuntimeTestSupport.allocate(AuthoritativeStatePersistence::class.java)
            WorldRuntimeTestSupport.put(persistence, AuthoritativeStatePersistence::class.java, "authority", testServerSessionAuthority(store))
            WorldRuntimeTestSupport.put(it.services, WorldEntryServices::class.java, "statePersistence", persistence)
        }
    }

    /** 直接執行步驟的收尾步驟；可隔離的失敗記下收件者與錯誤後回報 false，不往外傳。 */
    private class IsolatingSteps : CleanupSteps {
        /** 失敗的收件者與錯誤，依發生順序。 */
        val failures = mutableListOf<Pair<Uuid?, IllegalStateException>>()

        /** 失敗的收件者，依發生順序。 */
        val failedRecipients: List<Uuid?>
            get() = failures.map { it.first }

        override suspend fun step(name: String, recipientId: Uuid?, block: suspend () -> Unit): Boolean = try {
            block()
            true
        } catch (exception: IllegalStateException) {
            failures += recipientId to exception
            false
        }

        override fun runSynchronously(name: String, recipientId: Uuid?, block: () -> Unit): Boolean = try {
            block()
            true
        } catch (exception: IllegalStateException) {
            failures += recipientId to exception
            false
        }
    }

    private companion object {
        /** 測試使用的中止原因。 */
        const val REASON_ID = "mahjongcraft:test_abort"
    }
}
