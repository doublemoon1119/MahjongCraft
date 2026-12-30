package com.doublemoon1119.mahjongcraft.platform.minecraft.event

import com.doublemoon1119.mahjongcraft.flow.api.event.v0.CommittedMatchEventBatch
import com.doublemoon1119.mahjongcraft.flow.api.event.v0.MatchEvent
import com.doublemoon1119.mahjongcraft.flow.api.statistics.v0.PlayerStatisticsUpdatedEvent
import com.doublemoon1119.mahjongcraft.flow.common.error.platform.ExtensionFailurePolicy
import com.doublemoon1119.mahjongcraft.flow.common.game.event.platform.GameEventProjector
import com.doublemoon1119.mahjongcraft.flow.common.game.history.HistoryEventDraft
import com.doublemoon1119.mahjongcraft.flow.common.game.history.HistoryFact
import com.doublemoon1119.mahjongcraft.flow.common.game.history.platform.CommittedGameFacts
import com.doublemoon1119.mahjongcraft.flow.common.game.model.Game
import com.doublemoon1119.mahjongcraft.flow.common.game.model.GameFlowConfig
import com.doublemoon1119.mahjongcraft.logic.base.Wind
import com.doublemoon1119.mahjongcraft.logic.module.MahjongModuleDefinition
import com.doublemoon1119.mahjongcraft.logic.registry.platform.MahjongModuleRegistryImpl
import com.doublemoon1119.mahjongcraft.platform.minecraft.api.event.v0.MahjongCraftEvent
import com.doublemoon1119.mahjongcraft.platform.minecraft.api.event.v0.MatchStartedListener
import com.doublemoon1119.mahjongcraft.platform.minecraft.table.space.TableLocation
import com.doublemoon1119.mahjongcraft.rules.riichi.logic.RiichiRuleModule
import com.doublemoon1119.mahjongcraft.rules.riichi.logic.config.RiichiRuleConfig
import com.doublemoon1119.mahjongcraft.rules.riichi.testing.FakeRiichiTableStateFactory
import com.doublemoon1119.mahjongcraft.testing.logic.table.FakeMahjongPlayerFactory
import java.util.Collections
import java.util.concurrent.CountDownLatch
import java.util.concurrent.Executors
import java.util.concurrent.TimeUnit
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.uuid.Uuid

/** JVM 併發提交時，事件仍可安全加入交付佇列。 */
class GameEventDeliveryJvmTest {
    /** 併發提交在交易序號受保護時，釋放後依序交付。 */
    @Test
    fun `concurrent submissions are retained before release`() {
        val firstGame = game()
        val secondGame = game()
        val registry = MahjongModuleRegistryImpl().apply {
            register(MahjongModuleDefinition(RiichiRuleConfig::class, RULE_MODULE_ID) { config, id -> RiichiRuleModule(id, config) })
        }
        val endpoint = MahjongCraftEvent.create<MatchStartedListener>()
        val received = Collections.synchronizedList(mutableListOf<Uuid>())
        val mainThread = Thread.currentThread()
        val callbackThreads = mutableListOf<Thread>()
        endpoint.register(
            listener = MatchStartedListener { event, _ ->
                received += event.matchId
                callbackThreads += Thread.currentThread()
            },
        )
        val scheduler = QueueScheduler()
        val delivery = GameEventDelivery(
            projector = GameEventProjector(registry),
            scheduler = scheduler,
            locations = GameEventLocationSource { TableLocation("minecraft:overworld", 0, 64, 0) },
            reporter = NoopReporter(),
            matchStarted = endpoint,
            roundSettled = MahjongCraftEvent.create(),
            matchEnded = MahjongCraftEvent.create(),
            failurePolicy = ExtensionFailurePolicy.Default,
        )
        val session = delivery.startSession()
        val firstFacts = startFacts(firstGame)
        val secondFacts = startFacts(secondGame)
        val ready = CountDownLatch(1)
        val releaseReady = CountDownLatch(1)
        val commitLock = Any()
        var nextSequence = 1L
        val expected = mutableListOf<Uuid>()
        val pool = Executors.newFixedThreadPool(2)
        try {
            val first = pool.submit {
                ready.await()
                synchronized(commitLock) {
                    expected += firstGame.matchId
                    delivery.onCommitted(session, nextSequence++, firstFacts)
                }
            }
            val second = pool.submit {
                ready.await()
                synchronized(commitLock) {
                    expected += secondGame.matchId
                    delivery.onCommitted(session, nextSequence++, secondFacts)
                }
            }
            ready.countDown()
            first.get()
            second.get()
            assertEquals(0, scheduler.size())
            val releaseFirst = pool.submit {
                releaseReady.await()
                delivery.onReleased(session, 1)
            }
            val releaseSecond = pool.submit {
                releaseReady.await()
                delivery.onReleased(session, 2)
            }
            releaseReady.countDown()
            releaseFirst.get()
            releaseSecond.get()
            scheduler.runAll()
            assertEquals(expected, received)
            assertEquals(listOf(mainThread, mainThread), callbackThreads)
        } finally {
            ready.countDown()
            releaseReady.countDown()
            pool.shutdown()
            pool.awaitTermination(Long.MAX_VALUE, TimeUnit.DAYS)
        }
    }

    /** 建立一筆對局開始事實。 */
    private fun startFacts(game: Game): CommittedGameFacts = CommittedGameFacts(
        venueId = game.id,
        previousGame = null,
        game = game,
        facts = listOf(HistoryEventDraft(null, HistoryFact.MatchStarted(game.tableState, GameFlowConfig(), emptyMap()))),
    )

    /** 可由測試手動執行的排程器。 */
    private class QueueScheduler : GameEventScheduler {
        /** 可由背景通知安全排入的交付工作。 */
        private val tasks = Collections.synchronizedList(mutableListOf<() -> Unit>())

        override fun enqueue(task: () -> Unit) {
            tasks += task
        }

        /** 取得尚未執行的工作數。 */
        fun size(): Int = synchronized(tasks) { tasks.size }

        /** 在目前測試主執行緒執行所有已排程工作。 */
        fun runAll() {
            while (true) {
                val task = synchronized(tasks) {
                    if (tasks.isEmpty()) null else tasks.removeAt(0)
                } ?: return
                task()
            }
        }
    }

    /** 不記錄診斷的回報器。 */
    private class NoopReporter : GameEventDeliveryReporter {

        override fun missingLocation(matchId: Uuid, venueId: Uuid) = Unit

        override fun listenerFailed(
            event: MatchEvent,
            listener: Any,
            cause: Throwable,
        ) = Unit

        override fun batchListenerFailed(
            batch: CommittedMatchEventBatch,
            listener: Any,
            cause: Throwable,
        ) = Unit

        override fun statisticsListenerFailed(event: PlayerStatisticsUpdatedEvent, listener: Any, cause: Throwable) = Unit

        override fun schedulingFailed(cause: Throwable) = Unit
    }

    /** 建立測試用四人日麻對局。 */
    private fun game(): Game = Game(
        tableState = FakeRiichiTableStateFactory.create(
            id = Uuid.random(),
            players = listOf(Wind.EAST, Wind.SOUTH, Wind.WEST, Wind.NORTH).map {
                FakeMahjongPlayerFactory.create(initialSeat = it)
            },
            config = RiichiRuleConfig(),
        ),
        flowConfig = GameFlowConfig(),
        matchId = Uuid.random(),
    )

    private companion object {
        /** 測試規則模組 ID。 */
        const val RULE_MODULE_ID = "mahjongcraft:riichi"
    }
}
