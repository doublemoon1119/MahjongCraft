package com.doublemoon1119.mahjongcraft.flow.server.room.usecase

import com.doublemoon1119.mahjongcraft.flow.common.result.Outcome
import com.doublemoon1119.mahjongcraft.flow.common.room.model.RoomParticipantIdentity
import com.doublemoon1119.mahjongcraft.flow.common.room.model.internal.JoinReason
import com.doublemoon1119.mahjongcraft.flow.common.room.model.internal.RoomError
import com.doublemoon1119.mahjongcraft.flow.common.room.model.internal.toSnapshot
import com.doublemoon1119.mahjongcraft.flow.common.room.repository.RoomSnapshotRepository
import com.doublemoon1119.mahjongcraft.flow.common.room.service.RoomEventPublisher
import com.doublemoon1119.mahjongcraft.flow.server.membership.repository.PlayerMembershipRepository
import com.doublemoon1119.mahjongcraft.flow.server.room.RoomRosterChangePolicy
import com.doublemoon1119.mahjongcraft.flow.server.room.repository.RoomRepository
import kotlin.uuid.Uuid

/**
 * 玩家加入房間的應用層用例。
 *
 * 負責處理玩家請求進入特定房間的邏輯，包含房間狀態檢查、人數限制驗證以及全體成員的狀態同步。
 *
 * @property roomRepository 權威房間數據倉庫。
 * @property membershipRepository 玩家唯一場地歸屬倉庫。
 * @property snapshotRepository 房間快照數據倉庫。
 * @property eventPublisher 房間通知服務。
 * @property rosterPolicy 不讀取外部狀態的名冊位置限制。
 */
class JoinRoomUseCase(
    private val roomRepository: RoomRepository,
    private val membershipRepository: PlayerMembershipRepository,
    private val snapshotRepository: RoomSnapshotRepository,
    private val eventPublisher: RoomEventPublisher,
    private val rosterPolicy: RoomRosterChangePolicy = RoomRosterChangePolicy.UNRESTRICTED,
) {
    /**
     * 執行加入房間邏輯。
     *
     * @param roomId 欲加入的房間 Uuid。
     * @param playerId 請求加入的玩家 Uuid。
     * @return 加入結果，成功時為 [Unit]，失敗時為 [RoomError]。
     */
    suspend operator fun invoke(
        roomId: Uuid,
        playerId: Uuid,
    ): Outcome<Unit, RoomError> {
        val existingVenueId = membershipRepository.getVenueId(playerId)
        if (existingVenueId != null && existingVenueId != roomId) {
            return Outcome.Error(RoomError.PlayerAlreadyInAnotherGame(playerId, existingVenueId))
        }
        if (!membershipRepository.claim(playerId, roomId)) {
            val occupiedVenueId = checkNotNull(membershipRepository.getVenueId(playerId))
            return Outcome.Error(RoomError.PlayerAlreadyInAnotherGame(playerId, occupiedVenueId))
        }

        // 1. 以原子方式讀取房間、驗證業務規則並寫回，避免並發加入請求互相覆蓋
        val outcome = roomRepository.update(roomId) { room ->
            when {
                room == null -> room to Outcome.Error(RoomError.RoomNotFound(roomId))
                room.playerIds.contains(playerId) -> room to Outcome.Error(RoomError.PlayerAlreadyInRoom(playerId, roomId))
                RoomParticipantIdentity.player(playerId) in room.admission.excludedParticipants -> room to Outcome.Error(RoomError.ParticipantExcluded(roomId))
                room.isFull -> room to Outcome.Error(RoomError.RoomIsFull(roomId))
                else -> {
                    val updatedRoom = room.copy(playerIds = room.playerIds + playerId)
                    if (!rosterPolicy.allows(room, updatedRoom)) {
                        return@update room to Outcome.Error(RoomError.RoomLayoutConflict(roomId))
                    }
                    updatedRoom to Outcome.Success(updatedRoom)
                }
            }
        }

        if (outcome is Outcome.Error && existingVenueId == null) {
            membershipRepository.release(playerId, roomId)
        }

        return when (outcome) {
            is Outcome.Error -> outcome
            is Outcome.Success -> {
                val updatedRoom = outcome.value

                // 2. 同步給所有正在觀察的玩家
                val observers = snapshotRepository.getAllObservers(roomId)
                observers.forEach { observerId ->
                    snapshotRepository.setSnapshot(observerId, updatedRoom.toSnapshot(observerId))
                }

                // 3. 通知房間內的所有玩家
                updatedRoom.playerIds.forEach { memberId ->
                    eventPublisher.publishJoin(
                        roomId = roomId,
                        targetPlayerId = memberId,
                        joinedPlayerId = playerId,
                        reason = JoinReason.Joined,
                    )
                }

                Outcome.Success(Unit)
            }
        }
    }
}
