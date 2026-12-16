package com.doublemoon1119.mahjongcraft.flow.server.state

import com.doublemoon1119.mahjongcraft.flow.common.game.model.Game
import com.doublemoon1119.mahjongcraft.flow.common.game.model.GameConfig
import com.doublemoon1119.mahjongcraft.flow.common.game.model.GameFlowConfig
import com.doublemoon1119.mahjongcraft.flow.common.room.model.platform.Room
import com.doublemoon1119.mahjongcraft.flow.server.state.venue.CommitReceiptSink
import com.doublemoon1119.mahjongcraft.flow.server.state.venue.VenueCommitReceipt
import com.doublemoon1119.mahjongcraft.testing.flow.common.concurrency.runCurrentUntil
import com.doublemoon1119.mahjongcraft.testing.logic.config.FakeMahjongRuleConfig
import com.doublemoon1119.mahjongcraft.testing.logic.table.FakeTableStateFactory
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.CoroutineStart
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.NonCancellable
import kotlinx.coroutines.asCoroutineDispatcher
import kotlinx.coroutines.async
import kotlinx.coroutines.cancel
import kotlinx.coroutines.cancelAndJoin
import kotlinx.coroutines.launch
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.test.StandardTestDispatcher
import kotlinx.coroutines.test.TestCoroutineScheduler
import kotlinx.coroutines.withContext
import java.util.concurrent.CountDownLatch
import java.util.concurrent.Executors
import java.util.concurrent.atomic.AtomicBoolean
import java.util.concurrent.atomic.AtomicInteger
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFailsWith
import kotlin.test.assertFalse
import kotlin.test.assertNull
import kotlin.test.assertTrue
import kotlin.time.Duration.Companion.milliseconds
import kotlin.time.Duration.Companion.seconds
import kotlin.uuid.Uuid

/** [AuthoritativeStateStore] 的寫入租約、存檔目標與退休：撤銷之後沒有發布，存檔交接與權威指派在同一個許可內。 */
class AuthoritativeStateStoreLeaseTest {
    /** 卡在候選計算中的交易不擋住撤銷；之後醒來無法發布，狀態不變。 */
    @Test
    fun `revocation does not wait for a transaction stuck before its permit`() = runBlocking<Unit> {
        val store = AuthoritativeStateStore()
        val entered = CompletableDeferred<Unit>()
        val release = CompletableDeferred<Unit>()
        val room = room()
        val write = async(Dispatchers.IO) {
            runCatching {
                store.update { state ->
                    entered.complete(Unit)
                    release.await()
                    AuthoritativeStateUpdate(state.copy(rooms = state.rooms + (room.id to room)), Unit)
                }
            }
        }
        try {
            entered.await()

            assertTrue(store.revokeWrites(1.seconds), "Nothing holds a permit yet")
        } finally {
            release.complete(Unit)
        }

        assertTrue(write.await().exceptionOrNull() is AuthoritativeRuntimeEndedException)
        assertNull(store.getRoom(room.id))
        assertNull(store.published.value.snapshot.rooms[room.id])
    }

    /**
     * 不經交易的直接發布：撤銷等進行中的區塊結束；撤銷之後不再執行區塊。
     *
     * 撤銷的時限在只由測試推進的排程器上，等待期間不推進時間，所以撤銷只會因區塊結束而返回。
     */
    @Test
    fun `revocation waits for a direct publish and refuses later ones`() = runBlocking<Unit> {
        val store = AuthoritativeStateStore()
        val entered = CountDownLatch(1)
        val release = CountDownLatch(1)
        val scheduler = TestCoroutineScheduler()
        val caller = CoroutineScope(StandardTestDispatcher(scheduler))
        val direct = async(Dispatchers.IO) {
            store.withinPublishPermit {
                entered.countDown()
                release.await()
                "published"
            }
        }
        try {
            entered.await()

            val revoked = caller.async { store.revokeWrites(5.seconds) }
            scheduler.runCurrent()
            assertTrue(store.writeLease.isRevoked)
            assertFalse(revoked.isCompleted, "Revocation waits for the direct publish")
            release.countDown()
            scheduler.runCurrentUntil { revoked.isCompleted }

            assertTrue(revoked.await())
        } finally {
            release.countDown()
            caller.cancel()
        }
        assertEquals("published", direct.await())
        val ran = AtomicBoolean(false)
        assertNull(store.withinPublishPermit { ran.set(true) })
        assertFalse(ran.get())
    }

