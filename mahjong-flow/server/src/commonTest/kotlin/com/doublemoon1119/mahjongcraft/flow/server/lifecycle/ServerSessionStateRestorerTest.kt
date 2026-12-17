package com.doublemoon1119.mahjongcraft.flow.server.lifecycle

import com.doublemoon1119.mahjongcraft.flow.common.game.model.Game
import com.doublemoon1119.mahjongcraft.flow.common.game.model.GameConfig
import com.doublemoon1119.mahjongcraft.flow.common.game.model.GameFlowConfig
import com.doublemoon1119.mahjongcraft.flow.common.game.service.GamePresentationBusyGate
import com.doublemoon1119.mahjongcraft.flow.common.room.model.platform.Room
import com.doublemoon1119.mahjongcraft.flow.server.game.decision.GameDecisionAuthorityResolver
import com.doublemoon1119.mahjongcraft.flow.server.game.decision.GameDecisionAvailabilityService
import com.doublemoon1119.mahjongcraft.flow.server.game.decision.GameDecisionTimerManager
import com.doublemoon1119.mahjongcraft.flow.server.game.decision.PlayerDecisionTimerFactory
import com.doublemoon1119.mahjongcraft.flow.server.membership.repository.PlayerMembershipRepositoryImpl
import com.doublemoon1119.mahjongcraft.flow.server.state.AuthoritativeStateSnapshot
import com.doublemoon1119.mahjongcraft.flow.server.state.AuthoritativeStateStore
import com.doublemoon1119.mahjongcraft.flow.server.time.MonotonicClockImpl
import com.doublemoon1119.mahjongcraft.logic.base.Tile
import com.doublemoon1119.mahjongcraft.rules.riichi.logic.config.RiichiRuleConfig
import com.doublemoon1119.mahjongcraft.rules.riichi.testing.FakeRiichiTableStateFactory
import com.doublemoon1119.mahjongcraft.rules.testing.bundledCoreExtensionRegistries
import com.doublemoon1119.mahjongcraft.testing.flow.common.game.repository.componentValidatedGameRepository
import com.doublemoon1119.mahjongcraft.testing.flow.common.game.service.FakeGamePresentationBusyGate
import com.doublemoon1119.mahjongcraft.testing.flow.server.observer.RecordingObserverVenueSynchronizer
import com.doublemoon1119.mahjongcraft.testing.logic.base.FakeHandFactory
import com.doublemoon1119.mahjongcraft.testing.logic.config.FakeMahjongRuleConfig
import com.doublemoon1119.mahjongcraft.testing.logic.table.FakeMahjongPlayerFactory
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.test.runTest
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFailsWith
import kotlin.test.assertNull
import kotlin.test.assertTrue
import kotlin.uuid.Uuid

/** [ServerSessionStateRestorer] 的 membership 與決策排程恢復測試，以及重新排定失敗時的還原失敗。 */
class ServerSessionStateRestorerTest {
    /** 讀檔安裝 Room／Game 後應完整重建玩家歸屬與決策排程。 */
    @Test
    fun `test installing loaded state rebuilds memberships and decision timers`() = runTest {
        val memberships = PlayerMembershipRepositoryImpl()
        val store = AuthoritativeStateStore()
        val gameRepository = componentValidatedGameRepository(store, bundledCoreExtensionRegistries().componentRegistry)
        val clock = MonotonicClockImpl()
        val decisionTimerManager = GameDecisionTimerManager(
            gameRepository = gameRepository,
            authorityResolver = GameDecisionAuthorityResolver(),
            timerFactory = PlayerDecisionTimerFactory(clock),
            clock = clock,
        )
        val restorer = ServerSessionStateRestorer(
            stateStore = store,
            memberships = memberships,
            decisionTimerManager = decisionTimerManager,
            decisionAvailabilityService = GameDecisionAvailabilityService(
                busyGate = FakeGamePresentationBusyGate(),
                timerManager = decisionTimerManager,
                synchronizer = RecordingObserverVenueSynchronizer(),
            ),
        )
        val roomPlayerId = Uuid.random()
        val gamePlayerId = Uuid.random()
        val otherGamePlayerId = Uuid.random()
        val room = Room(
            id = Uuid.random(),
            hostId = roomPlayerId,
            gameConfig = GameConfig(FakeMahjongRuleConfig()),
            playerIds = listOf(roomPlayerId),
        )
        val game = FakeRiichiTableStateFactory.create(
            players = listOf(gamePlayerId, otherGamePlayerId).map { playerId ->
                FakeMahjongPlayerFactory.create(
                    id = playerId,
                    hand = if (playerId == gamePlayerId) {
                        FakeHandFactory.create(lastDrawn = Tile.Honor.East)
                    } else {
                        FakeHandFactory.create(listOf(Tile.Honor.East))
                    },
                )
            },
            config = RiichiRuleConfig(),
        )

        val state = AuthoritativeStateSnapshot(
            rooms = mapOf(room.id to room),
            games = mapOf(game.id to Game(game, GameFlowConfig())),
        )
        restorer.installLoadedState(state)

        assertEquals(room, store.state.value.rooms[room.id])
        assertEquals(room.id, memberships.getVenueId(roomPlayerId))
        assertEquals(game.id, memberships.getVenueId(gamePlayerId))
        assertEquals(game.id, memberships.getVenueId(otherGamePlayerId))
        assertEquals(setOf(gamePlayerId), decisionTimerManager.getStatuses(game.id).keys)
    }

