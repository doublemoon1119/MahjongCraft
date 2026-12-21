package com.doublemoon1119.mahjongcraft.flow.server.game.cleanup

import com.doublemoon1119.mahjongcraft.flow.common.game.model.Game
import com.doublemoon1119.mahjongcraft.flow.common.game.model.GameConfig
import com.doublemoon1119.mahjongcraft.flow.common.game.model.GameFlowConfig
import com.doublemoon1119.mahjongcraft.flow.common.room.model.platform.Room
import com.doublemoon1119.mahjongcraft.flow.server.membership.repository.PlayerMembershipRepositoryImpl
import com.doublemoon1119.mahjongcraft.flow.server.state.AuthoritativeStateStore
import com.doublemoon1119.mahjongcraft.flow.server.state.AuthoritativeStateUpdate
import com.doublemoon1119.mahjongcraft.flow.server.state.venue.OrphanedVenueRemoval
import com.doublemoon1119.mahjongcraft.flow.server.state.venue.OrphanedVenueRemovalScope
import com.doublemoon1119.mahjongcraft.testing.flow.common.game.service.FakeGamePresentationPublisher
import com.doublemoon1119.mahjongcraft.testing.logic.config.FakeMahjongRuleConfig
import com.doublemoon1119.mahjongcraft.testing.logic.table.FakeTableStateFactory
import kotlinx.coroutines.test.runTest
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertNotNull
import kotlin.test.assertNull
import kotlin.test.assertTrue
import kotlin.uuid.Uuid

/** [removeOrphanedVenue] 與 [releaseRemovedVenueMemberships]：拆桌清理的權威內容移除與場地歸屬釋放。 */
class OrphanedVenueRemovalsTest {
    /** 移除等待中的房間，回報房間中的玩家，之後釋放他們的場地歸屬。 */
    @Test
    fun `removes a waiting room and releases its players`() = runTest {
        val store = AuthoritativeStateStore()
        val room = room()
        store.update { state -> AuthoritativeStateUpdate(state.copy(rooms = state.rooms + (room.id to room)), Unit) }
        val memberships = PlayerMembershipRepositoryImpl()
        memberships.claim(room.hostId, room.id)

        val removal = store.removeOrphanedVenue(room.id, OrphanedVenueRemovalScope.ALL, ABORT_REASON, FakeGamePresentationPublisher()) { true }

        assertEquals(OrphanedVenueRemoval.Removed(game = false, playerIds = setOf(room.hostId), humanPlayerIds = setOf(room.hostId)), removal)
        assertNull(store.snapshot().rooms[room.id])
        assertTrue(memberships.releaseRemovedVenueMemberships(store, room.id, setOf(room.hostId)) { true })
        assertNull(memberships.getVenueId(room.hostId))
    }

    /** 只清理等待中的房間時保留對局；清理全部時移除對局，並交出被移除的那一場的呈現清除。 */
    @Test
    fun `removes a game only when the scope covers it`() = runTest {
        val store = AuthoritativeStateStore()
        val table = FakeTableStateFactory.create()
        val aiId = table.players.last().id
        val game = Game(table, GameFlowConfig(), aiPlayerStrategyKeys = mapOf(aiId to "test:ai"))
        store.update { state -> AuthoritativeStateUpdate(state.copy(games = state.games + (game.id to game)), Unit) }
        val presentation = FakeGamePresentationPublisher()

        assertEquals(OrphanedVenueRemoval.Retained, store.removeOrphanedVenue(game.id, OrphanedVenueRemovalScope.WAITING_ROOM, ABORT_REASON, presentation) { true })
        assertNotNull(store.getGame(game.id))
        assertEquals(emptyList(), presentation.getRemovedMatchClears(game.id))

        val removal = store.removeOrphanedVenue(game.id, OrphanedVenueRemovalScope.ALL, ABORT_REASON, presentation) { true }

        val playerIds = table.players.map { it.id }.toSet()
        assertEquals(OrphanedVenueRemoval.Removed(game = true, playerIds = playerIds, humanPlayerIds = playerIds - aiId), removal)
        assertNull(store.getGame(game.id))
        assertEquals(listOf(game.matchId), presentation.getRemovedMatchClears(game.id))
    }

    /** 來源已被取代時不修改。 */
    @Test
    fun `a replaced source leaves the venue unchanged`() = runTest {
        val store = AuthoritativeStateStore()
        val room = room()
        store.update { state -> AuthoritativeStateUpdate(state.copy(rooms = state.rooms + (room.id to room)), Unit) }

        val removal = store.removeOrphanedVenue(room.id, OrphanedVenueRemovalScope.ALL, ABORT_REASON, FakeGamePresentationPublisher()) { false }

        assertEquals(OrphanedVenueRemoval.Stale, removal)
        assertNotNull(store.snapshot().rooms[room.id])
    }

    /** 保留範圍時不移除房間；沒有房間與對局時回報空場地。 */
    @Test
    fun `retains by scope and reports an empty venue`() = runTest {
        val store = AuthoritativeStateStore()
        val room = room()
        store.update { state -> AuthoritativeStateUpdate(state.copy(rooms = state.rooms + (room.id to room)), Unit) }

        val retained = store.removeOrphanedVenue(room.id, OrphanedVenueRemovalScope.NONE, ABORT_REASON, FakeGamePresentationPublisher()) { true }
        val empty = store.removeOrphanedVenue(Uuid.random(), OrphanedVenueRemovalScope.ALL, ABORT_REASON, FakeGamePresentationPublisher()) { true }

        assertEquals(OrphanedVenueRemoval.Retained, retained)
        assertEquals(OrphanedVenueRemoval.Empty, empty)
        assertNotNull(store.snapshot().rooms[room.id])
    }

    /** 場地又有房間時不釋放場地歸屬。 */
    @Test
    fun `memberships stay when the venue has a room again`() = runTest {
        val store = AuthoritativeStateStore()
        val room = room()
        store.update { state -> AuthoritativeStateUpdate(state.copy(rooms = state.rooms + (room.id to room)), Unit) }
        val memberships = PlayerMembershipRepositoryImpl()
        memberships.claim(room.hostId, room.id)

        assertFalse(memberships.releaseRemovedVenueMemberships(store, room.id, setOf(room.hostId)) { true })

        assertEquals(room.id, memberships.getVenueId(room.hostId))
    }

    /**
     * 只有房主的等待房間。
     *
     * @return 房間。
     */
    private fun room(): Room {
        val hostId = Uuid.random()
        return Room(id = Uuid.random(), hostId = hostId, gameConfig = GameConfig(FakeMahjongRuleConfig()), playerIds = listOf(hostId))
    }

    private companion object {
        /** 測試使用的中止原因。 */
        const val ABORT_REASON: String = "test:orphaned"
    }
}