    /**
     * 已把存檔交給容器、還沒指派權威狀態的寫入：撤銷等它完成，兩者都完成後才返回。
     *
     * 撤銷的時限在只由測試推進的排程器上，等待期間不推進時間。
     */
    @Test
    fun `revocation waits for a holder between the save and the assignment`() = runBlocking<Unit> {
        val store = AuthoritativeStateStore()
        val entered = CountDownLatch(1)
        val release = CountDownLatch(1)
        val target = store.installRecordingSaveTarget()
        target.onPublish = {
            entered.countDown()
            release.await()
        }
        val scheduler = TestCoroutineScheduler()
        val caller = CoroutineScope(StandardTestDispatcher(scheduler))
        val room = room()
        val write = launch(Dispatchers.IO) { store.update { state -> AuthoritativeStateUpdate(state.copy(rooms = state.rooms + (room.id to room)), Unit) } }
        try {
            entered.await()

            val revoked = caller.async { store.revokeWrites(5.seconds) }
            scheduler.runCurrent()
            assertTrue(store.writeLease.isRevoked)
            assertFalse(revoked.isCompleted, "Revocation waits for the permit holder")
            release.countDown()
            scheduler.runCurrentUntil { revoked.isCompleted }

            assertTrue(revoked.await())
        } finally {
            release.countDown()
            caller.cancel()
        }
        write.join()
        assertEquals(room, store.getRoom(room.id))
    }

    /**
     * 撤銷逾時後容器才凍結：之後醒來的持有者存檔發布失敗，不指派權威狀態，在許可之外回報，寫入以執行階段結束失敗。
     *
     * 持有者進入存檔發布之後，才在只由測試推進的排程器上推進撤銷的時限；持有者在撤銷逾時之後才放行。
     */
    @Test
    fun `a holder past the deadline whose container froze adopts nothing`() = runBlocking<Unit> {
        val reports = mutableListOf<Pair<CommitCallback, Boolean>>()
        lateinit var store: AuthoritativeStateStore
        store = AuthoritativeStateStore(failureReporter = reporter { callback -> reports += callback to store.writeLease.isPublishing })
        val entered = CountDownLatch(1)
        val release = CountDownLatch(1)
        val frozen = AtomicBoolean(false)
        store.installSaveTarget {
            PreparedAuthoritativeSave {
                entered.countDown()
                release.await()
                if (frozen.get()) AuthoritativeSavePublication.FROZEN else AuthoritativeSavePublication.PUBLISHED
            }
        }
        val scheduler = TestCoroutineScheduler()
        val caller = CoroutineScope(StandardTestDispatcher(scheduler))
        val room = room()
        val write = async(Dispatchers.IO) { runCatching { store.update { state -> AuthoritativeStateUpdate(state.copy(rooms = state.rooms + (room.id to room)), Unit) } } }
        try {
            entered.await()

            val revoked = caller.async { store.revokeWrites(REVOCATION_TIMEOUT) }
            scheduler.runCurrent()
            scheduler.advanceTimeBy(REVOCATION_TIMEOUT)
            scheduler.runCurrent()
            assertTrue(revoked.isCompleted)
            assertFalse(revoked.await(), "The paused holder outlives the deadline")
            frozen.set(true)
        } finally {
            release.countDown()
            caller.cancel()
        }

        assertTrue(write.await().exceptionOrNull() is AuthoritativeRuntimeEndedException)
        assertNull(store.getRoom(room.id))
        assertNull(store.published.value.snapshot.rooms[room.id])
        assertEquals(listOf(CommitCallback.SAVE_HAND_OFF to false), reports, "The frozen save is reported once, outside the permit")
    }

    /** 檢查可寫入之後、領取許可之前撤銷：準備好的存檔不發布，寫入以執行階段結束失敗，狀態不變。 */
    @Test
    fun `revocation during save preparation publishes nothing`() = runBlocking<Unit> {
        val store = AuthoritativeStateStore()
        val entered = CountDownLatch(1)
        val release = CountDownLatch(1)
        val publishes = AtomicInteger()
        store.installSaveTarget {
            entered.countDown()
            release.await()
            PreparedAuthoritativeSave {
                publishes.incrementAndGet()
                AuthoritativeSavePublication.PUBLISHED
            }
        }
        val room = room()
        val write = async(Dispatchers.IO) { runCatching { store.update { state -> AuthoritativeStateUpdate(state.copy(rooms = state.rooms + (room.id to room)), Unit) } } }
        try {
            entered.await()

            assertTrue(store.revokeWrites(1.seconds))
        } finally {
            release.countDown()
        }

        assertTrue(write.await().exceptionOrNull() is AuthoritativeRuntimeEndedException)
        assertEquals(0, publishes.get())
        assertNull(store.getRoom(room.id))
    }

