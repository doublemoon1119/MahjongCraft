package com.doublemoon1119.mahjongcraft.testing.flow.common.room.repository

import com.doublemoon1119.mahjongcraft.flow.common.room.model.internal.RoomSnapshot
import com.doublemoon1119.mahjongcraft.flow.common.room.repository.RoomSnapshotRepository
import kotlin.uuid.Uuid

/**
 * 供測試使用的 [RoomSnapshotRepository] 簡易實作。
 *
 * 透過記憶體內的映射表模擬觀察者狀態。
 */
class FakeRoomSnapshotRepository : RoomSnapshotRepository {
    /** 儲存快照的映射表，鍵為房間 Uuid 與觀察者 Uuid 的組合。 */
    private val snapshots = mutableMapOf<Pair<Uuid, Uuid>, RoomSnapshot>()

    override suspend fun getSnapshot(roomId: Uuid, observerId: Uuid): RoomSnapshot? = snapshots[roomId to observerId]

    override suspend fun setSnapshot(observerId: Uuid, snapshot: RoomSnapshot) {
        snapshots[snapshot.id to observerId] = snapshot
    }

    override suspend fun setSnapshotIf(
        observerId: Uuid,
        snapshot: RoomSnapshot,
        isStillValid: () -> Boolean,
    ): Boolean {
        if (!isStillValid()) return false
        snapshots[snapshot.id to observerId] = snapshot
        return true
    }

    override suspend fun removeSnapshot(roomId: Uuid, observerId: Uuid) {
        snapshots.remove(roomId to observerId)
    }

    override suspend fun removeSnapshotIf(
        roomId: Uuid,
        observerId: Uuid,
        isStillValid: () -> Boolean,
    ): Boolean {
        if (!isStillValid()) return false
        snapshots.remove(roomId to observerId)
        return true
    }

    override suspend fun setRoomSnapshotsIf(
        roomId: Uuid,
        recipientIds: Collection<Uuid>,
        snapshotFor: (Uuid) -> RoomSnapshot,
        isStillValid: () -> Boolean,
    ): Set<Uuid> {
        if (!isStillValid()) return emptySet()
        val recipients = recipientIds.toSet()
        (recipients + getAllObservers(roomId)).forEach { observerId -> snapshots[roomId to observerId] = snapshotFor(observerId) }
        return recipients
    }

    override suspend fun getAllObservers(roomId: Uuid): Set<Uuid> = snapshots.keys
        .filter { it.first == roomId }
        .map { it.second }
        .toSet()

    override suspend fun clearAll() {
        snapshots.clear()
    }
}
