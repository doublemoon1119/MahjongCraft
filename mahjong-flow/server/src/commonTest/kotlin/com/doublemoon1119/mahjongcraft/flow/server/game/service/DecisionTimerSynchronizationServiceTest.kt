package com.doublemoon1119.mahjongcraft.flow.server.game.service

import com.doublemoon1119.mahjongcraft.flow.common.game.model.Game
import com.doublemoon1119.mahjongcraft.flow.common.game.model.GameFlowConfig
import com.doublemoon1119.mahjongcraft.flow.common.game.model.PlayerDecisionPhase
import com.doublemoon1119.mahjongcraft.flow.common.game.model.internal.DecisionTimeStatus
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
                    matchId = game.matchId,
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

    /**
     * 立即同步送出途中換成另一場時，同一次同步接著以新場更正：
     * 新場正在決策的玩家收到新場的計時，只屬於舊場的玩家收到停止。
     */
    @Test
    fun `a synchronization that races a new match is corrected to the new match`() = runTest {
        val fixtures = Fixtures()
        val (old, next) = fixtures.replacement()
        fixtures.repository.setGame(old.game)
        fixtures.publisher.afterPublish = { _, _ -> fixtures.install(next) }

        fixtures.service.synchronize(old.game.id, old.statuses(), old.game.matchId)

        assertEquals(next.correctedFrom(old), fixtures.lastUpdates())
    }

    /** 週期同步送出途中換成另一場時，同樣以新場更正。 */
    @Test
    fun `a periodic synchronization that races a new match is corrected to the new match`() = runTest {
        val fixtures = Fixtures()
        val (old, next) = fixtures.replacement()
        fixtures.repository.setGame(old.game)
        fixtures.manager.reconcile(old.game.id)
        fixtures.publisher.afterPublish = { _, _ -> fixtures.install(next) }

        fixtures.service.synchronizeAll()

        assertEquals(next.correctedFrom(old), fixtures.lastUpdates())
    }

    /** 換成另一場、但計時樣本仍屬舊場時，更正只停止剛才送出的玩家，不送舊場的計時。 */
    @Test
    fun `a correction with timers of the old match only stops`() = runTest {
        val fixtures = Fixtures()
        val (old, next) = fixtures.replacement()
        fixtures.repository.setGame(old.game)
        fixtures.manager.reconcile(old.game.id)
        fixtures.publisher.afterPublish = { _, _ -> fixtures.repository.setGame(next.game) }

        fixtures.service.synchronize(old.game.id, old.statuses(), old.game.matchId)

        assertEquals(old.playerIds.associateWith { "stopped" }, fixtures.lastUpdates())
    }

    /** 中止後的停止同步途中開了新場時，以新場更正。 */
    @Test
    fun `a stop after an abort that races a new match is corrected to the new match`() = runTest {
        val fixtures = Fixtures()
        val (old, next) = fixtures.replacement()
        fixtures.repository.setGame(old.game)
        fixtures.service.synchronize(old.game.id, old.statuses(), old.game.matchId)
        fixtures.repository.removeGame(old.game.id)
        fixtures.publisher.updates.clear()
        fixtures.publisher.afterPublish = { _, _ -> fixtures.install(next) }

        fixtures.service.synchronize(old.game.id, emptyMap(), matchId = null)

        assertEquals(next.correctedFrom(old), fixtures.lastUpdates())
    }

    /** 更正途中又換場時不再更正：一次同步最多送出原本一批與更正一批。 */
    @Test
    fun `a synchronization corrects at most once`() = runTest {
        val fixtures = Fixtures()
        val (old, _) = fixtures.replacement()
        fixtures.repository.setGame(old.game)
        fixtures.publisher.afterPublish = { _, _ -> fixtures.repository.setGame(old.game.copy(matchId = Uuid.random())) }

        fixtures.service.synchronize(old.game.id, old.statuses(), old.game.matchId)

        assertEquals(old.playerIds.size * 2, fixtures.publisher.updates.size)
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

        /**
         * 建立同一個場地上的兩場：舊場兩位真人，新場留下其中一位並換上一位新玩家，新場只有留下的那位在決策。
         *
         * @return 舊場與新場。
         */
        fun replacement(): Pair<SeatedMatch, SeatedMatch> {
            val stayingId = Uuid.random()
            val old = SeatedMatch(match(venueId = Uuid.random(), drawingId = Uuid.random(), otherId = stayingId))
            val next = SeatedMatch(match(venueId = old.game.id, drawingId = stayingId, otherId = Uuid.random()))
            return old to next
        }

        /**
         * 換成 [match] 並校正它的計時器。已是這一場時不做任何事。
         *
         * @param match 新的一場。
         */
        suspend fun install(match: SeatedMatch) {
            if (repository.getGame(match.game.id)?.matchId == match.game.matchId) return
            repository.setGame(match.game)
            manager.reconcile(match.game.id)
        }

        /** @return 每位玩家最後收到的更新：有效計時記為它的場次，停止記為 `stopped`。 */
        fun lastUpdates(): Map<Uuid, String> = publisher.updates.associate { (playerId, update) ->
            playerId to when (update) {
                is DecisionTimerUpdate.Active -> "active ${update.matchId}"
                is DecisionTimerUpdate.Stopped -> "stopped"
            }
        }

        /**
         * 建立第一位玩家已摸牌、正在決策的一場。
         *
         * @param venueId 場地。
         * @param drawingId 正在決策的玩家。
         * @param otherId 另一位玩家。
         * @return 對局。
         */
        private fun match(venueId: Uuid, drawingId: Uuid, otherId: Uuid) = Game(
            tableState = FakeTableStateFactory.create(
                id = venueId,
                players = listOf(
                    FakeMahjongPlayerFactory.create(id = drawingId, hand = FakeHandFactory.create(lastDrawn = Tile.Honor.East)),
                    FakeMahjongPlayerFactory.create(id = otherId),
                ),
                currentPlayerIndex = 0,
            ),
            flowConfig = GameFlowConfig(),
        )
    }

    /**
     * 場地上的一場與它的玩家。
     *
     * @property game 對局。
     */
    private class SeatedMatch(val game: Game) {
        /** 這一場的玩家，第一位正在決策。 */
        val playerIds: List<Uuid> = game.tableState.players.map { it.id }

        /** 正在決策的玩家。 */
        val drawingId: Uuid = playerIds.first()

        /** @return 每位玩家都在決策的計時。 */
        fun statuses(): Map<Uuid, ActivePlayerDecisionStatus> = playerIds.associateWith(::status)

        /**
         * 從 [old] 換成這一場、更正之後每位玩家最後應收到的更新。
         *
         * @param old 舊場。
         * @return 這一場正在決策的玩家收到這一場的計時，只在舊場的玩家收到停止。
         */
        fun correctedFrom(old: SeatedMatch): Map<Uuid, String> = old.playerIds.filter { it !in playerIds }.associateWith { "stopped" } + (drawingId to "active ${game.matchId}")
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