    /** 同一玩家跨桌重複時應回報衝突並略過 membership，各桌的權威資料照常保留。 */
    @Test
    fun `test restore reports conflicting membership without discarding saved tables`() = runTest {
        val memberships = PlayerMembershipRepositoryImpl()
        val store = AuthoritativeStateStore()
        val gameRepository = componentValidatedGameRepository(store, bundledCoreExtensionRegistries().componentRegistry)
        val clock = MonotonicClockImpl()
        val decisionTimerManager = GameDecisionTimerManager(
            gameRepository = gameRepository,
            authorityResolver = GameDecisionAuthorityResolver(),
            timerFactory = PlayerDecisionTimerFactory(clock),
            clock = clock,
        )
        val restorer = ServerSessionStateRestorer(
            stateStore = store,
            memberships = memberships,
            decisionTimerManager = decisionTimerManager,
            decisionAvailabilityService = GameDecisionAvailabilityService(
                busyGate = FakeGamePresentationBusyGate(),
                timerManager = decisionTimerManager,
                synchronizer = RecordingObserverVenueSynchronizer(),
            ),
        )
        val playerId = Uuid.random()
        val existingVenueId = Uuid.random()
        memberships.claim(playerId, existingVenueId)
        val firstRoom = Room(Uuid.random(), playerId, GameConfig(FakeMahjongRuleConfig()), listOf(playerId))
        val secondRoom = Room(Uuid.random(), playerId, GameConfig(FakeMahjongRuleConfig()), listOf(playerId))

        val state = AuthoritativeStateSnapshot(
            rooms = mapOf(firstRoom.id to firstRoom, secondRoom.id to secondRoom),
        )
        store.load(state)

        val result = restorer.restore(state)

        assertEquals(
            expected = listOf(PlayerMembershipConflict(playerId, setOf(firstRoom.id, secondRoom.id))),
            actual = result.membershipConflicts,
        )
        assertNull(memberships.getVenueId(playerId))
        assertEquals(state.rooms, store.snapshot().rooms)
    }

    /** 重新排定時的可隔離失敗、不可隔離錯誤與取消，都讓還原失敗並原樣往外傳。 */
    @Test
    fun `any reschedule failure fails the restore`() = runTest {
        listOf(IllegalStateException("Presentation state unavailable"), Error("Fatal"), CancellationException("Cancelled")).forEach { failure ->
            val store = AuthoritativeStateStore()
            val clock = MonotonicClockImpl()
            val decisionTimerManager = GameDecisionTimerManager(
                gameRepository = componentValidatedGameRepository(store, bundledCoreExtensionRegistries().componentRegistry),
                authorityResolver = GameDecisionAuthorityResolver(),
                timerFactory = PlayerDecisionTimerFactory(clock),
                clock = clock,
            )
            val game = Game(
                tableState = FakeRiichiTableStateFactory.create(
                    players = List(2) { FakeMahjongPlayerFactory.create(hand = FakeHandFactory.create(listOf(Tile.Honor.East), lastDrawn = Tile.Honor.South)) },
                    config = RiichiRuleConfig(),
                ),
                flowConfig = GameFlowConfig(),
            )
            val restorer = ServerSessionStateRestorer(
                stateStore = store,
                memberships = PlayerMembershipRepositoryImpl(),
                decisionTimerManager = decisionTimerManager,
                decisionAvailabilityService = GameDecisionAvailabilityService(
                    busyGate = object : GamePresentationBusyGate {
                        override fun isBusy(gameId: Uuid): Boolean = throw failure
                    },
                    timerManager = decisionTimerManager,
                    synchronizer = RecordingObserverVenueSynchronizer(),
                ),
            )
            val state = AuthoritativeStateSnapshot(games = mapOf(game.id to game))
            store.load(state)

            val actual = assertFailsWith<Throwable> { restorer.restore(state) }

            // 跨協程丟出的錯誤可能被複製以補上堆疊，原本的錯誤在原因鏈上。
            assertTrue(generateSequence(actual) { it.cause }.any { it === failure }, "$actual")
        }
    }
}
