package com.doublemoon1119.mahjongcraft.flow.server.game.service

import com.doublemoon1119.mahjongcraft.flow.common.game.model.Game
import com.doublemoon1119.mahjongcraft.flow.common.game.model.GameFlowConfig
import com.doublemoon1119.mahjongcraft.flow.common.game.model.internal.DecisionTimeStatus
import com.doublemoon1119.mahjongcraft.flow.common.game.model.internal.PlayerDecisionPhase
import com.doublemoon1119.mahjongcraft.flow.common.game.service.DecisionTimerUpdate
import com.doublemoon1119.mahjongcraft.flow.common.time.MonotonicClock
import com.doublemoon1119.mahjongcraft.flow.server.game.repository.FakeGameRepository
import com.doublemoon1119.mahjongcraft.logic.base.Tile
import com.doublemoon1119.mahjongcraft.testing.flow.common.game.service.FakeDecisionTimerUpdatePublisher
import com.doublemoon1119.mahjongcraft.testing.logic.base.FakeHandFactory
import com.doublemoon1119.mahjongcraft.testing.logic.table.FakeMahjongPlayerFactory
import com.doublemoon1119.mahjongcraft.testing.logic.table.FakeTableStateFactory
import kotlinx.coroutines.test.runTest
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.time.Duration
import kotlin.time.Duration.Companion.milliseconds
import kotlin.uuid.Uuid

/** [DecisionTimerSynchronizationService] 的目標玩家與停止同步測試。 */
class DecisionTimerSynchronizationServiceTest {
    /** 驗證有效計時只同步給真人玩家，不傳給 AI。 */
    @Test
    fun `test synchronize publishes active status only to human players`() = runTest {
        val fixtures = Fixtures()
        val humanId = Uuid.random()
        val aiId = Uuid.random()
        val game = Game(
            tableState = FakeTableStateFactory.create(
                players = listOf(
                    FakeMahjongPlayerFactory.create(id = humanId),
                    FakeMahjongPlayerFactory.create(id = aiId),
                ),
            ),
            flowConfig = GameFlowConfig(),
            aiPlayerStrategyKeys = mapOf(aiId to "test"),
        )
        fixtures.repository.setGame(game)
        val statuses = mapOf(
            humanId to status(humanId),
            aiId to status(aiId),
        )

        fixtures.service.synchronize(game.id, statuses, game.matchId)

        assertEquals(
            expected = listOf<Pair<Uuid, DecisionTimerUpdate>>(
                element = humanId to DecisionTimerUpdate.Active(
                    gameId = game.id,
                    phase = PlayerDecisionPhase.OWN_TURN,
                    baseRemaining = 4_000.milliseconds,
                    reserveRemaining = 20_000.milliseconds,
                ),
            ),
            actual = fixtures.publisher.updates,
        )
    }

    /** 驗證先前取得決策權的玩家離開 active 狀態後會收到停止更新。 */
    @Test
    fun `test synchronize publishes stopped update after decision ends`() = runTest {
        val fixtures = Fixtures()
        val playerId = Uuid.random()
        val game = Game(
            tableState = FakeTableStateFactory.create(
                players = listOf(FakeMahjongPlayerFactory.create(id = playerId)),
            ),
            flowConfig = GameFlowConfig(),
        )
        fixtures.repository.setGame(game)
        fixtures.service.synchronize(game.id, mapOf(playerId to status(playerId)), game.matchId)
        fixtures.publisher.updates.clear()

        fixtures.service.synchronize(game.id, emptyMap(), game.matchId)

        assertEquals(
            expected = listOf<Pair<Uuid, DecisionTimerUpdate>>(playerId to DecisionTimerUpdate.Stopped(game.id)),
            actual = fixtures.publisher.updates,
        )
    }

    /** 計時屬於已被取代的場次，或場地已沒有對局時，不送出任何更新，也不停止目前那一場的計時顯示。 */
    @Test
    fun `statuses of another match are not synchronized`() = runTest {
        val fixtures = Fixtures()
        val playerId = Uuid.random()
        val game = Game(
            tableState = FakeTableStateFactory.create(
                players = listOf(FakeMahjongPlayerFactory.create(id = playerId)),
            ),
            flowConfig = GameFlowConfig(),
        )
        fixtures.repository.setGame(game)
        fixtures.service.synchronize(game.id, mapOf(playerId to status(playerId)), game.matchId)
        fixtures.publisher.updates.clear()

        fixtures.service.synchronize(game.id, mapOf(playerId to status(playerId)), Uuid.random())
        fixtures.service.synchronize(game.id, emptyMap(), Uuid.random())
        fixtures.service.synchronize(game.id, emptyMap(), matchId = null)

        assertEquals(emptyList(), fixtures.publisher.updates)
    }

    /** 週期同步時，場地的計時器仍屬於已被取代的那一場：不停止目前那一場已同步的計時顯示。 */
    @Test
    fun `periodic synchronization keeps the timers shown for the current match`() = runTest {
        val fixtures = Fixtures()
        val playerId = Uuid.random()
        val replaced = Game(
            tableState = FakeTableStateFactory.create(
                players = listOf(FakeMahjongPlayerFactory.create(id = playerId, hand = FakeHandFactory.create(lastDrawn = Tile.Honor.East))),
            ),
            flowConfig = GameFlowConfig(),
        )
        fixtures.repository.setGame(replaced)
        fixtures.manager.reconcile(replaced.id)
        assertEquals(setOf(playerId), fixtures.manager.getStatuses(replaced.id).keys)
        val current = replaced.copy(matchId = Uuid.random())
        fixtures.repository.setGame(current)
        fixtures.service.synchronize(current.id, mapOf(playerId to status(playerId)), current.matchId)
        fixtures.publisher.updates.clear()

        fixtures.service.synchronizeAll()

        assertEquals(emptyList(), fixtures.publisher.updates)
    }

    /** 建立測試使用的權威倉庫、timer manager、publisher 與同步服務。 */
    private class Fixtures {
        /** 測試權威遊戲倉庫。 */
        val repository = FakeGameRepository()

        /** 紀錄所有同步更新。 */
        val publisher = FakeDecisionTimerUpdatePublisher()

        /** 受測同步服務使用的 timer manager。 */
        val manager: GameDecisionTimerManager

        /** 受測同步服務。 */
        val service: DecisionTimerSynchronizationService

        init {
            val clock = FixedSynchronizationClock()
            manager = GameDecisionTimerManager(
                gameRepository = repository,
                authorityResolver = GameDecisionAuthorityResolver(),
                timerFactory = PlayerDecisionTimerFactory(clock),
                clock = clock,
            )
            service = DecisionTimerSynchronizationService(manager, repository, publisher)
        }
    }

    /** 共用的決策計時資料。 */
    private companion object {
        /**
         * 建立固定剩餘時間的有效決策狀態。
         *
         * @param playerId 持有決策權的玩家。
         * @return 自己回合、基本時間四秒與保留時間二十秒的狀態。
         */
        fun status(playerId: Uuid) = ActivePlayerDecisionStatus(
            playerId = playerId,
            phase = PlayerDecisionPhase.OWN_TURN,
            time = DecisionTimeStatus(4_000.milliseconds, 20_000.milliseconds, false),
        )
    }
}

/** 同步服務測試不需推進的固定單調時間。 */
private class FixedSynchronizationClock : MonotonicClock {
    /** 永遠回傳 session 起點。 */
    override fun now(): Duration = Duration.ZERO
}
