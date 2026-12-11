package com.doublemoon1119.mahjongcraft.flow.server.game.service

import com.doublemoon1119.mahjongcraft.flow.common.game.model.Game
import com.doublemoon1119.mahjongcraft.flow.common.game.model.GameFlowConfig
import com.doublemoon1119.mahjongcraft.flow.common.time.MonotonicClock
import com.doublemoon1119.mahjongcraft.flow.server.game.repository.FakeGameRepository
import com.doublemoon1119.mahjongcraft.logic.base.Tile
import com.doublemoon1119.mahjongcraft.testing.logic.base.FakeHandFactory
import com.doublemoon1119.mahjongcraft.testing.logic.table.FakeMahjongPlayerFactory
import com.doublemoon1119.mahjongcraft.testing.logic.table.FakeTableStateFactory
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.withContext
import java.util.concurrent.CountDownLatch
import java.util.concurrent.TimeUnit
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertTrue
import kotlin.time.Duration
import kotlin.time.Duration.Companion.milliseconds
import kotlin.time.Duration.Companion.seconds
import kotlin.time.TimeSource
import kotlin.uuid.Uuid

/** [GameDecisionTimerManager.settleAll] 遇到同步卡住執行緒的場時，仍在時限後返回的測試。 */
class GameDecisionTimerManagerBlockingSettleTest {
    /**
     * 一場在交易前同步卡住執行緒時，結算在時限與寬限之後返回，那一場列為未結算，其他場照常結算。
     * 時限所在的調度器只有一條執行緒，卡住的場在另一組執行緒上，不讓時限無法接續。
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
        val release = CountDownLatch(1)
        var blocked: Uuid? = null
        repository.beforeWrite = {
            repository.beforeWrite = null
            blocked = manager.venueIds().first()
            // 最晚在這之後自己放行；結算在這之前返回才表示時限照常接續。
            release.await(RELEASE_AFTER.inWholeMilliseconds, TimeUnit.MILLISECONDS)
        }

        try {
            val started = TimeSource.Monotonic.markNow()
            val unsettled = withContext(Dispatchers.Default.limitedParallelism(1)) {
                manager.settleAll(perVenueTimeout = 200.milliseconds, cancellationGrace = 100.milliseconds, venueContext = Dispatchers.IO)
            }

            assertTrue(started.elapsedNow() < RELEASE_AFTER, "The timeout resumed while the venue was blocked")
            assertEquals(setOf(checkNotNull(blocked)), unsettled)
            assertTrue(repository.getGame(games.single { it.id != blocked }.id)!!.interruptedBaseByPlayerId.isNotEmpty())
        } finally {
            release.countDown()
        }
    }

    /** [a venue that blocks its thread is left behind] 的時間上限所在的伴生物件。 */
    private companion object {
        /** 卡住的場最晚在這之後放行。 */
        val RELEASE_AFTER = 3.seconds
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
