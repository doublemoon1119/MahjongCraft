package com.doublemoon1119.mahjongcraft.flow.server.room.usecase

import com.doublemoon1119.mahjongcraft.flow.common.room.model.internal.Room
import com.doublemoon1119.mahjongcraft.flow.common.room.model.internal.toSnapshot
import com.doublemoon1119.mahjongcraft.flow.common.room.repository.RoomSnapshotRepository
import kotlin.uuid.Uuid

/** 房間用例在提交後共用的快照寫入。事件只發給這次寫入快照的成員。 */
internal object RoomSnapshotPublication {
    /**
     * 確認已發布的房間仍是 [room] 這個實例後，替成員、[extraRecipientIds] 與既有觀察者寫入各自的快照。
     *
     * - 成員與 [extraRecipientIds] 即使原本沒有快照也會寫入，之後成為觀察者。其餘觀察者只更新原本已有的快照。
     * - 房間已被後來的變更取代時不寫入，也不回報寫入的對象。
     *
     * @param room 這次提交的房間。
     * @param snapshots 房間快照來源。
     * @param publishedRoom 不等待鎖地讀取已發布的房間。
     * @param extraRecipientIds 名冊以外也要寫入的對象，例如剛離開的玩家。
     * @return 寫入快照的成員與 [extraRecipientIds]，成員依名冊順序在前。房間已被取代時為空集合。
     */
    suspend fun write(
        room: Room,
        snapshots: RoomSnapshotRepository,
        publishedRoom: (Uuid) -> Room?,
        extraRecipientIds: Set<Uuid> = emptySet(),
    ): Set<Uuid> = snapshots.setRoomSnapshotsIf(
        roomId = room.id,
        recipientIds = room.playerIds + extraRecipientIds,
        snapshotFor = room::toSnapshot,
        isStillValid = { publishedRoom(room.id) === room },
    )
}
