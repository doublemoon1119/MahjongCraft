package com.doublemoon1119.mahjongcraft.flow.server.state

import com.doublemoon1119.mahjongcraft.flow.common.game.history.HistoryEventDraft
import com.doublemoon1119.mahjongcraft.flow.common.game.history.HistoryFact
import com.doublemoon1119.mahjongcraft.flow.common.game.history.platform.CommittedGameFacts
import com.doublemoon1119.mahjongcraft.flow.server.game.repository.GameRepositoryImpl
import com.doublemoon1119.mahjongcraft.flow.server.state.result.CommittedFactsListener
import com.doublemoon1119.mahjongcraft.rules.testing.bundledCoreExtensionRegistries
import com.doublemoon1119.mahjongcraft.testing.flow.common.concurrency.runCurrentUntil
import com.doublemoon1119.mahjongcraft.testing.flow.common.game.repository.componentValidatedGameRepository
import com.doublemoon1119.mahjongcraft.testing.logic.table.FakeTableStateFactory
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.CoroutineStart
import kotlinx.coroutines.Deferred
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.async
import kotlinx.coroutines.cancel
import kotlinx.coroutines.launch
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.test.StandardTestDispatcher
import kotlinx.coroutines.test.TestCoroutineScheduler
import java.util.concurrent.CountDownLatch
import java.util.concurrent.atomic.AtomicBoolean
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertTrue
import kotlin.uuid.Uuid

/** 驗證提交事實通知在 JVM 真實並發下的鎖邊界、順序與取消行為。 */
class AuthoritativeStateStoreConcurrencyTest {
    /**
     * 第一筆提交的 listener 被阻塞時，第二筆交易不得進入狀態更新區塊。
     *
     * - 只有第一筆提交的 listener 停住；第二筆若錯誤地進入區塊，它的 listener 不會擋住測試。
     * - 第二筆交易在只由測試執行的排程器上，交易路徑不換調度器。執行完已排入的工作後它停在交易鎖前，
     *   只能等第一筆交易放開鎖後再由排程器接續，所以這時沒有進入區塊不是取樣時機的結果。
     */
    @Test
    fun `second transaction waits for first committed callback`() = runBlocking {
        val store = AuthoritativeStateStore()
        val tableState = FakeTableStateFactory.create()
        val repository = componentValidatedGameRepository(store, bundledCoreExtensionRegistries().componentRegistry)
        repository.setTableState(tableState)
        val committed = CountDownLatch(1)
        val release = CountDownLatch(1)
        val firstCallback = AtomicBoolean(true)
        val secondBlockEntered = AtomicBoolean(false)
        val scope = CoroutineScope(SupervisorJob() + Dispatchers.Default)
        val scheduler = TestCoroutineScheduler()
        val secondScope = CoroutineScope(SupervisorJob() + StandardTestDispatcher(scheduler))

        store.setCommittedFactsListener(
            listener = object : CommittedFactsListener {
                override fun onCommitted(sequence: Long, facts: CommittedGameFacts) {
                    if (firstCallback.compareAndSet(true, false)) {
                        committed.countDown()
                        release.await()
                    }
                }

                override fun onReleased(sequence: Long) = Unit
            },
        )

        val first = scope.async {
            update(repository, tableState.id, 1L)
        }
        var second: Deferred<Unit>? = null
        try {
            committed.await()
            second = secondScope.async {
                repository.updateGame(
                    gameId = tableState.id,
                    history = { _, _, _ -> listOf(HistoryEventDraft(null, HistoryFact.ReturnedToRoom)) },
                ) { current ->
                    secondBlockEntered.set(true)
                    current!!.copy(automaticControlRevision = 2L) to Unit
                }
            }
            scheduler.runCurrent()

            assertFalse(second.isCompleted)
            assertFalse(secondBlockEntered.get())
        } finally {
            release.countDown()
            first.join()
            second?.let { started -> scheduler.runCurrentUntil { started.isCompleted } }
            scope.cancel()
            secondScope.cancel()
        }
        first.await()
        second.await()
        assertTrue(secondBlockEntered.get())
    }

    /** 釋放通知可在不死結的情況下從 store 讀取已提交狀態。 */
    @Test
    fun `released callback can read the committed snapshot`() = runBlocking {
        val store = AuthoritativeStateStore()
        val tableState = FakeTableStateFactory.create()
        val repository = componentValidatedGameRepository(store, bundledCoreExtensionRegistries().componentRegistry)
        repository.setTableState(tableState)
        val released = CompletableDeferred<AuthoritativeStateSnapshot>()
        store.setCommittedFactsListener(
            listener = object : CommittedFactsListener {
                override fun onCommitted(sequence: Long, facts: CommittedGameFacts) = Unit

                override fun onReleased(sequence: Long) {
                    released.complete(runBlocking { store.snapshot() })
                }
            },
        )

        update(repository, tableState.id, 1L)

        assertTrue(released.isCompleted, "The released callback runs before the update returns")
        val snapshot = released.await()
        assertEquals(1L, snapshot.games.getValue(tableState.id).automaticControlRevision)
    }

    /** 提交 callback 取消目前協程後，已提交狀態仍保留且釋放通知仍會送出。 */
    @Test
    fun `release callback runs when the submitting coroutine is cancelled after commit`() = runBlocking {
        val store = AuthoritativeStateStore()
        val tableState = FakeTableStateFactory.create()
        val repository = componentValidatedGameRepository(store, bundledCoreExtensionRegistries().componentRegistry)
        repository.setTableState(tableState)
        val released = CountDownLatch(1)
        lateinit var submittingJob: Job
        store.setCommittedFactsListener(
            listener = object : CommittedFactsListener {
                override fun onCommitted(sequence: Long, facts: CommittedGameFacts) {
                    submittingJob.cancel()
                }

                override fun onReleased(sequence: Long) {
                    released.countDown()
                }
            },
        )

        submittingJob = launch(start = CoroutineStart.LAZY) {
            runCatching { update(repository, tableState.id, 1L) }
        }
        submittingJob.start()
        submittingJob.join()

        assertEquals(0L, released.count, "The released callback ran before the submitting job ended")
        assertEquals(1L, store.getGame(tableState.id)!!.automaticControlRevision)
    }

    /**
     * 以單次歷史事實更新測試對局。
     *
     * @param repository 欲更新的遊戲儲存庫。
     * @param gameId 欲更新的對局 ID。
     * @param revision 寫入的自動操作 revision。
     */
    private suspend fun update(
        repository: GameRepositoryImpl,
        gameId: Uuid,
        revision: Long,
    ) {
        repository.updateGame(
            gameId = gameId,
            history = { _, _, _ -> listOf(HistoryEventDraft(null, HistoryFact.ReturnedToRoom)) },
        ) { current ->
            current!!.copy(automaticControlRevision = revision) to Unit
        }
    }
}
