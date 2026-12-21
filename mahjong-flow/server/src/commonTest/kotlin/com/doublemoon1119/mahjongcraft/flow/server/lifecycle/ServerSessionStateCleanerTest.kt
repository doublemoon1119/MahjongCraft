package com.doublemoon1119.mahjongcraft.flow.server.lifecycle

import com.doublemoon1119.mahjongcraft.flow.common.game.model.Game
import com.doublemoon1119.mahjongcraft.flow.common.game.model.GameConfig
import com.doublemoon1119.mahjongcraft.flow.common.game.model.GameFlowConfig
import com.doublemoon1119.mahjongcraft.flow.common.room.model.platform.Room
import com.doublemoon1119.mahjongcraft.flow.common.time.MonotonicClock
import com.doublemoon1119.mahjongcraft.flow.server.game.decision.GameDecisionAuthorityResolver
import com.doublemoon1119.mahjongcraft.flow.server.game.decision.GameDecisionTimerManager
import com.doublemoon1119.mahjongcraft.flow.server.game.decision.PlayerDecisionTimerFactory
import com.doublemoon1119.mahjongcraft.flow.server.game.presence.OfflineMatchPause
import com.doublemoon1119.mahjongcraft.flow.server.game.presence.PlayerPresence
import com.doublemoon1119.mahjongcraft.flow.server.membership.repository.PlayerMembershipRepositoryImpl
import com.doublemoon1119.mahjongcraft.flow.server.room.repository.RoomRepositoryImpl
import com.doublemoon1119.mahjongcraft.flow.server.state.AuthoritativeStateSnapshot
import com.doublemoon1119.mahjongcraft.flow.server.state.AuthoritativeStateStore
import com.doublemoon1119.mahjongcraft.rules.testing.bundledCoreExtensionRegistries
import com.doublemoon1119.mahjongcraft.testing.flow.common.game.repository.componentValidatedGameRepository
import com.doublemoon1119.mahjongcraft.testing.logic.config.FakeMahjongRuleConfig
import com.doublemoon1119.mahjongcraft.testing.logic.table.FakeTableStateFactory
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.launch
import kotlinx.coroutines.test.runTest
import kotlin.test.Test
import kotlin.test.assertFalse
import kotlin.test.assertNotNull
import kotlin.test.assertNull
import kotlin.test.assertTrue
import kotlin.time.Duration
import kotlin.uuid.Uuid

/** 權威狀態退休加上 [ServerSessionStateCleaner] 清除衍生狀態的整合測試。 */
class ServerSessionStateCleanerTest {
    /** 退休並清除之後，所有 repository 都不得殘留這個世界的資料，也不留下待保存的變更。 */
    @Test
    fun `retirement and clear leave no rooms games or memberships from the server session`() = runTest {
        val store = AuthoritativeStateStore()
        val roomRepository = RoomRepositoryImpl(store)
        val gameRepository = componentValidatedGameRepository(store, bundledCoreExtensionRegistries().componentRegistry)
        val memberships = PlayerMembershipRepositoryImpl()
        val clock = FixedMonotonicClock()
        val decisionTimerManager = GameDecisionTimerManager(
            gameRepository = gameRepository,
            authorityResolver = GameDecisionAuthorityResolver(),
            timerFactory = PlayerDecisionTimerFactory(clock),
            clock = clock,
        )
        val cleaner = ServerSessionStateCleaner(
            stateStore = store,
            membershipRepository = memberships,
            decisionTimerManager = decisionTimerManager,
            offlineMatchPause = OfflineMatchPause(gameRepository, PlayerPresence.ALWAYS_ONLINE, clock),
        )
        val playerId = Uuid.random()

        val room = Room(
            id = Uuid.random(),
            hostId = playerId,
            gameConfig = GameConfig(FakeMahjongRuleConfig()),
            playerIds = listOf(playerId),
        )
        val game = FakeTableStateFactory.create()
        store.load(
            state = AuthoritativeStateSnapshot(
                rooms = mapOf(room.id to room),
                games = mapOf(game.id to Game(game, GameFlowConfig())),
            ),
        )
        memberships.claim(playerId, room.id)

        store.retire()
        store.closeVenueWrites()
        assertTrue(cleaner.clearIfDrained())

        assertNull(roomRepository.getRoom(room.id))
        assertNull(gameRepository.getTableState(game.id))
        assertNull(memberships.getVenueId(playerId))
        assertFalse(store.isDirty())
    }

    /** 場地寫入還沒關閉並排空時不清除，衍生狀態隨世界作用域丟棄。 */
    @Test
    fun `memberships stay while venue writes are open`() = runTest {
        val store = AuthoritativeStateStore()
        val gameRepository = componentValidatedGameRepository(store, bundledCoreExtensionRegistries().componentRegistry)
        val memberships = PlayerMembershipRepositoryImpl()
        val clock = FixedMonotonicClock()
        val cleaner = ServerSessionStateCleaner(
            stateStore = store,
            membershipRepository = memberships,
            decisionTimerManager = GameDecisionTimerManager(
                gameRepository = gameRepository,
                authorityResolver = GameDecisionAuthorityResolver(),
                timerFactory = PlayerDecisionTimerFactory(clock),
                clock = clock,
            ),
            offlineMatchPause = OfflineMatchPause(gameRepository, PlayerPresence.ALWAYS_ONLINE, clock),
        )
        val playerId = Uuid.random()
        memberships.claim(playerId, Uuid.random())

        assertFalse(cleaner.clearIfDrained())

        assertNotNull(memberships.getVenueId(playerId))
    }

    /** 關閉時仍持有的場地寫入結束之前不清除，結束之後才清除。 */
    @Test
    fun `memberships stay until the write held at close ends`() = runTest {
        val store = AuthoritativeStateStore()
        val gameRepository = componentValidatedGameRepository(store, bundledCoreExtensionRegistries().componentRegistry)
        val memberships = PlayerMembershipRepositoryImpl()
        val clock = FixedMonotonicClock()
        val cleaner = ServerSessionStateCleaner(
            stateStore = store,
            membershipRepository = memberships,
            decisionTimerManager = GameDecisionTimerManager(
                gameRepository = gameRepository,
                authorityResolver = GameDecisionAuthorityResolver(),
                timerFactory = PlayerDecisionTimerFactory(clock),
                clock = clock,
            ),
            offlineMatchPause = OfflineMatchPause(gameRepository, PlayerPresence.ALWAYS_ONLINE, clock),
        )
        val playerId = Uuid.random()
        val venueId = Uuid.random()
        memberships.claim(playerId, venueId)
        val holding = CompletableDeferred<Unit>()
        val release = CompletableDeferred<Unit>()
        val write = launch {
            store.writeVenue(venueId) {
                holding.complete(Unit)
                release.await()
            }
        }
        holding.await()

        try {
            store.closeVenueWrites()
            assertFalse(cleaner.clearIfDrained())
            assertNotNull(memberships.getVenueId(playerId))
        } finally {
            release.complete(Unit)
            write.join()
        }
        assertTrue(cleaner.clearIfDrained())
        assertNull(memberships.getVenueId(playerId))
    }
}

/** session cleanup 測試使用的固定單調時間來源。 */
private class FixedMonotonicClock : MonotonicClock {
    /** 固定回傳 session 起點。 */
    override fun now(): Duration = Duration.ZERO
}
