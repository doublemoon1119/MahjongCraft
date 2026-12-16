package com.doublemoon1119.mahjongcraft.flow.server.room.repository

import com.doublemoon1119.mahjongcraft.flow.common.game.model.GameConfig
import com.doublemoon1119.mahjongcraft.flow.common.room.model.platform.Room
import com.doublemoon1119.mahjongcraft.flow.server.membership.repository.MembershipClaimResult
import com.doublemoon1119.mahjongcraft.flow.server.membership.repository.PlayerMembershipRepositoryImpl
import com.doublemoon1119.mahjongcraft.flow.server.state.AuthoritativeStateStore
import com.doublemoon1119.mahjongcraft.flow.server.state.AuthoritativeStateUpdate
import com.doublemoon1119.mahjongcraft.testing.logic.config.FakeMahjongRuleConfig
import kotlinx.coroutines.test.runTest
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNull
import kotlin.uuid.Uuid

/** [claimPublishedParticipant]：只讓已發布的參與者占用場地。 */
class PublishedParticipantClaimTest {
    /** 房間成員占用場地；不在房間中的玩家不占用。 */
    @Test
    fun `claims only for a published participant`() = runTest {
        val store = AuthoritativeStateStore()
        val hostId = Uuid.random()
        val room = Room(id = Uuid.random(), hostId = hostId, gameConfig = GameConfig(FakeMahjongRuleConfig()), playerIds = listOf(hostId))
        store.update { state -> AuthoritativeStateUpdate(state.copy(rooms = state.rooms + (room.id to room)), Unit) }
        val roomRepository = RoomRepositoryImpl(store)
        val memberships = PlayerMembershipRepositoryImpl()
        val outsider = Uuid.random()

        assertEquals(MembershipClaimResult.CLAIMED, memberships.claimPublishedParticipant(roomRepository, hostId, room.id))
        assertEquals(MembershipClaimResult.STALE, memberships.claimPublishedParticipant(roomRepository, outsider, room.id))

        assertEquals(room.id, memberships.getVenueId(hostId))
        assertNull(memberships.getVenueId(outsider))
    }
}
