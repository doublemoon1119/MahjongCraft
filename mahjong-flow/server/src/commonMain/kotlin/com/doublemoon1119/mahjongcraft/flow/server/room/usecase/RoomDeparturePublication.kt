package com.doublemoon1119.mahjongcraft.flow.server.room.usecase

import com.doublemoon1119.mahjongcraft.flow.common.room.model.internal.LeaveReason
import com.doublemoon1119.mahjongcraft.flow.common.room.model.internal.Room
import com.doublemoon1119.mahjongcraft.flow.common.room.model.internal.toSnapshot
import com.doublemoon1119.mahjongcraft.flow.common.room.repository.RoomSnapshotRepository
import com.doublemoon1119.mahjongcraft.flow.common.room.service.RoomEventPublisher
import com.doublemoon1119.mahjongcraft.flow.server.membership.repository.PlayerMembershipRepository
import com.doublemoon1119.mahjongcraft.flow.server.room.repository.RoomRepository
import kotlin.uuid.Uuid

/**
 * 成員離開與房間解散提交後共用的歸屬釋放、快照清理與通知。
 *
 * 釋放、登記與清理都在各自 repository 的鎖內以已發布狀態重驗，玩家已重新加入、場地已有新房間或對局時不動它們的資料。
 *
 * @property rooms 權威房間，提供已發布狀態。
 * @property memberships 玩家唯一場地歸屬倉庫。
 * @property snapshots 房間快照數據倉庫。
 * @property events 房間通知服務。
 */
internal class RoomDeparturePublication(
    private val rooms: RoomRepository,
    private val memberships: PlayerMembershipRepository,
    private val snapshots: RoomSnapshotRepository,
    private val events: RoomEventPublisher,
) {
    /**
     * 單一成員離開或被移出後的收尾。
     *
     * - 玩家已不在場地的房間或對局名冊時才釋放其場地歸屬。
     * - 剩餘成員、離開者與既有觀察者寫入新快照。離開者留下他已不在房內的快照，成為觀察者，之後的解散會通知到他。
     * - 這次的房間已被取代時，改以目前的房間登記離開者：場地沒有對局、仍是同一個實例且他沒有重新加入時才登記。
     * - 離開事件只發給寫入快照的剩餘成員。離開者另外請求交付最後一次通知，交付條件見 [RoomEventPublisher.publishDeparted]。
     *
     * @param updatedRoom 移除成員後提交的房間。
     * @param departedId 離開的玩家。
     * @param reason 離開原因。
     */
    suspend fun memberDeparted(updatedRoom: Room, departedId: Uuid, reason: LeaveReason) {
        val roomId = updatedRoom.id
        val instanceId = updatedRoom.admission.instanceId
        memberships.releaseIf(departedId, roomId) { !rooms.getPublishedVenue(roomId).isParticipant(departedId) }
        val written = RoomSnapshotPublication.write(updatedRoom, snapshots, rooms::getPublishedRoom, extraRecipientIds = setOf(departedId))
        if (departedId !in written) registerDeparted(roomId, departedId, instanceId)
        written.filter { it != departedId }.forEach { memberId -> events.publishLeave(roomId, memberId, departedId, reason) }
        events.publishDeparted(roomId, departedId, instanceId, reason)
    }

    /**
     * 房間解散後的收尾。
     *
     * - 原成員已不在場地名冊時才釋放其場地歸屬。
     * - 原成員與該房間既有觀察者去重後，場地仍沒有房間與對局時才清除快照，先清完再對清除成功的對象請求交付解散通知。
     * - 原本沒有快照的成員、離線的成員也會清除與請求交付，實際是否送達由交付端在送出前再確認。
     *
     * @param dissolvedRoom 解散前的房間。
     */
    suspend fun dissolved(dissolvedRoom: Room) {
        val roomId = dissolvedRoom.id
        val recipients = (dissolvedRoom.playerIds + snapshots.getAllObservers(roomId)).distinct()
        dissolvedRoom.playerIds.forEach { memberId ->
            memberships.releaseIf(memberId, roomId) { !rooms.getPublishedVenue(roomId).isParticipant(memberId) }
        }
        val isVacant = { rooms.getPublishedVenue(roomId).isVacant }
        val cleared = recipients.filter { recipientId -> snapshots.removeSnapshotIf(roomId, recipientId, isVacant) }
        cleared.forEach { recipientId -> events.publishDissolved(roomId, recipientId) }
    }

    /**
     * 以目前已發布的房間登記離開者的快照。場地沒有對局、房間仍是 [instanceId] 這一次且他不在名冊中時才登記，既有觀察者一併更新。
     *
     * @param roomId 房間。
     * @param departedId 離開的玩家。
     * @param instanceId 離開時的房間實例。
     */
    private suspend fun registerDeparted(roomId: Uuid, departedId: Uuid, instanceId: Uuid) {
        var current: Room? = null
        snapshots.setRoomSnapshotsIf(
            roomId = roomId,
            recipientIds = listOf(departedId),
            snapshotFor = { observerId -> checkNotNull(current).toSnapshot(observerId) },
            isStillValid = {
                val venue = rooms.getPublishedVenue(roomId)
                current = venue.room
                val room = venue.room
                !venue.hasGame && room != null && room.admission.instanceId == instanceId && departedId !in room.playerIds
            },
        )
    }
}
