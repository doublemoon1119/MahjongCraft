package com.doublemoon1119.mahjongcraft.flow.server.game.usecase

import com.doublemoon1119.mahjongcraft.flow.common.game.repository.GameSnapshotRepository
import com.doublemoon1119.mahjongcraft.flow.common.room.model.internal.JoinReason
import com.doublemoon1119.mahjongcraft.flow.common.room.model.internal.RoomSnapshot
import com.doublemoon1119.mahjongcraft.flow.common.room.repository.RoomSnapshotRepository
import com.doublemoon1119.mahjongcraft.flow.common.room.service.RoomEventPublisher
import kotlin.uuid.Uuid

/**
 * 移除對局快照前先執行 [beforeRemoval]，其餘照 [delegate] 處理。
 *
 * @property delegate 實際保存快照的 repository。
 * @property beforeRemoval 移除某位觀察者的快照前執行的動作。
 */
internal class HookedGameSnapshots(
    private val delegate: GameSnapshotRepository,
    private val beforeRemoval: suspend (Uuid) -> Unit,
) : GameSnapshotRepository by delegate {
    override suspend fun removeSnapshotIf(
        gameId: Uuid,
        observerId: Uuid,
        isStillValid: () -> Boolean,
    ): Boolean {
        beforeRemoval(observerId)
        return delegate.removeSnapshotIf(gameId, observerId, isStillValid)
    }
}

/**
 * 寫入房間快照前先執行 [beforeWrite]，其餘照 [delegate] 處理。
 *
 * @property delegate 實際保存快照的 repository。
 * @property beforeWrite 寫入某位玩家的快照前執行的動作。
 */
internal class HookedRoomSnapshots(
    private val delegate: RoomSnapshotRepository,
    private val beforeWrite: suspend (Uuid) -> Unit,
) : RoomSnapshotRepository by delegate {
    override suspend fun setSnapshot(observerId: Uuid, snapshot: RoomSnapshot) {
        beforeWrite(observerId)
        delegate.setSnapshot(observerId, snapshot)
    }

    override suspend fun setSnapshotIf(
        observerId: Uuid,
        snapshot: RoomSnapshot,
        isStillValid: () -> Boolean,
    ): Boolean {
        beforeWrite(observerId)
        return delegate.setSnapshotIf(observerId, snapshot, isStillValid)
    }
}

/**
 * 通知回房前先執行 [beforeJoin]，其餘照 [delegate] 處理。
 *
 * @property delegate 實際記錄通知的出口。
 * @property beforeJoin 通知某位玩家前執行的動作。
 */
internal class HookedRoomEvents(
    private val delegate: RoomEventPublisher,
    private val beforeJoin: suspend (Uuid) -> Unit,
) : RoomEventPublisher by delegate {
    override suspend fun publishJoin(roomId: Uuid, targetPlayerId: Uuid, joinedPlayerId: Uuid, reason: JoinReason) {
        beforeJoin(targetPlayerId)
        delegate.publishJoin(roomId, targetPlayerId, joinedPlayerId, reason)
    }
}
