package com.doublemoon1119.mahjongcraft.flow.server.room.usecase

import com.doublemoon1119.mahjongcraft.flow.common.room.model.internal.Room
import com.doublemoon1119.mahjongcraft.flow.server.membership.repository.PlayerMembershipRepository
import com.doublemoon1119.mahjongcraft.flow.server.room.repository.RoomRepository
import kotlin.uuid.Uuid

/**
 * 成員離開與房間解散提交後，釋放已不在場地名冊中的玩家的場地歸屬。
 *
 * 釋放在歸屬倉庫的鎖內以已發布的場地重驗，玩家已重新加入或場地已開局而仍在名冊中時不釋放。
 *
 * @property rooms 權威房間，提供已發布的場地。
 * @property memberships 玩家唯一場地歸屬倉庫。
 */
internal class RoomDepartureMemberships(
    private val rooms: RoomRepository,
    private val memberships: PlayerMembershipRepository,
) {
    /**
     * 單一成員離開或被移出後，釋放他的場地歸屬。
     *
     * @param roomId 房間。
     * @param departedId 離開的玩家。
     */
    suspend fun memberDeparted(roomId: Uuid, departedId: Uuid) {
        release(roomId, departedId)
    }

    /**
     * 房間解散後，逐一釋放原成員的場地歸屬。
     *
     * @param dissolvedRoom 解散前的房間。
     */
    suspend fun dissolved(dissolvedRoom: Room) {
        dissolvedRoom.playerIds.forEach { memberId -> release(dissolvedRoom.id, memberId) }
    }

    /** 玩家已不在場地的房間或對局名冊時才釋放其場地歸屬。 */
    private suspend fun release(roomId: Uuid, playerId: Uuid) {
        memberships.releaseIf(playerId, roomId) { !rooms.getPublishedVenue(roomId).isParticipant(playerId) }
    }
}
