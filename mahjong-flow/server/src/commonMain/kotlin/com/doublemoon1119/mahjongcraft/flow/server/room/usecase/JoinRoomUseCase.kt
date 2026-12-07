package com.doublemoon1119.mahjongcraft.flow.server.room.usecase

import com.doublemoon1119.mahjongcraft.flow.common.result.Outcome
import com.doublemoon1119.mahjongcraft.flow.common.room.model.RoomParticipantIdentity
import com.doublemoon1119.mahjongcraft.flow.common.room.model.internal.RoomError
import com.doublemoon1119.mahjongcraft.flow.server.membership.repository.MembershipAttempt
import com.doublemoon1119.mahjongcraft.flow.server.membership.repository.PlayerMembershipRepository
import com.doublemoon1119.mahjongcraft.flow.server.room.RoomRosterChangePolicy
import com.doublemoon1119.mahjongcraft.flow.server.room.repository.RoomRepository
import kotlin.uuid.Uuid

/**
 * 玩家加入房間的應用層用例。
 *
 * 負責處理玩家請求進入特定房間的邏輯，包含房間狀態檢查與人數限制驗證。
 *
 * @property roomRepository 權威房間數據倉庫。
 * @property membershipRepository 玩家唯一場地歸屬倉庫。
 * @property rosterPolicy 不讀取外部狀態的名冊位置限制。
 */
class JoinRoomUseCase(
    private val roomRepository: RoomRepository,
    private val membershipRepository: PlayerMembershipRepository,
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
        // 歸屬在加入期間保留。加入失敗而玩家也沒有因同一玩家的其他請求進入這個場地時退回。
        val attempt = membershipRepository.attemptWithClaim(
            playerId = playerId,
            venueId = roomId,
            keepClaim = { roomRepository.getPublishedVenue(roomId).isParticipant(playerId) },
        ) {
            // 以原子方式讀取房間、驗證業務規則並寫回，避免並發加入請求互相覆蓋
            roomRepository.update(roomId) { room ->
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
                        updatedRoom to Outcome.Success(Unit)
                    }
                }
            }
        }
        return when (attempt) {
            is MembershipAttempt.HeldElsewhere -> Outcome.Error(RoomError.PlayerAlreadyInAnotherGame(playerId, attempt.venueId))
            is MembershipAttempt.Completed -> attempt.result
        }
    }
}