    /** 存檔準備的嚴重錯誤拒絕新的場次時不消耗到場序號：之後成功開的場次拿到原本會拿到的序號。 */
    @Test
    fun `a rejected write consumes no arrival sequence`() = runBlocking<Unit> {
        val store = AuthoritativeStateStore()
        val target = store.installRecordingSaveTarget()
        target.onPrepare = { throw PrepareError() }
        val game = Game(FakeTableStateFactory.create(), GameFlowConfig())

        assertFailsWith<PrepareError> { store.update { state -> AuthoritativeStateUpdate(state.copy(games = state.games + (game.id to game)), Unit) } }
        target.onPrepare = {}
        store.update { state -> AuthoritativeStateUpdate(state.copy(games = state.games + (game.id to game)), Unit) }

        assertEquals(1L, store.published.value.arrivalSequences.getValue(game.id))
    }

    /** 存檔已設定、但容器在標記待保存之前凍結：照常採用，可能遺失的存檔交給回報器。 */
    @Test
    fun `a late save is adopted and reported`() = runBlocking<Unit> {
        val callbacks = mutableListOf<CommitCallback>()
        val store = AuthoritativeStateStore(
            failureReporter = object : AuthoritativeStateFailureReporter {
                override fun onHistoryRecordingFailed(matchId: Uuid, failure: Throwable) = Unit

                override fun onHistoryTableChangeUnavailable(matchId: Uuid, failure: Throwable) = Unit

                override fun onCommitCallbackFailed(callback: CommitCallback, failure: Throwable) {
                    callbacks += callback
                }
            },
        )
        store.installSaveTarget { PreparedAuthoritativeSave { AuthoritativeSavePublication.PUBLISHED_LATE } }
        val room = room()

        store.update { state -> AuthoritativeStateUpdate(state.copy(rooms = state.rooms + (room.id to room)), Unit) }

        assertEquals(room, store.getRoom(room.id))
        assertEquals(listOf(CommitCallback.SAVE_HAND_OFF), callbacks)
    }

    /** 撤銷之後的載入不改任何東西：載入代數與狀態維持。 */
    @Test
    fun `a load after revocation changes nothing`() = runBlocking<Unit> {
        val store = AuthoritativeStateStore()
        val kept = room()
        store.load(AuthoritativeStateSnapshot(rooms = mapOf(kept.id to kept)))
        val generation = store.published.value.loadGeneration
        assertTrue(store.revokeWrites(1.seconds))

        assertFailsWith<AuthoritativeRuntimeEndedException> { store.load(AuthoritativeStateSnapshot()) }

        assertEquals(generation, store.published.value.loadGeneration)
        assertEquals(kept, store.getRoom(kept.id))
    }

    /** 退休之後才完成的持有者：私有指派照常完成，但對外仍是退休的空狀態，讀取也是空的。 */
    @Test
    fun `retirement masks a holder that resumes afterwards`() = runBlocking<Unit> {
        val store = AuthoritativeStateStore()
        val entered = CountDownLatch(1)
        val release = CountDownLatch(1)
        store.installRecordingSaveTarget().onPublish = {
            entered.countDown()
            release.await()
        }
        val room = room()
        val write = launch(Dispatchers.IO) { store.update { state -> AuthoritativeStateUpdate(state.copy(rooms = state.rooms + (room.id to room)), Unit) } }
        try {
            entered.await()

            store.retire()
        } finally {
            release.countDown()
        }
        write.join()

        assertFalse(store.isAvailable)
        assertEquals(AuthoritativeStateSnapshot(), store.state.value)
        assertEquals(-1L, store.published.value.loadGeneration)
        assertNull(store.getRoom(room.id))
    }

    /**
     * 退休不等待訂閱者：確認訂閱者停在收集回呼內時，另一個執行緒可以完成退休並發布空狀態。
     *
     * 清理時先放行訂閱者，等待其協程結束後再關閉執行器。退休若改成等待訂閱者，這個測試會停住而不會通過。
     */
    @Test
    fun `retirement does not wait for a stalled collector`() = runBlocking<Unit> {
        val store = AuthoritativeStateStore()
        val serverThread = Executors.newSingleThreadExecutor()
        val stalled = CountDownLatch(1)
        val release = CountDownLatch(1)
        val room = room()
        val collector = launch(serverThread.asCoroutineDispatcher()) {
            store.state.collect { snapshot ->
                if (room.id in snapshot.rooms) {
                    stalled.countDown()
                    release.await()
                }
            }
        }
        try {
            store.update { state -> AuthoritativeStateUpdate(state.copy(rooms = state.rooms + (room.id to room)), Unit) }
            stalled.await()

            store.retire()

            assertEquals(AuthoritativeStateSnapshot(), store.state.value)
        } finally {
            release.countDown()
            try {
                withContext(NonCancellable) { collector.cancelAndJoin() }
            } finally {
                serverThread.shutdown()
            }
        }
    }

