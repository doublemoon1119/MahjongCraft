package com.doublemoon1119.mahjongcraft.flow.server.game.decision

import com.doublemoon1119.mahjongcraft.flow.common.game.model.Game
import com.doublemoon1119.mahjongcraft.flow.common.game.model.GameFlowConfig
import com.doublemoon1119.mahjongcraft.flow.common.time.MonotonicClock
import com.doublemoon1119.mahjongcraft.flow.server.game.repository.FakeGameRepository
import com.doublemoon1119.mahjongcraft.logic.base.Tile
import com.doublemoon1119.mahjongcraft.testing.flow.common.concurrency.runCurrentUntil
import com.doublemoon1119.mahjongcraft.testing.logic.base.FakeHandFactory
import com.doublemoon1119.mahjongcraft.testing.logic.table.FakeMahjongPlayerFactory
import com.doublemoon1119.mahjongcraft.testing.logic.table.FakeTableStateFactory
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.asCoroutineDispatcher
import kotlinx.coroutines.async
import kotlinx.coroutines.cancel
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.test.StandardTestDispatcher
import kotlinx.coroutines.test.TestCoroutineScheduler
import java.util.concurrent.CountDownLatch
import java.util.concurrent.Executors
import java.util.concurrent.TimeUnit
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertTrue
import kotlin.time.Duration
import kotlin.time.Duration.Companion.milliseconds
import kotlin.uuid.Uuid

/** [GameDecisionTimerManager.settleAll] 遇到同步卡住執行緒的場時，仍在時限後返回的測試。 */
class GameDecisionTimerManagerBlockingSettleTest {
    /**
     * 一場在交易前同步卡住執行緒時，結算在時限與寬限之後返回，那一場列為未結算，其他場照常結算。
     *
     * - 每一場的工作在測試建立的執行緒上執行，時限所在的呼叫端則在只由測試推進的調度器上。
     * - 卡住的場進入交易前的回呼之後才推進時限與寬限；回傳結果時卡住的場仍未放行，所以結算沒有等它。
     * - 另一場的工作在真實執行緒上完成，期間不推進時間，只反覆執行已經排入的工作直到結算返回。
     * - 結束時放行卡住的場，關閉並等待執行各場工作的執行緒。
     */
    @Test
    fun `a venue that blocks its thread is left behind`(): Unit = runBlocking {
        val repository = FakeGameRepository()
        val clock = object : MonotonicClock {
            override fun now(): Duration = Duration.ZERO
        }
        val manager = GameDecisionTimerManager(
            gameRepository = repository,
            authorityResolver = GameDecisionAuthorityResolver(),
            timerFactory = PlayerDecisionTimerFactory(clock),
            clock = clock,
        )
        val games = List(2) { ownTurnGame() }
        games.forEach { game ->
            repository.setGame(game)
            manager.reconcile(game.id)
        }
        val entered = CountDownLatch(1)
        val release = CountDownLatch(1)
        var blocked: Uuid? = null
        repository.beforeWrite = {
            repository.beforeWrite = null
            blocked = manager.venueIds().first()
            entered.countDown()
            release.await()
        }
        val venuePool = Executors.newFixedThreadPool(VENUE_THREADS)
        val scheduler = TestCoroutineScheduler()
        val caller = CoroutineScope(StandardTestDispatcher(scheduler))

        try {
            val settling = caller.async {
                manager.settleAll(perVenueTimeout = VENUE_TIMEOUT, cancellationGrace = CANCELLATION_GRACE, venueContext = venuePool.asCoroutineDispatcher())
            }
            scheduler.runCurrent()
            entered.await()
            scheduler.advanceTimeBy(VENUE_TIMEOUT)
            scheduler.runCurrent()
            scheduler.advanceTimeBy(CANCELLATION_GRACE)
            scheduler.runCurrent()
            scheduler.runCurrentUntil { settling.isCompleted }

            assertEquals(1L, release.count, "The blocked venue was released before settleAll returned")
            assertEquals(setOf(checkNotNull(blocked)), settling.await())
            assertTrue(repository.getGame(games.single { it.id != blocked }.id)!!.interruptedBaseByPlayerId.isNotEmpty())
        } finally {
            release.countDown()
            caller.cancel()
            venuePool.shutdown()
            venuePool.awaitTermination(Long.MAX_VALUE, TimeUnit.DAYS)
        }
    }

    /** [a venue that blocks its thread is left behind] 使用的時限所在的伴生物件。 */
    private companion object {
        /** 每一場的結算時限。 */
        val VENUE_TIMEOUT = 200.milliseconds

        /** 逾時取消後等待的寬限。 */
        val CANCELLATION_GRACE = 100.milliseconds

        /** 執行各場工作的執行緒數：卡住的場佔一條，另一場用另一條。 */
        const val VENUE_THREADS = 2
    }

    /**
     * 建立單一玩家正在自己回合打牌的對局。
     *
     * @return 對局。
     */
    private fun ownTurnGame(): Game = Game(
        tableState = FakeTableStateFactory.create(
            players = listOf(FakeMahjongPlayerFactory.create(id = Uuid.random(), hand = FakeHandFactory.create(lastDrawn = Tile.Honor.East))),
        ),
        flowConfig = GameFlowConfig(),
    )
}