    /** 寫入端執行緒上直接恢復、卡住的訂閱者：它在許可之外執行，別的執行緒退休也不等它；之後送出的回執仍是這筆寫入採用的對局。 */
    @OptIn(ExperimentalCoroutinesApi::class)
    @Test
    fun `retirement does not wait for an inline collector stalled on the writer thread`() = runBlocking<Unit> {
        val store = AuthoritativeStateStore()
        val stalled = CountDownLatch(1)
        val release = CountDownLatch(1)
        val inPermit = AtomicBoolean(true)
        val game = Game(FakeTableStateFactory.create(), GameFlowConfig())
        val receipts = mutableListOf<VenueCommitReceipt>()
        val sink = object : CommitReceiptSink() {
            override fun onCommitted(receipt: VenueCommitReceipt) {
                receipts += receipt
            }
        }
        val collector = launch(Dispatchers.Unconfined, start = CoroutineStart.UNDISPATCHED) {
            store.state.collect { snapshot ->
                if (game.id in snapshot.games) {
                    inPermit.set(store.writeLease.isPublishing)
                    stalled.countDown()
                    release.await()
                }
            }
        }
        try {
            val write = launch(Dispatchers.IO + sink) { store.update { state -> AuthoritativeStateUpdate(state.copy(games = state.games + (game.id to game)), Unit) } }
            stalled.await()

            store.retire()

            assertFalse(inPermit.get(), "The collector resumed after the permit ended")
            assertEquals(AuthoritativeStateSnapshot(), store.state.value)
            release.countDown()
            write.join()
            assertEquals(game.id, receipts.single().after?.id, "The receipt describes the adopted game, not the retired view")
        } finally {
            release.countDown()
            collector.cancel()
        }
    }

    /** 立即派送的訂閱者也在發布許可之外執行。 */
    @OptIn(ExperimentalCoroutinesApi::class)
    @Test
    fun `an immediate collector runs outside the publish permit`() = runBlocking<Unit> {
        val store = AuthoritativeStateStore()
        val observed = mutableListOf<Boolean>()
        val collector = launch(Dispatchers.Unconfined, start = CoroutineStart.UNDISPATCHED) {
            store.state.collect { observed += store.writeLease.isPublishing }
        }
        val room = room()

        store.update { state -> AuthoritativeStateUpdate(state.copy(rooms = state.rooms + (room.id to room)), Unit) }
        collector.cancel()

        assertEquals(listOf(false, false), observed)
    }

    /** 安裝時有尚未保存的變更就先交出；關閉之後不能再安裝。 */
    @Test
    fun `install hands off pending changes and close prevents later installs`() = runBlocking<Unit> {
        val store = AuthoritativeStateStore()
        val room = room()
        store.update { state -> AuthoritativeStateUpdate(state.copy(rooms = state.rooms + (room.id to room)), Unit) }
        val saved = mutableListOf<AuthoritativeStateSnapshot>()

        store.installRecordingSaveTarget { saved += it }

        assertEquals(listOf(room), saved.single().rooms.values.toList())
        val closed = AuthoritativeStateStore()
        closed.closeSaveTarget()
        assertFailsWith<AuthoritativeRuntimeEndedException> { closed.installRecordingSaveTarget() }
    }

    /** 測試使用的時限所在的伴生物件。 */
    private companion object {
        /** 持有者卡住時撤銷等待的上限，由測試推進。 */
        val REVOCATION_TIMEOUT = 100.milliseconds
    }

    /** 不可隔離的存檔準備失敗。 */
    private class PrepareError : Error("prepare")

    /**
     * @param onCommitCallbackFailed 收到提交通知失敗時呼叫。
     * @return 只轉交提交通知失敗的回報器。
     */
    private fun reporter(onCommitCallbackFailed: (CommitCallback) -> Unit): AuthoritativeStateFailureReporter = object : AuthoritativeStateFailureReporter {
        override fun onHistoryRecordingFailed(matchId: Uuid, failure: Throwable) = Unit

        override fun onHistoryTableChangeUnavailable(matchId: Uuid, failure: Throwable) = Unit

        override fun onCommitCallbackFailed(callback: CommitCallback, failure: Throwable) = onCommitCallbackFailed(callback)
    }

    /** @return 一個新的房間。 */
    private fun room(): Room {
        val hostId = Uuid.random()
        return Room(id = Uuid.random(), hostId = hostId, gameConfig = GameConfig(FakeMahjongRuleConfig()), playerIds = listOf(hostId))
    }
}
